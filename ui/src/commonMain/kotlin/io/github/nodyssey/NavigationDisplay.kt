package io.github.nodyssey

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavMetadataKey
import androidx.navigation3.runtime.get
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SinglePaneSceneStrategy
import androidx.navigation3.scene.rememberSceneState
import androidx.navigation3.ui.NavDisplay
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventTransitionState
import io.github.nodyssey.ui.common.LocalThreadBackGestureInProgress
import io.github.nodyssey.ui.common.LocalThreadMatches
import io.github.nodyssey.ui.common.LocalThreadSharedReturnEnabled
import io.github.nodyssey.ui.common.LocalThreadTransition
import io.github.nodyssey.ui.common.ObservePredictiveBackCard
import io.github.nodyssey.ui.common.PredictiveBackCardState
import io.github.nodyssey.ui.common.PredictiveBackSceneStrategy
import io.github.nodyssey.ui.common.ThreadTransitionMatches
import io.github.nodyssey.ui.common.rememberNavigationBackState

/** The same navigation and shared-element policy for every tab's display. */
@Composable
internal fun <T : Any> NodysseyNavDisplay(
    entries: List<NavEntry<T>>,
    predictiveBack: Boolean,
    eink: Boolean,
    onBack: () -> Unit,
    sceneStrategies: List<SceneStrategy<T>> = listOf(SinglePaneSceneStrategy()),
    sharedTransitionScope: SharedTransitionScope? = null,
    sharedThreadTransitions: Boolean = true,
    onBackTransitionActiveChange: (Boolean) -> Unit = {},
) {
    // Crisp critically-damped springs tuned for 120 Hz: fast initial velocity, zero mushy bounce.
    val spatialSpec = remember {
        spring<IntOffset>(
            dampingRatio = 0.94f,
            stiffness = 580f,
            visibilityThreshold = IntOffset.VisibilityThreshold,
        )
    }
    val returnSpec = remember {
        spring<IntOffset>(
            dampingRatio = 0.96f,
            stiffness = 680f,
            visibilityThreshold = IntOffset.VisibilityThreshold,
        )
    }
    val viewerEnter = MaterialTheme.motionScheme.slowEffectsSpec<Float>()
    val viewerExit = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val viewerStrategy = remember(eink, viewerEnter, viewerExit) {
        SceneStrategy<T> { stack ->
            if (stack.size < 2) return@SceneStrategy null
            val viewer = stack.last()
            val presentation = viewer.metadata[ViewerKey] ?: return@SceneStrategy null
            val properties = presentation.properties ?: return@SceneStrategy null
            ViewerOverlay(viewer, stack.dropLast(1), properties, presentation.close, eink, viewerEnter, viewerExit)
        }
    }
    val matches = remember { ThreadTransitionMatches() }
    val backCard = remember { PredictiveBackCardState() }
    backCard.enabled = predictiveBack && !eink
    backCard.isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val wrappedStrategies = remember(sceneStrategies, backCard) {
        val base = if (sceneStrategies.any { it is SinglePaneSceneStrategy }) {
            sceneStrategies
        } else {
            sceneStrategies + SinglePaneSceneStrategy()
        }
        base.map { strategy -> PredictiveBackSceneStrategy(strategy, backCard) }
    }
    CompositionLocalProvider(
        LocalThreadTransition provides sharedTransitionScope.takeUnless { !sharedThreadTransitions || eink },
        LocalThreadMatches provides matches,
        LocalThreadSharedReturnEnabled provides predictiveBack,
    ) {
        val sceneState = rememberSceneState(
            entries = entries,
            sceneStrategies = listOf(viewerStrategy) + wrappedStrategies,
            sharedTransitionScope = sharedTransitionScope,
            onBack = onBack,
        )
        val closeViewer = entries.lastOrNull()?.metadata?.get(ViewerKey)?.close
        val backState = rememberNavigationBackState(sceneState, predictiveBack) {
            if (predictiveBack && !eink) {
                backCard.markCommitted(sharedCardBoundsOf(sceneState.currentScene, matches))
            }
            (closeViewer ?: onBack)()
        }
        backCard.bind(backState, sceneState)
        ObservePredictiveBackCard(
            backCard = backCard,
            backState = backState,
            sceneState = sceneState,
            enabled = predictiveBack && !eink,
        )
        // Stay dormant throughout both the drag and the release flight so SharedTransitionScope
        // never fights PredictiveBackCardState's GPU morph or triggers a release-frame re-measure.
        val gestureInProgress by remember(backState, backCard) {
            derivedStateOf {
                backState.transitionState is NavigationEventTransitionState.InProgress ||
                    backCard.isTransitionActive
            }
        }
        val currentOnBackTransitionActiveChange by rememberUpdatedState(onBackTransitionActiveChange)
        LaunchedEffect(gestureInProgress) {
            currentOnBackTransitionActiveChange(gestureInProgress)
        }
        CompositionLocalProvider(
            LocalThreadBackGestureInProgress provides gestureInProgress,
        ) {
            NavDisplay(
                // Page slides stay inside the content pane; shared elements use the outer overlay.
                modifier = Modifier
                    .clipToBounds()
                    .onGloballyPositioned { coords ->
                        if (coords.isAttached) {
                            backCard.updateSceneBounds(coords.positionInRoot(), coords.size)
                        }
                    },
                sceneState = sceneState,
                navigationEventState = backState,
                transitionSpec = {
                    if (eink) return@NavDisplay SNAP_CONTENT_TRANSFORM
                    if (targetState.metadata[ViewerKey] != null) {
                        return@NavDisplay (fadeIn(viewerEnter) + scaleIn(viewerEnter, initialScale = VIEWER_SCALE)) togetherWith
                            ExitTransition.KeepUntilTransitionsFinished
                    }
                    slidePage(SlideDirection.Start, spatialSpec)
                },
                popTransitionSpec = {
                    if (!eink && initialState.metadata[ViewerKey] != null) {
                        return@NavDisplay EnterTransition.None togetherWith
                            (fadeOut(viewerExit) + scaleOut(viewerExit, targetScale = VIEWER_SCALE))
                    }
                    if (eink || !predictiveBack) {
                        SNAP_CONTENT_TRANSFORM
                    } else {
                        returnPage(SlideDirection.End, returnSpec) {
                            hasSharedThreadReturn(matches)
                        }
                    }
                },
                predictivePopTransitionSpec = { edge ->
                    if (!eink && initialState.metadata[ViewerKey] != null) {
                        val gesture = tween<Float>(durationMillis = 240, easing = LinearEasing)
                        return@NavDisplay EnterTransition.None togetherWith
                            (fadeOut(gesture) + scaleOut(gesture, targetScale = VIEWER_SCALE))
                    }
                    val direction = when (edge) {
                        NavigationEvent.EDGE_LEFT -> SlideDirection.Right
                        NavigationEvent.EDGE_RIGHT -> SlideDirection.Left
                        else -> SlideDirection.End
                    }
                    if (eink) {
                        SNAP_CONTENT_TRANSFORM
                    } else {
                        // Keep both scenes stationary in AnimatedContent while PredictiveBackCardState
                        // scrubs the shrinking foreground card and blurred background 1:1 with progress.
                        (EnterTransition.None togetherWith slideOutOfContainer(direction, predictiveBackAnimationSpec()) { 0 })
                            .apply { targetContentZIndex = -1f }
                    }
                },
            )
        }
    }
}

/** Stationary scene backgrounds; shared elements can still animate independently above them. */
internal val SNAP_CONTENT_TRANSFORM = EnterTransition.None togetherWith ExitTransition.None

// NavDisplay seeks animation time during a gesture. MotionScheme's springs move most of the page
// before half that time, so it outruns the finger. Material has no linear gesture spec; keep this
// timeline linear until NavDisplay supports mapping gesture progress directly to page displacement.
internal fun <T> predictiveBackAnimationSpec(): FiniteAnimationSpec<T> = tween(durationMillis = 760, easing = LinearEasing)

/** Keep page content opaque while the container supplies size-aware, RTL-aware navigation. */
private fun <T : Any> AnimatedContentTransitionScope<Scene<T>>.slidePage(
    direction: SlideDirection,
    animationSpec: FiniteAnimationSpec<IntOffset>,
): ContentTransform =
    slideIntoContainer(direction, animationSpec) togetherWith slideOutOfContainer(direction, animationSpec)

/** Reveal the stationary destination behind one opaque departing page. */
private fun <T : Any> AnimatedContentTransitionScope<Scene<T>>.returnPage(
    direction: SlideDirection,
    animationSpec: FiniteAnimationSpec<IntOffset>,
    sharedReturn: () -> Boolean,
): ContentTransform = EnterTransition.None togetherWith slideOutOfContainer(direction, animationSpec) { distance ->
    // A LazyColumn finds shared matches during measurement, after AnimatedContent remembers its
    // exit spec. The official offset lambda runs late enough to avoid sliding a matched header's
    // page underneath it. An unmatched/offscreen row keeps the full exit distance.
    if (sharedReturn()) 0 else distance
}

internal data object ThreadReturnKey : NavMetadataKey<PostDetailKey>

private fun <T : Any> AnimatedContentTransitionScope<Scene<T>>.hasSharedThreadReturn(matches: ThreadTransitionMatches): Boolean {
    val thread = initialState.entries.lastOrNull()?.metadata?.get(ThreadReturnKey) ?: return false
    val origin = thread.preview?.origin?.takeIf { it.isNotEmpty() } ?: return false
    return matches.hasMatch(thread.postId, origin)
}

private fun <T : Any> sharedCardBoundsOf(scene: Scene<T>, matches: ThreadTransitionMatches): Rect? {
    val thread = scene.entries.lastOrNull()?.metadata?.get(ThreadReturnKey) ?: return null
    val origin = thread.preview?.origin?.takeIf { it.isNotEmpty() } ?: return null
    return matches.cardBounds(thread.postId, origin)
}
