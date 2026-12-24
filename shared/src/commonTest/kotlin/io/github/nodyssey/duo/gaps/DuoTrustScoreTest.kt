package io.github.nodyssey.duo.gaps

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DuoTrustScoreTest {

    @Test
    fun `steady veteran account produces exact stability anomaly and combined score`() {
        val nowMillis = 1_766_534_400_000L // arbitrary fixed timestamp
        val joinedSeconds = (nowMillis / 1_000L) - (400L * 86_400L)
        val assessment = DuoAccountScorer.evaluate(
            input = DuoAccountMetricsInput(
                joinedDateRaw = joinedSeconds.toString(),
                level = 4,
                legs = 3_000,
                stars = 30,
                posts = 120,
                comments = 1_600,
            ),
            nowMillis = nowMillis,
        )

        assertTrue(assessment.isSufficient)
        assertEquals(400.0, assessment.effectiveDays)
        // C = 50 + 9 (age <=405) + 6 (lv4) + 4 (stars <=99) + 10 (posts:4 + comments:6 for 1600>=1000) + 8 (tenure 365/1000) = 87
        assertEquals(87, assessment.stabilityScore)
        // daily: posts=0.30 (in [0.1325, 0.6008] -> 0), comments=4.0 (in [1.7569, 9.5271] -> 0), legs=7.5 (in [3.9141, 15.8526] -> 0)
        assertEquals(0.0, assessment.rawAnomalyScore)
        assertEquals(0, assessment.anomalyScore)
        assertEquals(DuoAnomalyBand.NONE, assessment.anomalyBand)
        assertEquals(87, assessment.combinedScore)
        assertEquals(DuoScoreBand.VERY_LOW, assessment.scoreBand)
        assertTrue(assessment.warnings.isEmpty())
    }

    @Test
    fun `new burst account triggers combo new-account bonus and age multiplier`() {
        val nowMillis = 1_766_534_400_000L
        val joinedMillis = nowMillis - (2L * 86_400_000L)
        val assessment = DuoAccountScorer.evaluate(
            input = DuoAccountMetricsInput(
                joinedDateRaw = joinedMillis.toString(),
                level = 0,
                legs = 200,
                stars = 0,
                posts = 10,
                comments = 80,
            ),
            nowMillis = nowMillis,
        )

        assertTrue(assessment.isSufficient)
        val anomaly = assertNotNull(assessment.anomalyBreakdown)
        assertEquals(0.5, anomaly.ageFactor)
        assertEquals(20, anomaly.comboBasePoints) // dp=5 > 4, dc=40 > 30
        assertEquals(10, anomaly.newAccountBonusPoints) // days <= 7, dp > 2, dc > 10
        assertEquals(100, assessment.anomalyScore)
        assertEquals(DuoAnomalyBand.MARKED, assessment.anomalyBand)
        assertTrue(DuoScoreWarning.COMBO_BURST in assessment.warnings)
        assertTrue(DuoScoreWarning.HIGH_DAILY_LEGS in assessment.warnings)
        assertEquals(0, assessment.combinedScore)
        assertEquals(DuoScoreBand.VERY_HIGH, assessment.scoreBand)
    }

    @Test
    fun `negative legs remain valid while missing or invalid core fields return insufficient data`() {
        val nowMillis = 1_766_534_400_000L
        val negLegs = DuoAccountScorer.evaluate(
            input = DuoAccountMetricsInput(
                daysFallback = 100.0,
                level = 2,
                legs = -50,
                stars = 0,
                posts = 1,
                comments = 10,
            ),
            nowMillis = nowMillis,
        )
        assertTrue(negLegs.isSufficient)
        assertTrue(DuoScoreWarning.LOW_ACTIVITY in negLegs.warnings)

        val missingStars = DuoAccountScorer.evaluate(
            input = DuoAccountMetricsInput(daysFallback = 100.0, level = 2, legs = 10, stars = null, posts = 1, comments = 10),
            nowMillis = nowMillis,
        )
        assertFalse(missingStars.isSufficient)
        assertEquals(DuoScoreBand.INSUFFICIENT_DATA, missingStars.scoreBand)
        assertEquals(DuoAnomalyBand.INSUFFICIENT_DATA, missingStars.anomalyBand)

        val futureJoin = DuoAccountScorer.evaluate(
            input = DuoAccountMetricsInput(
                joinedDateRaw = (nowMillis + 86_400_000L).toString(),
                daysFallback = 50.0,
                level = 2,
                legs = 10,
                stars = 1,
                posts = 1,
                comments = 10,
            ),
            nowMillis = nowMillis,
        )
        assertFalse(futureJoin.isSufficient)

        val badLevel = DuoAccountScorer.evaluate(
            input = DuoAccountMetricsInput(daysFallback = 10.0, level = 7, legs = 10, stars = 1, posts = 1, comments = 10),
            nowMillis = nowMillis,
        )
        assertFalse(badLevel.isSufficient)
    }

    @Test
    fun `parseAccountInfoJson extracts fields and rejects unsuccessful payloads`() {
        val valid = """
            {"success":true,"detail":{"created_at":"2024-01-01T00:00:00Z","rank":3,"coin":500,"stardust":12,"nPost":8,"nComment":150}}
        """.trimIndent()
        val parsed = assertNotNull(DuoAccountScorer.parseAccountInfoJson(valid))
        assertEquals("2024-01-01T00:00:00Z", parsed.joinedDateRaw)
        assertEquals(3, parsed.level)
        assertEquals(500, parsed.legs)
        assertEquals(12, parsed.stars)
        assertEquals(8, parsed.posts)
        assertEquals(150, parsed.comments)

        assertNull(DuoAccountScorer.parseAccountInfoJson("""{"success":false,"detail":{}}"""))
        assertNull(DuoAccountScorer.parseAccountInfoJson("""not-json"""))
    }

    @Test
    fun `deviationPoints handles boundaries and disclaimer is present`() {
        assertEquals(0, DuoAccountScorer.deviationPoints(1.0, median = 1.0, mean = 1.0))
        assertEquals(0, DuoAccountScorer.deviationPoints(0.5, median = 1.0, mean = 1.0))
        assertEquals(0, DuoAccountScorer.deviationPoints(1.5, median = 1.0, mean = 1.0))
        // 0.45 is 10% below lower=0.5 -> 1 pt (epsilon keeps exact 0.1 from rounding to 2)
        assertEquals(1, DuoAccountScorer.deviationPoints(0.45, median = 1.0, mean = 1.0))
        assertEquals(2, DuoAccountScorer.deviationPoints(1.8, median = 1.0, mean = 1.0))
        assertTrue(DuoAccountScorer.DISCLAIMER_ZH.startsWith("*"))
    }
}
