package io.github.nodyssey.duo

import com.sun.net.httpserver.HttpServer
import io.github.nodyssey.userscript.InstalledUserscript
import io.github.nodyssey.userscript.UserscriptBackupEnvelope
import io.github.nodyssey.userscript.UserscriptMeta
import io.github.nodyssey.userscript.UserscriptMetadataParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.net.InetSocketAddress
import java.nio.charset.Charset
import java.nio.file.Files
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class UserscriptStoreAndBridgeTest {
    private lateinit var tempDir: File
    private lateinit var scope: CoroutineScope
    private lateinit var store: UserscriptStore
    private lateinit var server: HttpServer
    private var port: Int = 0

    @Before
    fun setUp() {
        tempDir = Files.createTempDirectory("userscript-test").toFile()
        scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        store = UserscriptStore(tempDir, scope)
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        port = server.address.port
        server.start()
    }

    @After
    fun tearDown() {
        server.stop(0)
        scope.cancel()
        tempDir.deleteRecursively()
    }

    @Test
    fun storePersistsScriptsRequiresStorageAndBackupAcrossReload() {
        val source = "// ==UserScript==\n// @name StorageTest\n// @namespace ns\n// @version 1.0\n// ==/UserScript==\n1+1;"
        val meta = UserscriptMetadataParser.parse(source)!!
        val id = UserscriptMetadataParser.stableId(meta)
        val reqHash = store.saveRequire("window.__req = true;")
        val installed =
            InstalledUserscript(
                id = id,
                meta = meta,
                sha256 = UserscriptStore.sha256Hex(source.toByteArray()),
                cachedRequires = mapOf("https://cdn.example.com/req.js" to reqHash),
                installedAtMillis = 1L,
                updatedAtMillis = 2L,
            )
        store.upsertScript(installed, source)
        assertTrue(store.gmSetValue(id, "settings", """{"a":1}"""))
        assertEquals("""{"a":1}""", store.gmGetValue(id, "settings"))
        assertEquals(listOf("settings"), store.gmListValues(id))
        store.flushAll()

        // Reload from disk in a fresh store instance.
        val reloaded = UserscriptStore(tempDir, scope)
        assertEquals(1, reloaded.scripts.value.size)
        assertEquals("""{"a":1}""", reloaded.gmGetValue(id, "settings"))
        assertEquals("window.__req = true;", reloaded.readRequire(reqHash))

        val backupJson = UserscriptBackupEnvelope.encode(reloaded.exportBackup(99L))
        reloaded.clearStorage(id)
        assertNull(reloaded.gmGetValue(id, "settings"))
        assertTrue(reloaded.removeScript(id))
        assertTrue(reloaded.scripts.value.isEmpty())

        val envelope = UserscriptBackupEnvelope.decode(backupJson).getOrThrow()
        assertEquals(1, reloaded.importBackup(envelope, overwrite = true))
        assertEquals("""{"a":1}""", reloaded.gmGetValue(id, "settings"))
        assertFalse(UserscriptStore.isSafeId("../evil"))
    }

    @Test
    fun gmHttpBridgeHandlesAnonymousWithCredentialsFormDataBinaryAndRedirectAllowlist() {
        val cookieStore = ConcurrentHashMap<String, String>()
        cookieStore["http://127.0.0.1:$port"] = "session=secret123"
        val cookies =
            object : GmCookieBridge {
                override fun getCookie(url: String): String? = cookieStore["http://127.0.0.1:$port"]

                override fun setCookie(
                    url: String,
                    setCookieHeader: String,
                ) {
                    cookieStore["saved"] = setCookieHeader
                }
            }

        server.createContext("/echo-cookie") { ex ->
            val seen = ex.requestHeaders.getFirst("Cookie").orEmpty()
            ex.responseHeaders.add("Set-Cookie", "reply=ok; Path=/")
            val body = seen.toByteArray()
            ex.sendResponseHeaders(200, body.size.toLong())
            ex.responseBody.use { it.write(body) }
        }
        server.createContext("/upload") { ex ->
            val ct = ex.requestHeaders.getFirst("Content-Type").orEmpty()
            val key = ex.requestHeaders.getFirst("X-API-Key").orEmpty()
            val bodyText = ex.requestBody.readBytes().toString(Charsets.UTF_8)
            val reply = "ct=$ct|key=$key|body=$bodyText".toByteArray(Charsets.UTF_8)
            ex.sendResponseHeaders(200, reply.size.toLong())
            ex.responseBody.use { it.write(reply) }
        }
        server.createContext("/binary") { ex ->
            val bytes = byteArrayOf(1, 2, 3, 4, 127, -1)
            ex.responseHeaders.add("Content-Type", "application/octet-stream")
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.createContext("/latin") { ex ->
            val bytes = "café".toByteArray(Charset.forName("ISO-8859-1"))
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.createContext("/redirect-evil") { ex ->
            ex.responseHeaders.add("Location", "https://forbidden.example.org/steal")
            ex.sendResponseHeaders(302, -1)
            ex.close()
        }

        val bridge = UserscriptGmHttpBridge(OkHttpClient(), cookieBridge = cookies)
        val allowedMeta = UserscriptMeta(name = "Net", connect = listOf("127.0.0.1"))

        // anonymous: true omits cookies and ignores Set-Cookie
        val anonRes =
            bridge.executeBlocking(
                GmXhrRequestSpec(url = "http://127.0.0.1:$port/echo-cookie", anonymous = true, withCredentials = true),
                allowedMeta,
                "www.nodeseek.com",
            )
        assertEquals("load", anonRes.event)
        assertEquals("", anonRes.responseText)
        assertNull(cookieStore["saved"])

        // withCredentials: true sends and persists Set-Cookie
        val authRes =
            bridge.executeBlocking(
                GmXhrRequestSpec(url = "http://127.0.0.1:$port/echo-cookie", withCredentials = true),
                allowedMeta,
                "www.nodeseek.com",
            )
        assertEquals("load", authRes.event)
        assertEquals("session=secret123", authRes.responseText)
        assertEquals("reply=ok; Path=/", cookieStore["saved"])

        // Multipart FormData upload (NodeImage shape) strips caller bogus Content-Type and preserves file bytes
        val fileBytes = "PNGDATA".toByteArray()
        val uploadRes =
            bridge.executeBlocking(
                GmXhrRequestSpec(
                    url = "http://127.0.0.1:$port/upload",
                    method = "POST",
                    headers = mapOf("X-API-Key" to "ni-key-1", "Content-Type" to "multipart/form-data"),
                    dataType = "formdata",
                    formParts =
                    listOf(
                        GmXhrFormPart(name = "note", kind = "text", value = "hello"),
                        GmXhrFormPart(
                            name = "image",
                            kind = "file",
                            filename = "pic.png",
                            contentType = "image/png",
                            base64 = Base64.getEncoder().encodeToString(fileBytes),
                        ),
                    ),
                ),
                allowedMeta,
                "www.nodeseek.com",
            )
        assertEquals("load", uploadRes.event)
        assertTrue(uploadRes.responseText.contains("boundary="))
        assertTrue(uploadRes.responseText.contains("key=ni-key-1"))
        assertTrue(uploadRes.responseText.contains("filename=\"pic.png\""))
        assertTrue(uploadRes.responseText.contains("PNGDATA"))

        // Binary responseType=arraybuffer
        val binRes =
            bridge.executeBlocking(
                GmXhrRequestSpec(url = "http://127.0.0.1:$port/binary", responseType = "arraybuffer"),
                allowedMeta,
                "www.nodeseek.com",
            )
        assertEquals("load", binRes.event)
        assertArrayEquals(byteArrayOf(1, 2, 3, 4, 127, -1), Base64.getDecoder().decode(binRes.responseBase64))

        // overrideMimeType charset decoding
        val latinRes =
            bridge.executeBlocking(
                GmXhrRequestSpec(
                    url = "http://127.0.0.1:$port/latin",
                    overrideMimeType = "text/plain; charset=ISO-8859-1",
                ),
                allowedMeta,
                "www.nodeseek.com",
            )
        assertEquals("café", latinRes.responseText)

        // @connect blocks initial forbidden host AND redirect to forbidden host
        val blockedInitial =
            bridge.executeBlocking(
                GmXhrRequestSpec(url = "https://forbidden.example.org/x"),
                allowedMeta,
                "www.nodeseek.com",
            )
        assertEquals("error", blockedInitial.event)
        assertTrue(blockedInitial.error.orEmpty().contains("@connect"))

        val blockedRedirect =
            bridge.executeBlocking(
                GmXhrRequestSpec(url = "http://127.0.0.1:$port/redirect-evil"),
                allowedMeta,
                "www.nodeseek.com",
            )
        assertEquals("error", blockedRedirect.event)
        assertTrue(blockedRedirect.error.orEmpty().contains("@connect"))
    }

    @Test
    fun storeHandlesConcurrentFlushAndBlocksPostRemoveResurrection() {
        val source = "// ==UserScript==\n// @name Concurrency\n// @namespace ns\n// @version 1.0\n// ==/UserScript==\n0;"
        val meta = UserscriptMetadataParser.parse(source)!!
        val id = UserscriptMetadataParser.stableId(meta)
        store.upsertScript(
            InstalledUserscript(
                id = id,
                meta = meta,
                sha256 = UserscriptStore.sha256Hex(source.toByteArray()),
                installedAtMillis = 1L,
                updatedAtMillis = 1L,
            ),
            source,
        )

        val pool = Executors.newFixedThreadPool(4)
        val errors = ConcurrentHashMap.newKeySet<Throwable>()
        val done = CountDownLatch(4)
        for (t in 0 until 4) {
            pool.execute {
                try {
                    for (i in 0 until 40) {
                        store.gmSetValue(id, "k-$t-$i", """{"v":$i}""")
                        store.flushScript(id)
                    }
                } catch (e: Throwable) {
                    errors.add(e)
                } finally {
                    done.countDown()
                }
            }
        }
        assertTrue(done.await(15, TimeUnit.SECONDS))
        pool.shutdownNow()
        assertTrue("Unexpected flush errors: $errors", errors.isEmpty())
        assertEquals("""{"v":39}""", UserscriptStore(tempDir, scope).gmGetValue(id, "k-0-39"))

        assertTrue(store.removeScript(id))
        assertFalse(store.gmSetValue(id, "ghost", "\"nope\""))
        store.flushScript(id)
        assertFalse(File(tempDir, "storage/$id.json").exists())
    }

    @Test
    fun redactsSensitiveTokensAndScopesSessionCancellation() {
        val redacted =
            UserscriptLogRedactor.redact(
                "POST https://api.nodeimage.com/api/upload?api_key=abc123&token=xyz Authorization: Bearer secret1 X-API-Key: k99 Cookie: sid=42",
            )
        assertFalse(redacted.contains("abc123"))
        assertFalse(redacted.contains("xyz"))
        assertFalse(redacted.contains("secret1"))
        assertFalse(redacted.contains("k99"))
        assertFalse(redacted.contains("sid=42"))

        val flushed = AtomicInteger(0)
        val cookies =
            object : GmCookieBridge {
                override fun getCookie(url: String): String? = null

                override fun setCookie(
                    url: String,
                    setCookieHeader: String,
                ) = Unit

                override fun flush() {
                    flushed.incrementAndGet()
                }
            }
        server.createContext("/slow") { ex ->
            try {
                Thread.sleep(500)
                ex.responseHeaders.add("Set-Cookie", "a=1; Path=/")
                val body = "done".toByteArray()
                ex.sendResponseHeaders(200, body.size.toLong())
                ex.responseBody.use { it.write(body) }
            } catch (_: Exception) {
                ex.close()
            }
        }

        val bridge = UserscriptGmHttpBridge(OkHttpClient(), cookieBridge = cookies)
        val meta = UserscriptMeta(name = "SessionTest", connect = listOf("127.0.0.1"))
        val latch = CountDownLatch(2)
        val eventA = AtomicReference<String>()
        val eventB = AtomicReference<String>()
        val reqJson = """{"url":"http://127.0.0.1:$port/slow","withCredentials":true}"""

        bridge.start("req-a", meta, "www.nodeseek.com", reqJson, sessionId = "sess-a") { payload ->
            if (payload.event != "progress") {
                eventA.set(payload.event)
                latch.countDown()
            }
        }
        bridge.start("req-b", meta, "www.nodeseek.com", reqJson, sessionId = "sess-b") { payload ->
            if (payload.event != "progress") {
                eventB.set(payload.event)
                latch.countDown()
            }
        }
        bridge.cancelSession("sess-a")
        assertTrue(latch.await(10, TimeUnit.SECONDS))
        assertEquals("abort", eventA.get())
        assertEquals("load", eventB.get())
        assertTrue(flushed.get() >= 1)
    }
}
