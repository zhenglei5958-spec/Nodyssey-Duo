package io.github.nodyssey.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.get
import androidx.navigation3.scene.OverlayScene
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneState
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.NavigationEventState
import io.github.nodyssey.WebPageKey
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Whether the platform can run hardware-accelerated Compose [BlurEffect] for back previews. */
internal expect val backGestureBlurSupported: Boolean

internal const val BACK_CARD_MIN_SCALE = 0.86f
internal const val BACK_CARD_COMMIT_END_SCALE = 0.72f
internal const val BACK_CARD_MAX_OFFSET_FRACTION = 0f
internal const val BACK_CARD_COMMIT_EXTRA_OFFSET_FRACTION = 0f
internal const val BACK_CARD_MAX_CORNER_DP = 30f
internal const val BACK_CARD_COMMIT_CORNER_DP = 34f
internal const val BACK_CARD_RETURN_END_CORNER_DP = 16f
internal const val BACK_CARD_MAX_SHADOW_DP = 18f
internal const val BACK_CARD_MAX_BLUR_DP = 14f
internal const val BACK_BG_SCRIM_ALPHA_WITH_BLUR = 0.24f
internal const val BACK_BG_SCRIM_ALPHA_FALLBACK = 0.28f

private const val MAX_CORNER_HALF_DP_STEP = 68
private const val MAX_BACK_BLUR_CACHE_DP = 16

internal data class PredictiveBackLayerStyle(
    val scale: Float = 1f,
    val offsetFractionX: Float = 0f,
    val cornerHalfDp: Int = 0,
    val shadowDp: Float = 0f,
    val alpha: Float = 1f,
    val blurDp: Int = 0,
    val scrimAlpha: Float = 0f,
) {
    val isIdentity: Boolean
        get() = scale == 1f &&
            offsetFractionX == 0f &&
            cornerHalfDp == 0 &&
            shadowDp == 0f &&
            alpha == 1f &&
            blurDp == 0 &&
            scrimAlpha == 0f

    companion object {
        val Identity = PredictiveBackLayerStyle()
        val Hidden = PredictiveBackLayerStyle(alpha = 0f)
    }
}

internal data class PredictiveBackSharedFlight(
    val clipRect: Rect,
    val cornerDp: Float,
    val contentScale: Float,
    val contentTranslationX: Float,
    val contentTranslationY: Float,
    val shadowDp: Float,
    val alpha: Float,
)

internal fun foregroundCardStyle(
    progress: Float,
    edgeSign: Float,
    releaseProgress: Float = 0f,
    committingCard: Boolean = false,
): PredictiveBackLayerStyle {
    val p = progress.coerceIn(0f, 1f)
    if (p <= 0f && !committingCard) return PredictiveBackLayerStyle.Identity
    val exitT = if (committingCard) {
        ((p - releaseProgress) / (1f - releaseProgress).coerceAtLeast(0.01f)).coerceIn(0f, 1f)
    } else {
        0f
    }
    val scale = if (committingCard) {
        lerpFloat(lerpFloat(1f, BACK_CARD_MIN_SCALE, releaseProgress.coerceIn(0f, 1f)), BACK_CARD_COMMIT_END_SCALE, exitT)
    } else {
        lerpFloat(1f, BACK_CARD_MIN_SCALE, p)
    }
    val cornerDp = if (committingCard) {
        lerpFloat(BACK_CARD_MAX_CORNER_DP * releaseProgress.coerceIn(0f, 1f), BACK_CARD_COMMIT_CORNER_DP, exitT)
    } else {
        BACK_CARD_MAX_CORNER_DP * p
    }
    return PredictiveBackLayerStyle(
        scale = scale,
        // Pure centered shrink: scale smoothly toward the middle instead of drifting sideways.
        offsetFractionX = 0f,
        cornerHalfDp = (cornerDp * 2f).roundToInt().coerceIn(0, MAX_CORNER_HALF_DP_STEP),
        shadowDp = if (committingCard) {
            BACK_CARD_MAX_SHADOW_DP * releaseProgress.coerceIn(0f, 1f) * (1f - exitT)
        } else {
            BACK_CARD_MAX_SHADOW_DP * p
        },
        alpha = 1f - exitT,
    )
}

internal fun sharedReturnFlightStyle(
    sceneSize: Size,
    targetRect: Rect,
    releaseProgress: Float,
    flightFraction: Float,
): PredictiveBackSharedFlight {
    val rp = releaseProgress.coerceIn(0f, 1f)
    val t = flightFraction.coerceIn(0f, 1f)
    val releaseScale = lerpFloat(1f, BACK_CARD_MIN_SCALE, rp)
    val startW = sceneSize.width * releaseScale
    val startH = sceneSize.height * releaseScale
    val startLeft = (sceneSize.width - startW) * 0.5f
    val startTop = (sceneSize.height - startH) * 0.5f
    val clipRect = Rect(
        left = lerpFloat(startLeft, targetRect.left, t),
        top = lerpFloat(startTop, targetRect.top, t),
        right = lerpFloat(startLeft + startW, targetRect.right, t),
        bottom = lerpFloat(startTop + startH, targetRect.bottom, t),
    )
    val targetScale = (targetRect.width / sceneSize.width.coerceAtLeast(1f)).coerceIn(0.4f, 0.96f)
    val fadeT = ((t - 0.42f) / 0.58f).coerceIn(0f, 1f)
    return PredictiveBackSharedFlight(
        clipRect = clipRect,
        cornerDp = lerpFloat(BACK_CARD_MAX_CORNER_DP * rp, BACK_CARD_RETURN_END_CORNER_DP, t),
        contentScale = lerpFloat(releaseScale, targetScale, t),
        contentTranslationX = clipRect.left,
        contentTranslationY = clipRect.top,
        shadowDp = BACK_CARD_MAX_SHADOW_DP * rp * (1f - t),
        alpha = 1f - fadeT,
    )
}

internal fun backgroundSceneStyle(
    progress: Float,
    blurSupported: Boolean,
): PredictiveBackLayerStyle {
    val p = progress.coerceIn(0f, 1f)
    if (p <= 0f) return PredictiveBackLayerStyle.Identity
    return PredictiveBackLayerStyle(
        blurDp = if (blurSupported) (BACK_CARD_MAX_BLUR_DP * p).roundToInt().coerceAtLeast(0) else 0,
        scrimAlpha = (if (blurSupported) BACK_BG_SCRIM_ALPHA_WITH_BLUR else BACK_BG_SCRIM_ALPHA_FALLBACK) * p,
    )
}

internal fun edgeSignFor(swipeEdge: Int, isRtl: Boolean): Float =
    when (swipeEdge) {
        NavigationEvent.EDGE_LEFT -> 1f
        NavigationEvent.EDGE_RIGHT -> -1f
        else -> if (isRtl) -1f else 1f
    }

private fun lerpFloat(start: Float, stop: Float, fraction: Float): Float = start + (stop - start) * fraction

private enum class BackCardPhase {
    IDLE,
    DRAGGING,
    CANCELLING,
    COMMITTING_SHARED,
    COMMITTING_CARD,
}

private data class MorphedCardShape(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val radiusPx: Float,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Rounded(
            RoundRect(
                left = left,
                top = top,
                right = right,
                bottom = bottom,
                cornerRadius = CornerRadius(radiusPx, radiusPx),
            ),
        )
}

/**
 * Coordinates 1:1 progress-scrubbed predictive back card visuals without recomposing scenes on
 * every drag tick. Draw and graphics-layer lambdas read [backStateRef] directly during active drags;
 * [Animatable]s run the post-release cancel/commit springs, including a deterministic GPU morph to
 * the originating feed card bounds when available (keeping `SharedTransitionScope` dormant until
 * the gesture settles to avoid release-frame snaps and re-measure stutter).
 */
@Stable
internal class PredictiveBackCardState {
    var enabled: Boolean = false
    var isRtl: Boolean = false

    private var backStateRef: NavigationEventState<*>? = null
    private var sceneStateRef: SceneState<*>? = null

    private val settleForeground = Animatable(0f)
    private val settleBackground = Animatable(0f)

    private var phase by mutableStateOf(BackCardPhase.IDLE)
    private var trackedForegroundKey: Any? = null
    private var trackedForegroundToken: Any? = null
    private var trackedBackgroundKey: Any? = null
    private var trackedBackgroundHasWebPage: Boolean = false
    private var trackedTargetCardRect: Rect? = null
    private var releaseProgress: Float = 0f
    private var releaseEdgeSign: Float = 1f
    private var lastObservedDragProgress: Float = 0f
    private var lastObservedEdgeSign: Float = 1f
    private var pendingCommitShared: Boolean? = null
    private var pendingTargetCardRect: Rect? = null

    // Keep a committed departing scene hidden (alpha = 0f) after its spring lands until NavDisplay
    // disposes that specific composition token, eliminating any post-flight flash back to 1f.
    private var hiddenCommittedKey by mutableStateOf<Any?>(null)
    private var hiddenCommittedToken: Any? = null
    private val activeSceneTokens = HashMap<Any, Any>()

    private var sceneOriginInRoot: Offset = Offset.Zero
    private var sceneSizePx: IntSize = IntSize.Zero

    private val cornerShapes = HashMap<Int, RoundedCornerShape>()
    private var cachedBlurDensity: Float = -1f
    private val cachedBlurEffects = arrayOfNulls<BlurEffect>(MAX_BACK_BLUR_CACHE_DP + 1)

    val isTransitionActive: Boolean
        get() = phase != BackCardPhase.IDLE

    fun registerSceneToken(sceneKey: Any, token: Any) {
        activeSceneTokens[sceneKey] = token
    }

    fun onSceneDisposed(sceneKey: Any, token: Any) {
        if (activeSceneTokens[sceneKey] === token) {
            activeSceneTokens.remove(sceneKey)
        }
        if (hiddenCommittedKey == sceneKey && hiddenCommittedToken === token) {
            hiddenCommittedKey = null
            hiddenCommittedToken = null
        }
    }

    fun bind(backState: NavigationEventState<*>, sceneState: SceneState<*>) {
        backStateRef = backState
        sceneStateRef = sceneState
    }

    fun updateSceneBounds(originInRoot: Offset, size: IntSize) {
        sceneOriginInRoot = originInRoot
        sceneSizePx = size
    }

    fun markCommitted(targetCardRectInRoot: Rect?) {
        if (!enabled) return
        val inProgress = backStateRef?.transitionState as? NavigationEventTransitionState.InProgress
        val sceneState = sceneStateRef
        if (inProgress != null) {
            lastObservedDragProgress = inProgress.latestEvent.progress.coerceIn(0f, 1f)
            lastObservedEdgeSign = edgeSignFor(inProgress.latestEvent.swipeEdge, isRtl)
        }
        if (trackedForegroundKey == null && sceneState != null && sceneState.currentScene !is OverlayScene<*>) {
            val prevScene = sceneState.previousScenes.lastOrNull()
            if (prevScene != null) {
                trackedForegroundKey = sceneState.currentScene.key
                trackedForegroundToken = activeSceneTokens[sceneState.currentScene.key]
                trackedBackgroundKey = prevScene.key
                trackedBackgroundHasWebPage = prevScene.containsWebPage()
            }
        }
        if (trackedForegroundKey != null) {
            val localRect = targetCardRectInRoot?.let(::toVisibleLocalRect)
            pendingTargetCardRect = localRect
            pendingCommitShared = localRect != null
        }
    }

    fun isCommittedHidden(
        sceneKey: Any,
        compositionToken: Any?,
    ): Boolean {
        if (!enabled) return false
        val hiddenKey = hiddenCommittedKey ?: return false
        val hiddenToken = hiddenCommittedToken ?: return false
        return hiddenKey == sceneKey &&
            (compositionToken == null || compositionToken === hiddenToken) &&
            sceneStateRef?.currentScene?.key != sceneKey
    }

    private fun toVisibleLocalRect(rectInRoot: Rect): Rect? {
        if (sceneSizePx.width <= 0 || sceneSizePx.height <= 0) return null
        val local = rectInRoot.translate(-sceneOriginInRoot)
        val isVisible =
            local.width > 8f &&
                local.height > 8f &&
                local.bottom > 0f &&
                local.top < sceneSizePx.height.toFloat() &&
                local.right > 0f &&
                local.left < sceneSizePx.width.toFloat()
        return local.takeIf { isVisible }
    }

    fun styleFor(
        sceneKey: Any,
        compositionToken: Any? = null,
        blurSupported: Boolean = backGestureBlurSupported,
    ): PredictiveBackLayerStyle {
        if (!enabled) return PredictiveBackLayerStyle.Identity
        if (isCommittedHidden(sceneKey, compositionToken)) {
            return PredictiveBackLayerStyle.Hidden
        }
        val sceneState = sceneStateRef
        val inProgress = backStateRef?.transitionState as? NavigationEventTransitionState.InProgress
        if (inProgress != null && sceneState != null && sceneState.currentScene !is OverlayScene<*>) {
            val prevScene = sceneState.previousScenes.lastOrNull()
            val currKey = sceneState.currentScene.key
            if (prevScene != null) {
                val p = inProgress.latestEvent.progress.coerceIn(0f, 1f)
                val sign = edgeSignFor(inProgress.latestEvent.swipeEdge, isRtl)
                val bgBlur = blurSupported && !prevScene.containsWebPage()
                return when (sceneKey) {
                    currKey -> foregroundCardStyle(progress = p, edgeSign = sign)
                    prevScene.key -> backgroundSceneStyle(progress = p, blurSupported = bgBlur)
                    else -> PredictiveBackLayerStyle.Identity
                }
            }
        }
        val currentPhase = phase
        if (currentPhase == BackCardPhase.IDLE) return PredictiveBackLayerStyle.Identity
        val fgKey = trackedForegroundKey
        val bgKey = trackedBackgroundKey
        val bgBlur = blurSupported && !trackedBackgroundHasWebPage
        return when (currentPhase) {
            BackCardPhase.DRAGGING -> when (sceneKey) {
                fgKey -> foregroundCardStyle(lastObservedDragProgress, lastObservedEdgeSign)
                bgKey -> backgroundSceneStyle(lastObservedDragProgress, bgBlur)
                else -> PredictiveBackLayerStyle.Identity
            }

            BackCardPhase.CANCELLING -> when (sceneKey) {
                fgKey -> foregroundCardStyle(settleForeground.value, releaseEdgeSign)
                bgKey -> backgroundSceneStyle(settleBackground.value, bgBlur)
                else -> PredictiveBackLayerStyle.Identity
            }

            BackCardPhase.COMMITTING_SHARED -> when (sceneKey) {
                bgKey -> backgroundSceneStyle(settleBackground.value, bgBlur)
                else -> PredictiveBackLayerStyle.Identity
            }

            BackCardPhase.COMMITTING_CARD -> when (sceneKey) {
                fgKey -> foregroundCardStyle(
                    progress = settleForeground.value,
                    edgeSign = releaseEdgeSign,
                    releaseProgress = releaseProgress,
                    committingCard = true,
                )

                bgKey -> backgroundSceneStyle(settleBackground.value, bgBlur)

                else -> PredictiveBackLayerStyle.Identity
            }

            BackCardPhase.IDLE -> PredictiveBackLayerStyle.Identity
        }
    }

    fun sharedFlightFor(sceneKey: Any, size: Size): PredictiveBackSharedFlight? {
        if (!enabled || phase != BackCardPhase.COMMITTING_SHARED) return null
        if (sceneKey != trackedForegroundKey) return null
        val target = trackedTargetCardRect ?: return null
        if (size.width <= 0f || size.height <= 0f) return null
        return sharedReturnFlightStyle(
            sceneSize = size,
            targetRect = target,
            releaseProgress = releaseProgress,
            flightFraction = settleForeground.value,
        )
    }

    fun shapeFor(cornerHalfDp: Int): Shape =
        if (cornerHalfDp <= 0) {
            RectangleShape
        } else {
            cornerShapes.getOrPut(cornerHalfDp) { RoundedCornerShape((cornerHalfDp * 0.5f).dp) }
        }

    fun morphedShapeFor(rect: Rect, radiusPx: Float): Shape =
        MorphedCardShape(
            left = rect.left,
            top = rect.top,
            right = rect.right,
            bottom = rect.bottom,
            radiusPx = radiusPx.coerceAtLeast(0f),
        )

    fun blurEffectFor(blurDp: Int, density: Float): BlurEffect? {
        val clamped = blurDp.coerceIn(0, MAX_BACK_BLUR_CACHE_DP)
        val px = (clamped * density).roundToInt()
        if (clamped <= 0 || px < 1) return null
        if (cachedBlurDensity != density) {
            cachedBlurDensity = density
            cachedBlurEffects.fill(null)
        }
        return cachedBlurEffects[clamped]
            ?: BlurEffect(px.toFloat(), px.toFloat(), TileMode.Clamp).also { cachedBlurEffects[clamped] = it }
    }

    private fun resetToIdle(pinCommittedHidden: Boolean = false) {
        if (pinCommittedHidden) {
            val fgKey = trackedForegroundKey
            val fgToken = trackedForegroundToken
            if (
                fgKey != null &&
                fgToken != null &&
                activeSceneTokens[fgKey] === fgToken &&
                sceneStateRef?.currentScene?.key != fgKey
            ) {
                hiddenCommittedKey = fgKey
                hiddenCommittedToken = fgToken
            }
        }
        phase = BackCardPhase.IDLE
        trackedForegroundKey = null
        trackedForegroundToken = null
        trackedBackgroundKey = null
        trackedBackgroundHasWebPage = false
        trackedTargetCardRect = null
        pendingCommitShared = null
        pendingTargetCardRect = null
        releaseProgress = 0f
        lastObservedDragProgress = 0f
    }

    internal suspend fun onTransitionState(
        state: NavigationEventTransitionState,
        sceneState: SceneState<*>,
    ) {
        if (!enabled) {
            settleForeground.stop()
            settleBackground.stop()
            resetToIdle()
            return
        }
        when (state) {
            is NavigationEventTransitionState.InProgress -> {
                val currScene = sceneState.currentScene
                val prevScene = sceneState.previousScenes.lastOrNull()
                if (currScene is OverlayScene<*> || prevScene == null) {
                    if (phase == BackCardPhase.DRAGGING) resetToIdle()
                    return
                }
                if (hiddenCommittedKey == currScene.key) {
                    hiddenCommittedKey = null
                    hiddenCommittedToken = null
                }
                if (phase != BackCardPhase.DRAGGING || trackedForegroundKey != currScene.key) {
                    settleForeground.stop()
                    settleBackground.stop()
                    trackedForegroundKey = currScene.key
                    trackedForegroundToken = activeSceneTokens[currScene.key]
                    trackedBackgroundKey = prevScene.key
                    trackedBackgroundHasWebPage = prevScene.containsWebPage()
                    trackedTargetCardRect = null
                    pendingCommitShared = null
                    pendingTargetCardRect = null
                    phase = BackCardPhase.DRAGGING
                }
                lastObservedDragProgress = state.latestEvent.progress.coerceIn(0f, 1f)
                lastObservedEdgeSign = edgeSignFor(state.latestEvent.swipeEdge, isRtl)
            }

            is NavigationEventTransitionState.Idle -> {
                if (trackedForegroundKey == null) return
                val startP = lastObservedDragProgress.coerceIn(0f, 1f)
                releaseProgress = startP
                releaseEdgeSign = lastObservedEdgeSign
                val commitShared = pendingCommitShared
                val targetRect = pendingTargetCardRect
                pendingCommitShared = null
                pendingTargetCardRect = null
                when (commitShared) {
                    true -> {
                        if (targetRect != null) {
                            trackedTargetCardRect = targetRect
                            settleForeground.snapTo(0f)
                            settleBackground.snapTo(startP)
                            phase = BackCardPhase.COMMITTING_SHARED
                            val flightSpec = spring<Float>(dampingRatio = 0.90f, stiffness = 480f, visibilityThreshold = 0.001f)
                            val bgSpec = spring<Float>(dampingRatio = 0.92f, stiffness = 440f, visibilityThreshold = 0.001f)
                            coroutineScope {
                                launch { settleForeground.animateTo(1f, flightSpec) }
                                launch { settleBackground.animateTo(0f, bgSpec) }
                            }
                            resetToIdle(pinCommittedHidden = true)
                        } else {
                            settleForeground.snapTo(startP)
                            settleBackground.snapTo(startP)
                            phase = BackCardPhase.COMMITTING_CARD
                            val exitSpec = spring<Float>(dampingRatio = 0.90f, stiffness = 480f, visibilityThreshold = 0.001f)
                            val bgSpec = spring<Float>(dampingRatio = 0.92f, stiffness = 440f, visibilityThreshold = 0.001f)
                            coroutineScope {
                                launch { settleForeground.animateTo(1f, exitSpec) }
                                launch { settleBackground.animateTo(0f, bgSpec) }
                            }
                            resetToIdle(pinCommittedHidden = true)
                        }
                    }

                    false -> {
                        settleForeground.snapTo(startP)
                        settleBackground.snapTo(startP)
                        phase = BackCardPhase.COMMITTING_CARD
                        val exitSpec = spring<Float>(dampingRatio = 0.90f, stiffness = 480f, visibilityThreshold = 0.001f)
                        val bgSpec = spring<Float>(dampingRatio = 0.92f, stiffness = 440f, visibilityThreshold = 0.001f)
                        coroutineScope {
                            launch { settleForeground.animateTo(1f, exitSpec) }
                            launch { settleBackground.animateTo(0f, bgSpec) }
                        }
                        resetToIdle(pinCommittedHidden = true)
                    }

                    null -> {
                        settleForeground.snapTo(startP)
                        settleBackground.snapTo(startP)
                        phase = BackCardPhase.CANCELLING
                        val cancelSpec = spring<Float>(dampingRatio = 0.92f, stiffness = 520f, visibilityThreshold = 0.001f)
                        coroutineScope {
                            launch { settleForeground.animateTo(0f, cancelSpec) }
                            launch { settleBackground.animateTo(0f, cancelSpec) }
                        }
                        resetToIdle()
                    }
                }
            }
        }
    }
}

@Composable
internal fun <T : Any> ObservePredictiveBackCard(
    backCard: PredictiveBackCardState,
    backState: NavigationEventState<*>,
    sceneState: SceneState<T>,
    enabled: Boolean,
) {
    LaunchedEffect(backCard, backState, sceneState, enabled) {
        snapshotFlow { backState.transitionState }.collectLatest { state ->
            backCard.onTransitionState(state, sceneState)
        }
    }
}

internal class PredictiveBackSceneStrategy<T : Any>(
    private val delegate: SceneStrategy<T>,
    private val backCard: PredictiveBackCardState,
) : SceneStrategy<T> {
    override fun SceneStrategyScope<T>.calculateScene(entries: List<NavEntry<T>>): Scene<T>? {
        val scene = with(delegate) { calculateScene(entries) } ?: return null
        return if (scene is OverlayScene<*>) scene else PredictiveBackScene(scene, backCard)
    }
}

private data class PredictiveBackScene<T : Any>(
    private val delegate: Scene<T>,
    private val backCard: PredictiveBackCardState,
) : Scene<T> {
    override val key: Any get() = delegate.key
    override val entries: List<NavEntry<T>> get() = delegate.entries
    override val previousEntries: List<NavEntry<T>> get() = delegate.previousEntries
    override val metadata: Map<String, Any> get() = delegate.metadata

    override val content: @Composable () -> Unit = {
        val compositionToken = remember { Any() }
        DisposableEffect(backCard, key, compositionToken) {
            backCard.registerSceneToken(key, compositionToken)
            onDispose { backCard.onSceneDisposed(key, compositionToken) }
        }
        val isHiddenAfterCommit = backCard.isCommittedHidden(key, compositionToken)
        if (!isHiddenAfterCommit) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .predictiveBackSceneLayer(key, backCard, compositionToken),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .predictiveBackSceneContentLayer(key, backCard),
                ) {
                    delegate.content()
                }
            }
        }
    }
}

internal fun Modifier.predictiveBackSceneLayer(
    sceneKey: Any,
    backCard: PredictiveBackCardState,
    compositionToken: Any? = null,
): Modifier =
    drawWithContent {
        drawContent()
        val scrim = backCard.styleFor(sceneKey, compositionToken).scrimAlpha
        if (scrim > 0.001f) {
            drawRect(color = Color.Black, alpha = scrim)
        }
    }.graphicsLayer {
        val flight = backCard.sharedFlightFor(sceneKey, size)
        if (flight != null) {
            scaleX = 1f
            scaleY = 1f
            translationX = 0f
            translationY = 0f
            shape = backCard.morphedShapeFor(flight.clipRect, flight.cornerDp.dp.toPx())
            clip = true
            shadowElevation = flight.shadowDp.dp.toPx()
            alpha = flight.alpha
            renderEffect = null
            return@graphicsLayer
        }
        val style = backCard.styleFor(sceneKey, compositionToken)
        scaleX = style.scale
        scaleY = style.scale
        translationX = style.offsetFractionX * size.width
        translationY = 0f
        shape = backCard.shapeFor(style.cornerHalfDp)
        clip = style.cornerHalfDp > 0
        shadowElevation = style.shadowDp.dp.toPx()
        alpha = style.alpha
        renderEffect = backCard.blurEffectFor(style.blurDp, density)
    }

private fun Modifier.predictiveBackSceneContentLayer(
    sceneKey: Any,
    backCard: PredictiveBackCardState,
): Modifier =
    graphicsLayer {
        val flight = backCard.sharedFlightFor(sceneKey, size)
        if (flight != null) {
            transformOrigin = TransformOrigin(0f, 0f)
            scaleX = flight.contentScale
            scaleY = flight.contentScale
            translationX = flight.contentTranslationX
            translationY = flight.contentTranslationY
        } else {
            transformOrigin = TransformOrigin.Center
            scaleX = 1f
            scaleY = 1f
            translationX = 0f
            translationY = 0f
        }
    }

private fun Scene<*>.containsWebPage(): Boolean = entries.any { it.metadata[WebPageKey] == true }
