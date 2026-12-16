package bruhcollective.itaysonlab.jetispot.core

import android.content.ComponentName
import android.content.Context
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
  private var svcInit: (MediaController.() -> Unit)? = null
  private var timer: Job = Job().apply { cancel() }
  private var queueMetaTask: Job? = null
  private var uiActive: Boolean = false
  private var lastReportedPositionMs: Long = -1L
  private var lastReportedDurationMs: Long = -1L

  private val progressFlow = flow {
    while (true) {
      if (uiActive && manager.playbackState.value == SpPlayerServiceManager.PlaybackState.Playing) {
        emit(mediaController?.currentPosition ?: 0L)
      }
      delay(PROGRESS_POLL_INTERVAL_MS)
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
        updateProgress(mc.currentPosition)
      }
    }
    manageTimer()
  }

  override fun onConnected(controller: MediaController, allowedCommands: SessionCommandGroup) {
    svcInit?.let {
      controller.it()
      svcInit = null
    }
    if (uiActive && manager.playbackState.value != SpPlayerServiceManager.PlaybackState.Idle) {
      updateProgress(controller.currentPosition, force = true)
    }
    manageTimer()
  }

  override fun onDisconnected(controller: MediaController) {
    mediaController = null
    lastReportedPositionMs = -1L
    lastReportedDurationMs = -1L
    manager.reset()
    manageTimer()
  }

  fun awaitService(init: (MediaController.() -> Unit)? = null): MediaController {
    val mc = mediaController
    if (mc != null) {
      if (!mc.isConnected) {
        Log.w(
          "Jetispot:Service",
          "MC created, but not connected -> should be a deadlock, report if you see this!"
        )
        mc.close()
        mediaController = null
        return awaitService(init)
      } else {
        mc.also {
          init?.invoke(it)
        }
      }
      return mc
    } else {
      svcInit = init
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

  private fun updateProgress(position: Long, force: Boolean = false) {
    val duration = manager.currentTrack.value.duration
    // MediaController extrapolates position from the last report without an upper bound
    val p = if (duration > 0L) position.coerceIn(0L, duration) else position.coerceAtLeast(0L)
    if (!force && p == lastReportedPositionMs && duration == lastReportedDurationMs) return
    lastReportedPositionMs = p
    lastReportedDurationMs = duration
    manager.playbackProgress.value = SpPlayerServiceManager.PlaybackProgress(
      androidx.core.util.Pair(
        if (duration == 0L) 0f else (p.toFloat() / duration.toFloat()),
        p
      )
    )
    manager.runExtra {
      it.onTrackProgressChanged(p)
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
    private const val PROGRESS_POLL_INTERVAL_MS = 500L
  }
}