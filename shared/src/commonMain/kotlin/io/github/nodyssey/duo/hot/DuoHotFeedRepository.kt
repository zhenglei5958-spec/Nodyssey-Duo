package io.github.nodyssey.duo.hot

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import io.github.nodyssey.model.PostSummary
import io.github.plaza.core.AppClock
import io.github.plaza.core.TimeFormat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.ln
import kotlin.math.pow

/** Time window and ranking mode for the clean-room hot list drawer. */
enum class DuoHotWindow(val maxAgeHours: Double) {
    /** Weighted reply/view score with recency decay across the last 24 hours. */
    TODAY(maxAgeHours = 24.0),

    /** Most discussed threads in the last 24 hours (replies first, score tie-break). */
    DAY_LATEST(maxAgeHours = 24.0),

    /** Weighted reply/view score with gentler decay across the last 7 days. */
    WEEK(maxAgeHours = 168.0),
}

/** One candidate thread supplied to [DuoHotFeedRepository]. */
@Immutable
data class DuoHotCandidate(
    val summary: PostSummary,
    val publishedAtMillis: Long? = null,
) {
    fun ageHours(nowMillis: Long): Double? {
        val ts = publishedAtMillis ?: return null
        val diff = nowMillis - ts
        if (diff <= 0L) return 0.0
        return diff / MILLIS_PER_HOUR
    }

    companion object {
        private const val MILLIS_PER_HOUR = 3_600_000.0
        private val SHANGHAI_ZONE = TimeZone.of("Asia/Shanghai")
        private val ZH_AGE = Regex("""(\d+)\s*(秒|分钟|小时|天|周|个月|年)前""")

        fun fromSummary(
            summary: PostSummary,
            nowMillis: Long,
            zone: TimeZone = SHANGHAI_ZONE,
        ): DuoHotCandidate {
            val ts = parseTimestampMillis(
                lastActiveTitle = summary.lastActiveTitle,
                lastActiveText = summary.lastActiveText,
                nowMillis = nowMillis,
                zone = zone,
            )
            return DuoHotCandidate(summary = summary, publishedAtMillis = ts)
        }

        internal fun parseTimestampMillis(
            lastActiveTitle: String?,
            lastActiveText: String?,
            nowMillis: Long,
            zone: TimeZone = SHANGHAI_ZONE,
        ): Long? {
            TimeFormat.parseTimestamp(lastActiveTitle, zone)?.let { return it }
            val text = lastActiveText?.trim().orEmpty()
            if (text.isEmpty()) return null
            if (text == "刚刚") return nowMillis
            if (text.endsWith("前")) {
                ZH_AGE.find(text)?.let { match ->
                    val amount = match.groupValues[1].toLongOrNull() ?: return@let
                    val unitMs = when (match.groupValues[2]) {
                        "秒" -> 1_000L
                        "分钟" -> 60_000L
                        "小时" -> 3_600_000L
                        "天" -> 86_400_000L
                        "周" -> 7L * 86_400_000L
                        "个月" -> 30L * 86_400_000L
                        "年" -> 365L * 86_400_000L
                        else -> return@let
                    }
                    return (nowMillis - amount * unitMs).coerceAtLeast(0L)
                }
            }
            TimeFormat.siteAge(text)?.let { age ->
                val millis = age.amount.toLong() * unitMillis(age.unit)
                return (nowMillis - millis).coerceAtLeast(0L)
            }
            return TimeFormat.parseTimestamp(text, zone)
        }

        private fun unitMillis(unit: TimeFormat.AgeUnit): Long = when (unit) {
            TimeFormat.AgeUnit.SECOND -> 1_000L
            TimeFormat.AgeUnit.MINUTE -> 60_000L
            TimeFormat.AgeUnit.HOUR -> 3_600_000L
            TimeFormat.AgeUnit.DAY -> 86_400_000L
            TimeFormat.AgeUnit.WEEK -> 7L * 86_400_000L
            TimeFormat.AgeUnit.MONTH -> 30L * 86_400_000L
            TimeFormat.AgeUnit.YEAR -> 365L * 86_400_000L
        }
    }
}

@Immutable
data class DuoHotItem(
    val rank: Int,
    val summary: PostSummary,
    val score: Double,
    val ageHours: Double?,
)

sealed interface DuoHotResult {
    @Immutable
    data class Success(
        val window: DuoHotWindow,
        val items: List<DuoHotItem>,
        val fetchedAtMillis: Long,
        val fromCache: Boolean = false,
        val partialFailure: Boolean = false,
    ) : DuoHotResult

    @Immutable
    data class Error(
        val window: DuoHotWindow,
        val message: String? = null,
    ) : DuoHotResult
}

/**
 * Fetches one recent front-page listing slice (1-indexed page) for hot-list ranking.
 */
fun interface DuoHotPageFetcher {
    suspend fun fetchPage(page: Int): Result<List<DuoHotCandidate>>
}

/**
 * Clean-room client-side hot-list ranker (`今日热榜` / `日帖` / `周帖`).
 *
 * Reuses the app's existing [PostSummary] model and `PostRemoteDataSource.loadList` parser via
 * [pageFetcher] (plus optional Room cache summaries via [cachedCandidates]).
 *
 * Scoring formula:
 * `score = (replies * 8 + ln(1 + views) * 1.5) / (ageHours + 2)^decay`
 * where `decay = 0.65` for 24h windows ([DuoHotWindow.TODAY], [DuoHotWindow.DAY_LATEST]) and
 * `0.55` for [DuoHotWindow.WEEK]. Safe against null/zero/negative stats, future timestamps, and
 * non-finite values.
 */
@Stable
class DuoHotFeedRepository(
    private val pageFetcher: DuoHotPageFetcher,
    private val cachedCandidates: (suspend () -> List<DuoHotCandidate>)? = null,
    private val clock: AppClock = AppClock.System,
    private val pagesToFetch: Int = DEFAULT_PAGES_TO_FETCH,
    private val maxItems: Int = DEFAULT_MAX_ITEMS,
    private val cacheTtlMillis: Long = DEFAULT_CACHE_TTL_MS,
    private val shouldHidePost: (PostSummary) -> Boolean = { it.isBlocked },
) {
    private data class CandidateCache(
        val candidates: List<DuoHotCandidate>,
        val fetchedAtMillis: Long,
        val partialFailure: Boolean,
    )

    private sealed interface PoolFetchResult {
        data class Loaded(
            val cache: CandidateCache,
            val fromCache: Boolean,
        ) : PoolFetchResult

        data class Failed(val message: String?) : PoolFetchResult
    }

    private val mutex = Mutex()
    private var poolCache: CandidateCache? = null
    private var inFlightPool: CompletableDeferred<PoolFetchResult>? = null

    suspend fun fetch(
        window: DuoHotWindow,
        forceRefresh: Boolean = false,
    ): DuoHotResult {
        val pool = loadPool(forceRefresh = forceRefresh)
        return when (pool) {
            is PoolFetchResult.Failed -> DuoHotResult.Error(window = window, message = pool.message)

            is PoolFetchResult.Loaded -> {
                val nowMillis = clock.nowMillis()
                val ranked = withContext(Dispatchers.Default) {
                    rankCandidates(
                        candidates = pool.cache.candidates,
                        window = window,
                        nowMillis = nowMillis,
                        maxItems = maxItems,
                        shouldHidePost = shouldHidePost,
                        alreadyDeduped = true,
                    )
                }
                DuoHotResult.Success(
                    window = window,
                    items = ranked,
                    fetchedAtMillis = pool.cache.fetchedAtMillis,
                    fromCache = pool.fromCache,
                    partialFailure = pool.cache.partialFailure,
                )
            }
        }
    }

    suspend fun clearCache() {
        mutex.withLock {
            poolCache = null
        }
    }

    private suspend fun loadPool(forceRefresh: Boolean): PoolFetchResult {
        while (true) {
            val deferred: CompletableDeferred<PoolFetchResult>
            val isOwner: Boolean
            mutex.withLock {
                if (!forceRefresh) {
                    poolCache?.let { cached ->
                        val elapsed = clock.nowMillis() - cached.fetchedAtMillis
                        if (elapsed in 0 until cacheTtlMillis) {
                            return PoolFetchResult.Loaded(cache = cached, fromCache = true)
                        } else {
                            poolCache = null
                        }
                    }
                }
                val existing = inFlightPool
                if (existing != null) {
                    deferred = existing
                    isOwner = false
                } else {
                    deferred = CompletableDeferred()
                    inFlightPool = deferred
                    isOwner = true
                }
            }

            if (!isOwner) {
                try {
                    return deferred.await()
                } catch (_: CancellationException) {
                    // Only propagate if this waiter itself was cancelled; otherwise retry if owner left.
                    currentCoroutineContext().ensureActive()
                    continue
                }
            }

            return try {
                val result = fetchRemoteAndMerge()
                mutex.withLock {
                    // Cache only complete remote successes; never cache errors or partial blips.
                    if (result is PoolFetchResult.Loaded && !result.cache.partialFailure) {
                        poolCache = result.cache
                    }
                    if (inFlightPool === deferred) {
                        inFlightPool = null
                    }
                }
                deferred.complete(result)
                result
            } catch (cancel: CancellationException) {
                withContext(NonCancellable) {
                    mutex.withLock {
                        if (inFlightPool === deferred) {
                            inFlightPool = null
                        }
                    }
                    deferred.cancel(cancel)
                }
                throw cancel
            } catch (unexpected: Throwable) {
                val failed = PoolFetchResult.Failed(message = unexpected.message)
                mutex.withLock {
                    if (inFlightPool === deferred) {
                        inFlightPool = null
                    }
                }
                deferred.complete(failed)
                failed
            }
        }
    }

    private suspend fun fetchRemoteAndMerge(): PoolFetchResult {
        val pageCount = pagesToFetch.coerceAtLeast(1)
        val (outcomes, localCached) = coroutineScope {
            val remoteDeferred = (1..pageCount).map { page ->
                async {
                    try {
                        pageFetcher.fetchPage(page)
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (error: Throwable) {
                        Result.failure(error)
                    }
                }
            }
            val localDeferred = async {
                try {
                    cachedCandidates?.invoke().orEmpty()
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Throwable) {
                    emptyList()
                }
            }
            remoteDeferred.awaitAll() to localDeferred.await()
        }

        val remoteCandidates = mutableListOf<DuoHotCandidate>()
        var succeededPages = 0
        var firstError: String? = null
        for (outcome in outcomes) {
            outcome.fold(
                onSuccess = { list ->
                    succeededPages++
                    remoteCandidates += list
                },
                onFailure = { err ->
                    if (firstError == null) {
                        firstError = err.message
                    }
                },
            )
        }

        if (succeededPages == 0) {
            return PoolFetchResult.Failed(message = firstError ?: "All hot-list page requests failed")
        }

        val merged = withContext(Dispatchers.Default) {
            mergeByPostId(localCached + remoteCandidates)
        }
        return PoolFetchResult.Loaded(
            cache = CandidateCache(
                candidates = merged,
                fetchedAtMillis = clock.nowMillis(),
                partialFailure = succeededPages < pageCount,
            ),
            fromCache = false,
        )
    }

    companion object {
        const val DEFAULT_PAGES_TO_FETCH = 3
        const val DEFAULT_MAX_ITEMS = 40
        const val DEFAULT_CACHE_TTL_MS = 300_000L
        private const val REPLY_WEIGHT = 8.0
        private const val VIEW_LOG_WEIGHT = 1.5
        private const val AGE_OFFSET_HOURS = 2.0
        private const val DECAY_DAY = 0.65
        private const val DECAY_WEEK = 0.55
        private const val FALLBACK_UNKNOWN_AGE_HOURS = 12.0

        private class ScoredCandidate(
            val summary: PostSummary,
            val score: Double,
            val ageHours: Double?,
        )

        private val DAY_LATEST_COMPARATOR =
            Comparator<ScoredCandidate> { a, b ->
                val c1 = (b.summary.commentCount ?: 0).compareTo(a.summary.commentCount ?: 0)
                if (c1 != 0) return@Comparator c1
                val c2 = b.score.compareTo(a.score)
                if (c2 != 0) return@Comparator c2
                val c3 = (b.summary.viewCount ?: 0).compareTo(a.summary.viewCount ?: 0)
                if (c3 != 0) return@Comparator c3
                b.summary.postId.compareTo(a.summary.postId)
            }

        private val HOT_SCORE_COMPARATOR =
            Comparator<ScoredCandidate> { a, b ->
                val c1 = b.score.compareTo(a.score)
                if (c1 != 0) return@Comparator c1
                val c2 = (b.summary.commentCount ?: 0).compareTo(a.summary.commentCount ?: 0)
                if (c2 != 0) return@Comparator c2
                val c3 = (b.summary.viewCount ?: 0).compareTo(a.summary.viewCount ?: 0)
                if (c3 != 0) return@Comparator c3
                b.summary.postId.compareTo(a.summary.postId)
            }

        /** Convenience wrapper for reusing `PostRemoteDataSource.loadList(...).posts`. */
        fun fromSummaries(
            clock: AppClock = AppClock.System,
            fetch: suspend (page: Int) -> Result<List<PostSummary>>,
        ): DuoHotPageFetcher = DuoHotPageFetcher { page ->
            val fetched = fetch(page)
            if (fetched.isFailure) {
                Result.failure(fetched.exceptionOrNull()!!)
            } else {
                val summaries = fetched.getOrDefault(emptyList())
                withContext(Dispatchers.Default) {
                    val now = clock.nowMillis()
                    Result.success(summaries.map { DuoHotCandidate.fromSummary(it, now) })
                }
            }
        }

        /** Pure deterministic hot-score formula safe against null/zero/negative/NaN inputs. */
        fun computeHotScore(
            replies: Int?,
            views: Int?,
            ageHours: Double?,
            window: DuoHotWindow = DuoHotWindow.TODAY,
        ): Double {
            val safeReplies = (replies ?: 0).coerceAtLeast(0).toDouble()
            val safeViews = (views ?: 0).coerceAtLeast(0).toDouble()
            val safeAge = ageHours
                ?.takeIf { it.isFinite() }
                ?.coerceAtLeast(0.0)
                ?: FALLBACK_UNKNOWN_AGE_HOURS
            val base = safeReplies * REPLY_WEIGHT + ln(1.0 + safeViews) * VIEW_LOG_WEIGHT
            val decay = if (window == DuoHotWindow.WEEK) DECAY_WEEK else DECAY_DAY
            val denominator = (safeAge + AGE_OFFSET_HOURS).pow(decay)
            val raw = if (denominator > 0.0 && denominator.isFinite()) base / denominator else 0.0
            return if (raw.isFinite() && raw >= 0.0) raw else 0.0
        }

        internal fun rankCandidates(
            candidates: List<DuoHotCandidate>,
            window: DuoHotWindow,
            nowMillis: Long,
            maxItems: Int = DEFAULT_MAX_ITEMS,
            shouldHidePost: (PostSummary) -> Boolean = { it.isBlocked },
            alreadyDeduped: Boolean = false,
        ): List<DuoHotItem> {
            val limit = maxItems.coerceAtLeast(0)
            if (limit == 0 || candidates.isEmpty()) return emptyList()
            val deduped = if (alreadyDeduped) candidates else mergeByPostId(candidates)
            val scored = ArrayList<ScoredCandidate>(deduped.size)
            for (candidate in deduped) {
                val summary = candidate.summary
                if (summary.isPinned || shouldHidePost(summary)) continue
                val ageHours = candidate.ageHours(nowMillis)
                if (ageHours != null && ageHours > window.maxAgeHours) continue
                val score = computeHotScore(
                    replies = summary.commentCount,
                    views = summary.viewCount,
                    ageHours = ageHours,
                    window = window,
                )
                scored.add(ScoredCandidate(summary = summary, score = score, ageHours = ageHours))
            }
            if (scored.isEmpty()) return emptyList()
            val comparator = when (window) {
                DuoHotWindow.DAY_LATEST -> DAY_LATEST_COMPARATOR
                DuoHotWindow.TODAY, DuoHotWindow.WEEK -> HOT_SCORE_COMPARATOR
            }
            scored.sortWith(comparator)
            val outSize = minOf(scored.size, limit)
            return List(outSize) { index ->
                val item = scored[index]
                DuoHotItem(
                    rank = index + 1,
                    summary = item.summary,
                    score = item.score,
                    ageHours = item.ageHours,
                )
            }
        }

        internal fun mergeByPostId(candidates: List<DuoHotCandidate>): List<DuoHotCandidate> {
            val map = linkedMapOf<Long, DuoHotCandidate>()
            for (candidate in candidates) {
                val id = candidate.summary.postId
                val existing = map[id]
                if (existing == null || shouldReplace(existing, candidate)) {
                    map[id] = candidate
                }
            }
            return map.values.toList()
        }

        private fun shouldReplace(
            existing: DuoHotCandidate,
            incoming: DuoHotCandidate,
        ): Boolean {
            val existingReplies = existing.summary.commentCount ?: -1
            val incomingReplies = incoming.summary.commentCount ?: -1
            if (incomingReplies != existingReplies) return incomingReplies > existingReplies
            val existingViews = existing.summary.viewCount ?: -1
            val incomingViews = incoming.summary.viewCount ?: -1
            if (incomingViews != existingViews) return incomingViews > existingViews
            return existing.publishedAtMillis == null && incoming.publishedAtMillis != null
        }
    }
}
