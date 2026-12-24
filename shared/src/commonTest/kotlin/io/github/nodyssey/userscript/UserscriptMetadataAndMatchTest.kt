package io.github.nodyssey.userscript

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UserscriptMetadataAndMatchTest {
    @Test
    fun parsesStandardUserscriptHeaderWithCrlfAndBom() {
        val source =
            "\uFEFF// ==UserScript==\r\n" +
                "// @name         Example Helper\r\n" +
                "// @namespace    https://example.org/ns\r\n" +
                "// @version      1.2.3\r\n" +
                "// @author       tester\r\n" +
                "// @description  Demo script\r\n" +
                "// @match        *://www.nodeseek.com/*\r\n" +
                "// @match        *://www.deepflood.com/*\r\n" +
                "// @exclude      *://www.nodeseek.com/cdn-cgi/*\r\n" +
                "// @require      https://cdn.example.com/lib.js\r\n" +
                "// @grant        GM_getValue\r\n" +
                "// @grant        none\r\n" +
                "// @connect      api.example.com\r\n" +
                "// @run-at       document-start\r\n" +
                "// @updateURL    https://example.org/script.meta.js\r\n" +
                "// @downloadURL  https://example.org/script.user.js\r\n" +
                "// ==/UserScript==\r\n" +
                "console.log('hi');\r\n"

        val meta = assertNotNull(UserscriptMetadataParser.parse(source))
        assertEquals("Example Helper", meta.name)
        assertEquals("https://example.org/ns", meta.namespace)
        assertEquals("1.2.3", meta.version)
        assertEquals("tester", meta.author)
        assertEquals(listOf("*://www.nodeseek.com/*", "*://www.deepflood.com/*"), meta.match)
        assertEquals(listOf("*://www.nodeseek.com/cdn-cgi/*"), meta.exclude)
        assertEquals(listOf("https://cdn.example.com/lib.js"), meta.require)
        assertEquals(listOf("GM_getValue"), meta.grant)
        assertEquals(listOf("api.example.com"), meta.connect)
        assertEquals(UserscriptRunAt.DOCUMENT_START, meta.runAt)
        assertEquals("https://example.org/script.meta.js", meta.updateUrl)
        assertEquals("https://example.org/script.user.js", meta.downloadUrl)
    }

    @Test
    fun rejectsMissingHeaderOrMissingName() {
        assertNull(UserscriptMetadataParser.parse("console.log('plain js');"))
        assertNull(
            UserscriptMetadataParser.parse(
                "// ==UserScript==\n// @version 1.0\n// ==/UserScript==\n",
            ),
        )
    }

    @Test
    fun comparesVersionsNumericallyAndWithPreRelease() {
        assertTrue(UserscriptMetadataParser.compareVersions("6.2.7", "6.2.5") > 0)
        assertTrue(UserscriptMetadataParser.compareVersions("v1.10.0", "1.2.9") > 0)
        assertEquals(0, UserscriptMetadataParser.compareVersions("1.2.0", "1.2"))
        assertTrue(UserscriptMetadataParser.compareVersions("1.0.0-beta.1", "1.0.0") < 0)
        assertTrue(UserscriptMetadataParser.compareVersions("1.0.0-beta.2", "1.0.0-beta.10") < 0)
    }

    @Test
    fun matchesUrlsAndHonorsExcludesAndRegex() {
        val meta =
            UserscriptMeta(
                name = "Forum",
                match = listOf("*://www.nodeseek.com/*", "https://*.deepflood.com/post-*"),
                exclude = listOf("*://www.nodeseek.com/cdn-cgi/*"),
                include = listOf("/https:\\/\\/example\\.org\\/topic\\/\\d+/"),
            )
        assertTrue(UserscriptMatchMatcher.matchesScript(meta, "https://www.nodeseek.com/post-1-1"))
        assertTrue(UserscriptMatchMatcher.matchesScript(meta, "http://www.nodeseek.com/"))
        assertFalse(UserscriptMatchMatcher.matchesScript(meta, "https://www.nodeseek.com/cdn-cgi/trace"))
        assertTrue(UserscriptMatchMatcher.matchesScript(meta, "https://www.deepflood.com/post-42-1"))
        assertTrue(UserscriptMatchMatcher.matchesScript(meta, "https://example.org/topic/99"))
        assertFalse(UserscriptMatchMatcher.matchesScript(meta, "https://evil.example.com/post-1"))
        assertFalse(UserscriptMatchMatcher.matchesScript(meta, "file:///etc/passwd"))
        assertFalse(UserscriptMatchMatcher.matchesPattern("//", "https://www.nodeseek.com/"))
    }

    @Test
    fun enforcesConnectAllowlistStrictly() {
        val rules = listOf("api.example.com", "*.cdn.test", "127.0.0.1")
        assertTrue(UserscriptMatchMatcher.isConnectAllowed("https://api.example.com/v1", rules, "www.nodeseek.com"))
        assertTrue(UserscriptMatchMatcher.isConnectAllowed("https://sub.api.example.com/v1", rules, "www.nodeseek.com"))
        assertFalse(UserscriptMatchMatcher.isConnectAllowed("https://evilapi.example.com/v1", rules, "www.nodeseek.com"))
        assertTrue(UserscriptMatchMatcher.isConnectAllowed("https://img.cdn.test/a.png", rules, "www.nodeseek.com"))
        assertFalse(UserscriptMatchMatcher.isConnectAllowed("https://cdn.test/a.png", rules, "www.nodeseek.com"))
        assertTrue(UserscriptMatchMatcher.isConnectAllowed("https://www.nodeseek.com/api/me", emptyList(), "www.nodeseek.com"))
        assertTrue(UserscriptMatchMatcher.isConnectAllowed("http://127.0.0.1:8080/ok", rules, "www.nodeseek.com"))
        assertFalse(UserscriptMatchMatcher.isConnectAllowed("file:///data/secret", listOf("*"), "www.nodeseek.com"))
        assertFalse(UserscriptMatchMatcher.isConnectAllowed("https://other.org/", emptyList(), "www.nodeseek.com"))
    }

    @Test
    fun backupEnvelopeRoundTripsAndRejectsBadFormat() {
        val meta = UserscriptMeta(name = "Demo", namespace = "ns", version = "1.0.0", match = listOf("*://www.nodeseek.com/*"))
        val script =
            InstalledUserscript(
                id = UserscriptMetadataParser.stableId(meta),
                meta = meta,
                sha256 = "0".repeat(64),
                cachedRequires = mapOf("https://cdn.example.com/a.js" to "a".repeat(64)),
                installedAtMillis = 100L,
                updatedAtMillis = 200L,
                storageEntryCount = 1,
            )
        val env =
            UserscriptBackupEnvelope(
                exportedAtMillis = 300L,
                scripts =
                listOf(
                    UserscriptBackupEntry(
                        script = script,
                        source = "// ==UserScript==\n// @name Demo\n// ==/UserScript==\n",
                        requires = mapOf("a".repeat(64) to "window.x=1;"),
                        storage = mapOf("k" to "\"v\""),
                    ),
                ),
            )
        val encoded = UserscriptBackupEnvelope.encode(env)
        val decoded = UserscriptBackupEnvelope.decode(encoded).getOrThrow()
        assertEquals(env, decoded)

        assertTrue(UserscriptBackupEnvelope.decode("""{"format":"wrong","exportedAtMillis":1}""").isFailure)
    }
}
