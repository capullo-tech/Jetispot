package bruhcollective.itaysonlab.jetispot.playback.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.media2.session.MediaLibraryService
import androidx.media2.session.MediaSession
import androidx.media2.session.SessionResult
import bruhcollective.itaysonlab.jetispot.MainActivity
import bruhcollective.itaysonlab.jetispot.core.LastPlaybackStore
import bruhcollective.itaysonlab.jetispot.core.SpPlayerManager
import bruhcollective.itaysonlab.jetispot.core.util.Log
import bruhcollective.itaysonlab.jetispot.playback.service.library.MediaLibraryConnector
import bruhcollective.itaysonlab.jetispot.playback.service.library.SessionControllerVerifier
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import javax.inject.Inject

@AndroidEntryPoint
@SuppressLint("UnsafeOptInUsageError")
class SpPlaybackService : MediaLibraryService(), CoroutineScope by CoroutineScope(Dispatchers.Main + SupervisorJob()) {
  @Inject lateinit var spPlayerManager: SpPlayerManager
  @Inject lateinit var audioFocusManager: AudioFocusManager
  @Inject lateinit var sessionControllerVerifier: SessionControllerVerifier
  @Inject lateinit var mediaLibraryConnector: MediaLibraryConnector
  @Inject lateinit var lastPlaybackStore: LastPlaybackStore

  private lateinit var mediaLibrarySession: MediaLibrarySession
  private lateinit var playerWrapper: SpPlayerWrapper
  private lateinit var notificationBuilder: PlaybackNotificationBuilder
  private lateinit var eventsListener: SpServiceEventsListener

  private val librarySessionCallback = SessionCallback()

  override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
    return if (sessionControllerVerifier.verifyController(controllerInfo)) {
      mediaLibrarySession
    } else {
      null
    }
  }

  override fun onUpdateNotification(session: MediaSession): MediaNotification =
    notificationBuilder.build(session)

  override fun onCreate() {
    super.onCreate()
    createSession()
  }

  override fun onDestroy() {
    audioFocusManager.abandonFocus()
    eventsListener.release(spPlayerManager.playerNullable())
    mediaLibrarySession.close()
    super.onDestroy()
  }

  private fun createSession() {
    audioFocusManager.requestFocus()
    playerWrapper = SpPlayerWrapper(this)
    eventsListener = SpServiceEventsListener(playerWrapper, lastPlaybackStore)

    // Do NOT call player.waitReady() here — playbackExecutor is single-threaded and is
    // also the MediaLibrarySession callback executor. waitReady() blocks until Spotify
    // Connect device registration completes; if the connection_id dealer message races
    // and is dropped, it blocks forever, wedging the MediaController handshake.
    playerWrapper.runOnPlayback {
      runCatching { spPlayerManager.player().addEventsListener(eventsListener) }
        .onFailure { Log.e("SpPlaybackService", "Failed to attach events listener: ${it.message}") }
    }

    val sessionActivity = PendingIntent.getActivity(
      this,
      100,
      Intent(this, MainActivity::class.java).apply {
        putExtra("openPlayer", true)
      },
      (PendingIntent.FLAG_IMMUTABLE) or PendingIntent.FLAG_UPDATE_CURRENT
    )

    notificationBuilder = PlaybackNotificationBuilder(this, sessionActivity)

    mediaLibrarySession =
      MediaLibrarySession.Builder(this, playerWrapper, playerWrapper.playbackExecutor, librarySessionCallback)
        .setSessionActivity(sessionActivity)
        .build()
  }

  inner class SessionCallback : MediaLibrarySession.MediaLibrarySessionCallback() {
    override fun onGetLibraryRoot(
      session: MediaLibrarySession,
      controller: MediaSession.ControllerInfo,
      params: LibraryParams?
    ) = mediaLibraryConnector.root(controller, params)

    override fun onGetChildren(
      session: MediaLibrarySession,
      controller: MediaSession.ControllerInfo,
      parentId: String,
      page: Int,
      pageSize: Int,
      params: LibraryParams?
    ) = runBlocking { mediaLibraryConnector.load(this@SpPlaybackService, parentId, page, pageSize) }

    override fun onSetMediaUri(
      session: MediaSession,
      controller: MediaSession.ControllerInfo,
      uri: Uri,
      extras: Bundle?
    ): Int {
      Log.d("SpPlaybackService","onSetMediaUri $controller $uri $extras")

      playerWrapper.runOnPlayback {
        val playData = extras?.getString(EXTRA_PLAY_JSON, null)
        // A play command can arrive before the player exists (e.g. resuming right after a cold start)
        val player = runCatching { spPlayerManager.player() }.getOrElse { th ->
          Log.e("SpPlaybackService", "Player unavailable for onSetMediaUri($uri): ${th.message}")
          return@runOnPlayback
        }

        if (playData != null) {
          spPlayerManager.reflect().playUsingData(playData)
        } else if (uri.toString().startsWith("spotify:")) {
          player.load(uri.toString(), true, false)
        }

        // Skips requested while the resumed session was not loaded yet, applied once it is
        when (extras?.getString(EXTRA_THEN, null)) {
          THEN_SKIP_NEXT -> player.next()
          THEN_SKIP_PREVIOUS -> player.previous()
        }
      }

      return SessionResult.RESULT_SUCCESS
    }
  }

  companion object {
    const val EXTRA_PLAY_JSON = "sp_json"
    const val EXTRA_THEN = "sp_then"
    const val THEN_SKIP_NEXT = "skip_next"
    const val THEN_SKIP_PREVIOUS = "skip_previous"
  }
}
