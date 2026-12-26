package io.github.nodyssey.ui.duo.drawers

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.nodyssey.data.Board
import io.github.nodyssey.duo.hot.DuoHotFeedRepository
import io.github.nodyssey.duo.hot.DuoHotItem
import io.github.nodyssey.duo.hot.DuoHotResult
import io.github.nodyssey.duo.hot.DuoHotWindow
import io.github.nodyssey.model.FeedSort
import io.github.nodyssey.model.PostSummary
import io.github.nodyssey.ui.common.backGestureBlurSupported
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.action_close
import io.github.nodyssey.ui.resources.action_refresh
import io.github.nodyssey.ui.resources.duo_drawer_admin_only
import io.github.nodyssey.ui.resources.duo_drawer_boards_count
import io.github.nodyssey.ui.resources.duo_drawer_boards_title
import io.github.nodyssey.ui.resources.duo_drawer_front_page
import io.github.nodyssey.ui.resources.duo_drawer_open_boards
import io.github.nodyssey.ui.resources.duo_drawer_open_hot
import io.github.nodyssey.ui.resources.duo_drawer_parked_header
import io.github.nodyssey.ui.resources.duo_drawer_sort_last_reply
import io.github.nodyssey.ui.resources.duo_drawer_sort_post_time
import io.github.nodyssey.ui.resources.duo_hot_age_days
import io.github.nodyssey.ui.resources.duo_hot_age_hours
import io.github.nodyssey.ui.resources.duo_hot_age_just_now
import io.github.nodyssey.ui.resources.duo_hot_age_minutes
import io.github.nodyssey.ui.resources.duo_hot_empty
import io.github.nodyssey.ui.resources.duo_hot_error
import io.github.nodyssey.ui.resources.duo_hot_loading
import io.github.nodyssey.ui.resources.duo_hot_meta_replies
import io.github.nodyssey.ui.resources.duo_hot_meta_views
import io.github.nodyssey.ui.resources.duo_hot_partial_banner
import io.github.nodyssey.ui.resources.duo_hot_rank_label
import io.github.nodyssey.ui.resources.duo_hot_score_label
import io.github.nodyssey.ui.resources.duo_hot_subtitle
import io.github.nodyssey.ui.resources.duo_hot_tab_day_latest
import io.github.nodyssey.ui.resources.duo_hot_tab_today
import io.github.nodyssey.ui.resources.duo_hot_tab_week
import io.github.nodyssey.ui.resources.duo_hot_title
import io.github.nodyssey.ui.resources.duo_hot_unavailable
import io.github.plaza.designsys.component.InlineBanner
import io.github.plaza.designsys.component.LayerDivider
import io.github.plaza.designsys.component.LiquidGlassBottomCapsule
import io.github.plaza.designsys.component.PlazaBackHandler
import io.github.plaza.designsys.component.PlazaIcon
import io.github.plaza.designsys.component.PlazaIcons
import io.github.plaza.designsys.component.PlazaSpinner
import io.github.plaza.designsys.component.TonalTag
import io.github.plaza.designsys.theme.LiquidMotion
import io.github.plaza.designsys.theme.LocalPlazaDarkTheme
import io.github.plaza.designsys.theme.LocalPlazaLayers
import io.github.plaza.designsys.theme.Spacing
import io.github.plaza.designsys.theme.isLiquidMotionReduced
import io.github.plaza.designsys.theme.liquidGlassHairline
import io.github.plaza.designsys.theme.liquidPressScale
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sign

/** Active panel inside [DuoHomeDualDrawerHost]. */
enum class DuoDrawerSide {
    NONE,
    LEFT_BOARDS,
    RIGHT_HOT,
}

/**
 * Signed-fraction state controller shared by the left boards drawer (`+1f`),
 * closed center (`0f`), and right hot-list drawer (`-1f`).
 */
@Stable
class DuoHomeDrawerState(
    initialSide: DuoDrawerSide = DuoDrawerSide.NONE,
) {
    private val initialValue = when (initialSide) {
        DuoDrawerSide.LEFT_BOARDS -> 1f
        DuoDrawerSide.RIGHT_HOT -> -1f
        DuoDrawerSide.NONE -> 0f
    }

    internal val offsetFraction = Animatable(initialValue)

    var openSide by mutableStateOf(initialSide)
        private set

    val isOpen: Boolean
        get() = openSide != DuoDrawerSide.NONE

    suspend fun openLeft(eink: Boolean = false) {
        animateTo(target = 1f, side = DuoDrawerSide.LEFT_BOARDS, eink = eink)
    }

    suspend fun openRight(eink: Boolean = false) {
        animateTo(target = -1f, side = DuoDrawerSide.RIGHT_HOT, eink = eink)
    }

    suspend fun close(eink: Boolean = false) {
        animateTo(target = 0f, side = DuoDrawerSide.NONE, eink = eink)
    }

    internal suspend fun snapToDrag(
        rawFraction: Float,
        originSide: DuoDrawerSide = DuoDrawerSide.NONE,
    ) {
        val clampedByOrigin = when (originSide) {
            DuoDrawerSide.LEFT_BOARDS -> rawFraction.coerceAtLeast(0f)
            DuoDrawerSide.RIGHT_HOT -> rawFraction.coerceAtMost(0f)
            DuoDrawerSide.NONE -> rawFraction
        }
        val limited = if (abs(clampedByOrigin) > 1f) {
            val overshoot = abs(clampedByOrigin) - 1f
            sign(clampedByOrigin) * (1f + LiquidMotion.rubberBand(overshoot, MAX_OVERSHOOT_FRACTION))
        } else {
            clampedByOrigin
        }
        offsetFraction.snapTo(limited)
    }

    internal suspend fun settle(
        velocityPxPerSec: Float,
        drawerWidthPx: Float,
        flingThresholdPxPerSec: Float,
        eink: Boolean,
        originSide: DuoDrawerSide = openSide,
    ) {
        val current = offsetFraction.value
        val targetSide = when (originSide) {
            DuoDrawerSide.LEFT_BOARDS ->
                if (velocityPxPerSec <= -flingThresholdPxPerSec || current < 1f - OPEN_FRACTION_THRESHOLD) {
                    DuoDrawerSide.NONE
                } else {
                    DuoDrawerSide.LEFT_BOARDS
                }

            DuoDrawerSide.RIGHT_HOT ->
                if (velocityPxPerSec >= flingThresholdPxPerSec || current > -(1f - OPEN_FRACTION_THRESHOLD)) {
                    DuoDrawerSide.NONE
                } else {
                    DuoDrawerSide.RIGHT_HOT
                }

            DuoDrawerSide.NONE -> when {
                velocityPxPerSec >= flingThresholdPxPerSec && current >= 0f -> DuoDrawerSide.LEFT_BOARDS
                velocityPxPerSec <= -flingThresholdPxPerSec && current <= 0f -> DuoDrawerSide.RIGHT_HOT
                current >= OPEN_FRACTION_THRESHOLD -> DuoDrawerSide.LEFT_BOARDS
                current <= -OPEN_FRACTION_THRESHOLD -> DuoDrawerSide.RIGHT_HOT
                else -> DuoDrawerSide.NONE
            }
        }
        val targetFraction = when (targetSide) {
            DuoDrawerSide.LEFT_BOARDS -> 1f
            DuoDrawerSide.RIGHT_HOT -> -1f
            DuoDrawerSide.NONE -> 0f
        }
        val normalizedVelocity = if (drawerWidthPx > 0f) velocityPxPerSec / drawerWidthPx else 0f
        animateTo(target = targetFraction, side = targetSide, eink = eink, initialVelocity = normalizedVelocity)
    }

    private suspend fun animateTo(
        target: Float,
        side: DuoDrawerSide,
        eink: Boolean,
        initialVelocity: Float = 0f,
    ) {
        openSide = side
        val spec = if (side == DuoDrawerSide.NONE) {
            LiquidMotion.drawerCloseSpec<Float>(eink = eink)
        } else {
            LiquidMotion.drawerOpenSpec<Float>(eink = eink)
        }
        offsetFraction.animateTo(
            targetValue = target,
            animationSpec = spec,
            initialVelocity = initialVelocity,
        )
    }

    private companion object {
        const val OPEN_FRACTION_THRESHOLD = 0.35f
        const val MAX_OVERSHOOT_FRACTION = 0.14f
    }
}

@Composable
fun rememberDuoHomeDrawerState(
    initialSide: DuoDrawerSide = DuoDrawerSide.NONE,
): DuoHomeDrawerState = remember { DuoHomeDrawerState(initialSide) }

/** Compact top-bar pill showing the active board and opening the left boards drawer. */
@Composable
fun DuoBoardIndicatorPill(
    boardName: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val eink = isLiquidMotionReduced()
    val darkTheme = LocalPlazaDarkTheme.current
    val layers = LocalPlazaLayers.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val containerColor = layers.card.copy(
        alpha = if (eink) {
            1f
        } else if (darkTheme) {
            0.86f
        } else {
            0.90f
        },
    )
    val contentDesc = stringResource(Res.string.duo_drawer_open_boards)

    Row(
        modifier = modifier
            .liquidPressScale(pressed = pressed, pressedScale = 0.95f, eink = eink)
            .clip(CircleShape)
            .background(containerColor)
            .liquidGlassHairline(shape = CircleShape, darkTheme = darkTheme, width = 0.85.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClickLabel = contentDesc,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        PlazaIcon(
            imageVector = Icons.Default.Menu,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = boardName,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        PlazaIcon(
            imageVector = Icons.Default.KeyboardArrowDown,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
        )
    }
}

/** Compact top-bar icon button opening the right hot-list drawer. */
@Composable
fun DuoHotListButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val eink = isLiquidMotionReduced()
    val darkTheme = LocalPlazaDarkTheme.current
    val layers = LocalPlazaLayers.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val containerColor = layers.card.copy(
        alpha = if (eink) {
            1f
        } else if (darkTheme) {
            0.86f
        } else {
            0.90f
        },
    )
    val contentDesc = stringResource(Res.string.duo_drawer_open_hot)

    Box(
        modifier = modifier
            .liquidPressScale(pressed = pressed, pressedScale = 0.92f, eink = eink)
            .size(36.dp)
            .clip(CircleShape)
            .background(containerColor)
            .liquidGlassHairline(shape = CircleShape, darkTheme = darkTheme, width = 0.85.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClickLabel = contentDesc,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        PlazaIcon(
            imageVector = PlazaIcons.Bolt,
            contentDescription = contentDesc,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
    }
}

/**
 * Dual-edge Home drawer container:
 * - Drag right from safe interior (`> 28.dp` from edges) -> Left Boards Drawer.
 * - Drag left from safe interior (`> 28.dp` from edges) -> Right Hot List Drawer.
 *
 * Edge exclusion protects Android/HyperOS system predictive-back gestures.
 * All drag progress reads happen inside `graphicsLayer` so scrolling and dragging never trigger
 * per-frame recomposition.
 */
@Composable
fun DuoHomeDualDrawerHost(
    state: DuoHomeDrawerState,
    boards: List<Board>,
    parkedBoards: List<Board>,
    selectedBoardSlug: String?,
    sort: FeedSort,
    onSelectBoard: (String?) -> Unit,
    onSelectSort: (FeedSort) -> Unit,
    hotFeedRepository: DuoHotFeedRepository?,
    onOpenPost: (PostSummary) -> Unit,
    modifier: Modifier = Modifier,
    onDrawerProgressChange: (Float) -> Unit = {},
    content: @Composable () -> Unit,
) {
    val eink = isLiquidMotionReduced()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val currentOnProgress by rememberUpdatedState(onDrawerProgressChange)

    // Hoist right hot-drawer state & scroll positions so closing the drawer never discards
    // loaded items or flashes Loading when reopening onto a warm in-memory cache.
    val hotWindows = remember { listOf(DuoHotWindow.TODAY, DuoHotWindow.DAY_LATEST, DuoHotWindow.WEEK) }
    var selectedHotTab by rememberSaveable { mutableIntStateOf(0) }
    var hotRefreshToken by remember { mutableIntStateOf(0) }
    var handledHotRefreshToken by remember { mutableIntStateOf(0) }
    var hotLoadedTab by remember { mutableIntStateOf(-1) }
    var hotUiState by remember(hotFeedRepository) {
        mutableStateOf<HotDrawerUiState>(
            if (hotFeedRepository == null) HotDrawerUiState.Unavailable else HotDrawerUiState.Loading,
        )
    }
    val hotListState = rememberLazyListState()
    val shouldLoadHot by remember(state) {
        derivedStateOf {
            state.openSide == DuoDrawerSide.RIGHT_HOT || state.offsetFraction.value < -0.08f
        }
    }
    LaunchedEffect(hotFeedRepository, shouldLoadHot, selectedHotTab, hotRefreshToken) {
        if (hotFeedRepository == null) {
            hotUiState = HotDrawerUiState.Unavailable
            return@LaunchedEffect
        }
        if (!shouldLoadHot) return@LaunchedEffect
        val forceRefresh = hotRefreshToken > handledHotRefreshToken
        val tabChanged = selectedHotTab != hotLoadedTab
        if (!forceRefresh && !tabChanged && hotUiState is HotDrawerUiState.Loaded) return@LaunchedEffect
        handledHotRefreshToken = hotRefreshToken
        if (forceRefresh || hotUiState !is HotDrawerUiState.Loaded) {
            hotUiState = HotDrawerUiState.Loading
        }
        val window = hotWindows[selectedHotTab.coerceIn(0, hotWindows.lastIndex)]
        val result = hotFeedRepository.fetch(window = window, forceRefresh = forceRefresh)
        hotUiState = when (result) {
            is DuoHotResult.Success -> {
                hotLoadedTab = selectedHotTab
                HotDrawerUiState.Loaded(
                    items = result.items,
                    partialFailure = result.partialFailure,
                )
            }

            is DuoHotResult.Error -> HotDrawerUiState.Error(result.message)
        }
    }

    LaunchedEffect(state) {
        snapshotFlow { abs(state.offsetFraction.value).coerceIn(0f, 1f) }
            .distinctUntilChanged()
            .collect { currentOnProgress(it) }
    }
    DisposableEffect(Unit) {
        onDispose { currentOnProgress(0f) }
    }

    val isDrawerActive by remember(state) {
        derivedStateOf { state.isOpen || abs(state.offsetFraction.value) > 0.001f }
    }
    PlazaBackHandler(enabled = isDrawerActive) {
        scope.launch { state.close(eink = eink) }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val containerWidthPx = with(density) { maxWidth.toPx() }
        val drawerWidthDp: Dp = (maxWidth * 0.84f).coerceAtMost(MAX_DRAWER_WIDTH)
        val drawerWidthPx = with(density) { drawerWidthDp.toPx() }
        val edgeExclusionPx = with(density) { EDGE_EXCLUSION.toPx() }
        val flingThresholdPx = with(density) { FLING_VELOCITY_THRESHOLD.toPx() }
        val cornerCache = remember { mutableMapOf<Int, RoundedCornerShape>() }
        val blurCache = remember { DrawerBlurCache() }
        val currentEink by rememberUpdatedState(eink)
        val blurEnabled = backGestureBlurSupported && !eink
        val drawerProgressProvider: () -> Float = remember(state) {
            { abs(state.offsetFraction.value).coerceIn(0f, 1f) }
        }
        val dragUpdates = remember(state) { Channel<Pair<Float, DuoDrawerSide>>(Channel.CONFLATED) }
        LaunchedEffect(state, dragUpdates) {
            for ((rawFraction, originSide) in dragUpdates) {
                state.snapToDrag(rawFraction, originSide)
            }
        }

        val dragModifier = Modifier.pointerInput(state, containerWidthPx, drawerWidthPx, edgeExclusionPx, flingThresholdPx) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val inSafeInterior = down.position.x > edgeExclusionPx &&
                    down.position.x < containerWidthPx - edgeExclusionPx
                if (!inSafeInterior) return@awaitEachGesture

                var totalDx = 0f
                var totalDy = 0f
                var claiming = false
                var settled = false
                var startFraction = state.offsetFraction.value
                var gestureOriginSide = when {
                    startFraction > 0.01f -> DuoDrawerSide.LEFT_BOARDS
                    startFraction < -0.01f -> DuoDrawerSide.RIGHT_HOT
                    else -> state.openSide
                }
                val touchSlop = viewConfiguration.touchSlop
                val velocityTracker = VelocityTracker()
                velocityTracker.addPosition(down.uptimeMillis, down.position)

                try {
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            if (claiming) {
                                change.consume()
                                dragUpdates.tryReceive()
                                val vx = velocityTracker.calculateVelocity().x
                                settled = true
                                scope.launch {
                                    state.settle(
                                        velocityPxPerSec = vx,
                                        drawerWidthPx = drawerWidthPx,
                                        flingThresholdPxPerSec = flingThresholdPx,
                                        eink = currentEink,
                                        originSide = gestureOriginSide,
                                    )
                                }
                            }
                            break
                        }

                        val delta = change.positionChange()
                        totalDx += delta.x
                        totalDy += delta.y
                        velocityTracker.addPosition(change.uptimeMillis, change.position)

                        if (!claiming) {
                            if (change.isConsumed) return@awaitEachGesture
                            if (abs(totalDy) > touchSlop && abs(totalDy) * VERTICAL_BIAS >= abs(totalDx)) {
                                return@awaitEachGesture
                            }
                            if (abs(totalDx) > touchSlop && abs(totalDx) > abs(totalDy) * HORIZONTAL_CLAIM_RATIO) {
                                claiming = true
                                startFraction = state.offsetFraction.value
                                gestureOriginSide = when {
                                    startFraction > 0.01f -> DuoDrawerSide.LEFT_BOARDS
                                    startFraction < -0.01f -> DuoDrawerSide.RIGHT_HOT
                                    else -> state.openSide
                                }
                            }
                        }

                        if (claiming) {
                            change.consume()
                            val nextRaw = startFraction + (totalDx / drawerWidthPx.coerceAtLeast(1f))
                            dragUpdates.trySend(nextRaw to gestureOriginSide)
                        }
                    }
                } finally {
                    if (claiming && !settled) {
                        dragUpdates.tryReceive()
                        scope.launch {
                            state.settle(
                                velocityPxPerSec = 0f,
                                drawerWidthPx = drawerWidthPx,
                                flingThresholdPxPerSec = flingThresholdPx,
                                eink = currentEink,
                                originSide = gestureOriginSide,
                            )
                        }
                    }
                }
            }
        }

        Box(modifier = Modifier.fillMaxSize().then(dragModifier)) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val p = abs(state.offsetFraction.value).coerceIn(0f, 1f)
                        val scale = 1f - (0.04f * p)
                        scaleX = scale
                        scaleY = scale
                        if (p > 0.001f) {
                            val halfDpStep = (24f * p * 2f).roundToInt().coerceIn(0, 48)
                            shape = cornerCache.getOrPut(halfDpStep) {
                                RoundedCornerShape((halfDpStep / 2f).dp)
                            }
                            clip = halfDpStep > 0
                        } else {
                            clip = false
                        }
                        renderEffect = if (blurEnabled && p > 0.001f) {
                            val blurDp = (MAX_FEED_BLUR_DP * p).roundToInt().coerceIn(0, MAX_FEED_BLUR_DP)
                            blurCache.effectFor(blurDp = blurDp, density = density.density)
                        } else {
                            null
                        }
                    },
            ) {
                content()
            }

            // Scrim overlay driven in draw phase (zero offscreen layer or fill draw when resting).
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val p = abs(state.offsetFraction.value).coerceIn(0f, 1f)
                        if (p > 0.001f) {
                            drawRect(Color.Black, alpha = p * 0.38f)
                        }
                    }
                    .then(
                        if (isDrawerActive) {
                            Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { scope.launch { state.close(eink = eink) } },
                            )
                        } else {
                            Modifier
                        },
                    ),
            )

            // Left Boards Drawer panel (derivedStateOf avoids recomposing on every drag pixel).
            val showLeftPanel by remember(state) {
                derivedStateOf { state.openSide == DuoDrawerSide.LEFT_BOARDS || state.offsetFraction.value > 0.001f }
            }
            if (showLeftPanel) {
                LeftBoardsDrawerPanel(
                    width = drawerWidthDp,
                    boards = boards,
                    parkedBoards = parkedBoards,
                    selectedBoardSlug = selectedBoardSlug,
                    sort = sort,
                    onSelectBoard = { slug ->
                        onSelectBoard(slug)
                        scope.launch { state.close(eink = eink) }
                    },
                    onSelectSort = { chosen ->
                        onSelectSort(chosen)
                        scope.launch { state.close(eink = eink) }
                    },
                    onClose = { scope.launch { state.close(eink = eink) } },
                    progressProvider = drawerProgressProvider,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .graphicsLayer {
                            val raw = state.offsetFraction.value.coerceAtLeast(0f)
                            val clamped = raw.coerceIn(0f, 1f)
                            val excess = (raw - 1f).coerceAtLeast(0f)
                            translationX = (clamped - 1f) * drawerWidthPx
                            transformOrigin = TransformOrigin(0f, 0.5f)
                            scaleX = 1f + (excess * 0.35f)
                        },
                )
            }

            // Right Hot List Drawer panel (derivedStateOf avoids recomposing on every drag pixel).
            val showRightPanel by remember(state) {
                derivedStateOf { state.openSide == DuoDrawerSide.RIGHT_HOT || state.offsetFraction.value < -0.001f }
            }
            if (showRightPanel) {
                RightHotDrawerPanel(
                    width = drawerWidthDp,
                    canRefresh = hotFeedRepository != null,
                    uiState = hotUiState,
                    selectedTab = selectedHotTab,
                    onSelectTab = { selectedHotTab = it },
                    onRefresh = { hotRefreshToken++ },
                    listState = hotListState,
                    onOpenPost = { summary ->
                        onOpenPost(summary)
                        scope.launch { state.close(eink = eink) }
                    },
                    onClose = { scope.launch { state.close(eink = eink) } },
                    progressProvider = drawerProgressProvider,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .graphicsLayer {
                            val raw = state.offsetFraction.value.coerceAtMost(0f)
                            val clamped = raw.coerceIn(-1f, 0f)
                            val excess = (-1f - raw).coerceAtLeast(0f)
                            translationX = (1f + clamped) * drawerWidthPx
                            transformOrigin = TransformOrigin(1f, 0.5f)
                            scaleX = 1f + (excess * 0.35f)
                        },
                )
            }
        }
    }
}

@Composable
private fun LeftBoardsDrawerPanel(
    width: Dp,
    boards: List<Board>,
    parkedBoards: List<Board>,
    selectedBoardSlug: String?,
    sort: FeedSort,
    onSelectBoard: (String?) -> Unit,
    onSelectSort: (FeedSort) -> Unit,
    onClose: () -> Unit,
    progressProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    val eink = isLiquidMotionReduced()
    val darkTheme = LocalPlazaDarkTheme.current
    val layers = LocalPlazaLayers.current
    val density = LocalDensity.current
    val slideDistancePx = with(density) { CAPSULE_SLIDE_DISTANCE.toPx() }
    val panelShape = RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp)
    val panelBg = layers.card.copy(alpha = if (eink) 1f else 0.97f)
    var showParked by rememberSaveable { mutableStateOf(false) }
    val sortLabels = listOf(
        stringResource(Res.string.duo_drawer_sort_last_reply),
        stringResource(Res.string.duo_drawer_sort_post_time),
    )

    Surface(
        modifier = modifier
            .fillMaxHeight()
            .width(width)
            .clip(panelShape)
            .liquidGlassHairline(shape = panelShape, darkTheme = darkTheme, width = 0.85.dp),
        color = panelBg,
        shape = panelShape,
        tonalElevation = 0.dp,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = Spacing.lg, end = Spacing.sm, top = Spacing.md, bottom = Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = stringResource(Res.string.duo_drawer_boards_title),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                        )
                        Text(
                            text = stringResource(Res.string.duo_drawer_boards_count, boards.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = onClose) {
                        PlazaIcon(Icons.Default.Close, contentDescription = stringResource(Res.string.action_close))
                    }
                }

                LayerDivider(startInset = Spacing.lg)

                LazyColumn(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = Spacing.md, vertical = Spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(
                        items = boards,
                        key = { it.slug ?: "__front_page__" },
                    ) { board ->
                        val label = if (board.slug == null) {
                            stringResource(Res.string.duo_drawer_front_page)
                        } else {
                            board.title
                        }
                        BoardDrawerRow(
                            label = label,
                            description = board.description,
                            selected = board.slug == selectedBoardSlug,
                            adminOnly = board.adminOnly,
                            onClick = { onSelectBoard(board.slug) },
                            eink = eink,
                        )
                    }

                    if (parkedBoards.isNotEmpty()) {
                        item(key = "__parked_toggle__") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(MaterialTheme.shapes.medium)
                                    .clickable { showParked = !showParked }
                                    .padding(horizontal = Spacing.md, vertical = Spacing.sm),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = stringResource(Res.string.duo_drawer_parked_header, parkedBoards.size),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                PlazaIcon(
                                    imageVector = if (showParked) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }

                        item(key = "__parked_body__") {
                            AnimatedVisibility(
                                visible = showParked,
                                enter = fadeIn(if (eink) snap() else LiquidMotion.DrawerOpenSpring),
                                exit = fadeOut(if (eink) snap() else LiquidMotion.DrawerCloseSpring),
                            ) {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    parkedBoards.forEach { board ->
                                        BoardDrawerRow(
                                            label = board.title,
                                            description = board.description,
                                            selected = board.slug == selectedBoardSlug,
                                            adminOnly = board.adminOnly,
                                            onClick = { onSelectBoard(board.slug) },
                                            eink = eink,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item(key = "__capsule_spacer__") {
                        Spacer(modifier = Modifier.navigationBarsPadding().height(CAPSULE_LIST_CLEARANCE))
                    }
                }
            }

            LiquidGlassBottomCapsule(
                items = sortLabels,
                selectedIndex = if (sort == FeedSort.POST_TIME) 1 else 0,
                onSelect = { index ->
                    onSelectSort(if (index == 1) FeedSort.POST_TIME else FeedSort.LAST_REPLY)
                },
                eink = eink,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 12.dp)
                    .graphicsLayer {
                        val p = progressProvider()
                        translationY = (1f - p) * slideDistancePx
                        alpha = p
                    },
            )
        }
    }
}

@Composable
private fun BoardDrawerRow(
    label: String,
    description: String?,
    selected: Boolean,
    adminOnly: Boolean,
    onClick: () -> Unit,
    eink: Boolean,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val container = if (selected) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        Color.Transparent
    }
    val content = if (selected) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .liquidPressScale(pressed = pressed, pressedScale = 0.97f, eink = eink)
            .clip(MaterialTheme.shapes.medium)
            .background(container)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = Spacing.md, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (adminOnly) {
                    TonalTag(
                        text = stringResource(Res.string.duo_drawer_admin_only),
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                }
            }
            if (!description.isNullOrBlank()) {
                Text(
                    text = description,
                    style = MaterialTheme.typography.labelSmall,
                    color = content.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (selected) {
            PlazaIcon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

private sealed interface HotDrawerUiState {
    data object Unavailable : HotDrawerUiState

    data object Loading : HotDrawerUiState

    data class Error(val message: String?) : HotDrawerUiState

    data class Loaded(
        val items: List<DuoHotItem>,
        val partialFailure: Boolean,
    ) : HotDrawerUiState
}

@Composable
private fun RightHotDrawerPanel(
    width: Dp,
    canRefresh: Boolean,
    uiState: HotDrawerUiState,
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    onRefresh: () -> Unit,
    listState: LazyListState,
    onOpenPost: (PostSummary) -> Unit,
    onClose: () -> Unit,
    progressProvider: () -> Float,
    modifier: Modifier = Modifier,
) {
    val eink = isLiquidMotionReduced()
    val darkTheme = LocalPlazaDarkTheme.current
    val layers = LocalPlazaLayers.current
    val density = LocalDensity.current
    val slideDistancePx = with(density) { CAPSULE_SLIDE_DISTANCE.toPx() }
    val panelShape = RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp)
    val panelBg = layers.card.copy(alpha = if (eink) 1f else 0.97f)

    val tabLabels = listOf(
        stringResource(Res.string.duo_hot_tab_today),
        stringResource(Res.string.duo_hot_tab_day_latest),
        stringResource(Res.string.duo_hot_tab_week),
    )

    Surface(
        modifier = modifier
            .fillMaxHeight()
            .width(width)
            .clip(panelShape)
            .liquidGlassHairline(shape = panelShape, darkTheme = darkTheme, width = 0.85.dp),
        color = panelBg,
        shape = panelShape,
        tonalElevation = 0.dp,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = Spacing.lg, end = Spacing.xs, top = Spacing.md, bottom = Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                        ) {
                            PlazaIcon(
                                imageVector = PlazaIcons.Bolt,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(Res.string.duo_hot_title),
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                            )
                        }
                        Text(
                            text = stringResource(Res.string.duo_hot_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = onRefresh, enabled = canRefresh) {
                        PlazaIcon(Icons.Default.Refresh, contentDescription = stringResource(Res.string.action_refresh))
                    }
                    IconButton(onClick = onClose) {
                        PlazaIcon(Icons.Default.Close, contentDescription = stringResource(Res.string.action_close))
                    }
                }

                LayerDivider(startInset = 0.dp)

                AnimatedContent(
                    targetState = uiState,
                    transitionSpec = {
                        val fadeSpec = if (eink) snap<Float>() else spring<Float>(dampingRatio = 0.92f, stiffness = 560f)
                        val sizeSpec = if (eink) snap<IntSize>() else spring<IntSize>(dampingRatio = 0.92f, stiffness = 560f)
                        val slideSpec = LiquidMotion.tabSettleSpec<IntOffset>(eink = eink)
                        (fadeIn(fadeSpec) + slideInHorizontally(slideSpec) { it / 16 }) togetherWith
                            (fadeOut(fadeSpec) + slideOutHorizontally(slideSpec) { -it / 16 }) using
                            SizeTransform(clip = true) { _, _ -> sizeSpec }
                    },
                    label = "duo-hot-drawer-state",
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) { current ->
                    when (current) {
                        HotDrawerUiState.Unavailable -> {
                            Box(
                                modifier = Modifier.fillMaxSize().padding(Spacing.xl).navigationBarsPadding(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(Res.string.duo_hot_unavailable),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        HotDrawerUiState.Loading -> {
                            Column(
                                modifier = Modifier.fillMaxSize().padding(Spacing.xl).navigationBarsPadding(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.CenterVertically),
                            ) {
                                PlazaSpinner(size = 24.dp, strokeWidth = 2.5.dp)
                                Text(
                                    text = stringResource(Res.string.duo_hot_loading),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        is HotDrawerUiState.Error -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clickable(onClick = onRefresh)
                                    .padding(Spacing.xl)
                                    .navigationBarsPadding(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = stringResource(Res.string.duo_hot_error),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }

                        is HotDrawerUiState.Loaded -> {
                            if (current.items.isEmpty()) {
                                Box(
                                    modifier = Modifier.fillMaxSize().padding(Spacing.xl).navigationBarsPadding(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = stringResource(Res.string.duo_hot_empty),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            } else {
                                LazyColumn(
                                    state = listState,
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(horizontal = Spacing.md, vertical = Spacing.sm),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (current.partialFailure) {
                                        item(key = "__partial_banner__") {
                                            InlineBanner(
                                                text = stringResource(Res.string.duo_hot_partial_banner),
                                                icon = Icons.Default.Warning,
                                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    items(
                                        items = current.items,
                                        key = { it.summary.postId },
                                    ) { item ->
                                        HotThreadRow(
                                            item = item,
                                            onClick = { onOpenPost(item.summary) },
                                            eink = eink,
                                            darkTheme = darkTheme,
                                        )
                                    }
                                    item(key = "__capsule_spacer__") {
                                        Spacer(modifier = Modifier.navigationBarsPadding().height(CAPSULE_LIST_CLEARANCE))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            LiquidGlassBottomCapsule(
                items = tabLabels,
                selectedIndex = selectedTab,
                onSelect = onSelectTab,
                eink = eink,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 12.dp)
                    .graphicsLayer {
                        val p = progressProvider()
                        translationY = (1f - p) * slideDistancePx
                        alpha = p
                    },
            )
        }
    }
}

@Composable
private fun HotThreadRow(
    item: DuoHotItem,
    onClick: () -> Unit,
    eink: Boolean,
    darkTheme: Boolean,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val rankBg = when {
        eink -> MaterialTheme.colorScheme.secondaryContainer
        item.rank == 1 -> Color(0xFFE53935)
        item.rank == 2 -> Color(0xFFFB8C00)
        item.rank == 3 -> Color(0xFFFDD835)
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val rankFg = when {
        eink -> MaterialTheme.colorScheme.onSecondaryContainer
        item.rank == 1 || item.rank == 2 -> Color.White
        item.rank == 3 -> Color(0xFF2B2100)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val ageLabel = formatAgeLabel(item.ageHours)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .liquidPressScale(pressed = pressed, pressedScale = 0.97f, eink = eink)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = if (darkTheme) 0.72f else 0.85f))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = Spacing.sm, vertical = Spacing.sm),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Box(
            modifier = Modifier
                .widthIn(min = 30.dp)
                .heightIn(min = 22.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(rankBg)
                .padding(horizontal = 5.dp, vertical = 2.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(Res.string.duo_hot_rank_label, item.rank),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = rankFg,
                maxLines = 1,
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = item.summary.title,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                item.summary.categoryTitle?.takeIf { it.isNotBlank() }?.let { category ->
                    TonalTag(
                        text = category,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                Text(
                    text = stringResource(Res.string.duo_hot_meta_replies, item.summary.commentCount ?: 0),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                item.summary.viewCount?.let { views ->
                    Text(
                        text = stringResource(Res.string.duo_hot_meta_views, views),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (ageLabel != null) {
                    Text(
                        text = ageLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
            Text(
                text = stringResource(Res.string.duo_hot_score_label, formatOneDecimal(item.score)),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
            )
        }
    }
}

@Composable
private fun formatAgeLabel(ageHours: Double?): String? {
    val hours = ageHours ?: return null
    return when {
        hours < 1.0 / 60.0 -> stringResource(Res.string.duo_hot_age_just_now)
        hours < 1.0 -> stringResource(Res.string.duo_hot_age_minutes, (hours * 60.0).roundToInt().coerceAtLeast(1))
        hours < 24.0 -> stringResource(Res.string.duo_hot_age_hours, hours.roundToInt().coerceAtLeast(1))
        else -> stringResource(Res.string.duo_hot_age_days, (hours / 24.0).roundToInt().coerceAtLeast(1))
    }
}

private fun formatOneDecimal(value: Double): String {
    val scaled = (value * 10.0).roundToLong()
    val signStr = if (scaled < 0L) "-" else ""
    val absScaled = abs(scaled)
    return "$signStr${absScaled / 10L}.${absScaled % 10L}"
}

private class DrawerBlurCache {
    private var cachedDensity: Float = -1f
    private val effects = arrayOfNulls<BlurEffect>(MAX_FEED_BLUR_DP + 1)

    fun effectFor(
        blurDp: Int,
        density: Float,
    ): BlurEffect? {
        val clamped = blurDp.coerceIn(0, MAX_FEED_BLUR_DP)
        val px = clamped * density
        if (clamped <= 0 || px < 1f) return null
        if (cachedDensity != density) {
            cachedDensity = density
            effects.fill(null)
        }
        return effects[clamped] ?: BlurEffect(px, px, TileMode.Clamp).also { effects[clamped] = it }
    }
}

private val MAX_DRAWER_WIDTH = 340.dp
private val EDGE_EXCLUSION = 28.dp
private val FLING_VELOCITY_THRESHOLD = 600.dp
private val CAPSULE_SLIDE_DISTANCE = 96.dp
private val CAPSULE_LIST_CLEARANCE = 88.dp
private const val MAX_FEED_BLUR_DP = 16
private const val HORIZONTAL_CLAIM_RATIO = 1.4f
private const val VERTICAL_BIAS = 1.2f
