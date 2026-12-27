package bruhcollective.itaysonlab.jetispot.ui.screens.nowplaying.fullscreen

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import bruhcollective.itaysonlab.jetispot.core.lyrics.SpLyricsController
import bruhcollective.itaysonlab.jetispot.ui.ext.disableTouch
import bruhcollective.itaysonlab.jetispot.ui.screens.nowplaying.NowPlayingSheetState
import bruhcollective.itaysonlab.jetispot.ui.screens.nowplaying.NowPlayingViewModel
import kotlinx.coroutines.launch

@Composable
fun NowPlayingFullscreenComposition(
    queueOpened: Boolean,
    setQueueOpened: (Boolean) -> Unit,
    lyricsOpened: Boolean,
    setLyricsOpened: (Boolean) -> Unit,
    sheetState: NowPlayingSheetState,
    viewModel: NowPlayingViewModel,
) {
    val scope = rememberCoroutineScope()
    val lyricsState = viewModel.spLyricsController.currentLyricsState

    LaunchedEffect(lyricsState, lyricsOpened) {
        if (lyricsOpened && lyricsState == SpLyricsController.LyricsState.Unavailable) {
            setLyricsOpened(false)
        }
    }

    val queueProgress = animateFloatAsState(
        targetValue = if (queueOpened) 1f else 0f,
        animationSpec = spring(stiffness = 450f),
        label = "queueProgress",
    )

    val lyricsProgress = animateFloatAsState(
        targetValue = if (lyricsOpened) 1f else 0f,
        animationSpec = spring(stiffness = 450f),
        label = "lyricsProgress",
    )

    val anySuperProgress: () -> Float = remember(queueProgress, lyricsProgress) {
        {
            val q = queueProgress.value
            if (q > 0f) q else lyricsProgress.value
        }
    }

    val showControls by remember(anySuperProgress) {
        derivedStateOf { anySuperProgress() < 0.999f }
    }
    val showQueue by remember(queueProgress) {
        derivedStateOf { queueProgress.value > 0.001f }
    }
    val showLyrics by remember(lyricsProgress) {
        derivedStateOf { lyricsProgress.value > 0.001f }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        NowPlayingBackground(
            viewModel = viewModel,
            modifier = Modifier.fillMaxSize(),
        )

        NowPlayingHeader(
            stateTitle = stringResource(id = viewModel.getHeaderTitle()),
            onCloseClick = {
                if (lyricsOpened) {
                    setLyricsOpened(false)
                } else if (queueOpened) {
                    setQueueOpened(false)
                } else {
                    scope.launch { sheetState.collapse() }
                }
            },
            state = viewModel.getHeaderText(LocalContext.current),
            queueStateProgress = anySuperProgress,
            modifier = Modifier
                .statusBarsPadding()
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .graphicsLayer {
                    alpha = ((sheetState.progress() - 0.5f) * 2f).coerceIn(0f, 1f)
                },
        )

        if (showControls) {
            NowPlayingControls(
                scope = scope,
                viewModel = viewModel,
                sheetState = sheetState,
                queueOpened = queueOpened,
                setQueueOpened = setQueueOpened,
                lyricsOpened = lyricsOpened,
                setLyricsOpened = setLyricsOpened,
                isVisible = sheetState.isExpanded,
                modifier = Modifier
                    .disableTouch(disabled = queueOpened || lyricsOpened)
                    .align(Alignment.BottomStart)
                    .fillMaxHeight()
                    .padding(horizontal = 8.dp)
                    .padding(bottom = 24.dp)
                    .navigationBarsPadding()
                    .graphicsLayer {
                        val superProgress = anySuperProgress()
                        if (superProgress > 0f) {
                            alpha = 1f - superProgress
                            translationY = -48.dp.toPx() * superProgress
                        } else {
                            alpha = 1f
                            translationY = 0f
                        }
                    },
            )
        }

        if (showQueue) {
            NowPlayingQueue(
                viewModel = viewModel,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = 1f - lyricsProgress.value },
                rvStateProgress = { queueProgress.value },
            )
        }

        if (showLyrics) {
            NowPlayingLyricsComposition(
                viewModel = viewModel,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = 1f - queueProgress.value },
                lyricsOpened = lyricsOpened,
                rvStateProgress = { lyricsProgress.value },
                backgroundColor = viewModel.currentBgColor.value,
            )
        }
    }
}