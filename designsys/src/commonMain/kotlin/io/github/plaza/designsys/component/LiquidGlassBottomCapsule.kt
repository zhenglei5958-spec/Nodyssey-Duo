package io.github.plaza.designsys.component

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastFirstOrNull
import androidx.compose.ui.util.lerp
import io.github.plaza.designsys.theme.FloatingCapsuleShape
import io.github.plaza.designsys.theme.LiquidMotion
import io.github.plaza.designsys.theme.LocalPlazaDarkTheme
import io.github.plaza.designsys.theme.LocalPlazaLayers
import io.github.plaza.designsys.theme.floatShadow
import io.github.plaza.designsys.theme.isLiquidMotionReduced
import io.github.plaza.designsys.theme.liquidGlassHairline
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private val CapsuleShape = FloatingCapsuleShape
private val CapsuleHeight = 58.dp
private val CapsuleInnerPadding = 4.dp

/**
 * Reusable frosted liquid-glass floating bottom capsule switcher (matching the main floating
 * navigation bar's height, rim sheen, and sliding pill motion).
 *
 * Supports both tapping any segment and dragging horizontally across segments using
 * [LiquidMotion.tabFollowSpec] and [LiquidMotion.tabSettleSpec], with rubber-band resistance past
 * either end. All labels stay strictly single-line with ellipsis truncation.
 */
@Composable
fun LiquidGlassBottomCapsule(
    items: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    eink: Boolean = false,
) {
    if (items.isEmpty()) return

    val reducedMotion = eink || isLiquidMotionReduced()
    val layers = LocalPlazaLayers.current
    val darkTheme = LocalPlazaDarkTheme.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val currentHaptic by rememberUpdatedState(haptic)
    val isLtr = LocalLayoutDirection.current == LayoutDirection.Ltr
    val maxIndex = (items.size - 1).coerceAtLeast(0)
    val clampedSelection = selectedIndex.coerceIn(0, maxIndex)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentSelection by rememberUpdatedState(clampedSelection)
    val scope = rememberCoroutineScope()

    val indicator = remember { Animatable(clampedSelection.toFloat()) }
    val liftProgress = remember { Animatable(0f) }

    LaunchedEffect(clampedSelection, reducedMotion) {
        if (reducedMotion) {
            indicator.snapTo(clampedSelection.toFloat())
            liftProgress.snapTo(0f)
        } else {
            indicator.animateTo(
                targetValue = clampedSelection.toFloat(),
                animationSpec = LiquidMotion.tabSettleSpec<Float>(eink = false),
            )
        }
    }

    val containerBrush =
        remember(layers, darkTheme, reducedMotion) {
            val base =
                if (darkTheme) {
                    lerp(Color(0xFF141417), layers.raised, 0.35f)
                } else {
                    lerp(Color(0xFFFAFAFC), layers.card, 0.25f)
                }
            val topAlpha =
                if (reducedMotion) {
                    1f
                } else if (darkTheme) {
                    0.86f
                } else {
                    0.92f
                }
            val bottomAlpha =
                if (reducedMotion) {
                    1f
                } else if (darkTheme) {
                    0.80f
                } else {
                    0.88f
                }
            Brush.verticalGradient(
                listOf(
                    lerp(base, Color.White, if (darkTheme) 0.04f else 0.20f).copy(alpha = topAlpha),
                    base.copy(alpha = bottomAlpha),
                ),
            )
        }
    val pillColor =
        if (reducedMotion) {
            MaterialTheme.colorScheme.secondaryContainer
        } else if (darkTheme) {
            Color(0xFF2F3035).copy(alpha = 0.86f)
        } else {
            Color.White.copy(alpha = 0.94f)
        }
    val accentColor = MaterialTheme.colorScheme.primary
    val inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(CapsuleHeight)
            .floatShadow(
                shape = CapsuleShape,
                enabled = !reducedMotion && layers.shadows,
            )
            .clip(CapsuleShape)
            .background(containerBrush, CapsuleShape)
            .liquidGlassHairline(
                shape = CapsuleShape,
                darkTheme = darkTheme,
                width = 0.85.dp,
            ),
    ) {
        val innerPaddingPx = with(density) { CapsuleInnerPadding.toPx() }
        val innerWidthPx = (constraints.maxWidth.toFloat() - innerPaddingPx * 2f).coerceAtLeast(1f)
        val segmentWidthPx = innerWidthPx / items.size
        val segmentWidthDp = with(density) { segmentWidthPx.toDp() }
        val dirSign = if (isLtr) 1f else -1f

        val gestureModifier =
            Modifier.pointerInput(items.size, segmentWidthPx, dirSign, reducedMotion) {
                val touchSlop = viewConfiguration.touchSlop
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val startIndex = currentSelection
                    var pointerId = down.id
                    var totalDx = 0f
                    var dragging = false
                    var lastTarget = startIndex.toFloat()
                    var hapticSlot = startIndex

                    if (!reducedMotion) {
                        scope.launch { liftProgress.animateTo(1f, LiquidMotion.PressSpring) }
                    }

                    var endedUpX = down.position.x
                    var cancelled = false

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.fastFirstOrNull { it.id == pointerId }
                        if (change == null) {
                            cancelled = true
                            break
                        }
                        if (change.changedToUpIgnoreConsumed()) {
                            val otherDown = event.changes.fastFirstOrNull { it.pressed }
                            if (otherDown != null) {
                                pointerId = otherDown.id
                                continue
                            }
                            endedUpX = change.position.x
                            change.consume()
                            break
                        }
                        if (change.isConsumed) {
                            cancelled = true
                            break
                        }
                        val dx = change.position.x - change.previousPosition.x
                        totalDx += dx
                        if (!dragging && abs(totalDx) > touchSlop && items.size > 1) {
                            dragging = true
                        }
                        if (dragging) {
                            change.consume()
                            val raw = startIndex.toFloat() + (totalDx / segmentWidthPx) * dirSign
                            val bounded =
                                when {
                                    raw < 0f -> LiquidMotion.rubberBand(raw, 0.24f)

                                    raw > maxIndex.toFloat() ->
                                        maxIndex.toFloat() + LiquidMotion.rubberBand(raw - maxIndex.toFloat(), 0.24f)

                                    else -> raw
                                }
                            lastTarget = bounded
                            val crossedSlot = bounded.roundToInt().coerceIn(0, maxIndex)
                            if (crossedSlot != hapticSlot) {
                                hapticSlot = crossedSlot
                                if (!reducedMotion) {
                                    currentHaptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                            scope.launch {
                                if (reducedMotion) {
                                    indicator.snapTo(bounded.coerceIn(0f, maxIndex.toFloat()))
                                } else {
                                    indicator.animateTo(
                                        targetValue = bounded,
                                        animationSpec = LiquidMotion.tabFollowSpec<Float>(eink = false),
                                    )
                                }
                            }
                        }
                    }

                    if (!reducedMotion) {
                        scope.launch { liftProgress.animateTo(0f, LiquidMotion.PressSpring) }
                    }

                    if (cancelled) {
                        scope.launch {
                            if (reducedMotion) {
                                indicator.snapTo(currentSelection.toFloat())
                            } else {
                                indicator.animateTo(
                                    targetValue = currentSelection.toFloat(),
                                    animationSpec = LiquidMotion.tabSettleSpec<Float>(eink = false),
                                )
                            }
                        }
                    } else {
                        val targetIndex =
                            if (dragging) {
                                lastTarget.roundToInt().coerceIn(0, maxIndex)
                            } else {
                                val localX = (endedUpX - innerPaddingPx).coerceIn(0f, innerWidthPx - 1f)
                                val rawIndex = (localX / segmentWidthPx).toInt().coerceIn(0, maxIndex)
                                if (isLtr) rawIndex else maxIndex - rawIndex
                            }
                        if (targetIndex != currentSelection) {
                            currentOnSelect(targetIndex)
                        }
                        scope.launch {
                            if (reducedMotion) {
                                indicator.snapTo(targetIndex.toFloat())
                            } else {
                                indicator.animateTo(
                                    targetValue = targetIndex.toFloat(),
                                    animationSpec = LiquidMotion.tabSettleSpec<Float>(eink = false),
                                )
                            }
                        }
                    }
                }
            }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(gestureModifier)
                .padding(CapsuleInnerPadding),
        ) {
            // Sliding active pill/droplet underneath single-line labels.
            Box(
                modifier = Modifier
                    .width(segmentWidthDp)
                    .fillMaxHeight()
                    .graphicsLayer {
                        val pos = indicator.value
                        translationX =
                            if (isLtr) {
                                pos * segmentWidthPx
                            } else {
                                // `Box`'s default `TopStart` already anchors at the right edge in RTL,
                                // while `translationX` is physical (+right, -left).
                                -pos * segmentWidthPx
                            }
                        val liftScale = lerp(1f, 1.035f, liftProgress.value)
                        scaleX = liftScale
                        scaleY = lerp(1f, 1.06f, liftProgress.value)
                    }
                    .clip(CapsuleShape)
                    .background(pillColor, CapsuleShape)
                    .liquidGlassHairline(
                        shape = CapsuleShape,
                        darkTheme = darkTheme,
                        width = 0.75.dp,
                    ),
            )

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .selectableGroup(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEachIndexed { index, label ->
                    val isSelected = index == clampedSelection
                    val labelColor = if (isSelected) accentColor else inactiveColor
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(CapsuleShape)
                            .semantics {
                                role = Role.Tab
                                selected = isSelected
                                onClick {
                                    if (index != currentSelection) {
                                        currentOnSelect(index)
                                    }
                                    true
                                }
                            }
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                            color = labelColor,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
