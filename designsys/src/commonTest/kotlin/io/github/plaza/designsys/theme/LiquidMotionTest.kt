package io.github.plaza.designsys.theme

import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.SpringSpec
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class LiquidMotionTest {
    @Test
    fun `spring specs expose expected damping and stiffness constants`() {
        assertSpring(LiquidMotion.PressSpring, expectedDamping = 0.6f, expectedStiffness = 256f)
        assertSpring(LiquidMotion.DragFollowSpring, expectedDamping = 0.999f, expectedStiffness = 1600f)
        assertSpring(LiquidMotion.TabFollowSpring, expectedDamping = 0.85f, expectedStiffness = 987f)
        assertSpring(LiquidMotion.TabSettleSpring, expectedDamping = 0.85f, expectedStiffness = 247f)
        assertSpring(LiquidMotion.MorphPrimarySpring, expectedDamping = 1f, expectedStiffness = 900f)
        assertSpring(LiquidMotion.MorphCrossSpring, expectedDamping = 0.58f, expectedStiffness = 256f)
        assertSpring(LiquidMotion.MorphCalmSpring, expectedDamping = 1f, expectedStiffness = 144f)
        assertSpring(LiquidMotion.DrawerOpenSpring, expectedDamping = 0.90f, expectedStiffness = 520f)
        assertSpring(LiquidMotion.DrawerCloseSpring, expectedDamping = 0.96f, expectedStiffness = 880f)
        assertTrue(LiquidMotion.DrawerCloseSpring.stiffness > LiquidMotion.DrawerOpenSpring.stiffness)
        assertTrue(LiquidMotion.DrawerCloseSpring.dampingRatio >= LiquidMotion.DrawerOpenSpring.dampingRatio)
    }

    @Test
    fun `spec helpers return snaps under eink mode and matching springs otherwise`() {
        assertIs<SnapSpec<Float>>(LiquidMotion.specOrSnap(LiquidMotion.PressSpring, eink = true))
        assertIs<SpringSpec<Float>>(LiquidMotion.specOrSnap(LiquidMotion.PressSpring, eink = false))

        assertIs<SnapSpec<Float>>(LiquidMotion.pressSpec<Float>(eink = true))
        assertIs<SnapSpec<Float>>(LiquidMotion.dragFollowSpec<Float>(eink = true))
        assertIs<SnapSpec<Float>>(LiquidMotion.tabFollowSpec<Float>(eink = true))
        assertIs<SnapSpec<Float>>(LiquidMotion.tabSettleSpec<Float>(eink = true))
        assertIs<SnapSpec<Float>>(LiquidMotion.morphPrimarySpec<Float>(eink = true))
        assertIs<SnapSpec<Float>>(LiquidMotion.morphCrossSpec<Float>(eink = true))
        assertIs<SnapSpec<Float>>(LiquidMotion.morphCalmSpec<Float>(eink = true))
        assertIs<SnapSpec<Float>>(LiquidMotion.drawerOpenSpec<Float>(eink = true))
        assertIs<SnapSpec<Float>>(LiquidMotion.drawerCloseSpec<Float>(eink = true))

        assertSpring(
            assertIs<SpringSpec<Float>>(LiquidMotion.drawerOpenSpec<Float>(eink = false)),
            expectedDamping = 0.90f,
            expectedStiffness = 520f,
        )
        assertSpring(
            assertIs<SpringSpec<Float>>(LiquidMotion.drawerCloseSpec<Float>(eink = false)),
            expectedDamping = 0.96f,
            expectedStiffness = 880f,
        )
    }

    @Test
    fun `rubberBand is symmetric monotonic and bounded by limit`() {
        val limit = 32f
        val expectedAtLimit = limit * (1f - 1f / (1f + LiquidMotion.DEFAULT_RUBBER_BAND_RESISTANCE))
        assertEquals(0f, LiquidMotion.rubberBand(0f, limit))
        assertEquals(expectedAtLimit, LiquidMotion.rubberBand(limit, limit), absoluteTolerance = 1e-5f)
        assertEquals(-LiquidMotion.rubberBand(18f, limit), LiquidMotion.rubberBand(-18f, limit), absoluteTolerance = 1e-6f)

        val small = LiquidMotion.rubberBand(1f, limit)
        val medium = LiquidMotion.rubberBand(40f, limit)
        val huge = LiquidMotion.rubberBand(10_000f, limit)
        assertTrue(small > 0f && small < medium && medium < huge && huge < limit)

        // Small pulls track close to `resistance` slope when limit is large.
        val slope = LiquidMotion.rubberBand(0.5f, 1000f, resistance = 1f) / 0.5f
        assertTrue(slope > 0.999f && slope <= 1f)

        // Extreme finite pull remains finite and bounded.
        val maxPull = LiquidMotion.rubberBand(Float.MAX_VALUE, limit)
        assertTrue(maxPull.isFinite() && abs(maxPull) <= limit)
    }

    @Test
    fun `rubberBand guards non-positive limits resistance and non-finite inputs`() {
        assertEquals(0f, LiquidMotion.rubberBand(20f, 0f))
        assertEquals(0f, LiquidMotion.rubberBand(20f, -10f))
        assertEquals(0f, LiquidMotion.rubberBand(20f, 32f, resistance = 0f))
        assertEquals(0f, LiquidMotion.rubberBand(20f, 32f, resistance = -0.55f))
        assertEquals(0f, LiquidMotion.rubberBand(Float.NaN, 32f))
        assertEquals(0f, LiquidMotion.rubberBand(Float.POSITIVE_INFINITY, 32f))
        assertEquals(0f, LiquidMotion.rubberBand(Float.NEGATIVE_INFINITY, 32f))
        assertEquals(0f, LiquidMotion.rubberBand(20f, Float.NaN))
        assertEquals(0f, LiquidMotion.rubberBand(20f, Float.POSITIVE_INFINITY))
        assertEquals(0f, LiquidMotion.rubberBand(20f, 32f, resistance = Float.NaN))
        assertEquals(0f, LiquidMotion.rubberBand(20f, 32f, resistance = Float.POSITIVE_INFINITY))
    }

    private fun assertSpring(
        spec: SpringSpec<Float>,
        expectedDamping: Float,
        expectedStiffness: Float,
    ) {
        assertEquals(expectedDamping, spec.dampingRatio, absoluteTolerance = 1e-6f)
        assertEquals(expectedStiffness, spec.stiffness, absoluteTolerance = 1e-6f)
    }
}
