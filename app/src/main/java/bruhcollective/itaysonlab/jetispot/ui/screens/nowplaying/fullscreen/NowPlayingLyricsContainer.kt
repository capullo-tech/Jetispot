package bruhcollective.itaysonlab.jetispot.ui.screens.nowplaying.fullscreen

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bruhcollective.itaysonlab.jetispot.core.lyrics.SpLyricsController
import bruhcollective.itaysonlab.jetispot.ui.screens.nowplaying.NowPlayingViewModel

@Composable
fun NowPlayingLyricsContainer(
    viewModel: NowPlayingViewModel,
    lyricsOpened: Boolean,
    setLyricsOpened: (Boolean) -> Unit,
) {
    val lyricsController = viewModel.spLyricsController
    NowPlayingLyricsContainer(
        lyricsState = lyricsController.currentLyricsState,
        currentLine = { lyricsController.currentSongLine },
        lyricsOpened = lyricsOpened,
        setLyricsOpened = setLyricsOpened,
        backgroundColor = viewModel.currentBgColor.value,
        onLyricsCardPositioned = { viewModel.lyricsCardParams = it },
    )
}

@Composable
fun NowPlayingLyricsContainer(
    lyricsState: SpLyricsController.LyricsState,
    currentLine: () -> String,
    lyricsOpened: Boolean,
    setLyricsOpened: (Boolean) -> Unit,
    backgroundColor: Color,
    onLyricsCardPositioned: (Pair<Offset, IntSize>) -> Unit,
) {
    val isReady = lyricsState == SpLyricsController.LyricsState.Ready
    val contentAlpha = when (lyricsState) {
        SpLyricsController.LyricsState.Ready -> 1f
        SpLyricsController.LyricsState.Loading -> 0.6f
        SpLyricsController.LyricsState.Unavailable -> 0.45f
    }
    val previewText = when (lyricsState) {
        SpLyricsController.LyricsState.Ready -> currentLine().ifBlank { "\uD83C\uDFB5" }
        SpLyricsController.LyricsState.Loading -> "Loading lyrics…"
        SpLyricsController.LyricsState.Unavailable -> "No lyrics available"
    }

    val backdropAlpha = if (lyricsState == SpLyricsController.LyricsState.Unavailable) 0.12f else 0.2f
    val backdropColor = if (backgroundColor == Color.Transparent) {
        oppositeColorOfSystem(alpha = backdropAlpha)
    } else {
        backgroundColor.copy(alpha = backdropAlpha)
    }

    val lyricsCoordsHolder = androidx.compose.runtime.remember {
        arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1)
    }

    Column(
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(backdropColor)
            .clickable(enabled = isReady) {
                lyricsCoordsHolder[0]?.takeIf { it.isAttached }?.let { coords ->
                    onLyricsCardPositioned(coords.positionInWindow() to coords.size)
                }
                setLyricsOpened(!lyricsOpened)
            }
            .onGloballyPositioned { coords ->
                lyricsCoordsHolder[0] = coords
            }
            .fillMaxWidth()
            .padding(16.dp)
            .alpha(contentAlpha)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.Lyrics,
                contentDescription = null,
                tint = oppositeColorOfSystem(alpha = 0.7f),
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Lyrics",
                color = oppositeColorOfSystem(alpha = 0.7f),
                letterSpacing = 2.sp,
                fontSize = 13.sp
            )
            Spacer(modifier = Modifier.weight(1f))
            if (isReady) {
                Icon(
                    Icons.Rounded.Fullscreen,
                    contentDescription = null,
                    tint = oppositeColorOfSystem(alpha = 0.7f),
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = previewText,
            color = oppositeColorOfSystem(alpha = if (isReady) 1f else 0.75f),
            fontSize = 18.sp,
            lineHeight = 24.sp,
            fontWeight = if (isReady) FontWeight.SemiBold else FontWeight.Medium,
            minLines = 2,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}