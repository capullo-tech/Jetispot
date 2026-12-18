package bruhcollective.itaysonlab.jetispot.playback.service

import android.annotation.SuppressLint
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media.AudioAttributesCompat
import kotlin.math.abs
import androidx.media2.common.MediaItem
import androidx.media2.common.MediaMetadata
import androidx.media2.common.SessionPlayer
import com.spotify.context.ContextTrackOuterClass
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.guava.future
import xyz.gianlu.librespot.audio.MetadataWrapper
import java.util.concurrent.Executors

class SpPlayerWrapper(
  private val service: SpPlaybackService
) : SessionPlayer() {
  val playbackExecutor = Executors.newSingleThreadExecutor()
  val state = State()
  val audioFocus get() = service.audioFocusManager

  private val playbackScope = CoroutineScope(playbackExecutor.asCoroutineDispatcher() + SupervisorJob())

  private val playerNullable get() = service.spPlayerManager.playerNullable()
  private val player get() = service.spPlayerManager.player()

  private val reflect get() = service.spPlayerManager.reflect()
  private val playerAvailable get() = service.spPlayerManager.isPlayerAvailable() && player.isActive

  private val uiHandler = Handler(Looper.getMainLooper())

  fun runOnPlayback(func: () -> Unit) = playbackExecutor.submit(func)
  fun runOnListeners(func: (PlayerCallback) -> Unit) {
    callbacks.forEach { it.second.execute { func(it.first) } }
  }

  private fun getCurrentTrack(): ContextTrackOuterClass.ContextTrack? = player.tracks(false).current
  private fun getQueue(): List<ContextTrackOuterClass.ContextTrack> = mutableListOf<ContextTrackOuterClass.ContextTrack>().also {
    if (!playerAvailable) return@also
    val pt = player.tracks(true)
    it.addAll(pt.previous)
    pt.current?.let { current -> it.add(current) }
    it.addAll(pt.next)
  }

  override fun play() = createListenableFuture {
    val p = player
    if (p.currentPlayable() == null && service.resumeLastPlaybackIfAvailable()) {
      return@createListenableFuture
    }
    p.play()
  }
  override fun pause() = createListenableFuture { player.pause() }

  override fun setPlaybackSpeed(playbackSpeed: Float) = emptyFuture()
  override fun setAudioAttributes(attributes: AudioAttributesCompat) = emptyFuture()
  override fun prepare() = emptyFuture() // no need

  override fun seekTo(position: Long) = createListenableFuture { player.seek(position.toInt()) }

  override fun getPlayerState() = state.playbackState
  override fun getCurrentPosition(): Long {
    val pending = state.pendingSeekPosition
    // player.time() is -1 while the current entry has no decoder yet (still loading)
    if (pending == UNKNOWN_TIME) return player.time().toLong().coerceAtLeast(0L)

    if (state.playbackState != PLAYER_STATE_PLAYING) return pending

    val actual = player.time().toLong()
    val elapsed = SystemClock.elapsedRealtime() - state.pendingSeekAtMs
    if (elapsed > 1500L || (elapsed > 100L && actual >= 0 && abs(actual - pending) < 5000L && abs(actual - state.pendingSeekBaseline) > 1500L)) {
      state.pendingSeekPosition = UNKNOWN_TIME
      return actual
    }
    return pending + elapsed
  }
  override fun getDuration() = state.currentTrack?.duration()?.toLong() ?: UNKNOWN_TIME

  override fun getBufferedPosition() = UNKNOWN_TIME
  override fun getBufferingState() = state.bufferingState

  /**
   * Starved tells MediaController to stop extrapolating the position from the last report, which it otherwise does
   * for as long as the state is PLAYING (e.g. while the next track waits on a reconnecting session).
   */
  fun setBufferingState(bufferingState: Int) {
    if (state.bufferingState == bufferingState) return
    state.bufferingState = bufferingState
    runOnListeners { it.onBufferingStateChanged(this, state.currentMediaItem, bufferingState) }
  }
  override fun getPlaybackSpeed() = 1f

  override fun setPlaylist(
    list: MutableList<MediaItem>,
    metadata: MediaMetadata?
  ) = unsupportedFuture()

  override fun getAudioAttributes(): AudioAttributesCompat = AudioAttributesCompat.Builder()
    .setContentType(AudioAttributesCompat.CONTENT_TYPE_MUSIC)
    .setUsage(AudioAttributesCompat.USAGE_MEDIA)
    .build()

  override fun setMediaItem(item: MediaItem) = unsupportedFuture()
  override fun addPlaylistItem(index: Int, item: MediaItem) = unsupportedFuture()
  override fun removePlaylistItem(index: Int) = unsupportedFuture()
  override fun replacePlaylistItem(index: Int, item: MediaItem) = unsupportedFuture()

  override fun skipToPreviousPlaylistItem() = createListenableFuture {
    player.previous()
  }

  override fun skipToNextPlaylistItem() = createListenableFuture {
    player.next()
  }

  override fun updatePlaylistMetadata(metadata: MediaMetadata?) = createListenableFuture {  }

  override fun setRepeatMode(repeatMode: Int) = createListenableFuture {
    val repeatTrack = repeatMode == REPEAT_MODE_ONE
    val repeatContext = repeatMode == REPEAT_MODE_ALL
    player.setRepeat(repeatTrack, repeatContext)
    service.lastPlaybackStore.savePlayerOptions(
      shuffle = player.stateWrapper.state.options.shufflingContext,
      repeatContext = repeatContext,
      repeatTrack = repeatTrack,
    )
    state.lastRepeatMode = repeatMode
    runOnListeners { it.onRepeatModeChanged(this, repeatMode) }
  }

  override fun setShuffleMode(shuffleMode: Int) = createListenableFuture {
    val shuffling = shuffleMode == SHUFFLE_MODE_ALL
    player.setShuffle(shuffling)
    val options = player.stateWrapper.state.options
    service.lastPlaybackStore.savePlayerOptions(
      shuffle = shuffling,
      repeatContext = options.repeatingContext,
      repeatTrack = options.repeatingTrack,
    )
    state.lastShuffleMode = shuffleMode
    runOnListeners { it.onShuffleModeChanged(this, shuffleMode) }
  }

  override fun getPlaylist(): MutableList<MediaItem>? = state.currentPlaylist
  override fun getPlaylistMetadata() = state.currentContextMetadata
  override fun skipToPlaylistItem(index: Int) = createListenableFuture {
    val target = getQueue().getOrNull(index) ?: return@createListenableFuture
    player.skipTo(target)
  }

  override fun getRepeatMode() = if (playerAvailable) reflect.getRepeatMode() else REPEAT_MODE_NONE
  override fun getShuffleMode() = if (playerAvailable) reflect.getShuffleMode() else SHUFFLE_MODE_NONE
  override fun getCurrentMediaItem() = state.currentMediaItem
  override fun getCurrentMediaItemIndex(): Int {
    if (!playerAvailable) return INVALID_ITEM_INDEX
    val pt = player.tracks(false)
    return if (pt.current != null) pt.previous.size else INVALID_ITEM_INDEX
  }
  override fun getPreviousMediaItemIndex(): Int {
    val idx = currentMediaItemIndex
    return if (idx > 0) idx - 1 else INVALID_ITEM_INDEX
  }
  override fun getNextMediaItemIndex(): Int {
    val idx = currentMediaItemIndex
    return if (idx >= 0) idx + 1 else INVALID_ITEM_INDEX
  }

  @SuppressLint("RestrictedApi")
  private fun createListenableFuture(action: suspend () -> Unit) = playbackScope.future {
    return@future try {
      action()
      PlayerResult(PlayerResult.RESULT_SUCCESS, currentMediaItem)
    } catch (e: Exception) {
      e.printStackTrace()
      PlayerResult(PlayerResult.RESULT_ERROR_IO, null)
    }
  }

  @SuppressLint("RestrictedApi") private fun unsupportedFuture() = playbackScope.future { PlayerResult(PlayerResult.RESULT_ERROR_NOT_SUPPORTED, null) }
  @SuppressLint("RestrictedApi") private fun emptyFuture() = playbackScope.future { PlayerResult(PlayerResult.RESULT_SUCCESS, null) }

  data class State(
    var playbackState: Int = PLAYER_STATE_IDLE,
    var currentTrack: MetadataWrapper? = null,
    var currentMediaItem: MediaItem? = null,
    var currentContextMetadata: MediaMetadata? = null,
    var currentPlaylist: MutableList<MediaItem>? = null,
    var lastShuffleMode: Int = SHUFFLE_MODE_NONE,
    var lastRepeatMode: Int = REPEAT_MODE_NONE,
    @Volatile var pendingSeekPosition: Long = UNKNOWN_TIME,
    @Volatile var pendingSeekBaseline: Long = UNKNOWN_TIME,
    @Volatile var pendingSeekAtMs: Long = 0L,
    @Volatile var bufferingState: Int = BUFFERING_STATE_UNKNOWN
  )
}