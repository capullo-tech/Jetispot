package bruhcollective.itaysonlab.jetispot.ui.screens.nowplaying

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bruhcollective.itaysonlab.jetispot.R
import bruhcollective.itaysonlab.jetispot.core.SpPlayerServiceManager
import bruhcollective.itaysonlab.jetispot.ui.shared.MarqueeText
import bruhcollective.itaysonlab.jetispot.ui.shared.PlayPauseButton
import bruhcollective.itaysonlab.jetispot.ui.shared.PreviewableAsyncImage
import bruhcollective.itaysonlab.jetispot.ui.shared.PreviewableSyncImage

@Composable
fun NowPlayingMiniplayer(
    viewModel: NowPlayingViewModel,
    modifier: Modifier,
    visible: Boolean,
    bsOffset: Float,
) {
    AnimatedVisibility(visible = visible, enter = fadeIn(), exit = fadeOut()) {
        Surface(tonalElevation = 8.dp, modifier = modifier) {
            Box(Modifier.fillMaxSize()) {
                LinearProgressIndicator(
                    progress = { viewModel.currentPosition.value.progressRange },
                    color = MaterialTheme.colorScheme.primary,
                    gapSize = 0.dp,
                    strokeCap = StrokeCap.Butt,
                    drawStopIndicator = {},
                    modifier = Modifier
                        .height(2.dp)
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                )
                Row(
                    Modifier
                        .fillMaxHeight()
                        .padding(horizontal = 16.dp)
                ) {
                    val artworkModifier = Modifier
                        .size(48.dp)
                        .align(Alignment.CenterVertically)
                        .clip(RoundedCornerShape(8.dp))
                    val artworkBitmap = viewModel.currentTrack.value.artworkCompose
                    val artworkUri = viewModel.currentTrack.value.artworkUri
                    if (artworkBitmap != null) {
                        PreviewableSyncImage(
                            artworkBitmap,
                            placeholderType = "track",
                            modifier = artworkModifier
                        )
                    } else if (!artworkUri.isNullOrEmpty()) {
                        PreviewableAsyncImage(
                            imageUrl = artworkUri,
                            placeholderType = "track",
                            size = 48.dp,
                            modifier = artworkModifier
                        )
                    } else {
                        PreviewableSyncImage(
                            null,
                            placeholderType = "track",
                            modifier = artworkModifier
                        )
                    }

                    Column(
                        Modifier
                            .weight(2f)
                            .padding(horizontal = 14.dp)
                            .align(Alignment.CenterVertically),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        MarqueeText(
                            if (viewModel.currentTrack.value.title == "Unknown Title") stringResource(
                                id = R.string.unknown_title
                            ) else viewModel.currentTrack.value.title,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )

                        MarqueeText(
                            if (viewModel.currentTrack.value.artist == "Unknown Artist") stringResource(
                                id = R.string.unknown_artist
                            ) else viewModel.currentTrack.value.artist,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontSize = 12.sp,
                        )
                    }

                    Surface(
                        modifier = Modifier
                            .width(64.dp)
                            .fillMaxHeight()
                            .padding(vertical = 12.dp),
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(0.1f),
                        shape = CircleShape
                    ) {
                        PlayPauseButton(
                            viewModel.currentState.value == SpPlayerServiceManager.PlaybackState.Playing,
                            MaterialTheme.colorScheme.onSecondaryContainer.copy(0.85f),
                            Modifier
                                .width(56.dp)
                                .align(Alignment.CenterVertically)
                                .clickable { viewModel.togglePlayPause() }
                        )
                    }
                }
            }
        }
    }
}