package io.github.nodyssey.duo

import io.github.nodyssey.userscript.InstalledUserscript
import io.github.nodyssey.userscript.UserscriptMatchMatcher
import io.github.nodyssey.userscript.UserscriptMetadataParser
import io.github.nodyssey.userscript.UserscriptUpdateResult
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.CookieJar
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Fetches userscripts and their `@require` dependencies over HTTPS using Nodyssey's third-party
 * OkHttp client (cookie-less, proxy/DoH/ECH-aware) and persists them via [UserscriptStore].
 */
class UserscriptInstaller(
    private val store: UserscriptStore,
    thirdPartyClient: OkHttpClient,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clockMillis: () -> Long = System::currentTimeMillis,
) {
    private val httpClient: OkHttpClient =
        thirdPartyClient
            .newBuilder()
            .cookieJar(CookieJar.NO_COOKIES)
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .callTimeout(45, TimeUnit.SECONDS)
            .build()

    suspend fun installFromUrl(url: String): Result<InstalledUserscript> =
        withContext(ioDispatcher) {
            runCatching {
                val trimmed = url.trim()
                require(UserscriptMatchMatcher.isHttpsUrl(trimmed)) { "Script URL must use https://" }
                val source = fetchText(trimmed, MAX_SCRIPT_BYTES)
                installParsed(source, sourceUrl = trimmed)
            }
        }

    suspend fun installFromSource(
        source: String,
        sourceUrl: String? = null,
    ): Result<InstalledUserscript> =
        withContext(ioDispatcher) {
            runCatching {
                val normalizedUrl = sourceUrl?.trim()?.takeIf { UserscriptMatchMatcher.isHttpsUrl(it) }
                installParsed(source, sourceUrl = normalizedUrl)
            }
        }

    suspend fun checkUpdate(
        scriptId: String,
        autoInstall: Boolean = true,
    ): UserscriptUpdateResult =
        withContext(ioDispatcher) {
            val current =
                store.getScript(scriptId)
                    ?: return@withContext UserscriptUpdateResult(
                        scriptId = scriptId,
                        scriptName = scriptId,
                        currentVersion = "0.0.0",
                        error = "Script not installed",
                    )
            val metaUrl =
                current.meta.updateUrl?.takeIf(UserscriptMatchMatcher::isHttpsUrl)
                    ?: current.meta.downloadUrl?.takeIf(UserscriptMatchMatcher::isHttpsUrl)
                    ?: current.sourceUrl?.takeIf(UserscriptMatchMatcher::isHttpsUrl)
                    ?: return@withContext UserscriptUpdateResult(
                        scriptId = current.id,
                        scriptName = current.meta.name,
                        currentVersion = current.meta.version,
                        error = "No HTTPS update URL configured",
                    )
            try {
                val remoteHeaderText = fetchText(metaUrl, MAX_SCRIPT_BYTES)
                val remoteMeta =
                    UserscriptMetadataParser.parse(remoteHeaderText)
                        ?: return@withContext UserscriptUpdateResult(
                            scriptId = current.id,
                            scriptName = current.meta.name,
                            currentVersion = current.meta.version,
                            error = "Remote file has no valid ==UserScript== header",
                        )
                val isNewer = UserscriptMetadataParser.compareVersions(remoteMeta.version, current.meta.version) > 0
                if (!isNewer || !autoInstall) {
                    return@withContext UserscriptUpdateResult(
                        scriptId = current.id,
                        scriptName = current.meta.name,
                        currentVersion = current.meta.version,
                        remoteVersion = remoteMeta.version,
                        updated = false,
                    )
                }
                val downloadUrl =
                    remoteMeta.downloadUrl?.takeIf(UserscriptMatchMatcher::isHttpsUrl)
                        ?: current.meta.downloadUrl?.takeIf(UserscriptMatchMatcher::isHttpsUrl)
                        ?: current.sourceUrl?.takeIf(UserscriptMatchMatcher::isHttpsUrl)
                        ?: metaUrl
                val newSource =
                    if (downloadUrl == metaUrl && hasExecutableBody(remoteHeaderText)) {
                        remoteHeaderText
                    } else {
                        fetchText(downloadUrl, MAX_SCRIPT_BYTES)
                    }
                val updated = installParsed(newSource, sourceUrl = downloadUrl, targetScriptId = current.id)
                UserscriptUpdateResult(
                    scriptId = updated.id,
                    scriptName = updated.meta.name,
                    currentVersion = current.meta.version,
                    remoteVersion = updated.meta.version,
                    updated = true,
                )
            } catch (e: Exception) {
                UserscriptUpdateResult(
                    scriptId = current.id,
                    scriptName = current.meta.name,
                    currentVersion = current.meta.version,
                    error = e.message ?: "Update check failed",
                )
            }
        }

    private suspend fun installParsed(
        source: String,
        sourceUrl: String?,
        targetScriptId: String? = null,
    ): InstalledUserscript {
        require(source.isNotBlank()) { "Script source is empty" }
        val sourceBytes = source.toByteArray(Charsets.UTF_8)
        require(sourceBytes.size <= MAX_SCRIPT_BYTES) {
            "Script exceeds maximum allowed size ($MAX_SCRIPT_BYTES bytes)"
        }
        val meta =
            UserscriptMetadataParser.parse(source)
                ?: error("Missing valid ==UserScript== header or @name")
        val id = targetScriptId ?: UserscriptMetadataParser.stableId(meta)
        val existing = store.getScript(id)

        for (reqUrl in meta.require) {
            require(UserscriptMatchMatcher.isHttpsUrl(reqUrl)) { "Unsupported @require URL: $reqUrl" }
        }
        val distinctRequires = meta.require.distinct()
        val hashByUrl =
            when (distinctRequires.size) {
                0 -> emptyMap()

                1 -> {
                    val reqUrl = distinctRequires[0]
                    mapOf(reqUrl to store.saveRequire(fetchText(reqUrl, MAX_REQUIRE_BYTES)))
                }

                else ->
                    coroutineScope {
                        distinctRequires
                            .map { reqUrl ->
                                async(ioDispatcher) {
                                    reqUrl to store.saveRequire(fetchText(reqUrl, MAX_REQUIRE_BYTES))
                                }
                            }.awaitAll()
                            .toMap()
                    }
            }
        val cachedRequires = LinkedHashMap<String, String>(meta.require.size)
        for (reqUrl in meta.require) {
            hashByUrl[reqUrl]?.let { cachedRequires[reqUrl] = it }
        }

        val now = clockMillis()
        val entry =
            InstalledUserscript(
                id = id,
                meta = meta,
                enabled = existing?.enabled ?: true,
                sourceUrl = sourceUrl ?: existing?.sourceUrl,
                sha256 = UserscriptStore.sha256Hex(sourceBytes),
                cachedRequires = cachedRequires,
                installedAtMillis = existing?.installedAtMillis ?: now,
                updatedAtMillis = now,
                storageEntryCount = existing?.storageEntryCount ?: 0,
            )
        return store.upsertScript(entry, source)
    }

    private fun fetchText(
        url: String,
        maxBytes: Int,
    ): String {
        val request =
            Request
                .Builder()
                .url(url)
                .header("Accept", "text/javascript, application/javascript, text/plain, */*")
                .build()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code} fetching $url")
            }
            if (!response.request.url.isHttps) {
                throw IOException("Refusing non-HTTPS redirect target: ${response.request.url}")
            }
            val out = ByteArrayOutputStream()
            val buf = ByteArray(BUFFER_BYTES)
            response.body.byteStream().use { stream ->
                var total = 0
                while (true) {
                    val read = stream.read(buf)
                    if (read < 0) break
                    total += read
                    if (total > maxBytes) {
                        throw IOException("Asset exceeds $maxBytes bytes: $url")
                    }
                    out.write(buf, 0, read)
                }
            }
            return out.toString(Charsets.UTF_8.name())
        }
    }

    private fun hasExecutableBody(source: String): Boolean {
        val endIdx = source.indexOf("// ==/UserScript==")
        if (endIdx < 0) return false
        return source.substring(endIdx + "// ==/UserScript==".length).isNotBlank()
    }

    companion object {
        private const val MAX_SCRIPT_BYTES = 5 * 1024 * 1024
        private const val MAX_REQUIRE_BYTES = 5 * 1024 * 1024
        private const val BUFFER_BYTES = 16 * 1024
    }
}
