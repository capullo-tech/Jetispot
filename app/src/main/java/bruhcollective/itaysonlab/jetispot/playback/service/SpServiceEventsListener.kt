package bruhcollective.itaysonlab.jetispot.playback.service

import android.graphics.BitmapFactory
import android.os.SystemClock
import androidx.media2.common.MediaItem
import androidx.media2.common.MediaMetadata
import androidx.media2.common.SessionPlayer
import bruhcollective.itaysonlab.jetispot.core.LastPlaybackStore
import bruhcollective.itaysonlab.jetispot.core.util.Log
import bruhcollective.itaysonlab.jetispot.playback.helpers.*
import com.spotify.context.ContextTrackOuterClass
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import xyz.gianlu.librespot.audio.MetadataWrapper
import xyz.gianlu.librespot.common.Utils
import xyz.gianlu.librespot.core.TimeProvider
import xyz.gianlu.librespot.metadata.EpisodeId
import xyz.gianlu.librespot.metadata.PlayableId
import xyz.gianlu.librespot.metadata.TrackId
import xyz.gianlu.librespot.player.Player

class SpServiceEventsListener(
  val player: SpPlayerWrapper,
  private val lastPlaybackStore: LastPlaybackStore,
) : Player.EventsListener {
  private val persistScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
  private var progressPersistJob: Job? = null

  fun release(p0: Player?) {
    progressPersistJob?.cancel()
    p0?.let { persistProgress(it) }
    persistScope.cancel()
  }

  private fun persistProgress(p0: Player, positionMs: Long = p0.time().toLong()) {
    val options = p0.stateWrapper.state.options
    lastPlaybackStore.saveProgress(positionMs, options.shufflingContext, options.repeatingContext, options.repeatingTrack)
  }

  /** Keeps the saved position fresh while playing, so resuming after the process was killed lands close by. */
  private fun startPersistingProgress(p0: Player) {
    if (progressPersistJob?.isActive == true) return
    progressPersistJob = persistScope.launch {
      while (isActive) {
        delay(PERSIST_INTERVAL_MS)
        val time = p0.time()
        if (time >= 0) persistProgress(p0, time.toLong())
      }
    }
  }

  private fun stopPersistingProgress() {
    progressPersistJob?.cancel()
    progressPersistJob = null
  }

  override fun onContextChanged(p0: Player, p1: String) {
    Log.d("SpService", "onContextChanged => $p1")
    val existingUri = player.state.currentContextMetadata?.getString(MediaMetadata.METADATA_KEY_MEDIA_URI)
    val existingTitle = if (existingUri == p1) {
      player.state.currentContextMetadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
    } else {
      null
    }
    val desc = p0.stateWrapper.state.contextMetadataMap["context_description"]?.takeIf { it.isNotEmpty() }
      ?: existingTitle
      ?: ""
    player.state.currentContextMetadata = MediaMetadata.Builder()
      .putString(MediaMetadata.METADATA_KEY_MEDIA_URI, p1)
      .putString(MediaMetadata.METADATA_KEY_TITLE, desc)
      .build()
    if (p1.isNotEmpty()) {
      lastPlaybackStore.saveContextDescription(p1, desc)
    }
    player.runOnListeners {
      it.onPlaylistMetadataChanged(player, player.state.currentContextMetadata)
    }
    syncPlayerOptions(p0)
  }

  private fun syncPlayerOptions(p0: Player) {
    val options = p0.stateWrapper.state.options
    val shuffleMode = if (options.shufflingContext) SessionPlayer.SHUFFLE_MODE_ALL else SessionPlayer.SHUFFLE_MODE_NONE
    val repeatMode = when {
      options.repeatingTrack -> SessionPlayer.REPEAT_MODE_ONE
      options.repeatingContext -> SessionPlayer.REPEAT_MODE_ALL
      else -> SessionPlayer.REPEAT_MODE_NONE
    }
    if (player.state.lastShuffleMode != shuffleMode) {
      player.state.lastShuffleMode = shuffleMode
      player.runOnListeners { it.onShuffleModeChanged(player, shuffleMode) }
    }
    if (player.state.lastRepeatMode != repeatMode) {
      player.state.lastRepeatMode = repeatMode
      player.runOnListeners { it.onRepeatModeChanged(player, repeatMode) }
    }
  }

  override fun onContextDescriptionChanged(p0: Player, description: String?) {
    Log.e("SpService", "onContextDescriptionChanged => $description")
    player.state.currentContextMetadata = MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_MEDIA_URI, p0.stateWrapper.contextUri).putString(MediaMetadata.METADATA_KEY_TITLE, description).build()
    p0.stateWrapper.contextUri.takeIf { !it.isNullOrEmpty() }?.let { lastPlaybackStore.saveContextDescription(it, description.orEmpty()) }
    player.runOnListeners {
      it.onPlaylistMetadataChanged(player, player.state.currentContextMetadata)
    }
    syncPlayerOptions(p0)
  }

  override fun onTrackChanged(p0: Player, p1: PlayableId, p2: MetadataWrapper?, userInitiated: Boolean) {
    // no ID yet
  }

  // librespot fires this whenever a track stops being the current one (skip, auto-advance,
  // context end), not only when playback stops. Only treat it as "stopped" if it really is,
  // otherwise every track change flips the session to IDLE for a moment.
  override fun onPlaybackEnded(p0: Player) {
    player.state.pendingSeekPosition = SessionPlayer.UNKNOWN_TIME
    if (p0.stateWrapper.state.isPlaying) return

    stopPersistingProgress()
    lastPlaybackStore.savePosition(0L)
    setPlaybackState(SessionPlayer.PLAYER_STATE_IDLE)
    player.runOnListeners { it.onPlaybackCompleted(player) }
  }

  override fun onPlaybackPaused(p0: Player, trackTime: Long) {
    player.audioFocus.abandonFocus(fromPause = true)
    stopPersistingProgress()
    persistProgress(p0, trackTime)
    setPlaybackState(SessionPlayer.PLAYER_STATE_PAUSED)
  }

  override fun onPlaybackResumed(p0: Player, trackTime: Long) {
    player.audioFocus.requestFocus()
    if (player.state.pendingSeekPosition != SessionPlayer.UNKNOWN_TIME) {
      player.state.pendingSeekAtMs = SystemClock.elapsedRealtime()
    }
    startPersistingProgress(p0)
    setPlaybackState(SessionPlayer.PLAYER_STATE_PLAYING)
  }

  /**
   * Dispatches only real transitions. librespot re-fires "resumed" on every skip while already
   * playing; forwarding that makes media2 call startForeground() with a notification that still
   * carries the previous track, which can land after the newer notify() and leave it stale.
   */
  private fun setPlaybackState(newState: Int) {
    if (player.state.playbackState == newState) return
    player.state.playbackState = newState
    player.runOnListeners { it.onPlayerStateChanged(player, newState) }
  }

  override fun onPlaybackFailed(p0: Player, p1: Exception) {
    Log.e("SpService", "onPlaybackFailed => ${p1.message}")
  }

  override fun onTrackSeeked(p0: Player, trackTime: Long) {
    player.state.pendingSeekBaseline = p0.time().toLong()
    player.state.pendingSeekAtMs = SystemClock.elapsedRealtime()
    player.state.pendingSeekPosition = trackTime
    lastPlaybackStore.savePosition(trackTime)
    player.runOnListeners { it.onSeekCompleted(player, trackTime) }
  }

  override fun onMetadataAvailable(p0: Player, p1: MetadataWrapper) {
    Log.d("SpService:OMA", p0.stateWrapper.state.toString())

    // A track that starts mid-way (resumed session, Connect transfer) has its decoder clock at 0 until the first
    // packets past the seek are decoded. Report librespot's own position meanwhile, or controllers would
    // extrapolate from 0.
    val statePosition = p0.statePositionMs()
    val decoderTime = p0.time().toLong()
    if (statePosition > START_POSITION_TOLERANCE_MS && (decoderTime < 0 || abs(decoderTime - statePosition) > START_POSITION_TOLERANCE_MS)) {
      player.state.pendingSeekBaseline = decoderTime
      player.state.pendingSeekAtMs = SystemClock.elapsedRealtime()
      player.state.pendingSeekPosition = statePosition
    } else {
      player.state.pendingSeekPosition = SessionPlayer.UNKNOWN_TIME
    }
    player.state.currentTrack = p1

    val coverRaw = try {
      p0.currentCoverImage()
    } catch (e: Exception) {
      null
    }

    player.state.currentMediaItem = mediaItem(startTime = 0L, endTime = p1.duration().toLong()) {
      id = p1.id.toSpotifyUri()
      title = p1.name
      artist = p1.artist
      album = p1.albumName
      duration = p1.duration().toLong()

      artBitmap = try {
        coverRaw?.let { bmpRaw -> BitmapFactory.decodeByteArray(bmpRaw, 0, bmpRaw.size) }
      } catch (e: Exception) {
        null
      }

      playable()
    }

    p0.stateWrapper.contextUri.takeIf { !it.isNullOrEmpty() }?.let { contextUri ->
      val options = p0.stateWrapper.state.options
      lastPlaybackStore.saveTrack(
        contextUri = contextUri,
        trackUri = p1.id.toSpotifyUri(),
        title = p1.name,
        artist = p1.artist,
        album = p1.albumName,
        durationMs = p1.duration().toLong(),
        positionMs = statePosition.coerceAtLeast(0L),
        shuffle = options.shufflingContext,
        repeatContext = options.repeatingContext,
        repeatTrack = options.repeatingTrack,
        cover = coverRaw,
      )
    }

    player.runOnListeners { it.onCurrentMediaItemChanged(player, player.state.currentMediaItem) }
    syncPlayerOptions(p0)
  }

  override fun onPlaybackHaltStateChanged(p0: Player, halted: Boolean, trackTime: Long) {
    player.setBufferingState(if (halted) SessionPlayer.BUFFERING_STATE_BUFFERING_AND_STARVED else SessionPlayer.BUFFERING_STATE_COMPLETE)
  }

  override fun onInactiveSession(p0: Player, timeout: Boolean) {
    player.audioFocus.abandonFocus()
    if (player.state.playbackState == SessionPlayer.PLAYER_STATE_PLAYING) {
      setPlaybackState(SessionPlayer.PLAYER_STATE_PAUSED)
    }
  }

  override fun onVolumeChanged(p0: Player, p1: Float) {

  }

  override fun onPanicState(p0: Player) {
    player.state.pendingSeekPosition = SessionPlayer.UNKNOWN_TIME
    player.audioFocus.abandonFocus()
    player.setBufferingState(SessionPlayer.BUFFERING_STATE_UNKNOWN)
    setPlaybackState(SessionPlayer.PLAYER_STATE_IDLE)
  }

  override fun onStartedLoading(p0: Player) {
    // Events are dispatched asynchronously: skip if loading already finished by the time this runs
    if (p0.currentMetadata() == null) {
      player.setBufferingState(SessionPlayer.BUFFERING_STATE_BUFFERING_AND_STARVED)
    }
  }

  override fun onQueueChanged(
    p0: Player,
    queue: MutableList<ContextTrackOuterClass.ContextTrack>
  ) {
    Log.d("SpService", "onQueueChanged")

    val contextUri = p0.stateWrapper.contextUri.orEmpty()
    // The track picked with skip_to can be in the state with neither its uri nor its gid filled in yet
    val currentTrack = runCatching { p0.tracks(false).current }.getOrNull()
    val currentUri = p0.currentPlayable()?.toSpotifyUri().orEmpty()
    val queueX = queue.filterNotNull().map { track ->
      val uri = track.uriOrFromGid(contextUri).ifEmpty { if (track == currentTrack) currentUri else "" }
      MediaItem.Builder().apply {
        setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_MEDIA_ID, Utils.bytesToHex(track.gid)).putString(MediaMetadata.METADATA_KEY_MEDIA_URI, uri).build())
      }.build()
    }

    player.state.currentPlaylist = queueX.toMutableList()
    player.runOnListeners {
      it.onPlaylistChanged(player, queueX, player.state.currentContextMetadata)
    }
  }

  override fun onFinishedLoading(p0: Player) {
    player.setBufferingState(SessionPlayer.BUFFERING_STATE_COMPLETE)

    // playbackResumed/playbackPaused already fired before loading finished; this only corrects
    // the state if it drifted (e.g. the listener was registered after playback had started).
    val playerState = p0.stateWrapper.state
    val newState = when {
      playerState.isPlaying && !playerState.isPaused -> SessionPlayer.PLAYER_STATE_PLAYING
      playerState.isPlaying -> SessionPlayer.PLAYER_STATE_PAUSED
      else -> return
    }

    setPlaybackState(newState)
  }

  /** Queue entries can come with only a gid; without a uri no metadata is fetched for them. */
  private fun ContextTrackOuterClass.ContextTrack.uriOrFromGid(contextUri: String): String {
    if (uri.isNotEmpty() || gid.isEmpty) return uri
    val hex = Utils.bytesToHex(gid)
    return runCatching {
      if (PlayableId.inferUriPrefix(contextUri) == "spotify:episode:") EpisodeId.fromHex(hex).toSpotifyUri()
      else TrackId.fromHex(hex).toSpotifyUri()
    }.getOrDefault(uri)
  }

  /** Where librespot considers playback to be, independent of the decoder's progress. */
  private fun Player.statePositionMs(): Long {
    val state = stateWrapper.state
    val elapsed = if (state.isPlaying && !state.isPaused) TimeProvider.currentTimeMillis() - state.timestamp else 0L
    return state.positionAsOfTimestamp + elapsed.coerceAtLeast(0L)
  }

  private companion object {
    const val PERSIST_INTERVAL_MS = 5_000L
    const val START_POSITION_TOLERANCE_MS = 1_500L
  }
}
