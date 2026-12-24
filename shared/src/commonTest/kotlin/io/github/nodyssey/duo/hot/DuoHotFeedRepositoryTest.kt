package io.github.nodyssey.duo.hot

import io.github.nodyssey.model.PostSummary
import io.github.plaza.core.AppClock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class DuoHotFeedRepositoryTest {
    private fun post(
        id: Long,
        replies: Int? = 10,
        views: Int? = 100,
        pinned: Boolean = false,
        blocked: Boolean = false,
        title: String = "Post $id",
    ): PostSummary = PostSummary(
        postId = id,
        title = title,
        authorName = "user$id",
        authorUid = id,
        avatarUrl = null,
        categoryTitle = "Tech",
        categorySlug = "tech",
        viewCount = views,
        commentCount = replies,
        lastActiveText = null,
        lastActiveTitle = null,
        isPinned = pinned,
        isBlocked = blocked,
    )

    @Test
    fun `computeHotScore matches formula and handles null zero negative and non-finite inputs`() {
        val expected = (10.0 * 8.0 + ln(101.0) * 1.5) / (4.0 + 2.0).pow(0.65)
        val actual = DuoHotFeedRepository.computeHotScore(
            replies = 10,
            views = 100,
            ageHours = 4.0,
            window = DuoHotWindow.TODAY,
        )
        assertTrue(abs(expected - actual) < 1e-9)

        val zeroed = DuoHotFeedRepository.computeHotScore(
            replies = null,
            views = -5,
            ageHours = -10.0,
            window = DuoHotWindow.TODAY,
        )
        assertEquals(0.0, zeroed)

        val nanSafe = DuoHotFeedRepository.computeHotScore(
            replies = 5,
            views = 50,
            ageHours = Double.NaN,
            window = DuoHotWindow.WEEK,
        )
        assertTrue(nanSafe.isFinite() && nanSafe > 0.0)
    }

    @Test
    fun `rankCandidates deduplicates filters pinned and blocked and separates 24h vs 7d windows`() {
        val now = 1_766_534_400_000L
        val hour = 3_600_000L
        val candidates = listOf(
            DuoHotCandidate(post(1, replies = 5, views = 200), publishedAtMillis = now - 2 * hour),
            // Duplicate of post 1 with higher reply count should win.
            DuoHotCandidate(post(1, replies = 20, views = 500), publishedAtMillis = now - 2 * hour),
            // 48h old: excluded from TODAY / DAY_LATEST, included in WEEK.
            DuoHotCandidate(post(2, replies = 40, views = 1_000), publishedAtMillis = now - 48 * hour),
            // 10d old: excluded from all windows.
            DuoHotCandidate(post(3, replies = 100, views = 5_000), publishedAtMillis = now - 240 * hour),
            // Pinned & blocked always excluded.
            DuoHotCandidate(post(4, replies = 999, views = 9_999, pinned = true), publishedAtMillis = now - hour),
            DuoHotCandidate(post(5, replies = 999, views = 9_999, blocked = true), publishedAtMillis = now - hour),
            // Fresh post with more replies than post 1 for DAY_LATEST ordering.
            DuoHotCandidate(post(6, replies = 30, views = 100), publishedAtMillis = now - 10 * hour),
        )

        val today = DuoHotFeedRepository.rankCandidates(candidates, DuoHotWindow.TODAY, now)
        assertEquals(listOf(1L, 6L), today.map { it.summary.postId })
        assertEquals(20, today.first { it.summary.postId == 1L }.summary.commentCount)
        assertEquals(listOf(1, 2), today.map { it.rank })

        val dayLatest = DuoHotFeedRepository.rankCandidates(candidates, DuoHotWindow.DAY_LATEST, now)
        assertEquals(listOf(6L, 1L), dayLatest.map { it.summary.postId })

        val week = DuoHotFeedRepository.rankCandidates(candidates, DuoHotWindow.WEEK, now)
        assertEquals(listOf(1L, 6L, 2L), week.map { it.summary.postId })
    }

    @Test
    fun `fetch caches complete results for TTL across windows and respects forceRefresh`() = runTest {
        var now = 1_766_534_400_000L
        var calls = 0
        val repo = DuoHotFeedRepository(
            pageFetcher = DuoHotPageFetcher { page ->
                calls++
                Result.success(listOf(DuoHotCandidate(post(page.toLong(), replies = page * 10), now - 3_600_000L)))
            },
            clock = AppClock { now },
            pagesToFetch = 2,
        )

        val first = assertIs<DuoHotResult.Success>(repo.fetch(DuoHotWindow.TODAY))
        assertFalse(first.fromCache)
        assertEquals(2, calls)

        // Switching windows reuses the cached candidate pool with zero extra fetches.
        now += 60_000L
        val week = assertIs<DuoHotResult.Success>(repo.fetch(DuoHotWindow.WEEK))
        assertTrue(week.fromCache)
        assertEquals(2, calls)

        val forced = assertIs<DuoHotResult.Success>(repo.fetch(DuoHotWindow.TODAY, forceRefresh = true))
        assertFalse(forced.fromCache)
        assertEquals(4, calls)

        now += DuoHotFeedRepository.DEFAULT_CACHE_TTL_MS
        val expired = assertIs<DuoHotResult.Success>(repo.fetch(DuoHotWindow.TODAY))
        assertFalse(expired.fromCache)
        assertEquals(6, calls)
    }

    @Test
    fun `partial page failure returns remaining pages without poisoning cache`() = runTest {
        var failPage2 = true
        var calls = 0
        val now = 1_766_534_400_000L
        val repo = DuoHotFeedRepository(
            pageFetcher = DuoHotPageFetcher { page ->
                calls++
                if (page == 2 && failPage2) {
                    Result.failure(RuntimeException("timeout"))
                } else {
                    Result.success(listOf(DuoHotCandidate(post(page.toLong(), replies = page * 5), now - 3_600_000L)))
                }
            },
            clock = AppClock { now },
            pagesToFetch = 3,
        )

        val partial = assertIs<DuoHotResult.Success>(repo.fetch(DuoHotWindow.TODAY))
        assertTrue(partial.partialFailure)
        assertFalse(partial.fromCache)
        assertEquals(listOf(3L, 1L), partial.items.map { it.summary.postId })
        assertEquals(3, calls)

        // Because partial results are not cached, the next call retries and heals page 2.
        failPage2 = false
        val healed = assertIs<DuoHotResult.Success>(repo.fetch(DuoHotWindow.TODAY))
        assertFalse(healed.partialFailure)
        assertEquals(listOf(3L, 2L, 1L), healed.items.map { it.summary.postId })
        assertEquals(6, calls)
    }

    @Test
    fun `all pages failing returns Error and is never cached`() = runTest {
        var shouldFail = true
        val now = 1_766_534_400_000L
        val repo = DuoHotFeedRepository(
            pageFetcher = DuoHotPageFetcher {
                if (shouldFail) {
                    Result.failure(RuntimeException("offline"))
                } else {
                    Result.success(listOf(DuoHotCandidate(post(10), now - 1_000L)))
                }
            },
            clock = AppClock { now },
            pagesToFetch = 2,
        )

        assertIs<DuoHotResult.Error>(repo.fetch(DuoHotWindow.TODAY))
        shouldFail = false
        val ok = assertIs<DuoHotResult.Success>(repo.fetch(DuoHotWindow.TODAY))
        assertEquals(listOf(10L), ok.items.map { it.summary.postId })
    }

    @Test
    fun `cancelling in-flight owner does not cancel waiting caller`() = runTest {
        val ownerStarted = CompletableDeferred<Unit>()
        var attempts = 0
        val now = 1_766_534_400_000L
        val repo = DuoHotFeedRepository(
            pageFetcher = DuoHotPageFetcher {
                attempts++
                if (attempts == 1) {
                    ownerStarted.complete(Unit)
                    delay(500)
                }
                Result.success(listOf(DuoHotCandidate(post(42), now - 1_000L)))
            },
            clock = AppClock { now },
            pagesToFetch = 1,
        )

        val owner = async { repo.fetch(DuoHotWindow.TODAY) }
        ownerStarted.await()
        val waiter = async { repo.fetch(DuoHotWindow.TODAY) }
        delay(10)
        owner.cancel()

        val result = assertIs<DuoHotResult.Success>(waiter.await())
        assertEquals(listOf(42L), result.items.map { it.summary.postId })
        assertEquals(2, attempts)
    }

    @Test
    fun `fromSummary parses English and Chinese relative timestamps`() {
        val now = 1_766_534_400_000L
        val en = DuoHotCandidate.fromSummary(post(1).copy(lastActiveText = "3h 27min ago"), now)
        assertEquals(now - 3L * 3_600_000L, en.publishedAtMillis)

        val zh = DuoHotCandidate.fromSummary(post(2).copy(lastActiveText = "2小时前"), now)
        assertEquals(now - 2L * 3_600_000L, zh.publishedAtMillis)

        val justNow = DuoHotCandidate.fromSummary(post(3).copy(lastActiveText = "刚刚"), now)
        assertEquals(now, justNow.publishedAtMillis)
    }
}
