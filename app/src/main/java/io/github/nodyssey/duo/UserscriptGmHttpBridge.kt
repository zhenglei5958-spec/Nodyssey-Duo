package io.github.nodyssey.duo

import android.webkit.CookieManager
import io.github.nodyssey.userscript.UserscriptMatchMatcher
import io.github.nodyssey.userscript.UserscriptMeta
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.SocketTimeoutException
import java.nio.charset.Charset
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** Bridge interface isolating Android's [CookieManager] so [UserscriptGmHttpBridge] is JVM-testable. */
interface GmCookieBridge {
    fun getCookie(url: String): String?

    fun setCookie(
        url: String,
        setCookieHeader: String,
    )

    fun flush() {}
}

object AndroidGmCookieBridge : GmCookieBridge {
    override fun getCookie(url: String): String? = runCatching { CookieManager.getInstance().getCookie(url) }.getOrNull()

    override fun setCookie(
        url: String,
        setCookieHeader: String,
    ) {
        runCatching { CookieManager.getInstance().setCookie(url, setCookieHeader) }
    }

    override fun flush() {
        runCatching { CookieManager.getInstance().flush() }
    }
}

@Serializable
data class GmXhrRequestSpec(
    val url: String,
    val method: String = "GET",
    val headers: Map<String, String> = emptyMap(),
    val dataType: String = "none", // none | text | base64 | formdata
    val data: String? = null,
    val contentType: String? = null,
    val formParts: List<GmXhrFormPart> = emptyList(),
    val timeoutMs: Long = DEFAULT_TIMEOUT_MS,
    val anonymous: Boolean = false,
    val withCredentials: Boolean = false,
    val overrideMimeType: String? = null,
    val responseType: String = "",
) {
    companion object {
        const val DEFAULT_TIMEOUT_MS = 30_000L
    }
}

@Serializable
data class GmXhrFormPart(
    val name: String,
    val kind: String = "text", // text | file
    val value: String? = null,
    val filename: String? = null,
    val contentType: String? = null,
    val base64: String? = null,
)

@Serializable
data class GmXhrResponsePayload(
    val event: String, // load | error | timeout | abort | progress
    val status: Int = 0,
    val statusText: String = "",
    val responseHeaders: String = "",
    val responseText: String = "",
    val responseBase64: String? = null,
    val responseMimeType: String? = null,
    val finalUrl: String = "",
    val error: String? = null,
    val loaded: Long = 0L,
    val total: Long = -1L,
    val lengthComputable: Boolean = false,
)

/**
 * Executes `GM_xmlhttpRequest` / `GM.xmlHttpRequest` calls on Nodyssey's OkHttp stack (preserving
 * `AppDns`, `AppProxySelector`, `AppProxyAuthenticator`, and `BundledEch`).
 *
 * Security & compatibility properties:
 * - Enforces `@connect` allowlist on the initial URL **and every redirect hop** (max 10 hops).
 * - Strips `Cookie`, `Authorization`, `X-API-Key`, and `Proxy-Authorization` across origins on redirect.
 * - Uses `CookieJar.NO_COOKIES` and handles `anonymous: true` vs `withCredentials: true` explicitly
 *   via [GmCookieBridge] so NodeImage cookies work without leaking forum cookies to third parties.
 * - Reconstructs multipart `FormData` (including `File` / `Blob` base64 parts) for NodeImage uploads.
 * - Supports `overrideMimeType`, `responseType` (`text`/`json`/`arraybuffer`/`blob`), and `abort()`.
 */
class UserscriptGmHttpBridge(
    baseClient: OkHttpClient,
    private val cookieBridge: GmCookieBridge = AndroidGmCookieBridge,
) {
    private val client: OkHttpClient =
        baseClient
            .newBuilder()
            .cookieJar(CookieJar.NO_COOKIES)
            .followRedirects(false)
            .followSslRedirects(false)
            .build()

    private val defaultTimeoutClient: OkHttpClient =
        client
            .newBuilder()
            .callTimeout(GmXhrRequestSpec.DEFAULT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .connectTimeout(15_000L, TimeUnit.MILLISECONDS)
            .readTimeout(GmXhrRequestSpec.DEFAULT_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .build()

    private val jsonCodec =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    private val activeCalls = ConcurrentHashMap<String, ActiveRequest>()
    private val workerSeq = AtomicInteger(1)
    private val executor =
        ThreadPoolExecutor(
            MAX_CONCURRENT_REQUESTS,
            MAX_CONCURRENT_REQUESTS,
            30L,
            TimeUnit.SECONDS,
            LinkedBlockingQueue(),
        ) { runnable ->
            Thread(runnable, "gm-xhr-${workerSeq.getAndIncrement()}").apply { isDaemon = true }
        }.apply {
            allowCoreThreadTimeOut(true)
        }

    private class ActiveRequest(
        val sessionId: String,
    ) {
        val cancelled = AtomicBoolean(false)

        @Volatile
        var call: Call? = null
    }

    fun start(
        requestId: String,
        meta: UserscriptMeta,
        pageHost: String?,
        requestJson: String,
        sessionId: String = DEFAULT_SESSION,
        onEvent: (GmXhrResponsePayload) -> Unit,
    ): Boolean {
        val spec =
            runCatching { jsonCodec.decodeFromString(GmXhrRequestSpec.serializer(), requestJson) }
                .getOrElse { err ->
                    onEvent(GmXhrResponsePayload(event = "error", error = "Invalid request: ${err.message}"))
                    return false
                }
        val active = ActiveRequest(sessionId)
        activeCalls[requestId] = active
        try {
            executor.execute {
                try {
                    val result = executeBlocking(spec, meta, pageHost, active, onEvent)
                    onEvent(result)
                } finally {
                    activeCalls.remove(requestId, active)
                }
            }
        } catch (_: RejectedExecutionException) {
            activeCalls.remove(requestId, active)
            return false
        }
        return true
    }

    fun abort(requestId: String) {
        val active = activeCalls.remove(requestId) ?: return
        active.cancelled.set(true)
        active.call?.cancel()
    }

    /** Cancels only requests started by [sessionId] so closing one screen leaves others running. */
    fun cancelSession(sessionId: String) {
        for ((id, active) in activeCalls) {
            if (active.sessionId == sessionId) {
                active.cancelled.set(true)
                active.call?.cancel()
                activeCalls.remove(id, active)
            }
        }
    }

    fun cancelAll() {
        for ((id, active) in activeCalls) {
            active.cancelled.set(true)
            active.call?.cancel()
            activeCalls.remove(id, active)
        }
    }

    fun shutdown() {
        cancelAll()
        executor.shutdownNow()
    }

    internal fun executeBlocking(
        spec: GmXhrRequestSpec,
        meta: UserscriptMeta,
        pageHost: String?,
        onProgress: ((GmXhrResponsePayload) -> Unit)? = null,
    ): GmXhrResponsePayload = executeBlocking(spec, meta, pageHost, ActiveRequest(DEFAULT_SESSION), onProgress)

    private fun executeBlocking(
        spec: GmXhrRequestSpec,
        meta: UserscriptMeta,
        pageHost: String?,
        active: ActiveRequest,
        onProgress: ((GmXhrResponsePayload) -> Unit)?,
    ): GmXhrResponsePayload {
        val initialUrl =
            spec.url.trim().toHttpUrlOrNull()
                ?: return GmXhrResponsePayload(event = "error", error = "Invalid URL: ${spec.url}")
        if (!UserscriptMatchMatcher.isConnectAllowed(initialUrl.toString(), meta.connect, pageHost)) {
            return GmXhrResponsePayload(
                event = "error",
                error = "Host not permitted by @connect: ${initialUrl.host}",
            )
        }

        val timeoutMs = spec.timeoutMs.coerceIn(MIN_TIMEOUT_MS, MAX_TIMEOUT_MS)
        val requestClient =
            if (timeoutMs == GmXhrRequestSpec.DEFAULT_TIMEOUT_MS) {
                defaultTimeoutClient
            } else {
                client
                    .newBuilder()
                    .callTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                    .connectTimeout(minOf(timeoutMs, 15_000L), TimeUnit.MILLISECONDS)
                    .readTimeout(timeoutMs, TimeUnit.MILLISECONDS)
                    .build()
            }

        var currentUrl = initialUrl
        var currentMethod = spec.method.trim().uppercase().ifEmpty { "GET" }
        var currentBody = buildRequestBody(currentMethod, spec)
        val currentHeaders = spec.headers.toMutableMap()
        val sendCookies = spec.withCredentials && !spec.anonymous

        for (hop in 0..MAX_REDIRECTS) {
            if (active.cancelled.get()) {
                return GmXhrResponsePayload(event = "abort", finalUrl = currentUrl.toString())
            }
            val requestBuilder = Request.Builder().url(currentUrl)
            for ((name, value) in currentHeaders) {
                val lower = name.lowercase()
                if (lower in FORBIDDEN_HEADERS) continue
                if (spec.anonymous && lower == "cookie") continue
                if (spec.dataType.equals("formdata", ignoreCase = true) && lower == "content-type") continue
                runCatching { requestBuilder.header(name, value) }
            }
            if (sendCookies && currentHeaders.keys.none { it.equals("cookie", ignoreCase = true) }) {
                cookieBridge.getCookie(currentUrl.toString())?.takeIf { it.isNotBlank() }?.let { cookie ->
                    requestBuilder.header("Cookie", cookie)
                }
            }
            requestBuilder.method(currentMethod, currentBody)

            val call = requestClient.newCall(requestBuilder.build())
            active.call = call
            if (active.cancelled.get()) {
                call.cancel()
                return GmXhrResponsePayload(event = "abort", finalUrl = currentUrl.toString())
            }
            val response: Response
            try {
                response = call.execute()
            } catch (e: SocketTimeoutException) {
                return GmXhrResponsePayload(
                    event = "timeout",
                    finalUrl = currentUrl.toString(),
                    error = e.message ?: "Request timed out",
                )
            } catch (e: IOException) {
                val event =
                    when {
                        active.cancelled.get() -> "abort"
                        e.message?.contains("timeout", ignoreCase = true) == true -> "timeout"
                        else -> "error"
                    }
                return GmXhrResponsePayload(
                    event = event,
                    finalUrl = currentUrl.toString(),
                    error = e.message ?: "Network error",
                )
            }

            response.use { res ->
                if (sendCookies) {
                    var wroteCookie = false
                    res.headers("Set-Cookie").forEach { setCookie ->
                        if (!setCookie.contains("Partitioned", ignoreCase = true)) {
                            cookieBridge.setCookie(currentUrl.toString(), setCookie)
                            wroteCookie = true
                        }
                    }
                    if (wroteCookie) {
                        cookieBridge.flush()
                    }
                }

                if (res.code in REDIRECT_CODES) {
                    val location = res.header("Location")
                    if (location.isNullOrBlank()) {
                        return readFinalResponse(res, spec, currentUrl.toString(), active, onProgress)
                    }
                    val nextUrl =
                        currentUrl.resolve(location)
                            ?: return GmXhrResponsePayload(
                                event = "error",
                                status = res.code,
                                finalUrl = currentUrl.toString(),
                                error = "Invalid redirect Location: $location",
                            )
                    if (!UserscriptMatchMatcher.isConnectAllowed(nextUrl.toString(), meta.connect, pageHost)) {
                        return GmXhrResponsePayload(
                            event = "error",
                            status = res.code,
                            finalUrl = nextUrl.toString(),
                            error = "Redirect host not permitted by @connect: ${nextUrl.host}",
                        )
                    }
                    if (!sameOrigin(currentUrl, nextUrl)) {
                        currentHeaders.keys.removeAll { it.lowercase() in CROSS_ORIGIN_SENSITIVE_HEADERS }
                    }
                    if (res.code == 303 || ((res.code == 301 || res.code == 302) && currentMethod == "POST")) {
                        currentMethod = "GET"
                        currentBody = null
                        currentHeaders.keys.removeAll { it.equals("content-type", ignoreCase = true) }
                    }
                    currentUrl = nextUrl
                    return@use
                }

                return readFinalResponse(res, spec, currentUrl.toString(), active, onProgress)
            }
        }

        return GmXhrResponsePayload(
            event = "error",
            finalUrl = currentUrl.toString(),
            error = "Too many redirects",
        )
    }

    private fun readFinalResponse(
        res: Response,
        spec: GmXhrRequestSpec,
        finalUrl: String,
        active: ActiveRequest,
        onProgress: ((GmXhrResponsePayload) -> Unit)?,
    ): GmXhrResponsePayload {
        val rawHeaders =
            res.headers.joinToString("\r\n") { (name, value) -> "$name: $value" }
        val responseBody = res.body
        val expectedLength = responseBody.contentLength()
        val normalizedType = spec.responseType.trim().lowercase()
        val isBinary = normalizedType == "arraybuffer" || normalizedType == "blob"
        val maxBytes = if (isBinary) MAX_BINARY_RESPONSE_BYTES else MAX_TEXT_RESPONSE_BYTES
        if (expectedLength > maxBytes) {
            return GmXhrResponsePayload(
                event = "error",
                status = res.code,
                finalUrl = finalUrl,
                error = "Response exceeded $maxBytes bytes",
            )
        }
        val initialCapacity = if (expectedLength in 1..262_144) expectedLength.toInt() else 4_096
        val out = ByteArrayOutputStream(initialCapacity)
        val buffer = ByteArray(READ_BUFFER_BYTES)
        var loaded = 0L
        var lastProgressEmit = 0L
        try {
            responseBody.byteStream().use { stream ->
                while (true) {
                    if (active.cancelled.get()) {
                        return GmXhrResponsePayload(event = "abort", status = res.code, finalUrl = finalUrl)
                    }
                    val n = stream.read(buffer)
                    if (n < 0) break
                    loaded += n
                    if (loaded > maxBytes) {
                        return GmXhrResponsePayload(
                            event = "error",
                            status = res.code,
                            finalUrl = finalUrl,
                            error = "Response exceeded $maxBytes bytes",
                        )
                    }
                    out.write(buffer, 0, n)
                    val now = System.currentTimeMillis()
                    if (onProgress != null && now - lastProgressEmit >= PROGRESS_THROTTLE_MS) {
                        lastProgressEmit = now
                        onProgress(
                            GmXhrResponsePayload(
                                event = "progress",
                                status = res.code,
                                finalUrl = finalUrl,
                                loaded = loaded,
                                total = expectedLength,
                                lengthComputable = expectedLength > 0L,
                            ),
                        )
                    }
                }
            }
        } catch (e: IOException) {
            return GmXhrResponsePayload(
                event = if (active.cancelled.get()) "abort" else "error",
                status = res.code,
                finalUrl = finalUrl,
                error = e.message ?: "Read failed",
            )
        }

        val bytes = out.toByteArray()
        val mimeHeader = spec.overrideMimeType?.takeIf { it.isNotBlank() } ?: res.header("Content-Type")
        val responseMime = mimeHeader?.substringBefore(';')?.trim()?.ifEmpty { null }

        return if (isBinary) {
            GmXhrResponsePayload(
                event = "load",
                status = res.code,
                statusText = res.message,
                responseHeaders = rawHeaders,
                responseBase64 = Base64.getEncoder().encodeToString(bytes),
                responseMimeType = responseMime ?: "application/octet-stream",
                finalUrl = finalUrl,
                loaded = bytes.size.toLong(),
                total = bytes.size.toLong(),
                lengthComputable = true,
            )
        } else {
            val charset = resolveCharset(mimeHeader)
            val text = String(bytes, charset)
            GmXhrResponsePayload(
                event = "load",
                status = res.code,
                statusText = res.message,
                responseHeaders = rawHeaders,
                responseText = text,
                responseMimeType = responseMime,
                finalUrl = finalUrl,
                loaded = bytes.size.toLong(),
                total = bytes.size.toLong(),
                lengthComputable = true,
            )
        }
    }

    private fun buildRequestBody(
        method: String,
        spec: GmXhrRequestSpec,
    ): RequestBody? {
        if (method == "GET" || method == "HEAD") return null
        val explicitContentType =
            spec.contentType?.takeIf { it.isNotBlank() }
                ?: spec.headers.entries.firstOrNull { it.key.equals("content-type", ignoreCase = true) }?.value

        return when (spec.dataType.lowercase()) {
            "formdata" -> {
                val builder = MultipartBody.Builder().setType(MultipartBody.FORM)
                for (part in spec.formParts) {
                    if (part.kind == "file") {
                        val bytes =
                            part.base64?.let { runCatching { Base64.getDecoder().decode(it) }.getOrNull() }
                                ?: ByteArray(0)
                        val mediaType =
                            (part.contentType?.takeIf { it.isNotBlank() } ?: "application/octet-stream")
                                .toMediaTypeOrNull()
                        builder.addFormDataPart(
                            part.name,
                            part.filename ?: "upload.bin",
                            bytes.toRequestBody(mediaType),
                        )
                    } else {
                        builder.addFormDataPart(part.name, part.value.orEmpty())
                    }
                }
                builder.build()
            }

            "base64" -> {
                val bytes =
                    spec.data?.let { runCatching { Base64.getDecoder().decode(it) }.getOrNull() } ?: ByteArray(0)
                val mediaType = (explicitContentType ?: "application/octet-stream").toMediaTypeOrNull()
                bytes.toRequestBody(mediaType)
            }

            "text" -> {
                val mediaType = (explicitContentType ?: "text/plain;charset=UTF-8").toMediaTypeOrNull()
                spec.data.orEmpty().toRequestBody(mediaType)
            }

            else -> {
                if (spec.data != null) {
                    val mediaType = (explicitContentType ?: "text/plain;charset=UTF-8").toMediaTypeOrNull()
                    spec.data.toRequestBody(mediaType)
                } else {
                    ByteArray(0).toRequestBody(null)
                }
            }
        }
    }

    private fun resolveCharset(mimeHeader: String?): Charset {
        if (mimeHeader.isNullOrBlank()) return Charsets.UTF_8
        val parsed = mimeHeader.toMediaTypeOrNull()?.charset()
        if (parsed != null) return parsed
        val match = CHARSET_REGEX.find(mimeHeader)
        val rawName = match?.groupValues?.getOrNull(1)?.trim()?.trim('"', '\'')
        if (!rawName.isNullOrEmpty()) {
            return runCatching { Charset.forName(rawName) }.getOrDefault(Charsets.UTF_8)
        }
        return Charsets.UTF_8
    }

    private fun sameOrigin(
        left: HttpUrl,
        right: HttpUrl,
    ): Boolean = left.scheme == right.scheme && left.host == right.host && left.port == right.port

    companion object {
        private const val DEFAULT_SESSION = "default"
        private const val MAX_CONCURRENT_REQUESTS = 8
        private const val MIN_TIMEOUT_MS = 1_000L
        private const val MAX_TIMEOUT_MS = 120_000L
        private const val MAX_REDIRECTS = 10
        private const val MAX_BINARY_RESPONSE_BYTES = 8 * 1024 * 1024L
        private const val MAX_TEXT_RESPONSE_BYTES = 12 * 1024 * 1024L
        private const val READ_BUFFER_BYTES = 16 * 1024
        private const val PROGRESS_THROTTLE_MS = 150L
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
        private val FORBIDDEN_HEADERS = setOf("host", "content-length", "transfer-encoding", "connection")
        private val CROSS_ORIGIN_SENSITIVE_HEADERS =
            setOf("cookie", "authorization", "x-api-key", "proxy-authorization", "origin", "referer")
        private val CHARSET_REGEX = Regex("""charset\s*=\s*([^\s;]+)""", RegexOption.IGNORE_CASE)
    }
}
