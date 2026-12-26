package io.github.plaza.designsys.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SnapSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * Shared physics springs, rubber-band damping, and lightweight GPU-only modifiers for native
 * liquid-glass motion across Android, Desktop, and iOS.
 *
 * Spring ratios and angular frequencies (`stiffness = omega * omega`) and the rubber-band damping
 * law are adapted from MIT-licensed motion parameter research:
 * - `bilalgursen/liquid-glass` (MIT)
 * - `unzoid/liquid-glass` (MIT)
 * - `Glass-HQ/liquid-glass` (MIT)
 *
 * Implemented natively in Jetpack Compose with zero WebGL/React code and zero extra dependencies.
 * Composable helpers automatically degrade to instant snaps when [LocalEinkMode] or the active
 * `MaterialTheme.motionScheme` asks for reduced motion. Non-composable callers should pass
 * `eink = isLiquidMotionReduced()` to the `*Spec` factories.
 */
object LiquidMotion {
    /** Default scroll-view-style rubber-band resistance factor (`Glass-HQ/liquid-glass`). */
    const val DEFAULT_RUBBER_BAND_RESISTANCE: Float = 0.55f

    /** Crisp tactile press spring (`omega = 16 rad/s, zeta = 0.6`). */
    val PressSpring: SpringSpec<Float> = spring(dampingRatio = 0.6f, stiffness = 256f)

    /** High-frequency finger-tracking spring (`omega = 40 rad/s, zeta = 0.999`). */
    val DragFollowSpring: SpringSpec<Float> = spring(dampingRatio = 0.999f, stiffness = 1600f)

    /** Active tab-indicator drag follow (`response = 0.2s, damping = 0.85`). */
    val TabFollowSpring: SpringSpec<Float> = spring(dampingRatio = 0.85f, stiffness = 987f)

    /** Active tab-indicator settle (`response = 0.4s, damping = 0.85`). */
    val TabSettleSpring: SpringSpec<Float> = spring(dampingRatio = 0.85f, stiffness = 247f)

    /** Morph primary axis (`omega = 30 rad/s, zeta = 1.0`). */
    val MorphPrimarySpring: SpringSpec<Float> = spring(dampingRatio = 1f, stiffness = 900f)

    /** Morph cross axis with slight bounce (`omega = 16 rad/s, zeta = 0.58`). */
    val MorphCrossSpring: SpringSpec<Float> = spring(dampingRatio = 0.58f, stiffness = 256f)

    /** Morph corners, frost, and content focus settle (`omega = 12 rad/s, zeta = 1.0`). */
    val MorphCalmSpring: SpringSpec<Float> = spring(dampingRatio = 1f, stiffness = 144f)

    /** Crisp side-drawer open spring — fast onset without sluggish drag or mushy overshoot. */
    val DrawerOpenSpring: SpringSpec<Float> = spring(dampingRatio = 0.90f, stiffness = 520f)

    /** Faster (~1.6x pace) side-drawer close spring so dismissals clear immediately. */
    val DrawerCloseSpring: SpringSpec<Float> = spring(dampingRatio = 0.96f, stiffness = 880f)

    private val SharedSnapSpec: SnapSpec<Any?> = snap()

    /** Returns [spec] normally, or [snap] when [eink] / reduced motion is active. */
    @Suppress("UNCHECKED_CAST")
    fun <T> specOrSnap(spec: SpringSpec<T>, eink: Boolean = false): FiniteAnimationSpec<T> =
        if (eink) SharedSnapSpec as FiniteAnimationSpec<T> else spec

    fun <T> pressSpec(eink: Boolean = false): FiniteAnimationSpec<T> =
        typedSpringOrSnap(PressSpring, eink)

    fun <T> dragFollowSpec(eink: Boolean = false): FiniteAnimationSpec<T> =
        typedSpringOrSnap(DragFollowSpring, eink)

    fun <T> tabFollowSpec(eink: Boolean = false): FiniteAnimationSpec<T> =
        typedSpringOrSnap(TabFollowSpring, eink)

    fun <T> tabSettleSpec(eink: Boolean = false): FiniteAnimationSpec<T> =
        typedSpringOrSnap(TabSettleSpring, eink)

    fun <T> morphPrimarySpec(eink: Boolean = false): FiniteAnimationSpec<T> =
        typedSpringOrSnap(MorphPrimarySpring, eink)

    fun <T> morphCrossSpec(eink: Boolean = false): FiniteAnimationSpec<T> =
        typedSpringOrSnap(MorphCrossSpring, eink)

    fun <T> morphCalmSpec(eink: Boolean = false): FiniteAnimationSpec<T> =
        typedSpringOrSnap(MorphCalmSpring, eink)

    fun <T> drawerOpenSpec(eink: Boolean = false): FiniteAnimationSpec<T> =
        typedSpringOrSnap(DrawerOpenSpring, eink)

    fun <T> drawerCloseSpec(eink: Boolean = false): FiniteAnimationSpec<T> =
        typedSpringOrSnap(DrawerCloseSpring, eink)

    /**
     * Progressive rubber-band damping: short pulls track nearly 1:1 while long pulls approach
     * [limit] asymptotically and never exceed it.
     *
     * Safely returns `0f` for non-finite inputs, `limit <= 0f`, or `resistance <= 0f`.
     */
    fun rubberBand(
        offset: Float,
        limit: Float,
        resistance: Float = DEFAULT_RUBBER_BAND_RESISTANCE,
    ): Float {
        if (
            !offset.isFinite() ||
            !limit.isFinite() ||
            !resistance.isFinite() ||
            limit <= 0f ||
            resistance <= 0f
        ) {
            return 0f
        }
        if (offset == 0f) return 0f
        val ratio = (abs(offset.toDouble()) / limit.toDouble()) * resistance.toDouble()
        val damped = (limit.toDouble() * (1.0 - 1.0 / (ratio + 1.0))).toFloat()
        val result = if (offset < 0f) -damped else damped
        return if (result.isFinite()) result else 0f
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> typedSpringOrSnap(
        base: SpringSpec<Float>,
        eink: Boolean,
    ): FiniteAnimationSpec<T> =
        if (eink) {
            SharedSnapSpec as FiniteAnimationSpec<T>
        } else {
            base as FiniteAnimationSpec<T>
        }
}

/**
 * Whether liquid-glass motion should collapse to instant snaps because either e-ink mode or the
 * theme's reduced-motion scheme is active.
 */
@Composable
@ReadOnlyComposable
fun isLiquidMotionReduced(): Boolean =
    LocalEinkMode.current || MaterialTheme.motionScheme.defaultSpatialSpec<Float>() is SnapSpec<*>

/**
 * Subtle GPU-only press squish applied in `graphicsLayer` with zero relayout and zero per-frame
 * recomposition. Automatically disabled when [eink], [LocalEinkMode], or reduced motion is active.
 */
@Composable
fun Modifier.liquidPressScale(
    pressed: Boolean,
    pressedScale: Float = 0.96f,
    eink: Boolean = false,
): Modifier {
    if (eink || isLiquidMotionReduced()) return this
    val scale =
        animateFloatAsState(
            targetValue = if (pressed) pressedScale else 1f,
            animationSpec = LiquidMotion.PressSpring,
            label = "liquidPressScale",
        )
    return graphicsLayer {
        val current = scale.value
        scaleX = current
        scaleY = current
    }
}

/**
 * Smooth GPU-only spring lift for floating pills, chips, and icon buttons driven by
 * [interactionSource] press/hover state. Automatically disabled under [eink], [LocalEinkMode], or
 * reduced motion.
 */
@Composable
fun Modifier.liquidPressBloom(
    interactionSource: InteractionSource,
    expandedScale: Float = 1.04f,
    eink: Boolean = false,
): Modifier {
    if (eink || isLiquidMotionReduced()) return this
    val pressed by interactionSource.collectIsPressedAsState()
    val hovered by interactionSource.collectIsHoveredAsState()
    val scale =
        animateFloatAsState(
            targetValue = if (pressed || hovered) expandedScale else 1f,
            animationSpec = LiquidMotion.PressSpring,
            label = "liquidPressBloom",
        )
    return graphicsLayer {
        val current = scale.value
        scaleX = current
        scaleY = current
    }
}

private val LiquidHairlineInk = Color(0xFF172830)

/**
 * Lightweight `0.85.dp` bright top-edge specular rim sheen and outer hairline for frosted or
 * floating surfaces at zero extra blur or offscreen-layer cost.
 */
fun Modifier.liquidGlassHairline(
    shape: Shape,
    darkTheme: Boolean,
    width: Dp = 0.85.dp,
): Modifier {
    if (width <= 0.dp) return this
    return drawWithCache {
        val strokePx = width.toPx()
        val hasBounds = size.width > 0f && size.height > 0f
        if (!hasBounds || strokePx <= 0f) {
            onDrawWithContent { drawContent() }
        } else {
            val outline = shape.createOutline(size, layoutDirection, this)
            val endY = size.height.coerceAtLeast(1f)
            val hairlineBrush =
                if (darkTheme) {
                    Brush.verticalGradient(
                        0f to Color.White.copy(alpha = 0.04f),
                        0.45f to Color.White.copy(alpha = 0.09f),
                        1f to Color.White.copy(alpha = 0.06f),
                        startY = 0f,
                        endY = endY,
                    )
                } else {
                    Brush.verticalGradient(
                        0f to LiquidHairlineInk.copy(alpha = 0.03f),
                        0.45f to LiquidHairlineInk.copy(alpha = 0.08f),
                        1f to LiquidHairlineInk.copy(alpha = 0.11f),
                        startY = 0f,
                        endY = endY,
                    )
                }
            val topSheenBrush =
                if (darkTheme) {
                    Brush.verticalGradient(
                        0f to Color.White.copy(alpha = 0.275f),
                        0.35f to Color.White.copy(alpha = 0.0825f),
                        0.75f to Color.Transparent,
                        1f to Color.Transparent,
                        startY = 0f,
                        endY = endY,
                    )
                } else {
                    Brush.verticalGradient(
                        0f to Color.White.copy(alpha = 0.72f),
                        0.38f to Color.White.copy(alpha = 0.198f),
                        0.72f to Color.Transparent,
                        1f to Color.Transparent,
                        startY = 0f,
                        endY = endY,
                    )
                }
            val stroke = Stroke(width = strokePx)
            onDrawWithContent {
                drawContent()
                drawOutline(outline = outline, brush = hairlineBrush, style = stroke)
                drawOutline(outline = outline, brush = topSheenBrush, style = stroke)
            }
        }
    }
}
