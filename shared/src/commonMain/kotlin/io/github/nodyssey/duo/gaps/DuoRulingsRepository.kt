package io.github.nodyssey.duo.gaps

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import io.github.nodyssey.data.sticker.encodeSegment
import io.github.plaza.core.AppClock
import io.github.plaza.core.net.MinIntervalGate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Instant

/** Semantic category for an individual moderation event clause or row. */
enum class DuoRulingTone {
    WARNING,
    CATEGORY,
    POSITIVE,
    NEUTRAL,
}

@Immutable
data class DuoRulingPart(
    val text: String,
    val tone: DuoRulingTone,
)

@Immutable
data class DuoRulingRecord(
    val createdAtRaw: String?,
    /** Formatted `yyyy/MM/dd` in Asia/Shanghai, or null when missing/unparseable. */
    val dateShanghai: String?,
    val parts: List<DuoRulingPart>,
    val reason: String?,
    val tone: DuoRulingTone,
    /** True when the raw event carried no displayable action clauses. */
    val isFallback: Boolean = false,
)

sealed interface DuoRulingsResult {
    data class Success(
        val username: String,
        val records: List<DuoRulingRecord>,
        val fromCache: Boolean = false,
    ) : DuoRulingsResult

    data class Error(
        val username: String,
        val statusCode: Int? = null,
        val message: String? = null,
    ) : DuoRulingsResult
}

/**
 * Clean-room client for per-user public moderation records (`ns-ruling.z1rconium.com`).
 *
 * Guarantees:
 * - Case-sensitive exact username lookup.
 * - Anonymous requests with a 10s default timeout and 5 req/s pacing hint.
 * - HTTP 404 is treated as a valid empty history and cached for [cacheTtlMillis].
 * - In-flight request deduplication per exact username.
 * - Transient/HTTP errors are never cached.
 */
@Stable
class DuoRulingsRepository(
    private val fetcher: DuoHttpFetcher,
    private val clock: AppClock = AppClock.System,
    private val cacheTtlMillis: Long = DEFAULT_CACHE_TTL_MS,
    private val timeoutMillis: Int = DEFAULT_TIMEOUT_MS,
    minIntervalMillis: Long = DEFAULT_MIN_INTERVAL_MS,
    private val json: Json = DefaultJson,
) {
    private data class CacheEntry(
        val records: List<DuoRulingRecord>,
        val fetchedAtMillis: Long,
    )

    private val mutex = Mutex()
    private val cache = LinkedHashMap<String, CacheEntry>()
    private val inFlight = mutableMapOf<String, CompletableDeferred<DuoRulingsResult>>()
    private val gate = MinIntervalGate(minIntervalMillis = minIntervalMillis, clock = clock)

    suspend fun fetch(
        username: String,
        forceRefresh: Boolean = false,
    ): DuoRulingsResult {
        if (username.isEmpty()) {
            return DuoRulingsResult.Success(username = username, records = emptyList())
        }

        while (true) {
            val deferred: CompletableDeferred<DuoRulingsResult>
            val isOwner: Boolean
            mutex.withLock {
                if (!forceRefresh) {
                    cache[username]?.let { entry ->
                        val elapsed = clock.nowMillis() - entry.fetchedAtMillis
                        if (elapsed in 0 until cacheTtlMillis) {
                            // Promote hit to most-recently-used tail.
                            cache.remove(username)
                            cache[username] = entry
                            return DuoRulingsResult.Success(
                                username = username,
                                records = entry.records,
                                fromCache = true,
                            )
                        } else {
                            cache.remove(username)
                        }
                    }
                }
                val existing = inFlight[username]
                if (existing != null) {
                    deferred = existing
                    isOwner = false
                } else {
                    deferred = CompletableDeferred()
                    inFlight[username] = deferred
                    isOwner = true
                }
            }

            if (!isOwner) {
                try {
                    return deferred.await()
                } catch (_: CancellationException) {
                    // Only propagate if this caller itself was cancelled; otherwise retry if the owner left.
                    currentCoroutineContext().ensureActive()
                    continue
                }
            }

            return try {
                val result = executeLookup(username)
                mutex.withLock {
                    if (result is DuoRulingsResult.Success) {
                        cache.remove(username)
                        while (cache.size >= MAX_CACHE_ENTRIES) {
                            val eldestKey = cache.keys.firstOrNull() ?: break
                            cache.remove(eldestKey)
                        }
                        cache[username] = CacheEntry(
                            records = result.records,
                            fetchedAtMillis = clock.nowMillis(),
                        )
                    }
                    if (inFlight[username] === deferred) {
                        inFlight.remove(username)
                    }
                }
                deferred.complete(result)
                result
            } catch (cancel: CancellationException) {
                withContext(NonCancellable) {
                    mutex.withLock {
                        if (inFlight[username] === deferred) {
                            inFlight.remove(username)
                        }
                    }
                    deferred.cancel(cancel)
                }
                throw cancel
            } catch (unexpected: Throwable) {
                val error = DuoRulingsResult.Error(
                    username = username,
                    statusCode = null,
                    message = unexpected.message,
                )
                mutex.withLock {
                    if (inFlight[username] === deferred) {
                        inFlight.remove(username)
                    }
                }
                deferred.complete(error)
                error
            }
        }
    }

    suspend fun invalidate(username: String) {
        mutex.withLock {
            cache.remove(username)
        }
    }

    suspend fun clearCache() {
        mutex.withLock {
            cache.clear()
        }
    }

    private suspend fun executeLookup(username: String): DuoRulingsResult {
        val url = buildUrl(username)
        val response = gate.spaced {
            fetcher.get(url = url, timeoutMs = timeoutMillis)
        }
        return when (response) {
            is DuoHttpResult.Failure -> DuoRulingsResult.Error(
                username = username,
                statusCode = null,
                message = response.message,
            )

            is DuoHttpResult.Response ->
                if (response.statusCode == 200 && response.body.isNotEmpty()) {
                    withContext(Dispatchers.Default) {
                        parseResponse(
                            username = username,
                            statusCode = response.statusCode,
                            body = response.body,
                            json = json,
                        )
                    }
                } else {
                    parseResponse(
                        username = username,
                        statusCode = response.statusCode,
                        body = response.body,
                        json = json,
                    )
                }
        }
    }

    companion object {
        const val API_BASE_URL = "https://ns-ruling.z1rconium.com/api/users/"
        const val DEFAULT_CACHE_TTL_MS = 300_000L
        const val DEFAULT_TIMEOUT_MS = 10_000
        const val DEFAULT_MIN_INTERVAL_MS = 200L
        private const val MAX_CACHE_ENTRIES = 256

        private val SHANGHAI_ZONE = TimeZone.of("Asia/Shanghai")
        private val REASON_BLOCK_REGEX = Regex("（理由：[^）]*）")
        private val WARNING_WORDS = arrayOf("扣除", "禁言", "降权", "取消帖子权限")
        private const val RELEASE_WORD = "解除"
        private const val CATEGORY_PREFIX = "移动到"
        private val POSITIVE_WORDS = arrayOf("增加", "奖励", "推荐", "加精", "精华")

        private val DefaultJson = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        fun buildUrl(username: String): String =
            "$API_BASE_URL${encodeSegment(username)}?format=json"

        fun parseResponse(
            username: String,
            statusCode: Int,
            body: String,
            json: Json = DefaultJson,
        ): DuoRulingsResult {
            if (statusCode == 404) {
                return DuoRulingsResult.Success(username = username, records = emptyList())
            }
            if (statusCode != 200) {
                return DuoRulingsResult.Error(
                    username = username,
                    statusCode = statusCode,
                    message = "HTTP $statusCode",
                )
            }
            val root = runCatching { json.parseToJsonElement(body) as? JsonObject }.getOrNull()
                ?: return DuoRulingsResult.Error(
                    username = username,
                    statusCode = statusCode,
                    message = "Invalid JSON payload",
                )
            val recordsArray = root["records"] as? JsonArray
                ?: return DuoRulingsResult.Error(
                    username = username,
                    statusCode = statusCode,
                    message = "Missing records array",
                )
            val parsed = recordsArray.mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val createdAt = (obj["created_at"] as? JsonPrimitive)?.contentOrNull
                val eventRaw = (obj["event"] as? JsonPrimitive)?.contentOrNull.orEmpty()
                val reasonRaw = (obj["reason"] as? JsonPrimitive)?.contentOrNull
                parseRecord(
                    createdAtRaw = createdAt,
                    eventRaw = eventRaw,
                    reasonRaw = reasonRaw,
                )
            }
            return DuoRulingsResult.Success(username = username, records = parsed)
        }

        fun parseRecord(
            createdAtRaw: String?,
            eventRaw: String,
            reasonRaw: String?,
        ): DuoRulingRecord {
            val cleanReason = reasonRaw?.trim()?.takeIf { it.isNotEmpty() }
            var strippedEvent = eventRaw
            if (cleanReason != null && '（' in strippedEvent) {
                strippedEvent = strippedEvent.replace("（理由：$cleanReason）", "")
            }
            if ('（' in strippedEvent) {
                strippedEvent = strippedEvent.replace(REASON_BLOCK_REGEX, "")
            }

            val clauses = strippedEvent
                .split('、')
                .map { it.trim() }
                .filter { it.isNotEmpty() }

            val parts = if (clauses.isEmpty()) {
                emptyList()
            } else {
                clauses.map { clause ->
                    DuoRulingPart(text = clause, tone = classifyTone(clause))
                }
            }

            val rowTone = dominantTone(parts)
            return DuoRulingRecord(
                createdAtRaw = createdAtRaw,
                dateShanghai = formatShanghaiDate(createdAtRaw),
                parts = parts,
                reason = cleanReason,
                tone = rowTone,
                isFallback = parts.isEmpty(),
            )
        }

        fun classifyTone(clause: String): DuoRulingTone {
            val trimmed = clause.trim()
            return when {
                WARNING_WORDS.any { it in trimmed } && RELEASE_WORD !in trimmed -> DuoRulingTone.WARNING
                trimmed.startsWith(CATEGORY_PREFIX) -> DuoRulingTone.CATEGORY
                POSITIVE_WORDS.any { it in trimmed } -> DuoRulingTone.POSITIVE
                else -> DuoRulingTone.NEUTRAL
            }
        }

        fun dominantTone(parts: List<DuoRulingPart>): DuoRulingTone {
            var hasCategory = false
            var hasPositive = false
            for (part in parts) {
                when (part.tone) {
                    DuoRulingTone.WARNING -> return DuoRulingTone.WARNING
                    DuoRulingTone.CATEGORY -> hasCategory = true
                    DuoRulingTone.POSITIVE -> hasPositive = true
                    DuoRulingTone.NEUTRAL -> Unit
                }
            }
            if (hasCategory) return DuoRulingTone.CATEGORY
            if (hasPositive) return DuoRulingTone.POSITIVE
            return DuoRulingTone.NEUTRAL
        }

        fun formatShanghaiDate(raw: String?): String? {
            val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val localDate = parseToShanghaiDate(text) ?: return null
            val year = localDate.year.toString().padStart(4, '0')
            val month = localDate.month.number.toString().padStart(2, '0')
            val day = localDate.day.toString().padStart(2, '0')
            return "$year/$month/$day"
        }

        private fun parseToShanghaiDate(text: String): LocalDate? {
            text.toLongOrNull()?.let { numeric ->
                val epochMillis = when {
                    numeric >= 100_000_000_000L -> numeric
                    numeric >= 1_000_000_000L -> numeric * 1_000L
                    else -> return null
                }
                return runCatching {
                    Instant.fromEpochMilliseconds(epochMillis).toLocalDateTime(SHANGHAI_ZONE).date
                }.getOrNull()
            }
            if (text.length == 10 && text[4] == '-' && text[7] == '-') {
                runCatching { LocalDate.parse(text) }.getOrNull()?.let { return it }
            }
            val last = text[text.lastIndex]
            val hasZone =
                last == 'Z' ||
                    last == 'z' ||
                    (text.indexOf('T') > 0 && text.length > 11 && ('+' in text.substring(10) || '-' in text.substring(11)))
            if (hasZone) {
                runCatching {
                    Instant.parse(text).toLocalDateTime(SHANGHAI_ZONE).date
                }.getOrNull()?.let { return it }
            }
            if (text.length == 10) {
                runCatching { LocalDate.parse(text) }.getOrNull()?.let { return it }
            }
            return runCatching {
                LocalDateTime.parse(if (' ' in text) text.replace(' ', 'T') else text).date
            }.getOrNull()
        }
    }
}
