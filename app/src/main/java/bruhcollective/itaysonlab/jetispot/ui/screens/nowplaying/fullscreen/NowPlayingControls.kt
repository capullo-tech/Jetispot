package bruhcollective.itaysonlab.jetispot.ui.screens.nowplaying.fullscreen

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSliderState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bruhcollective.itaysonlab.jetispot.core.SpPlayerServiceManager
import bruhcollective.itaysonlab.jetispot.core.lyrics.SpLyricsController
import bruhcollective.itaysonlab.jetispot.core.util.SpUtils
import bruhcollective.itaysonlab.jetispot.ui.navigation.LocalNavigationController
import bruhcollective.itaysonlab.jetispot.ui.screens.nowplaying.NowPlayingSheetState
import bruhcollective.itaysonlab.jetispot.ui.screens.nowplaying.NowPlayingViewModel
import bruhcollective.itaysonlab.jetispot.ui.shared.MarqueeText
import bruhcollective.itaysonlab.jetispot.ui.shared.PlayPauseButton
import bruhcollective.itaysonlab.jetispot.ui.shared.PreviewableAsyncImage
import bruhcollective.itaysonlab.jetispot.ui.shared.PreviewableSyncImage
import com.spotify.metadata.Metadata
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun NowPlayingControls(
    scope: CoroutineScope,
    queueOpened: Boolean,
    setQueueOpened: (Boolean) -> Unit,
    lyricsOpened: Boolean,
    setLyricsOpened: (Boolean) -> Unit,
    sheetState: NowPlayingSheetState,
    viewModel: NowPlayingViewModel,
    isVisible: Boolean,
    modifier: Modifier
) {
    NowPlayingControls(
        modifier = modifier,
        artwork = { ControlsArtwork(viewModel) },
        header = { ControlsHeader(scope, sheetState, viewModel) },
        mainButtons = { ControlsMainButtons(viewModel, queueOpened, setQueueOpened) },
        seekbar = { ControlsSeekbar(viewModel, isVisible) },
        lyrics = { NowPlayingLyricsContainer(viewModel, lyricsOpened, setLyricsOpened) },
    )
}

@Composable
private fun NowPlayingControls(
    artwork: @Composable () -> Unit,
    header: @Composable () -> Unit,
    mainButtons: @Composable () -> Unit,
    seekbar: @Composable () -> Unit,
    lyrics: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.Bottom) {
        artwork()
        Spacer(Modifier.height(16.dp))
        header()
        Spacer(Modifier.height(16.dp))
        mainButtons()
        Spacer(Modifier.height(12.dp))
        seekbar()
        Spacer(Modifier.height(12.dp))
        lyrics()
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
    ControlsArtwork(imageUrl, artworkBitmap)
}

@Composable
private fun ControlsArtwork(
    imageUrl: String?,
    artworkBitmap: ImageBitmap?,
) {
    Box(
        modifier = Modifier
            .padding(horizontal = 14.dp)
            .clip(RoundedCornerShape(12.dp))
    ) {
        if (!imageUrl.isNullOrEmpty()) {
            PreviewableAsyncImage(
                imageUrl = imageUrl,
                placeholderType = "track",
                size = 128.dp,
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

@Composable
private fun ControlsHeader(
    scope: CoroutineScope,
    sheetState: NowPlayingSheetState,
    viewModel: NowPlayingViewModel,
) {
    val navController = LocalNavigationController.current
    ControlsHeader(
        currentTrackTitle = viewModel.currentTrack.value.title,
        onTitleClick = {
            viewModel.navigateToSource(scope, sheetState, navController)
        },
        currentTrackArtist = viewModel.currentTrack.value.artist,
        onArtistClick = {
            viewModel.navigateToArtist(scope, sheetState, navController)
        }
    )
}

@Composable
private fun ControlsHeader(
    currentTrackTitle: String,
    onTitleClick: () -> Unit,
    currentTrackArtist: String,
    onArtistClick: () -> Unit,
) {
    MarqueeText(
        text = currentTrackTitle,
        modifier = Modifier
            .padding(horizontal = 14.dp)
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onTitleClick,
            ),
        fontSize = 24.sp,
        fontWeight = FontWeight.Bold,
        color = oppositeColorOfSystem(1f)
    )
    Spacer(Modifier.height(2.dp))

    MarqueeText(
        text = currentTrackArtist,
        modifier = Modifier
            .alpha(0.7f)
            .padding(horizontal = 14.dp)
            .clickable(
                indication = null,
                interactionSource = remember { MutableInteractionSource() },
                onClick = onArtistClick,
            ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        fontSize = 16.sp,
        color = oppositeColorOfSystem(0.75f)
    )
}

@Composable
private fun ControlsMainButtons(
    viewModel: NowPlayingViewModel,
    queueOpened: Boolean,
    setQueueOpened: (Boolean) -> Unit,
) {
    ControlsMainButtons(
        isLiked = viewModel.isCurrentTrackLiked.value,
        isShuffling = viewModel.shuffleEnabled.value,
        repeatMode = viewModel.repeatMode.value,
        queueOpened = queueOpened,
        setQueueOpened = setQueueOpened,
        togglePlayPause = viewModel::togglePlayPause,
        isPlaying = viewModel.currentState.value == SpPlayerServiceManager.PlaybackState.Playing,
        skipPrevious = viewModel::skipPrevious,
        skipNext = viewModel::skipNext,
        toggleShuffle = viewModel::toggleShuffle,
        cycleRepeatMode = viewModel::cycleRepeatMode,
        toggleCurrentTrackLiked = viewModel::toggleCurrentTrackLiked,
        onQueueButtonPositioned = {
            viewModel.queueButtonParams = it
        }
    )
}

@Composable
private fun ControlsMainButtons(
    isLiked: Boolean,
    isShuffling: Boolean,
    repeatMode: SpPlayerServiceManager.RepeatMode,
    queueOpened: Boolean,
    setQueueOpened: (Boolean) -> Unit,
    togglePlayPause: () -> Unit,
    isPlaying: Boolean,
    skipPrevious: () -> Unit,
    skipNext: () -> Unit,
    toggleShuffle: () -> Unit,
    cycleRepeatMode: () -> Unit,
    toggleCurrentTrackLiked: () -> Unit,
    onQueueButtonPositioned: (Offset) -> Unit,
) {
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
                indication = ripple(color = systemThemeColor(alpha = 1f)),
                onClick = togglePlayPause,
            )
        ) {
            PlayPauseButton(
                isPlaying = isPlaying,
                color = systemThemeColor(1f),
                modifier = Modifier
                    .size(42.dp)
                    .align(Alignment.CenterVertically)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        IconButton(
            onClick = skipPrevious,
            modifier = Modifier
                .clip(CircleShape)
                .size(40.dp),
            colors = IconButtonDefaults.iconButtonColors(containerColor = oppositeColorOfSystem(0.2f), contentColor = oppositeColorOfSystem(1f))
        ) {
            Icon(imageVector = Icons.Rounded.SkipPrevious, contentDescription = null)
        }

        Spacer(modifier = Modifier.width(12.dp))

        IconButton(
            onClick = skipNext,
            modifier = Modifier
                .clip(CircleShape)
                .size(40.dp),
            colors = IconButtonDefaults.iconButtonColors(containerColor = oppositeColorOfSystem(0.2f), contentColor = oppositeColorOfSystem(1f))
        ) {
            Icon(imageVector = Icons.Rounded.SkipNext, contentDescription = null)
        }

        Spacer(modifier = Modifier.weight(1f))

        IconButton(
            onClick = toggleShuffle,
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
            onClick = cycleRepeatMode,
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
            onClick = toggleCurrentTrackLiked,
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

        val queueCoordsHolder = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
        IconButton(
            onClick = {
                queueCoordsHolder[0]?.takeIf { it.isAttached }?.let { coords ->
                    onQueueButtonPositioned(coords.positionInRoot())
                }
                setQueueOpened(!queueOpened)
            },
            modifier = Modifier
                .clip(CircleShape)
                .size(38.dp)
                .onGloballyPositioned { coords ->
                    queueCoordsHolder[0] = coords
                },
            colors = IconButtonDefaults.iconButtonColors(containerColor = oppositeColorOfSystem(0.2f), contentColor = oppositeColorOfSystem(1f))
        ) {
            Icon(imageVector = Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null)
        }
    }
}

@Composable
private fun ControlsSeekbar(
    viewModel: NowPlayingViewModel,
    isVisible: Boolean,
) {
    ControlsSeekbar(
        durationMs = viewModel.currentTrack.value.duration,
        playbackProgress = if (isVisible) viewModel.currentPosition.value else null,
        onValueChangeFinished = viewModel::seekTo,
        isPlaying = viewModel.currentState.value == SpPlayerServiceManager.PlaybackState.Playing,
        isVisible = isVisible,
    )
}

@Composable
private fun ControlsSeekbar(
    durationMs: Long,
    playbackProgress: SpPlayerServiceManager.PlaybackProgress?,
    onValueChangeFinished: (Long) -> Unit,
    isPlaying: Boolean,
    isVisible: Boolean,
) {
    val progressRange = playbackProgress?.progressRange ?: 0f
    val progressMs = playbackProgress?.progressMilliseconds ?: 0L
    val sliderState = rememberSliderState(progressRange)

    val interactionSource = remember { MutableInteractionSource() }
    val isDragged by interactionSource.collectIsDraggedAsState()
    val isPressed by interactionSource.collectIsPressedAsState()
    val isInteracting = isDragged || isPressed
    val animateWave = isVisible && isPlaying && !isDragged
    var runWaveOffset by remember { mutableStateOf(animateWave) }
    var amplitudeSyncTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(isVisible, animateWave) {
        if (!isVisible) {
            runWaveOffset = false
        } else if (animateWave) {
            runWaveOffset = true
            delay(500L.milliseconds)
            amplitudeSyncTick++
        } else {
            delay(500L.milliseconds)
            runWaveOffset = false
        }
    }

    LaunchedEffect(progressRange) {
        if (!isInteracting) {
            sliderState.value = progressRange
        }
    }

    val elapsedSeconds = if (isInteracting) {
        (sliderState.value * durationMs).toLong() / 1000L
    } else {
        progressMs / 1000L
    }

    val elapsedTime = remember(elapsedSeconds) {
        DateUtils.formatElapsedTime(elapsedSeconds)
    }

    val totalTime = remember(durationMs) {
        DateUtils.formatElapsedTime(durationMs / 1000L)
    }

    val sliderColors = SliderDefaults.colors(
        thumbColor = oppositeColorOfSystem(alpha = 1f),
    )

    Slider(
        state = sliderState,
        interactionSource = interactionSource,
        onValueChange = {
            sliderState.value = it
        },
        onValueChangeFinished = {
            onValueChangeFinished((sliderState.value * durationMs).toLong())
        },
        colors = sliderColors,
        thumb = {
            SliderDefaults.Thumb(
                interactionSource = interactionSource,
                colors = sliderColors,
                thumbSize = DpSize(6.dp, 28.dp),
            )
        },
        track = { _ ->
            LinearWavyProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .clearAndSetSemantics {},
                progress = { sliderState.coercedValueAsFraction },
                color = oppositeColorOfSystem(alpha = 0.7f),
                trackColor = oppositeColorOfSystem(alpha = 0.35f),
                gapSize = 0.dp,
                wavelength = 34.dp,
                waveSpeed = if (runWaveOffset) 21.dp else 0.dp,
                amplitude = { if (animateWave && amplitudeSyncTick >= 0) 1f else 0f },
                stopSize = 0.dp,
            )
        },
        modifier = Modifier.padding(horizontal = 8.dp)
    )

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

@Preview(showBackground = true)
@Composable
private fun ControlsSeekbarPreview() {
    val durationMs = 5000L
    var playbackProgress by remember {
        mutableStateOf(
            SpPlayerServiceManager.PlaybackProgress(androidx.core.util.Pair(0.4F, 2000L))
        )
    }
    Column {
        ControlsSeekbar(
            durationMs = durationMs,
            playbackProgress = playbackProgress,
            onValueChangeFinished = { seekMs ->
                playbackProgress = SpPlayerServiceManager.PlaybackProgress(
                    androidx.core.util.Pair(
                        (seekMs.toFloat() / durationMs).coerceIn(0f, 1f),
                        seekMs,
                    )
                )
            },
            isPlaying = true,
            isVisible = true,
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun NowPlayingControlsPreview() {
    val durationMs = 5000L
    var playbackProgress by remember {
        mutableStateOf(
            SpPlayerServiceManager.PlaybackProgress(androidx.core.util.Pair(0.4F, 2000L))
        )
    }
    NowPlayingControls(
        artwork = {
            ControlsArtwork(
                imageUrl = null,
                artworkBitmap = null,
            )
        },
        header = {
            ControlsHeader(
                currentTrackTitle = "song",
                onTitleClick = {},
                currentTrackArtist = "artist",
                onArtistClick = {},
            )
        },
        mainButtons = {
            ControlsMainButtons(
                isLiked = true,
                isShuffling = false,
                repeatMode = SpPlayerServiceManager.RepeatMode.None,
                queueOpened = false,
                setQueueOpened = {},
                togglePlayPause = {},
                isPlaying = true,
                skipPrevious = {},
                skipNext = {},
                toggleShuffle = {},
                cycleRepeatMode = {},
                toggleCurrentTrackLiked = {},
                onQueueButtonPositioned = {},
            )
        },
        seekbar = {
            ControlsSeekbar(
                durationMs = durationMs,
                playbackProgress = playbackProgress,
                onValueChangeFinished = { seekMs ->
                    playbackProgress = SpPlayerServiceManager.PlaybackProgress(
                        androidx.core.util.Pair(
                            (seekMs.toFloat() / durationMs).coerceIn(0f, 1f),
                            seekMs,
                        )
                    )
                },
                isPlaying = true,
                isVisible = true,
            )
        },
        lyrics = {
            NowPlayingLyricsContainer(
                lyricsState = SpLyricsController.LyricsState.Loading,
                currentLine = { "" },
                lyricsOpened = false,
                setLyricsOpened = {},
                backgroundColor = Color.Transparent,
                onLyricsCardPositioned = {},
            )
        },
    )
}
