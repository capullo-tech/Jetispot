package bruhcollective.itaysonlab.jetispot.playback.service

import android.graphics.BitmapFactory
import android.os.SystemClock
import androidx.media2.common.MediaItem
import androidx.media2.common.MediaMetadata
import androidx.media2.common.SessionPlayer
import bruhcollective.itaysonlab.jetispot.core.util.Log
import bruhcollective.itaysonlab.jetispot.playback.helpers.*
import com.spotify.context.ContextTrackOuterClass
import xyz.gianlu.librespot.audio.MetadataWrapper
import xyz.gianlu.librespot.common.Utils
import xyz.gianlu.librespot.metadata.PlayableId
import xyz.gianlu.librespot.player.Player

class SpServiceEventsListener(
  val player: SpPlayerWrapper
) : Player.EventsListener {
  override fun onContextChanged(p0: Player, p1: String) {
    Log.e("SpService", "onContextChanged => $p1")
    /* player.state.currentContextMetadata = MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_MEDIA_URI, p1).build()
    player.runOnListeners {
      it.onPlaylistMetadataChanged(player, player.state.currentContextMetadata)
    }*/
  }

  override fun onContextDescriptionChanged(p0: Player, description: String?) {
    Log.e("SpService", "onContextDescriptionChanged => $description")
    player.state.currentContextMetadata = MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_MEDIA_URI, p0.stateWrapper.contextUri).putString(MediaMetadata.METADATA_KEY_TITLE, description).build()
    player.runOnListeners {
      it.onPlaylistMetadataChanged(player, player.state.currentContextMetadata)
    }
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

    setPlaybackState(SessionPlayer.PLAYER_STATE_IDLE)
    player.runOnListeners { it.onPlaybackCompleted(player) }
  }

  override fun onPlaybackPaused(p0: Player, trackTime: Long) {
    player.audioFocus.abandonFocus()
    setPlaybackState(SessionPlayer.PLAYER_STATE_PAUSED)
  }

  override fun onPlaybackResumed(p0: Player, trackTime: Long) {
    player.audioFocus.requestFocus()
    if (player.state.pendingSeekPosition != SessionPlayer.UNKNOWN_TIME) {
      player.state.pendingSeekAtMs = SystemClock.elapsedRealtime()
    }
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
    player.runOnListeners { it.onSeekCompleted(player, trackTime) }
  }

  override fun onMetadataAvailable(p0: Player, p1: MetadataWrapper) {
    Log.d("SpService:OMA", p0.stateWrapper.state.toString())

    player.state.pendingSeekPosition = SessionPlayer.UNKNOWN_TIME
    player.state.currentTrack = p1

    player.state.currentMediaItem = mediaItem(startTime = 0L, endTime = p1.duration().toLong()) {
      id = p1.id.toSpotifyUri()
      title = p1.name
      artist = p1.artist
      album = p1.albumName
      duration = p1.duration().toLong()

      artBitmap = try {
        p0.currentCoverImage()?.let { bmpRaw -> BitmapFactory.decodeByteArray(bmpRaw, 0, bmpRaw.size) }
      } catch (e: Exception) {
        null
      }

      playable()
    }

    player.runOnListeners { it.onCurrentMediaItemChanged(player, player.state.currentMediaItem) }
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

    val queueX = queue.filterNotNull().map { MediaItem.Builder().apply {
      setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_MEDIA_ID, Utils.bytesToHex(it.gid)).putString(MediaMetadata.METADATA_KEY_MEDIA_URI, it.uri).build())
    }.build() }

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
}