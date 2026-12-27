package bruhcollective.itaysonlab.jetispot.ui.screens.nowplaying.fullscreen

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import bruhcollective.itaysonlab.jetispot.core.ext.imageUrl
import bruhcollective.itaysonlab.jetispot.ui.screens.nowplaying.NowPlayingViewModel
import bruhcollective.itaysonlab.jetispot.ui.shared.MediumText
import bruhcollective.itaysonlab.jetispot.ui.shared.PreviewableAsyncImage
import bruhcollective.itaysonlab.jetispot.ui.shared.Subtext

private val queueItemShape = RoundedCornerShape(12.dp)
private val queueThumbShape = RoundedCornerShape(6.dp)

@Composable
fun NowPlayingQueue(
    modifier: Modifier,
    viewModel: NowPlayingViewModel,
    rvStateProgress: () -> Float,
) {
    Box(modifier) {
        val color = oppositeColorOfSystem(alpha = 0.2f)

        Canvas(modifier = Modifier.fillMaxSize()) {
            val progress = rvStateProgress()
            val offsetPx = 4.dp.toPx()
            val sizePx = 40.dp.toPx()

            val offset = Offset(
                x = lerp(viewModel.queueButtonParams.x + offsetPx, 0f, progress),
                y = lerp(viewModel.queueButtonParams.y + offsetPx, 0f, progress),
            )

            val rectSize = Size(
                width = lerp(sizePx, size.width, progress),
                height = lerp(sizePx, size.height, progress),
            )

            val radius = lerp(36.dp, 0.dp, progress).toPx()

            drawRoundRect(
                color = color,
                topLeft = offset,
                size = rectSize,
                cornerRadius = CornerRadius(radius, radius)
            )
        }

        val listState = rememberLazyListState()
        val currentPos = viewModel.currentQueuePosition.value
        val queue = viewModel.currentQueue.value
        val readyToScroll by remember(rvStateProgress) {
            derivedStateOf { rvStateProgress() > 0.1f }
        }

        LaunchedEffect(readyToScroll, currentPos) {
            if (readyToScroll && currentPos in queue.indices) {
                listState.scrollToItem(currentPos)
            }
        }

        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val progress = rvStateProgress()
                    alpha = progress
                    translationY = 48.dp.toPx() * (1f - progress)
                }
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(top = 56.dp)
        ) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                itemsIndexed(
                    items = queue,
                    key = { index, item -> "${item.gid.hashCode()}_$index" },
                    contentType = { _, _ -> "queue_track" },
                ) { index, queueItem ->
                    QueueItem(
                        item = queueItem,
                        isCurrent = index == currentPos,
                        onClick = { viewModel.skipToQueueIndex(index) },
                    )
                }
            }
        }
    }
}

@Composable
private fun QueueItem(
    item: com.spotify.metadata.Metadata.Track,
    isCurrent: Boolean,
    onClick: () -> Unit,
) {
    val imageUrl = remember(item) { item.imageUrl }
    val artists = remember(item) { item.artistList.joinToString(", ") { it.name } }

    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp)
            .clip(queueItemShape)
            .background(if (isCurrent) oppositeColorOfSystem(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PreviewableAsyncImage(
            imageUrl = imageUrl,
            placeholderType = "track",
            size = 48.dp,
            modifier = Modifier
                .size(48.dp)
                .clip(queueThumbShape)
        )

        Column(
            Modifier
                .weight(1f)
                .padding(start = 16.dp, end = 8.dp)
        ) {
            MediumText(
                item.name,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                color = oppositeColorOfSystem(if (isCurrent) 1f else 0.9f),
            )
            Spacer(modifier = Modifier.height(4.dp))
            Subtext(artists, maxLines = 1)
        }

        if (isCurrent) {
            Icon(
                imageVector = Icons.Rounded.GraphicEq,
                contentDescription = null,
                tint = oppositeColorOfSystem(1f),
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

private fun lerp(a: Float, b: Float, to: Float): Float {
    return a + to * (b - a)
}