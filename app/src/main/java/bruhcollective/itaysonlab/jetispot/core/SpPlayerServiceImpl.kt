package bruhcollective.itaysonlab.jetispot.core

import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.media2.common.MediaItem
import androidx.media2.common.MediaMetadata
import androidx.media2.common.SessionPlayer
import androidx.media2.session.MediaController
import androidx.media2.session.SessionCommandGroup
import androidx.media2.session.SessionToken
import bruhcollective.itaysonlab.jetispot.core.lyrics.SpLyricsController
import bruhcollective.itaysonlab.jetispot.core.util.Log
import bruhcollective.itaysonlab.jetispot.playback.helpers.MediaItemWrapper
import bruhcollective.itaysonlab.jetispot.playback.service.SpPlaybackService
import com.spotify.extendedmetadata.ExtensionKindOuterClass
import com.spotify.metadata.Metadata
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow

class SpPlayerServiceImpl(
  private val context: Context,
  private val manager: SpPlayerServiceManager,
) : MediaController.ControllerCallback(), CoroutineScope by MainScope() {
  private var mediaController: MediaController? = null
  private val pendingServiceInits = mutableListOf<MediaController.() -> Unit>()
  private var controllerConnectingSince: Long = 0L
  private var timer: Job = Job().apply { cancel() }
  private var queueMetaTask: Job? = null
  private var uiActive: Boolean = false
  private var fullscreenExpanded: Boolean = false
  private var lastReportedPositionMs: Long = -1L
  private var lastReportedDurationMs: Long = -1L
  private var lastReportedRange: Float = -1f

  private val progressFlow = flow {
    while (true) {
      if (uiActive && manager.playbackState.value == SpPlayerServiceManager.PlaybackState.Playing) {
        emit(mediaController?.currentPosition ?: 0L)
      }
      delay(if (fullscreenExpanded) PROGRESS_POLL_INTERVAL_EXPANDED_MS else PROGRESS_POLL_INTERVAL_COLLAPSED_MS)
    }
  }.catch {
    emit(0L)
  }

  fun setUiActive(active: Boolean) {
    if (uiActive == active) return
    uiActive = active
    if (active) {
      val mc = mediaController
      if (mc != null && mc.isConnected && manager.playbackState.value != SpPlayerServiceManager.PlaybackState.Idle) {
        updateProgress(mc.currentPosition, force = true)
      }
    }
    manageTimer()
  }

  fun setFullscreenExpanded(expanded: Boolean) {
    if (fullscreenExpanded == expanded) return
    fullscreenExpanded = expanded
    if (expanded && uiActive) {
      val mc = mediaController
      if (mc != null && mc.isConnected && manager.playbackState.value != SpPlayerServiceManager.PlaybackState.Idle) {
        updateProgress(mc.currentPosition, force = true)
      }
      // Restart polling timer immediately so we don't wait out a 1000ms collapsed delay
      if (timer.isActive) {
        timer.cancel()
        manageTimer()
      }
    }
  }

  override fun onConnected(controller: MediaController, allowedCommands: SessionCommandGroup) {
    controllerConnectingSince = 0L
    syncModesFromController(controller)
    if (pendingServiceInits.isNotEmpty()) {
      val queued = pendingServiceInits.toList()
      pendingServiceInits.clear()
      queued.forEach { controller.it() }
    }
    if (uiActive && manager.playbackState.value != SpPlayerServiceManager.PlaybackState.Idle && !manager.isResumeInFlight) {
      updateProgress(controller.currentPosition, force = true)
    }
    manageTimer()
  }

  override fun onDisconnected(controller: MediaController) {
    mediaController = null
    controllerConnectingSince = 0L
    pendingServiceInits.clear()
    lastReportedPositionMs = -1L
    lastReportedDurationMs = -1L
    manager.reset()
    manageTimer()
  }

  fun awaitService(init: (MediaController.() -> Unit)? = null): MediaController {
    val mc = mediaController
    if (mc != null) {
      if (!mc.isConnected) {
        val elapsed = SystemClock.elapsedRealtime() - controllerConnectingSince
        if (controllerConnectingSince != 0L && elapsed < CONTROLLER_CONNECT_TIMEOUT_MS) {
          if (init != null) pendingServiceInits.add(init)
          return mc
        }
        Log.w(
          "Jetispot:Service",
          "MC created, but not connected after ${elapsed}ms -> rebuilding MediaController"
        )
        mc.close()
        mediaController = null
        controllerConnectingSince = 0L
        return awaitService(init)
      } else {
        mc.also {
          init?.invoke(it)
        }
      }
      return mc
    } else {
      if (init != null) pendingServiceInits.add(init)
      controllerConnectingSince = SystemClock.elapsedRealtime().coerceAtLeast(1L)
      mediaController = MediaController.Builder(context)
        .setSessionToken(
          SessionToken(
            context,
            ComponentName(context, SpPlaybackService::class.java)
          )
        )
        .setControllerCallback(ContextCompat.getMainExecutor(context), this)
        .build()
      return mediaController!!
    }
  }

  override fun onCurrentMediaItemChanged(controller: MediaController, item: MediaItem?) {
    if (item == null && manager.isResumeInFlight) return
    if (item != null) manager.onPlayerReportedTrack()
    manager.currentTrack.value = MediaItemWrapper(item)
    val index = controller.currentMediaItemIndex
    manager.currentQueuePosition.value = index
    if (index in manager.currentQueue.value.indices) {
      manager.runExtra { it.onTrackIndexChanged(index) }
    }
    if (uiActive) {
      updateProgress(controller.currentPosition, force = true)
    }
  }

  override fun onPlayerStateChanged(controller: MediaController, state: Int) {
    if (state == SessionPlayer.PLAYER_STATE_PLAYING) {
      manager.onPlayerStartedPlaying()
    } else if (manager.isResumeInFlight && state != SessionPlayer.PLAYER_STATE_PAUSED) {
      return
    }
    manager.playbackState.value = when (state) {
      SessionPlayer.PLAYER_STATE_PLAYING -> SpPlayerServiceManager.PlaybackState.Playing
      SessionPlayer.PLAYER_STATE_PAUSED -> SpPlayerServiceManager.PlaybackState.Paused
      else -> SpPlayerServiceManager.PlaybackState.Idle
    }

    if (uiActive && manager.playbackState.value != SpPlayerServiceManager.PlaybackState.Idle) {
      updateProgress(controller.currentPosition)
    }
    manageTimer()
  }

  override fun onPlaylistMetadataChanged(controller: MediaController, metadata: MediaMetadata?) {
    manager.currentContext.value = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: ""
    manager.currentContextUri.value =
      metadata?.getString(MediaMetadata.METADATA_KEY_MEDIA_URI) ?: ""
  }

  override fun onPlaylistChanged(
    controller: MediaController,
    list: MutableList<MediaItem>?,
    metadata: MediaMetadata?
  ) {
    list ?: return
    queueMetaTask?.cancel()
    queueMetaTask = launch(Dispatchers.IO) {
      val meta = manager.metadataRequester.request {
        raw(list.mapNotNull {
          it.metadata?.getString(MediaMetadata.METADATA_KEY_MEDIA_URI)
        })
      }

      val resolvedQueue =
        list.map { meta.tracks[it.metadata?.getString(MediaMetadata.METADATA_KEY_MEDIA_URI) ?: ""] }
          .map { it ?: Metadata.Track.getDefaultInstance() }

      withContext(Dispatchers.Main) {
        manager.queueIsRestoredStub = false
        manager.currentQueue.value = resolvedQueue
        val rawIndex = controller.currentMediaItemIndex
        val validIndex = if (rawIndex in resolvedQueue.indices) {
          rawIndex
        } else {
          val currentUri = controller.currentMediaItem?.metadata?.getString(MediaMetadata.METADATA_KEY_MEDIA_URI)
          if (currentUri != null) {
            list.indexOfFirst { it.metadata?.getString(MediaMetadata.METADATA_KEY_MEDIA_URI) == currentUri }
          } else {
            -1
          }
        }
        manager.currentQueuePosition.value = validIndex
        if (validIndex in resolvedQueue.indices) {
          manager.runExtra { it.onTrackIndexChanged(validIndex) }
        }
      }
    }
  }

  override fun onSeekCompleted(controller: MediaController, position: Long) {
    updateProgress(position, force = true)
  }

  override fun onShuffleModeChanged(controller: MediaController, shuffleMode: Int) {
    manager.shuffleEnabled.value = shuffleMode == SessionPlayer.SHUFFLE_MODE_ALL
  }

  override fun onRepeatModeChanged(controller: MediaController, repeatMode: Int) {
    manager.repeatMode.value = when (repeatMode) {
      SessionPlayer.REPEAT_MODE_ONE -> SpPlayerServiceManager.RepeatMode.Track
      SessionPlayer.REPEAT_MODE_ALL -> SpPlayerServiceManager.RepeatMode.Context
      else -> SpPlayerServiceManager.RepeatMode.None
    }
  }

  private fun syncModesFromController(controller: MediaController) {
    if (manager.isResumeInFlight) return
    if (controller.playerState == SessionPlayer.PLAYER_STATE_IDLE) return
    onShuffleModeChanged(controller, controller.shuffleMode)
    onRepeatModeChanged(controller, controller.repeatMode)
  }

  private fun updateProgress(position: Long, force: Boolean = false) {
    if (manager.isResumeInFlight) return
    val duration = manager.currentTrack.value.duration
    val p = if (duration > 0L) position.coerceIn(0L, duration) else position.coerceAtLeast(0L)
    if (!force && p == lastReportedPositionMs && duration == lastReportedDurationMs) return
    val range = if (duration == 0L) 0f else (p.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
    if (!force && !fullscreenExpanded && duration == lastReportedDurationMs && kotlin.math.abs(range - lastReportedRange) < COLLAPSED_MIN_RANGE_DELTA) {
      return
    }
    lastReportedPositionMs = p
    lastReportedDurationMs = duration
    lastReportedRange = range
    manager.playbackProgressRange.floatValue = range
    manager.playbackProgressMs.longValue = p
    manager.notifyCollapsedProgress(range)
    if (fullscreenExpanded) {
      manager.runExtra {
        it.onTrackProgressChanged(p)
      }
    }
  }

  private fun manageTimer() {
    val shouldRun = uiActive && manager.playbackState.value == SpPlayerServiceManager.PlaybackState.Playing
    if (shouldRun) {
      if (!timer.isActive) {
        timer = launch {
          progressFlow.collect { p ->
            updateProgress(p)
          }
        }
      }
    } else {
      timer.cancel()
    }
  }

  companion object {
    private const val PROGRESS_POLL_INTERVAL_EXPANDED_MS = 200L
    private const val PROGRESS_POLL_INTERVAL_COLLAPSED_MS = 2_000L
    private const val COLLAPSED_MIN_RANGE_DELTA = 0.005f
    private const val CONTROLLER_CONNECT_TIMEOUT_MS = 10_000L
  }
}