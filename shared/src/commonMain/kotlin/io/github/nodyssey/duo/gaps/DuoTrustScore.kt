package io.github.nodyssey.duo.gaps

import androidx.compose.runtime.Immutable
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toInstant
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.time.Instant

/** Heuristic reference score band for the combined dual-dimension indicator (0..100). */
enum class DuoScoreBand(
    val minScore: Int?,
    val startColorHex: Long,
    val endColorHex: Long,
) {
    NEAR_ZERO(90, 0xFF116747, 0xFF043D2B),
    VERY_LOW(75, 0xFF278966, 0xFF176848),
    LOW(60, 0xFF0EBAA6, 0xFF11675E),
    MILD(45, 0xFFCF59A4, 0xFF8654C7),
    MODERATE(30, 0xFFDF754E, 0xFFB53B42),
    HIGH(15, 0xFFA33549, 0xFF79223A),
    VERY_HIGH(0, 0xFF762032, 0xFF350D20),
    INSUFFICIENT_DATA(null, 0xFF78909C, 0xFF607D8B),
    ;

    companion object {
        fun forScore(score: Int?): DuoScoreBand = when {
            score == null -> INSUFFICIENT_DATA
            score >= 90 -> NEAR_ZERO
            score >= 75 -> VERY_LOW
            score >= 60 -> LOW
            score >= 45 -> MILD
            score >= 30 -> MODERATE
            score >= 15 -> HIGH
            else -> VERY_HIGH
        }
    }
}

/** Qualitative band for behavior anomaly score (0..100, lower indicates fewer triggers). */
enum class DuoAnomalyBand {
    NONE,
    SLIGHT,
    MODERATE,
    MARKED,
    INSUFFICIENT_DATA,
    ;

    companion object {
        fun forScore(score: Double?): DuoAnomalyBand = when {
            score == null -> INSUFFICIENT_DATA
            score <= 0.0 -> NONE
            score <= 20.0 -> SLIGHT
            score <= 50.0 -> MODERATE
            else -> MARKED
        }
    }
}

/** Standard heuristic notices produced alongside an assessment. */
enum class DuoScoreWarning {
    HIGH_DAILY_LEGS,
    LOW_ACTIVITY,
    COMBO_BURST,
}

/** Level badge gradient pair for ranks 0..6+. */
@Immutable
data class DuoLevelPalette(
    val startColorHex: Long,
    val endColorHex: Long,
) {
    companion object {
        private val LEVEL_0 = DuoLevelPalette(0xFF90A4AE, 0xFF607D8B)
        private val LEVEL_1 = DuoLevelPalette(0xFFE53935, 0xFFB71C1C)
        private val LEVEL_2 = DuoLevelPalette(0xFFFD9346, 0xFFFD512C)
        private val LEVEL_3 = DuoLevelPalette(0xFF12EB92, 0xFF0BA360)
        private val LEVEL_4 = DuoLevelPalette(0xFF47ABFF, 0xFF1860FF)
        private val LEVEL_5 = DuoLevelPalette(0xFFFFD700, 0xFFFF8C00)
        private val LEVEL_6_PLUS = DuoLevelPalette(0xFFDB24FF, 0xFF2524FF)

        fun forLevel(level: Int?): DuoLevelPalette = when {
            level == null || level <= 0 -> LEVEL_0
            level == 1 -> LEVEL_1
            level == 2 -> LEVEL_2
            level == 3 -> LEVEL_3
            level == 4 -> LEVEL_4
            level == 5 -> LEVEL_5
            else -> LEVEL_6_PLUS
        }
    }
}

/**
 * Input metrics for the clean-room dual-dimension heuristic model.
 * All fields except [joinedDateRaw] and [daysFallback] must be valid for a score to be computed.
 * Note: [legs] may legitimately be negative.
 */
@Immutable
data class DuoAccountMetricsInput(
    val joinedDateRaw: String? = null,
    val daysFallback: Double? = null,
    val level: Int? = null,
    val legs: Int? = null,
    val stars: Int? = null,
    val posts: Int? = null,
    val comments: Int? = null,
)

@Immutable
data class DuoStabilityBreakdown(
    val agePoints: Int,
    val levelPoints: Int,
    val starPoints: Int,
    val milestonePoints: Int,
    val tenureBonus: Int,
)

@Immutable
data class DuoAnomalyBreakdown(
    val dailyPosts: Double,
    val dailyComments: Double,
    val dailyLegs: Double,
    val postPoints: Int,
    val commentPoints: Int,
    val legPoints: Int,
    val ageFactor: Double,
    val comboBasePoints: Int,
    val newAccountBonusPoints: Int,
)

@Immutable
data class DuoAccountAssessment(
    val combinedScore: Int?,
    val stabilityScore: Int?,
    val anomalyScore: Int?,
    val rawAnomalyScore: Double?,
    val scoreBand: DuoScoreBand,
    val anomalyBand: DuoAnomalyBand,
    val level: Int?,
    val effectiveDays: Double?,
    val stabilityBreakdown: DuoStabilityBreakdown?,
    val anomalyBreakdown: DuoAnomalyBreakdown?,
    val warnings: List<DuoScoreWarning>,
) {
    val isSufficient: Boolean get() = combinedScore != null
}

/**
 * Clean-room dual-dimension account reference evaluator.
 *
 * Output is strictly a heuristic indicator rather than a safety probability, transaction
 * guarantee, or fraud determination.
 */
object DuoAccountScorer {
    const val BASE_STABILITY = 50
    const val MAX_SCORE = 100
    const val ANOMALY_WEIGHT = 0.6
    const val MILLIS_PER_DAY = 86_400_000.0
    const val DISCLAIMER_ZH = "*启发式参考，非真实安全概率；不代表交易担保或欺诈认定。"

    private data class LevelBaseline(
        val medianPosts: Double,
        val medianComments: Double,
        val medianLegs: Double,
        val meanPosts: Double,
        val meanComments: Double,
        val meanLegs: Double,
    )

    private val LEVEL_BASELINES = listOf(
        LevelBaseline(0.4000, 6.0000, 17.0000, 0.8395301469, 9.3863696828, 20.1424369873),
        LevelBaseline(0.4118, 3.9000, 10.2581, 1.2660426774, 10.3074822990, 18.9486053904),
        LevelBaseline(0.5333, 6.3333, 12.1579, 0.6196418343, 7.7457283631, 12.8965269082),
        LevelBaseline(0.4600, 6.4122, 11.4302, 0.7591138156, 9.2515265812, 13.9470399279),
        LevelBaseline(0.2650, 3.5138, 7.8281, 0.4005091274, 6.3513767634, 10.5683953628),
        LevelBaseline(0.2643, 4.4558, 8.3242, 0.5270192798, 7.2470536676, 10.9725708188),
        LevelBaseline(0.3592, 4.8608, 9.2034, 0.5971724612, 7.9001243546, 11.9667721604),
    )

    private val LEVEL_POINTS = intArrayOf(0, 1, 2, 4, 6, 8, 10)
    private val POST_MILESTONES = intArrayOf(1, 5, 20, 100)
    private val COMMENT_MILESTONES = intArrayOf(5, 20, 50, 100, 300, 1000, 3000, 6000)
    private val DefaultJson = Json { ignoreUnknownKeys = true }

    fun evaluate(
        input: DuoAccountMetricsInput,
        nowMillis: Long,
    ): DuoAccountAssessment {
        val level = input.level
        val legs = input.legs
        val stars = input.stars
        val posts = input.posts
        val comments = input.comments
        val days = resolveDays(input.joinedDateRaw, input.daysFallback, nowMillis)

        if (
            days == null ||
            !days.isFinite() ||
            days < 0.0 ||
            level == null ||
            level !in 0..6 ||
            legs == null ||
            stars == null ||
            stars < 0 ||
            posts == null ||
            posts < 0 ||
            comments == null ||
            comments < 0
        ) {
            return DuoAccountAssessment(
                combinedScore = null,
                stabilityScore = null,
                anomalyScore = null,
                rawAnomalyScore = null,
                scoreBand = DuoScoreBand.INSUFFICIENT_DATA,
                anomalyBand = DuoAnomalyBand.INSUFFICIENT_DATA,
                level = level?.takeIf { it in 0..6 },
                effectiveDays = days?.takeIf { it.isFinite() && it >= 0.0 },
                stabilityBreakdown = null,
                anomalyBreakdown = null,
                warnings = emptyList(),
            )
        }

        val agePts = agePoints(days)
        val levelPts = LEVEL_POINTS[level]
        val starPts = starPoints(stars)
        val milestonePts = milestonePoints(posts, comments)
        val tenurePts = tenureBonus(days, comments)
        val stability = (BASE_STABILITY + agePts + levelPts + starPts + milestonePts + tenurePts)
            .coerceIn(0, MAX_SCORE)

        val divisor = maxOf(days, 1.0)
        val dailyPosts = posts / divisor
        val dailyComments = comments / divisor
        val dailyLegs = legs / divisor

        val baseline = LEVEL_BASELINES[level]
        val postPts = deviationPoints(dailyPosts, baseline.medianPosts, baseline.meanPosts)
        val commentPts = deviationPoints(dailyComments, baseline.medianComments, baseline.meanComments)
        val legPts = deviationPoints(dailyLegs, baseline.medianLegs, baseline.meanLegs)
        val factor = ageFactor(days)

        val comboBase = when {
            dailyPosts > 4.0 && dailyComments > 30.0 -> 20
            dailyPosts > 3.0 && dailyComments > 20.0 -> 10
            dailyPosts > 2.0 && dailyComments > 10.0 -> 5
            else -> 0
        }
        val newAccountExtra = if (days <= 7.0 && dailyPosts > 2.0 && dailyComments > 10.0) 10 else 0
        val rawAnomaly = ((postPts + commentPts + legPts) * (2.0 - factor) + comboBase + newAccountExtra)
            .coerceIn(0.0, MAX_SCORE.toDouble())
        val combined = (stability - ANOMALY_WEIGHT * rawAnomaly)
            .coerceIn(0.0, MAX_SCORE.toDouble())
            .roundToInt()

        val highLegs = dailyLegs > 50.0
        val lowActivity = dailyComments < 1.0
        val comboBurst = comboBase + newAccountExtra > 0
        val warnings =
            if (!highLegs && !lowActivity && !comboBurst) {
                emptyList()
            } else {
                buildList {
                    if (highLegs) add(DuoScoreWarning.HIGH_DAILY_LEGS)
                    if (lowActivity) add(DuoScoreWarning.LOW_ACTIVITY)
                    if (comboBurst) add(DuoScoreWarning.COMBO_BURST)
                }
            }

        return DuoAccountAssessment(
            combinedScore = combined,
            stabilityScore = stability,
            anomalyScore = rawAnomaly.roundToInt(),
            rawAnomalyScore = rawAnomaly,
            scoreBand = DuoScoreBand.forScore(combined),
            anomalyBand = DuoAnomalyBand.forScore(rawAnomaly),
            level = level,
            effectiveDays = days,
            stabilityBreakdown = DuoStabilityBreakdown(
                agePoints = agePts,
                levelPoints = levelPts,
                starPoints = starPts,
                milestonePoints = milestonePts,
                tenureBonus = tenurePts,
            ),
            anomalyBreakdown = DuoAnomalyBreakdown(
                dailyPosts = dailyPosts,
                dailyComments = dailyComments,
                dailyLegs = dailyLegs,
                postPoints = postPts,
                commentPoints = commentPts,
                legPoints = legPts,
                ageFactor = factor,
                comboBasePoints = comboBase,
                newAccountBonusPoints = newAccountExtra,
            ),
            warnings = warnings,
        )
    }

    /**
     * Parses a `/api/account/getInfo/{id}` JSON payload into [DuoAccountMetricsInput].
     * Returns null when `success` is false or `detail` is missing.
     */
    fun parseAccountInfoJson(
        rawJson: String,
        json: Json = DefaultJson,
    ): DuoAccountMetricsInput? {
        val root = runCatching { json.parseToJsonElement(rawJson) as? JsonObject }.getOrNull() ?: return null
        val success = (root["success"] as? JsonPrimitive)?.booleanOrNull ?: false
        if (!success) return null
        val detail = root["detail"] as? JsonObject ?: return null

        val createdAt = (detail["created_at"] as? JsonPrimitive)?.contentOrNull
        val rank = (detail["rank"] as? JsonPrimitive)?.intOrNull
        val coin = (detail["coin"] as? JsonPrimitive)?.intOrNull
        val stardust = (detail["stardust"] as? JsonPrimitive)?.intOrNull
        val nPost = (detail["nPost"] as? JsonPrimitive)?.intOrNull
        val nComment = (detail["nComment"] as? JsonPrimitive)?.intOrNull
        val daysFallback = (detail["days"] as? JsonPrimitive)?.doubleOrNull

        return DuoAccountMetricsInput(
            joinedDateRaw = createdAt,
            daysFallback = daysFallback,
            level = rank,
            legs = coin,
            stars = stardust,
            posts = nPost,
            comments = nComment,
        )
    }

    internal fun resolveDays(
        joinedDateRaw: String?,
        daysFallback: Double?,
        nowMillis: Long,
    ): Double? {
        val joinedMillis = parseJoinedMillis(joinedDateRaw)
        if (joinedMillis != null) {
            if (joinedMillis > nowMillis) return null
            return floor((nowMillis - joinedMillis) / MILLIS_PER_DAY)
        }
        return daysFallback?.takeIf { it.isFinite() && it >= 0.0 }
    }

    internal fun parseJoinedMillis(raw: String?): Long? {
        val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        text.toDoubleOrNull()?.let { numeric ->
            if (!numeric.isFinite()) return null
            return if (abs(numeric) < 1e11) {
                (numeric * 1_000.0).toLong()
            } else {
                numeric.toLong()
            }
        }
        if (text.length == 10 && text[4] == '-' && text[7] == '-') {
            runCatching { LocalDate.parse(text).atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds() }
                .getOrNull()
                ?.let { return it }
        }
        val last = text[text.lastIndex]
        val hasZone =
            last == 'Z' ||
                last == 'z' ||
                (text.indexOf('T') > 0 && text.length > 11 && ('+' in text.substring(10) || '-' in text.substring(11)))
        if (hasZone) {
            runCatching { Instant.parse(text).toEpochMilliseconds() }.getOrNull()?.let { return it }
        }
        if (text.length == 10) {
            runCatching { LocalDate.parse(text).atStartOfDayIn(TimeZone.UTC).toEpochMilliseconds() }
                .getOrNull()
                ?.let { return it }
        }
        return runCatching {
            LocalDateTime.parse(if (' ' in text) text.replace(' ', 'T') else text).toInstant(TimeZone.UTC).toEpochMilliseconds()
        }.getOrNull()
    }

    internal fun deviationPoints(
        daily: Double,
        median: Double,
        mean: Double,
    ): Int {
        val lower = median * 0.5
        val upper = mean * 1.5
        if (daily in lower..upper) return 0
        val deviation = if (daily < lower) {
            if (lower <= 0.0) 0.0 else (lower - daily) / lower
        } else {
            if (upper <= 0.0) 0.0 else (daily - upper) / upper
        }
        return ceil(deviation / 0.1 - 1e-10).toInt().coerceAtLeast(0)
    }

    private fun agePoints(days: Double): Int = when {
        days <= 10.0 -> 0
        days <= 45.0 -> 3
        days <= 135.0 -> 5
        days <= 270.0 -> 7
        days <= 405.0 -> 9
        days <= 495.0 -> 11
        days <= 547.0 -> 13
        else -> 15
    }

    private fun starPoints(stars: Int): Int = when {
        stars <= 0 -> 0
        stars <= 4 -> 1
        stars <= 14 -> 2
        stars <= 29 -> 3
        stars <= 99 -> 4
        else -> 5
    }

    private fun milestonePoints(
        posts: Int,
        comments: Int,
    ): Int {
        var score = 0
        for (threshold in POST_MILESTONES) {
            if (posts >= threshold) score++
        }
        for (threshold in COMMENT_MILESTONES) {
            if (comments >= threshold) score++
        }
        return score
    }

    private fun tenureBonus(
        days: Double,
        comments: Int,
    ): Int = when {
        days >= 365.0 && comments >= 1000 -> 8
        days >= 180.0 && comments >= 300 -> 6
        days >= 90.0 && comments >= 100 -> 4
        days >= 30.0 && comments >= 20 -> 2
        else -> 0
    }

    private fun ageFactor(days: Double): Double = when {
        days <= 7.0 -> 0.5
        days <= 30.0 -> 0.7
        days <= 90.0 -> 0.85
        else -> 1.0
    }
}
