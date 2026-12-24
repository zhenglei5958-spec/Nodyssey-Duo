package io.github.nodyssey.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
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

internal const val BACK_CARD_MIN_SCALE = 0.88f
internal const val BACK_CARD_MAX_OFFSET_FRACTION = 0.08f
internal const val BACK_CARD_COMMIT_EXTRA_OFFSET_FRACTION = 0.14f
internal const val BACK_CARD_MAX_CORNER_DP = 30f
internal const val BACK_CARD_MAX_SHADOW_DP = 16f
internal const val BACK_CARD_MAX_BLUR_DP = 14f
internal const val BACK_BG_SCRIM_ALPHA_WITH_BLUR = 0.24f
internal const val BACK_BG_SCRIM_ALPHA_FALLBACK = 0.28f

private const val MAX_CORNER_HALF_DP_STEP = 60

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
}

internal fun foregroundCardStyle(
    progress: Float,
    edgeSign: Float,
    releaseProgress: Float = 0f,
    committingCard: Boolean = false,
): PredictiveBackLayerStyle {
    val p = progress.coerceIn(0f, 1f)
    if (p <= 0f && !committingCard) return PredictiveBackLayerStyle()
    val exitT = if (committingCard) {
        ((p - releaseProgress) / (1f - releaseProgress).coerceAtLeast(0.01f)).coerceIn(0f, 1f)
    } else {
        0f
    }
    val cornerDp = BACK_CARD_MAX_CORNER_DP * p
    return PredictiveBackLayerStyle(
        scale = lerpFloat(1f, BACK_CARD_MIN_SCALE, p),
        offsetFractionX = edgeSign * (BACK_CARD_MAX_OFFSET_FRACTION * p + BACK_CARD_COMMIT_EXTRA_OFFSET_FRACTION * exitT),
        cornerHalfDp = (cornerDp * 2f).roundToInt().coerceIn(0, MAX_CORNER_HALF_DP_STEP),
        shadowDp = BACK_CARD_MAX_SHADOW_DP * p * (1f - exitT),
        alpha = 1f - exitT,
    )
}

internal fun backgroundSceneStyle(
    progress: Float,
    blurSupported: Boolean,
): PredictiveBackLayerStyle {
    val p = progress.coerceIn(0f, 1f)
    if (p <= 0f) return PredictiveBackLayerStyle()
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

/**
 * Coordinates 1:1 progress-scrubbed predictive back card visuals without recomposing scenes on
 * every drag tick. Draw and graphics-layer lambdas read [liveTransitionState] directly during
 * active drags; [Animatable]s handle only the post-release cancel/commit spring handoff.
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
    private var trackedBackgroundKey: Any? = null
    private var trackedBackgroundHasWebPage: Boolean = false
    private var releaseProgress: Float = 0f
    private var releaseEdgeSign: Float = 1f
    private var lastObservedDragProgress: Float = 0f
    private var lastObservedEdgeSign: Float = 1f
    private var pendingCommitShared: Boolean? = null

    private val cornerShapes = HashMap<Int, RoundedCornerShape>()
    private var cachedBlurPx: Int = -1
    private var cachedBlurEffect: BlurEffect? = null

    fun bind(backState: NavigationEventState<*>, sceneState: SceneState<*>) {
        backStateRef = backState
        sceneStateRef = sceneState
    }

    fun markCommitted(sharedReturn: Boolean) {
        if (!enabled) return
        val inProgress = backStateRef?.transitionState as? NavigationEventTransitionState.InProgress
        val sceneState = sceneStateRef
        if (trackedForegroundKey == null && inProgress != null && sceneState != null && sceneState.currentScene !is OverlayScene<*>) {
            val prevScene = sceneState.previousScenes.lastOrNull()
            if (prevScene != null) {
                trackedForegroundKey = sceneState.currentScene.key
                trackedBackgroundKey = prevScene.key
                trackedBackgroundHasWebPage = prevScene.containsWebPage()
                lastObservedDragProgress = inProgress.latestEvent.progress.coerceIn(0f, 1f)
                lastObservedEdgeSign = edgeSignFor(inProgress.latestEvent.swipeEdge, isRtl)
            }
        } else if (inProgress != null) {
            lastObservedDragProgress = inProgress.latestEvent.progress.coerceIn(0f, 1f)
            lastObservedEdgeSign = edgeSignFor(inProgress.latestEvent.swipeEdge, isRtl)
        }
        if (trackedForegroundKey != null) {
            pendingCommitShared = sharedReturn
        }
    }

    fun styleFor(sceneKey: Any, blurSupported: Boolean = backGestureBlurSupported): PredictiveBackLayerStyle {
        if (!enabled) return PredictiveBackLayerStyle()
        val inProgress = backStateRef?.transitionState as? NavigationEventTransitionState.InProgress
        val sceneState = sceneStateRef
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
                    else -> PredictiveBackLayerStyle()
                }
            }
        }
        val currentPhase = phase
        if (currentPhase == BackCardPhase.IDLE) return PredictiveBackLayerStyle()
        val fgKey = trackedForegroundKey
        val bgKey = trackedBackgroundKey
        val bgBlur = blurSupported && !trackedBackgroundHasWebPage
        return when (currentPhase) {
            BackCardPhase.DRAGGING -> when (sceneKey) {
                fgKey -> foregroundCardStyle(lastObservedDragProgress, lastObservedEdgeSign)
                bgKey -> backgroundSceneStyle(lastObservedDragProgress, bgBlur)
                else -> PredictiveBackLayerStyle()
            }

            BackCardPhase.CANCELLING, BackCardPhase.COMMITTING_SHARED -> when (sceneKey) {
                fgKey -> foregroundCardStyle(settleForeground.value, releaseEdgeSign)
                bgKey -> backgroundSceneStyle(settleBackground.value, bgBlur)
                else -> PredictiveBackLayerStyle()
            }

            BackCardPhase.COMMITTING_CARD -> when (sceneKey) {
                fgKey -> foregroundCardStyle(
                    progress = settleForeground.value,
                    edgeSign = releaseEdgeSign,
                    releaseProgress = releaseProgress,
                    committingCard = true,
                )

                bgKey -> backgroundSceneStyle(settleBackground.value, bgBlur)

                else -> PredictiveBackLayerStyle()
            }

            BackCardPhase.IDLE -> PredictiveBackLayerStyle()
        }
    }

    fun shapeFor(cornerHalfDp: Int): Shape =
        if (cornerHalfDp <= 0) {
            RectangleShape
        } else {
            cornerShapes.getOrPut(cornerHalfDp) { RoundedCornerShape((cornerHalfDp * 0.5f).dp) }
        }

    fun blurEffectFor(blurDp: Int, density: Float): BlurEffect? {
        if (blurDp <= 0) return null
        val px = (blurDp * density).roundToInt()
        if (px < 1) return null
        if (px != cachedBlurPx) {
            cachedBlurPx = px
            cachedBlurEffect = BlurEffect(px.toFloat(), px.toFloat(), TileMode.Clamp)
        }
        return cachedBlurEffect
    }

    private fun resetToIdle() {
        phase = BackCardPhase.IDLE
        trackedForegroundKey = null
        trackedBackgroundKey = null
        trackedBackgroundHasWebPage = false
        pendingCommitShared = null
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
                if (phase != BackCardPhase.DRAGGING || trackedForegroundKey != currScene.key) {
                    settleForeground.stop()
                    settleBackground.stop()
                    trackedForegroundKey = currScene.key
                    trackedBackgroundKey = prevScene.key
                    trackedBackgroundHasWebPage = prevScene.containsWebPage()
                    pendingCommitShared = null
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
                pendingCommitShared = null
                settleForeground.snapTo(startP)
                settleBackground.snapTo(startP)
                when (commitShared) {
                    true -> {
                        phase = BackCardPhase.COMMITTING_SHARED
                        val fgSpec = spring<Float>(dampingRatio = 0.96f, stiffness = 820f)
                        val bgSpec = spring<Float>(dampingRatio = 0.96f, stiffness = 680f)
                        coroutineScope {
                            launch { settleForeground.animateTo(0f, fgSpec) }
                            launch { settleBackground.animateTo(0f, bgSpec) }
                        }
                        resetToIdle()
                    }

                    false -> {
                        phase = BackCardPhase.COMMITTING_CARD
                        val exitSpec = spring<Float>(dampingRatio = 0.96f, stiffness = 820f)
                        val bgSpec = spring<Float>(dampingRatio = 0.96f, stiffness = 680f)
                        coroutineScope {
                            launch { settleForeground.animateTo(1f, exitSpec) }
                            launch { settleBackground.animateTo(0f, bgSpec) }
                        }
                        resetToIdle()
                    }

                    null -> {
                        phase = BackCardPhase.CANCELLING
                        val cancelSpec = spring<Float>(dampingRatio = 0.94f, stiffness = 580f)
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
        Box(
            modifier = Modifier.fillMaxSize().predictiveBackSceneLayer(key, backCard),
        ) {
            delegate.content()
        }
    }
}

internal fun Modifier.predictiveBackSceneLayer(
    sceneKey: Any,
    backCard: PredictiveBackCardState,
): Modifier =
    drawWithContent {
        drawContent()
        val scrim = backCard.styleFor(sceneKey).scrimAlpha
        if (scrim > 0.001f) {
            drawRect(color = Color.Black, alpha = scrim)
        }
    }.graphicsLayer {
        val style = backCard.styleFor(sceneKey)
        scaleX = style.scale
        scaleY = style.scale
        translationX = style.offsetFractionX * size.width
        shape = backCard.shapeFor(style.cornerHalfDp)
        clip = style.cornerHalfDp > 0
        shadowElevation = style.shadowDp.dp.toPx()
        alpha = style.alpha
        renderEffect = backCard.blurEffectFor(style.blurDp, density)
    }

private fun Scene<*>.containsWebPage(): Boolean = entries.any { it.metadata[WebPageKey] == true }
