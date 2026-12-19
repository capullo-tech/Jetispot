package bruhcollective.itaysonlab.jetispot.ui.screens.nowplaying.fullscreen

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bruhcollective.itaysonlab.jetispot.core.lyrics.SpLyricsController
import bruhcollective.itaysonlab.jetispot.ui.screens.nowplaying.NowPlayingViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.abs

private enum class LyricLineState {
    Active,
    Past,
    Upcoming,
    Unsynced,
}

@Composable
fun NowPlayingLyricsComposition(
    modifier: Modifier,
    viewModel: NowPlayingViewModel,
    lyricsOpened: Boolean,
    rvStateProgress: () -> Float,
    backgroundColor: Color
) {
    val lyricsController = viewModel.spLyricsController
    val isUnavailable = lyricsController.currentLyricsState == SpLyricsController.LyricsState.Unavailable
    val isVisible by remember { derivedStateOf { rvStateProgress() > 0.001f } }

    Box(modifier) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val progress = rvStateProgress()
            val backdropAlpha = if (progress == 0f && isUnavailable) 0.12f else 0.2f

            val offset = Offset(
                x = lerp(viewModel.lyricsCardParams.first.x, 0f, progress),
                y = lerp(viewModel.lyricsCardParams.first.y, 0f, progress),
            )

            val size = Size(
                width = lerp(
                    viewModel.lyricsCardParams.second.width.toFloat(),
                    size.width,
                    progress
                ),
                height = lerp(
                    viewModel.lyricsCardParams.second.height.toFloat(),
                    size.height,
                    progress
                ),
            )

            val radius = androidx.compose.ui.unit.lerp(12.dp, 0.dp, progress).toPx()

            drawRoundRect(
                color = backgroundColor.copy(alpha = backdropAlpha),
                topLeft = offset,
                size = size,
                cornerRadius = CornerRadius(radius, radius)
            )
        }

        if (isVisible) {
            NowPlayingLyricsContent(
                viewModel = viewModel,
                lyricsOpened = lyricsOpened,
                rvStateProgress = rvStateProgress,
            )
        }
    }
}

@Composable
private fun NowPlayingLyricsContent(
    viewModel: NowPlayingViewModel,
    lyricsOpened: Boolean,
    rvStateProgress: () -> Float,
) {
    val lyricsController = viewModel.spLyricsController
    val lines = lyricsController.currentLyricsLines
    val isSynced = lyricsController.currentLyricsSynced

    val displayLines = remember(lines) {
        lines.dropLastWhile { it.words.isBlank() }
    }

    val pendingSeekIndexState = remember(displayLines) { mutableStateOf<Int?>(null) }
    val activeIndexState = remember(displayLines, isSynced, lyricsController) {
        derivedStateOf {
            if (!isSynced) {
                -1
            } else {
                pendingSeekIndexState.value ?: lyricsController.currentSongLineIndex
            }
        }
    }

    LaunchedEffect(displayLines, isSynced, lyricsController) {
        snapshotFlow { pendingSeekIndexState.value to lyricsController.currentSongLineIndex }
            .distinctUntilChanged()
            .collectLatest { (target, actual) ->
                if (target == null) return@collectLatest
                if (actual == target) {
                    pendingSeekIndexState.value = null
                    return@collectLatest
                }
                delay(1200L)
                if (pendingSeekIndexState.value == target) {
                    pendingSeekIndexState.value = null
                }
            }
    }

    val initialIndex = remember(displayLines, isSynced) {
        if (isSynced && displayLines.isNotEmpty()) {
            lyricsController.currentSongLineIndex.coerceIn(0, displayLines.lastIndex)
        } else {
            0
        }
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)

    var isUserDragging by remember { mutableStateOf(false) }
    var isAutoScrollPaused by remember(displayLines) { mutableStateOf(false) }
    var hasInitializedForCurrentLines by remember(displayLines) { mutableStateOf(false) }

    LaunchedEffect(listState) {
        var dragStartPosition: Pair<Int, Int>? = null
        listState.interactionSource.interactions.collect { interaction ->
            when (interaction) {
                is DragInteraction.Start -> {
                    isUserDragging = true
                    dragStartPosition = listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset
                }
                is DragInteraction.Stop,
                is DragInteraction.Cancel -> {
                    val moved = dragStartPosition != null &&
                        dragStartPosition != (listState.firstVisibleItemIndex to listState.firstVisibleItemScrollOffset)
                    isUserDragging = false
                    dragStartPosition = null
                    if (moved) {
                        isAutoScrollPaused = true
                        pendingSeekIndexState.value = null
                    }
                }
            }
        }
    }

    LaunchedEffect(isAutoScrollPaused, isUserDragging, listState.isScrollInProgress) {
        if (isAutoScrollPaused && !isUserDragging && !listState.isScrollInProgress) {
            delay(4500L)
            isAutoScrollPaused = false
        }
    }

    LaunchedEffect(displayLines, lyricsOpened, isSynced) {
        if (lyricsOpened && isSynced && displayLines.isNotEmpty()) {
            isAutoScrollPaused = false
            val target = activeIndexState.value.coerceIn(0, displayLines.lastIndex)
            listState.scrollToItem(index = target, scrollOffset = 0)
            hasInitializedForCurrentLines = true
        }
    }

    LaunchedEffect(displayLines, isSynced, lyricsOpened) {
        if (!lyricsOpened || !isSynced || displayLines.isEmpty()) return@LaunchedEffect

        snapshotFlow {
            val paused = isUserDragging || isAutoScrollPaused
            val idx = activeIndexState.value
            val target = if (idx < 0) 0 else idx.coerceAtMost(displayLines.lastIndex)
            paused to target
        }
            .distinctUntilChanged()
            .collectLatest { (paused, targetScrollIndex) ->
                if (paused || targetScrollIndex !in displayLines.indices) return@collectLatest
                if (!hasInitializedForCurrentLines) {
                    listState.scrollToItem(index = targetScrollIndex, scrollOffset = 0)
                    hasInitializedForCurrentLines = true
                    return@collectLatest
                }

                val visibleItem = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetScrollIndex }
                if (visibleItem != null) {
                    val delta = visibleItem.offset.toFloat()
                    if (abs(delta) > 2f) {
                        listState.animateScrollBy(
                            value = delta,
                            animationSpec = tween(
                                durationMillis = 480,
                                easing = FastOutSlowInEasing,
                            ),
                        )
                    }
                } else {
                    listState.animateScrollToItem(index = targetScrollIndex, scrollOffset = 0)
                }
            }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                val progress = rvStateProgress()
                alpha = progress
                translationY = 40.dp.toPx() * (1f - progress)
            }
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(top = 56.dp)
    ) {
        val density = LocalDensity.current
        val viewportHeightPx = constraints.maxHeight.toFloat()
        val topFadePx = remember(density) { with(density) { 88.dp.toPx() } }
        val bottomFadePx = remember(density) { with(density) { 104.dp.toPx() } }
        val edgeInsetPx = remember(density) { with(density) { 32.dp.toPx() } }

        val topPadding = if (isSynced) (maxHeight * 0.26f).coerceIn(96.dp, 220.dp) else 20.dp
        val bottomPadding = if (isSynced) (maxHeight * 0.62f).coerceAtLeast(240.dp) else 48.dp
        val lineColor = oppositeColorOfSystem(alpha = 1f)
        val baseStyle = LocalTextStyle.current
        val lyricTextStyle = remember(baseStyle) {
            baseStyle.copy(
                fontSize = 26.sp,
                lineHeight = 35.sp,
                letterSpacing = (-0.2).sp,
                fontWeight = FontWeight.Bold,
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = topPadding,
                bottom = bottomPadding,
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(
                items = displayLines,
                key = { index, line -> "${index}_${line.startTimeMs}" },
            ) { index, line ->
                val isInstrumental = line.words.isBlank()
                val displayText = if (isInstrumental) "\uD83C\uDFB5" else line.words
                val clickable = isSynced && !isInstrumental
                val onLineClick = remember(index, viewModel) {
                    {
                        pendingSeekIndexState.value = index
                        isAutoScrollPaused = false
                        viewModel.seekToLyricLineByIndex(index)
                    }
                }

                LyricLine(
                    index = index,
                    text = displayText,
                    isSynced = isSynced,
                    activeIndexState = activeIndexState,
                    textColor = lineColor,
                    textStyle = lyricTextStyle,
                    viewportHeightPx = viewportHeightPx,
                    topFadePx = topFadePx,
                    bottomFadePx = bottomFadePx,
                    edgeInsetPx = edgeInsetPx,
                    clickable = clickable,
                    onClick = onLineClick,
                )
            }
        }

        val offFocusThresholdPx = remember(density) { with(density) { 80.dp.toPx() } }
        val showSyncPill by remember(isSynced, displayLines, offFocusThresholdPx) {
            derivedStateOf {
                if (!isSynced || !isAutoScrollPaused) return@derivedStateOf false
                val idx = activeIndexState.value
                if (idx !in displayLines.indices) return@derivedStateOf false
                val visible = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == idx }
                visible == null || abs(visible.offset.toFloat()) > offFocusThresholdPx
            }
        }

        AnimatedVisibility(
            visible = showSyncPill,
            enter = fadeIn(tween(200)) + slideInVertically(tween(220)) { it / 2 },
            exit = fadeOut(tween(180)) + slideOutVertically(tween(200)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 16.dp),
        ) {
            Surface(
                onClick = { isAutoScrollPaused = false },
                shape = RoundedCornerShape(50),
                color = oppositeColorOfSystem(alpha = 0.85f),
                contentColor = systemThemeColor(alpha = 1f),
                shadowElevation = 4.dp,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MyLocation,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Sync",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun LyricLine(
    index: Int,
    text: String,
    isSynced: Boolean,
    activeIndexState: State<Int>,
    textColor: Color,
    textStyle: TextStyle,
    viewportHeightPx: Float,
    topFadePx: Float,
    bottomFadePx: Float,
    edgeInsetPx: Float,
    clickable: Boolean,
    onClick: () -> Unit,
) {
    val lineState by remember(index, isSynced, activeIndexState) {
        derivedStateOf {
            if (!isSynced) {
                LyricLineState.Unsynced
            } else {
                val active = activeIndexState.value
                when {
                    index == active -> LyricLineState.Active
                    active >= 0 && index < active -> LyricLineState.Past
                    else -> LyricLineState.Upcoming
                }
            }
        }
    }

    val targetAlpha = when (lineState) {
        LyricLineState.Active -> 1f
        LyricLineState.Upcoming -> 0.46f
        LyricLineState.Past -> 0.26f
        LyricLineState.Unsynced -> 0.92f
    }

    val animatedAlphaState = animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
        label = "lyricAlpha",
    )

    val edgeAlphaState = remember { mutableFloatStateOf(1f) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .onPlaced { coords ->
                if (viewportHeightPx > 0f) {
                    val top = coords.positionInParent().y
                    val height = coords.size.height.toFloat()
                    val inset = (height * 0.35f).coerceAtMost(edgeInsetPx)
                    val topFactor = ((top + inset) / topFadePx).coerceIn(0f, 1f)
                    val bottomFactor = ((viewportHeightPx - (top + height - inset)) / bottomFadePx).coerceIn(0f, 1f)
                    val edge = topFactor * bottomFactor
                    val smoothed = edge * edge * (3f - 2f * edge)
                    if (abs(smoothed - edgeAlphaState.floatValue) > 0.005f) {
                        edgeAlphaState.floatValue = smoothed
                    }
                }
            }
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = clickable, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        BasicText(
            text = text,
            style = textStyle,
            color = {
                textColor.copy(alpha = (animatedAlphaState.value * edgeAlphaState.floatValue).coerceIn(0f, 1f))
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun lerp(a: Float, b: Float, to: Float): Float {
    return a + to * (b - a)
}
