package bruhcollective.itaysonlab.jetispot.ui.screens.nowplaying

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import bruhcollective.itaysonlab.jetispot.ui.ext.compositeSurfaceElevation
import bruhcollective.itaysonlab.jetispot.ui.screens.nowplaying.fullscreen.NowPlayingFullscreenComposition
import kotlinx.coroutines.launch

private val uniformSheetShape = RoundedCornerShape(16.dp)

@Composable
fun NowPlayingScreen(
    sheetState: NowPlayingSheetState,
    queueOpened: Boolean,
    setQueueOpened: (Boolean) -> Unit,
    lyricsOpened: Boolean,
    setLyricsOpened: (Boolean) -> Unit,
    hideProgressOverlay: Boolean = false,
    viewModel: NowPlayingViewModel = hiltViewModel(),
) {
    val scope = rememberCoroutineScope()
    val isFullscreenActive = sheetState.isFullscreenActive

    LaunchedEffect(isFullscreenActive) {
        viewModel.setFullscreenVisible(isFullscreenActive)
    }

    DisposableEffect(viewModel) {
        onDispose {
            viewModel.setFullscreenVisible(false)
        }
    }

    Layout(
        modifier = Modifier.fillMaxSize(),
        content = {
            if (isFullscreenActive) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .layoutId("fullscreen")
                ) {
                    NowPlayingFullscreenComposition(
                        queueOpened = queueOpened,
                        setQueueOpened = setQueueOpened,
                        lyricsOpened = lyricsOpened,
                        setLyricsOpened = setLyricsOpened,
                        sheetState = sheetState,
                        viewModel = viewModel,
                    )
                }
            }

            if (!sheetState.isExpanded) {
                NowPlayingMiniplayer(
                    viewModel = viewModel,
                    useNativeProgressOverlay = !isFullscreenActive && !hideProgressOverlay,
                    overlayTopOffsetPx = sheetState.collapsedOffsetPx,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(72.dp)
                        .layoutId("miniplayer")
                        .then(
                            if (isFullscreenActive) {
                                Modifier.graphicsLayer {
                                    alpha = (1f - sheetState.progress() * 2f).coerceIn(0f, 1f)
                                }
                            } else {
                                Modifier
                            }
                        )
                        .clickable { scope.launch { sheetState.expand() } },
                )
            }
        }
    ) { measurables, constraints ->
        val showFullscreen = sheetState.isFullscreenActive
        val fullscreenPlaceable = if (showFullscreen) {
            measurables.firstOrNull { it.layoutId == "fullscreen" }?.measure(constraints)
        } else {
            null
        }
        val miniConstraints = constraints.copy(minHeight = 0)
        val miniPlaceable = measurables
            .firstOrNull { it.layoutId == "miniplayer" }
            ?.measure(miniConstraints)

        layout(constraints.maxWidth, constraints.maxHeight) {
            fullscreenPlaceable?.placeRelative(0, 0)
            miniPlaceable?.placeRelative(0, 0)
        }
    }
}
