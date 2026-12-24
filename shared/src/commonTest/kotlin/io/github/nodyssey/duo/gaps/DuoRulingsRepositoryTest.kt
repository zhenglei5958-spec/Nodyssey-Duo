package io.github.nodyssey.duo.gaps

import io.github.plaza.core.AppClock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DuoRulingsRepositoryTest {

    @Test
    fun `buildUrl percent encodes UTF-8 and preserves username case`() {
        val url = DuoRulingsRepository.buildUrl("Alice 测试")
        assertEquals(
            "https://ns-ruling.z1rconium.com/api/users/Alice%20%E6%B5%8B%E8%AF%95?format=json",
            url,
        )
    }

    @Test
    fun `parseRecord strips reason blocks classifies tones and prioritizes row tone`() {
        val record = DuoRulingsRepository.parseRecord(
            createdAtRaw = "2026-12-23T18:30:00Z",
            eventRaw = "增加 5 鸡腿、移动到「水区」版块、扣除 10 鸡腿、（理由：灌水）、解除禁言",
            reasonRaw = "灌水",
        )
        // 18:30 UTC is 02:30 next day in Asia/Shanghai.
        assertEquals("2026/12/24", record.dateShanghai)
        assertEquals("灌水", record.reason)
        assertFalse(record.isFallback)
        assertEquals(DuoRulingTone.WARNING, record.tone)
        assertEquals(4, record.parts.size)
        assertEquals(DuoRulingTone.POSITIVE, record.parts[0].tone)
        assertEquals(DuoRulingTone.CATEGORY, record.parts[1].tone)
        assertEquals(DuoRulingTone.WARNING, record.parts[2].tone)
        assertEquals(DuoRulingTone.NEUTRAL, record.parts[3].tone)
    }

    @Test
    fun `parseRecord marks empty event as fallback and invalid date as null`() {
        val record = DuoRulingsRepository.parseRecord(
            createdAtRaw = "not-a-date",
            eventRaw = "（理由：仅备注）",
            reasonRaw = "仅备注",
        )
        assertNull(record.dateShanghai)
        assertTrue(record.isFallback)
        assertTrue(record.parts.isEmpty())
        assertEquals(DuoRulingTone.NEUTRAL, record.tone)
    }

    @Test
    fun `fetch caches 404 empty result for TTL and respects case sensitivity`() = runTest {
        var now = 1_000_000L
        val calls = mutableListOf<String>()
        val repo = DuoRulingsRepository(
            fetcher = DuoHttpFetcher { url, _ ->
                calls += url
                if (url.contains("/Alice?")) {
                    DuoHttpResult.Response(404, "")
                } else {
                    DuoHttpResult.Response(
                        200,
                        """{"records":[{"created_at":"2026-12-01T00:00:00Z","event":"奖励 10 鸡腿","reason":""}]}""",
                    )
                }
            },
            clock = AppClock { now },
            minIntervalMillis = 0L,
        )

        val first = assertIs<DuoRulingsResult.Success>(repo.fetch("Alice"))
        assertTrue(first.records.isEmpty())
        assertFalse(first.fromCache)

        now += 60_000L
        val cached = assertIs<DuoRulingsResult.Success>(repo.fetch("Alice"))
        assertTrue(cached.fromCache)
        assertEquals(1, calls.size)

        // Different case is a distinct lookup.
        val lower = assertIs<DuoRulingsResult.Success>(repo.fetch("alice"))
        assertFalse(lower.fromCache)
        assertEquals(1, lower.records.size)
        assertEquals(2, calls.size)

        // Expire TTL.
        now += DuoRulingsRepository.DEFAULT_CACHE_TTL_MS
        val refreshed = assertIs<DuoRulingsResult.Success>(repo.fetch("Alice"))
        assertFalse(refreshed.fromCache)
        assertEquals(3, calls.size)
    }

    @Test
    fun `fetch deduplicates concurrent in-flight requests per username`() = runTest {
        var callCount = 0
        val repo = DuoRulingsRepository(
            fetcher = DuoHttpFetcher { _, _ ->
                callCount++
                delay(50)
                DuoHttpResult.Response(200, """{"records":[]}""")
            },
            clock = AppClock { 10_000L },
            minIntervalMillis = 0L,
        )

        val a = async { repo.fetch("bob") }
        val b = async { repo.fetch("bob") }
        assertIs<DuoRulingsResult.Success>(a.await())
        assertIs<DuoRulingsResult.Success>(b.await())
        assertEquals(1, callCount)
    }

    @Test
    fun `errors and malformed payloads are never cached`() = runTest {
        var attempt = 0
        val repo = DuoRulingsRepository(
            fetcher = DuoHttpFetcher { _, _ ->
                attempt++
                when (attempt) {
                    1 -> DuoHttpResult.Response(500, "boom")
                    2 -> DuoHttpResult.Response(200, """{"wrong":[]}""")
                    3 -> DuoHttpResult.Failure("timeout", isTimeout = true)
                    else -> DuoHttpResult.Response(200, """{"records":[]}""")
                }
            },
            clock = AppClock { 5_000L },
            minIntervalMillis = 0L,
        )

        assertEquals(500, assertIs<DuoRulingsResult.Error>(repo.fetch("charlie")).statusCode)
        assertIs<DuoRulingsResult.Error>(repo.fetch("charlie"))
        assertIs<DuoRulingsResult.Error>(repo.fetch("charlie"))
        val ok = assertIs<DuoRulingsResult.Success>(repo.fetch("charlie"))
        assertFalse(ok.fromCache)
        assertEquals(4, attempt)
    }

    @Test
    fun `cancelling in-flight owner does not cancel waiting caller`() = runTest {
        val ownerStarted = CompletableDeferred<Unit>()
        var attempts = 0
        val repo = DuoRulingsRepository(
            fetcher = DuoHttpFetcher { _, _ ->
                attempts++
                if (attempts == 1) {
                    ownerStarted.complete(Unit)
                    delay(500)
                }
                DuoHttpResult.Response(200, """{"records":[]}""")
            },
            clock = AppClock { 20_000L },
            minIntervalMillis = 0L,
        )

        val owner = async { repo.fetch("shared") }
        ownerStarted.await()
        val waiter = async { repo.fetch("shared") }
        delay(10)
        owner.cancel()

        val result = assertIs<DuoRulingsResult.Success>(waiter.await())
        assertTrue(result.records.isEmpty())
        assertEquals(2, attempts)
    }
}
