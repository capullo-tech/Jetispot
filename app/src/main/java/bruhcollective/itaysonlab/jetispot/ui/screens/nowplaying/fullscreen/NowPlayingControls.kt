package bruhcollective.itaysonlab.jetispot.ui.screens.nowplaying.fullscreen

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.BottomSheetState
import androidx.compose.material.ExperimentalMaterialApi
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.ripple.rememberRipple
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bruhcollective.itaysonlab.jetispot.core.SpPlayerServiceManager
import bruhcollective.itaysonlab.jetispot.core.util.SpUtils
import bruhcollective.itaysonlab.jetispot.ui.screens.nowplaying.NowPlayingViewModel
import bruhcollective.itaysonlab.jetispot.ui.shared.*
import com.spotify.metadata.Metadata
import kotlinx.coroutines.CoroutineScope

@OptIn(ExperimentalMaterialApi::class)
@Composable
fun NowPlayingControls(
    scope: CoroutineScope,
    queueOpened: Boolean,
    setQueueOpened: (Boolean) -> Unit,
    lyricsOpened: Boolean,
    setLyricsOpened: (Boolean) -> Unit,
    bottomSheetState: BottomSheetState,
    viewModel: NowPlayingViewModel,
    isVisible: Boolean,
    modifier: Modifier
) {
    Column(modifier, verticalArrangement = Arrangement.Bottom) {
        ControlsArtwork(viewModel)
        Spacer(Modifier.height(16.dp))
        ControlsHeader(scope, bottomSheetState, viewModel)
        Spacer(Modifier.height(16.dp))
        ControlsMainButtons(viewModel, queueOpened, setQueueOpened)
        Spacer(Modifier.height(12.dp))
        ControlsSeekbar(viewModel, isVisible)
        Spacer(Modifier.height(12.dp))
        NowPlayingLyricsContainer(viewModel, lyricsOpened, setLyricsOpened)
    }
}

@Composable
private fun ControlsArtwork(
    viewModel: NowPlayingViewModel,
) {
    val imageUrl = remember(viewModel.currentTrack.value, viewModel.currentQueue.value, viewModel.currentQueuePosition.value) {
        viewModel.currentQueue.value.getOrNull(viewModel.currentQueuePosition.value)?.let { track ->
            SpUtils.getImageUrl(track.album.coverGroup.imageList.find { it.size == Metadata.Image.Size.LARGE }?.fileId)
        } ?: viewModel.currentTrack.value.artworkUri
    }
    val artworkBitmap = viewModel.currentTrack.value.artworkCompose

    ElevatedCard(modifier = Modifier
        .padding(horizontal = 14.dp)
        .clip(RoundedCornerShape(12.dp))) {
        if (!imageUrl.isNullOrEmpty()) {
            PreviewableAsyncImage(
                imageUrl = imageUrl,
                placeholderType = "track",
                modifier = Modifier.size(128.dp)
            )
        } else {
            PreviewableSyncImage(
                imageBitmap = artworkBitmap,
                placeholderType = "track",
                modifier = Modifier.size(128.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterialApi::class)
@Composable
private fun ControlsHeader(
    scope: CoroutineScope,
    bottomSheetState: BottomSheetState,
    viewModel: NowPlayingViewModel,
) {
    MarqueeText(
        text = viewModel.currentTrack.value.title,
        modifier = Modifier
            .padding(horizontal = 14.dp)
            .navClickable(
                enableRipple = false
            ) { navController ->
                viewModel.navigateToSource(scope, bottomSheetState, navController)
            },
        fontSize = 24.sp,
        fontWeight = FontWeight.Bold,
        color = oppositeColorOfSystem(1f)
    )
    
    Spacer(Modifier.height(2.dp))

    MarqueeText(text = viewModel.currentTrack.value.artist,
        modifier = Modifier
            .alpha(0.7f)
            .padding(horizontal = 14.dp)
            .navClickable(
                enableRipple = false
            ) { navController ->
                viewModel.navigateToArtist(scope, bottomSheetState, navController)
            },
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        fontSize = 16.sp,
        color = oppositeColorOfSystem(0.75f)
    )
}

@Composable
private fun ControlsSeekbar(
    viewModel: NowPlayingViewModel,
    isVisible: Boolean,
) {
    var isSeekbarDragging by remember { mutableStateOf(false) }
    var seekbarDraggingProgress by remember { mutableStateOf(0f) }

    val durationMs = viewModel.currentTrack.value.duration
    val progress = if (isVisible) viewModel.currentPosition.value else null
    val progressRange = progress?.progressRange ?: 0f
    val progressMs = progress?.progressMilliseconds ?: 0L

    val elapsedSeconds = if (isSeekbarDragging) {
        (seekbarDraggingProgress * durationMs).toLong() / 1000L
    } else {
        progressMs / 1000L
    }

    val elapsedTime = remember(elapsedSeconds) {
        DateUtils.formatElapsedTime(elapsedSeconds)
    }

    val totalTime = remember(durationMs) {
        DateUtils.formatElapsedTime(durationMs / 1000L)
    }

    Slider(value = if (isSeekbarDragging) seekbarDraggingProgress else progressRange, colors = SliderDefaults.colors(
        thumbColor = oppositeColorOfSystem(alpha = 1f),
        activeTrackColor = oppositeColorOfSystem(alpha = 0.7f),
        inactiveTrackColor = oppositeColorOfSystem(alpha = 0.35f)
    ), onValueChange = {
        isSeekbarDragging = true
        seekbarDraggingProgress = it
    }, onValueChangeFinished = {
        isSeekbarDragging = false
        viewModel.seekTo((seekbarDraggingProgress * durationMs).toLong())
    }, modifier = Modifier.padding(horizontal = 8.dp))

    Row(
        Modifier
            .padding(horizontal = 14.dp)
            .offset(y = (-6).dp)
    ) {
        Text(
            text = elapsedTime,
            modifier = Modifier.alpha(0.7f),
            fontSize = 12.sp
        )
        Spacer(modifier = Modifier.weight(1f))
        Text(
            text = totalTime,
            fontSize = 12.sp,
            modifier = Modifier.alpha(0.7f)
        )
    }
}

@Composable
private fun ControlsMainButtons(
    viewModel: NowPlayingViewModel,
    queueOpened: Boolean,
    setQueueOpened: (Boolean) -> Unit,
) {
    val trackId = viewModel.currentTrack.value.id
    LaunchedEffect(trackId) {
        viewModel.observeLikedState(trackId)
    }

    val isLiked = viewModel.isCurrentTrackLiked.value
    val isShuffling = viewModel.shuffleEnabled.value
    val repeatMode = viewModel.repeatMode.value

    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(color = oppositeColorOfSystem(if (!isSystemInDarkTheme()) 0.75f else 1f), modifier = Modifier
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(color = systemThemeColor(alpha = 1f))
            ) {
                viewModel.togglePlayPause()
            }) {
            PlayPauseButton(
                isPlaying = viewModel.currentState.value == SpPlayerServiceManager.PlaybackState.Playing,
                color = systemThemeColor(1f),
                modifier = Modifier
                    .size(42.dp)
                    .align(Alignment.CenterVertically)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        IconButton(
            onClick = { viewModel.skipPrevious() },
            modifier = Modifier
                .clip(CircleShape)
                .size(40.dp),
            colors = IconButtonDefaults.iconButtonColors(containerColor = oppositeColorOfSystem(0.2f), contentColor = oppositeColorOfSystem(1f))
        ) {
            Icon(imageVector = Icons.Rounded.SkipPrevious, contentDescription = null)
        }

        Spacer(modifier = Modifier.width(12.dp))

        IconButton(
            onClick = { viewModel.skipNext() },
            modifier = Modifier
                .clip(CircleShape)
                .size(40.dp),
            colors = IconButtonDefaults.iconButtonColors(containerColor = oppositeColorOfSystem(0.2f), contentColor = oppositeColorOfSystem(1f))
        ) {
            Icon(imageVector = Icons.Rounded.SkipNext, contentDescription = null)
        }

        Spacer(modifier = Modifier.weight(1f))

        IconButton(
            onClick = { viewModel.toggleShuffle() },
            modifier = Modifier
                .clip(CircleShape)
                .size(36.dp),
            colors = IconButtonDefaults.iconButtonColors(
                containerColor = if (isShuffling) oppositeColorOfSystem(0.25f) else Color.Transparent,
                contentColor = oppositeColorOfSystem(if (isShuffling) 1f else 0.65f),
            )
        ) {
            Icon(imageVector = Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(20.dp))
        }

        Spacer(modifier = Modifier.width(4.dp))

        IconButton(
            onClick = { viewModel.cycleRepeatMode() },
            modifier = Modifier
                .clip(CircleShape)
                .size(36.dp),
            colors = IconButtonDefaults.iconButtonColors(
                containerColor = if (repeatMode != SpPlayerServiceManager.RepeatMode.None) oppositeColorOfSystem(0.25f) else Color.Transparent,
                contentColor = oppositeColorOfSystem(if (repeatMode != SpPlayerServiceManager.RepeatMode.None) 1f else 0.65f),
            )
        ) {
            Icon(
                imageVector = if (repeatMode == SpPlayerServiceManager.RepeatMode.Track) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        }

        Spacer(modifier = Modifier.width(4.dp))

        IconButton(
            onClick = { viewModel.toggleCurrentTrackLiked() },
            modifier = Modifier
                .clip(CircleShape)
                .size(38.dp),
            colors = IconButtonDefaults.iconButtonColors(
                containerColor = oppositeColorOfSystem(0.2f),
                contentColor = oppositeColorOfSystem(1f),
            )
        ) {
            Icon(
                imageVector = if (isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        }

        Spacer(modifier = Modifier.width(6.dp))

        IconButton(
            onClick = { setQueueOpened(!queueOpened) },
            modifier = Modifier
                .clip(CircleShape)
                .size(38.dp)
                .onGloballyPositioned { coords ->
                    viewModel.queueButtonParams = coords.positionInRoot()
                },
            colors = IconButtonDefaults.iconButtonColors(containerColor = Color.Transparent, contentColor = oppositeColorOfSystem(1f))
        ) {
            Icon(imageVector = Icons.Rounded.QueueMusic, contentDescription = null)
        }
    }
}

