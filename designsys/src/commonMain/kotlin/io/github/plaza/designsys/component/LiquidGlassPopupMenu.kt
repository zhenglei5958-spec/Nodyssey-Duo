package io.github.plaza.designsys.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import io.github.plaza.designsys.theme.LiquidMotion
import io.github.plaza.designsys.theme.LocalPlazaDarkTheme
import io.github.plaza.designsys.theme.LocalPlazaLayers
import io.github.plaza.designsys.theme.isLiquidMotionReduced
import io.github.plaza.designsys.theme.liquidGlassHairline
import io.github.plaza.designsys.theme.liquidPressScale
import kotlinx.coroutines.launch
import kotlin.math.min

private val PopupCornerShape = RoundedCornerShape(22.dp)
private val PopupItemShape = RoundedCornerShape(14.dp)

// Derived from MIT `bilalgursen/liquid-glass` `MORPH` / `GOOEY` popup timings:
// closing runs ~1.7x faster than opening (`omega_close = 1.7 * omega_open => stiffness * 2.89`).
private const val POPUP_CLOSE_STIFFNESS_SCALE = 2.89f
private val PopupClosePrimarySpring =
    spring<Float>(
        dampingRatio = 1f,
        stiffness = LiquidMotion.MorphPrimarySpring.stiffness * POPUP_CLOSE_STIFFNESS_SCALE,
    )
private val PopupCloseCrossSpring =
    spring<Float>(
        dampingRatio = 0.90f,
        stiffness = LiquidMotion.MorphCrossSpring.stiffness * POPUP_CLOSE_STIFFNESS_SCALE,
    )

private const val ITEM_STAGGER_SECONDS = 0.06f
private const val ITEM_FADE_SECONDS = 0.22f
private const val MAX_STAGGERED_INDEX = 7

/**
 * One action row inside [LiquidGlassPopupMenu]. Pass either [icon] or [leadingContent] when a
 * leading icon is desired; [leadingContent] takes precedence if both are provided.
 */
@Immutable
data class LiquidGlassMenuItem(
    val label: String,
    val icon: ImageVector? = null,
    val leadingContent: (@Composable () -> Unit)? = null,
    val enabled: Boolean = true,
    val destructive: Boolean = false,
    val selected: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * Morphing frosted liquid-glass popup menu anchored to its parent box.
 *
 * Scales and fades out from the anchor corner using [LiquidMotion.MorphPrimarySpring] and
 * [LiquidMotion.MorphCrossSpring] with a ~1.7x faster close, reveals items with a staggered fade
 * inspired by MIT `bilalgursen/liquid-glass` (`glass-popup.tsx`), and degrades cleanly to instant
 * snaps when [eink] or reduced motion is active.
 */
@Composable
fun LiquidGlassPopupMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    items: List<LiquidGlassMenuItem>,
    modifier: Modifier = Modifier,
    alignment: Alignment = Alignment.TopEnd,
    offset: IntOffset = IntOffset.Zero,
    eink: Boolean = false,
) {
    val reducedMotion = eink || isLiquidMotionReduced()
    var keepMounted by remember { mutableStateOf(expanded) }
    val currentItemCount by rememberUpdatedState(items.size)
    val progressY = remember { Animatable(if (expanded) 1f else 0f) }
    val progressX = remember { Animatable(if (expanded) 1f else 0f) }
    val revealSeconds = remember { Animatable(if (expanded) maxRevealSeconds(items.size) else 0f) }

    LaunchedEffect(expanded, reducedMotion) {
        val totalReveal = maxRevealSeconds(currentItemCount)
        if (expanded) {
            keepMounted = true
            if (reducedMotion) {
                progressX.snapTo(1f)
                progressY.snapTo(1f)
                revealSeconds.snapTo(totalReveal)
            } else {
                revealSeconds.snapTo(0f)
                val openY = launch { progressY.animateTo(1f, LiquidMotion.MorphPrimarySpring) }
                val openX = launch { progressX.animateTo(1f, LiquidMotion.MorphCrossSpring) }
                val reveal =
                    launch {
                        revealSeconds.animateTo(
                            targetValue = totalReveal,
                            animationSpec = tween(
                                durationMillis = (totalReveal * 1000f).toInt().coerceAtLeast(1),
                                easing = LinearEasing,
                            ),
                        )
                    }
                openY.join()
                openX.join()
                reveal.join()
            }
        } else if (keepMounted) {
            if (reducedMotion) {
                progressX.snapTo(0f)
                progressY.snapTo(0f)
                revealSeconds.snapTo(0f)
            } else {
                val closeY = launch { progressY.animateTo(0f, PopupClosePrimarySpring) }
                val closeX = launch { progressX.animateTo(0f, PopupCloseCrossSpring) }
                val hideReveal = launch { revealSeconds.animateTo(0f, tween(durationMillis = 90)) }
                closeY.join()
                closeX.join()
                hideReveal.join()
            }
            keepMounted = false
        }
    }

    if (!keepMounted || items.isEmpty()) return

    val layers = LocalPlazaLayers.current
    val darkTheme = LocalPlazaDarkTheme.current
    val origin = remember(alignment) { transformOriginFor(alignment) }
    val surfaceBrush =
        remember(layers, darkTheme, reducedMotion) {
            val base =
                if (darkTheme) {
                    lerp(Color(0xFF151518), layers.raised, 0.35f)
                } else {
                    lerp(Color(0xFFFFFFFF), layers.card, 0.25f)
                }
            val topAlpha =
                if (reducedMotion) {
                    1f
                } else if (darkTheme) {
                    0.94f
                } else {
                    0.96f
                }
            val bottomAlpha =
                if (reducedMotion) {
                    1f
                } else if (darkTheme) {
                    0.90f
                } else {
                    0.92f
                }
            Brush.verticalGradient(
                listOf(
                    lerp(base, Color.White, if (darkTheme) 0.04f else 0.25f).copy(alpha = topAlpha),
                    base.copy(alpha = bottomAlpha),
                ),
            )
        }

    Popup(
        alignment = alignment,
        offset = offset,
        onDismissRequest = onDismissRequest,
        properties = PopupProperties(focusable = true),
    ) {
        Box(
            modifier = modifier
                .padding(8.dp)
                .graphicsLayer {
                    val pX = progressX.value
                    val pY = progressY.value
                    transformOrigin = origin
                    scaleX = lerp(0.84f, 1f, pX)
                    scaleY = lerp(0.76f, 1f, pY)
                    alpha = pY.coerceIn(0f, 1f)
                }
                .shadow(
                    elevation = if (reducedMotion) 0.dp else 18.dp,
                    shape = PopupCornerShape,
                    clip = false,
                    ambientColor = Color.Black.copy(alpha = if (darkTheme) 0.45f else 0.16f),
                    spotColor = Color.Black.copy(alpha = if (darkTheme) 0.55f else 0.22f),
                )
                .clip(PopupCornerShape)
                .background(surfaceBrush, PopupCornerShape)
                .liquidGlassHairline(
                    shape = PopupCornerShape,
                    darkTheme = darkTheme,
                    width = 0.85.dp,
                ),
        ) {
            Column(
                modifier = Modifier
                    .width(IntrinsicSize.Max)
                    .widthIn(min = 180.dp, max = 240.dp)
                    .padding(6.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items.forEachIndexed { index, item ->
                    LiquidGlassPopupRow(
                        item = item,
                        index = index,
                        revealSeconds = { revealSeconds.value },
                        darkTheme = darkTheme,
                        reducedMotion = reducedMotion,
                        onInvoke = {
                            onDismissRequest()
                            item.onClick()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun LiquidGlassPopupRow(
    item: LiquidGlassMenuItem,
    index: Int,
    revealSeconds: () -> Float,
    darkTheme: Boolean,
    reducedMotion: Boolean,
    onInvoke: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val hovered by interactionSource.collectIsHoveredAsState()

    val contentColor =
        when {
            !item.enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            item.destructive -> MaterialTheme.colorScheme.error
            item.selected -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurface
        }
    val highlightColor =
        when {
            !item.enabled -> Color.Transparent

            pressed ->
                if (darkTheme) {
                    Color.White.copy(alpha = 0.12f)
                } else {
                    Color.Black.copy(alpha = 0.08f)
                }

            hovered ->
                if (darkTheme) {
                    Color.White.copy(alpha = 0.07f)
                } else {
                    Color.Black.copy(alpha = 0.045f)
                }

            item.selected -> MaterialTheme.colorScheme.primary.copy(alpha = if (darkTheme) 0.14f else 0.10f)

            else -> Color.Transparent
        }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                if (!reducedMotion) {
                    val delay = min(index, MAX_STAGGERED_INDEX) * ITEM_STAGGER_SECONDS
                    val itemAlpha = ((revealSeconds() - delay) / ITEM_FADE_SECONDS).coerceIn(0f, 1f)
                    alpha = itemAlpha
                    translationY = (1f - itemAlpha) * 6.dp.toPx()
                }
            }
            .liquidPressScale(pressed = pressed && item.enabled, pressedScale = 0.96f, eink = reducedMotion)
            .clip(PopupItemShape)
            .background(highlightColor, PopupItemShape)
            .semantics {
                if (item.selected) {
                    selected = true
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = item.enabled,
                role = Role.Button,
                onClick = onInvoke,
            )
            .heightIn(min = 44.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CompositionLocalProvider(LocalContentColor provides contentColor) {
            when {
                item.leadingContent != null ->
                    Box(modifier = Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                        item.leadingContent.invoke()
                    }

                item.icon != null ->
                    PlazaIcon(
                        imageVector = item.icon,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = contentColor,
                    )
            }
            Text(
                text = item.label,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (item.selected) FontWeight.SemiBold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (item.selected) {
                PlazaIcon(
                    imageVector = Icons.Default.Check,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = contentColor,
                )
            }
        }
    }
}

private fun maxRevealSeconds(itemCount: Int): Float {
    if (itemCount <= 0) return ITEM_FADE_SECONDS
    return min(itemCount - 1, MAX_STAGGERED_INDEX) * ITEM_STAGGER_SECONDS + ITEM_FADE_SECONDS
}

private fun transformOriginFor(alignment: Alignment): TransformOrigin =
    when (alignment) {
        Alignment.TopStart -> TransformOrigin(0f, 0f)
        Alignment.TopCenter -> TransformOrigin(0.5f, 0f)
        Alignment.TopEnd -> TransformOrigin(1f, 0f)
        Alignment.CenterStart -> TransformOrigin(0f, 0.5f)
        Alignment.CenterEnd -> TransformOrigin(1f, 0.5f)
        Alignment.BottomStart -> TransformOrigin(0f, 1f)
        Alignment.BottomCenter -> TransformOrigin(0.5f, 1f)
        Alignment.BottomEnd -> TransformOrigin(1f, 1f)
        else -> TransformOrigin(0.5f, 0.5f)
    }
