package bruhcollective.itaysonlab.jetispot.playback.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.media2.common.SessionPlayer
import androidx.media2.session.MediaLibraryService
import androidx.media2.session.MediaSession
import androidx.media2.session.SessionResult
import bruhcollective.itaysonlab.jetispot.MainActivity
import bruhcollective.itaysonlab.jetispot.core.LastPlaybackStore
import bruhcollective.itaysonlab.jetispot.core.SnapcastManager
import bruhcollective.itaysonlab.jetispot.core.SpPlayerManager
import bruhcollective.itaysonlab.jetispot.core.objs.player.PlayFromContextPlayerData
import bruhcollective.itaysonlab.jetispot.core.util.Log
import bruhcollective.itaysonlab.jetispot.playback.service.library.MediaLibraryConnector
import bruhcollective.itaysonlab.jetispot.playback.service.library.SessionControllerVerifier
import com.squareup.moshi.Moshi
import com.squareup.moshi.adapter
import dagger.Lazy
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import javax.inject.Inject

@AndroidEntryPoint
@OptIn(ExperimentalStdlibApi::class)
@SuppressLint("UnsafeOptInUsageError")
class SpPlaybackService : MediaLibraryService(), CoroutineScope by CoroutineScope(Dispatchers.Main + SupervisorJob()) {
  @Inject lateinit var spPlayerManager: SpPlayerManager
  @Inject lateinit var snapcastManager: SnapcastManager
  @Inject lateinit var audioFocusManager: AudioFocusManager
  @Inject lateinit var sessionControllerVerifier: SessionControllerVerifier
  @Inject lateinit var mediaLibraryConnector: Lazy<MediaLibraryConnector>
  @Inject lateinit var lastPlaybackStore: LastPlaybackStore
  @Inject lateinit var moshi: Lazy<Moshi>

  private lateinit var mediaLibrarySession: MediaLibrarySession
  private lateinit var playerWrapper: SpPlayerWrapper
  private lateinit var notificationBuilder: PlaybackNotificationBuilder
  private lateinit var eventsListener: SpServiceEventsListener
  private var mediaButtonFallbackJob: Job? = null
  private var noisyReceiverRegistered = false

  private val becomingNoisyReceiver = object : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
      if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
        Log.d("SpPlaybackService", "Audio becoming noisy; pausing playback")
        spPlayerManager.playerNullable()?.pause()
      }
    }
  }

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
    ContextCompat.registerReceiver(
      this,
      becomingNoisyReceiver,
      IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
      ContextCompat.RECEIVER_NOT_EXPORTED,
    )
    noisyReceiverRegistered = true
    snapcastManager.ensureServerRunning()
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == Intent.ACTION_MEDIA_BUTTON) {
      // Android's MediaSessionService delivers cold media-button wakes via startForegroundService(),
      // while media2 only promotes the service once playback reaches PLAYING. Promote immediately
      // so slow cold-boot auth or an empty player never hits a foreground-service ANR.
      addSession(mediaLibrarySession)
      promoteToForegroundSafely()

      val keyEvent = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
      val result = super.onStartCommand(intent, flags, startId)

      val keyCode = keyEvent?.keyCode
      if (keyCode == KeyEvent.KEYCODE_MEDIA_PAUSE || keyCode == KeyEvent.KEYCODE_MEDIA_STOP) {
        demoteForeground(removeNotification = keyCode == KeyEvent.KEYCODE_MEDIA_STOP || playerWrapper.currentMediaItem == null)
      } else {
        scheduleMediaButtonForegroundFallback()
      }
      return result
    }
    return super.onStartCommand(intent, flags, startId)
  }

  private fun promoteToForegroundSafely() {
    runCatching {
      val mediaNotification = notificationBuilder.build(mediaLibrarySession)
      val foregroundServiceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
      } else {
        0
      }
      ServiceCompat.startForeground(
        this,
        mediaNotification.notificationId,
        mediaNotification.notification,
        foregroundServiceType,
      )
    }.onFailure { th ->
      Log.w("SpPlaybackService", "Failed to promote service to foreground: ${th.message}")
    }
  }

  private fun scheduleMediaButtonForegroundFallback() {
    mediaButtonFallbackJob?.cancel()
    mediaButtonFallbackJob = launch {
      delay(MEDIA_BUTTON_FALLBACK_TIMEOUT_MS)
      if (playerWrapper.playerState != SessionPlayer.PLAYER_STATE_PLAYING) {
        demoteForeground(removeNotification = playerWrapper.currentMediaItem == null)
      }
    }
  }

  private fun demoteForeground(removeNotification: Boolean) {
    mediaButtonFallbackJob?.cancel()
    mediaButtonFallbackJob = null
    runCatching {
      ServiceCompat.stopForeground(
        this,
        if (removeNotification) ServiceCompat.STOP_FOREGROUND_REMOVE else ServiceCompat.STOP_FOREGROUND_DETACH,
      )
    }
  }

  /**
   * Resumes the last persisted track when a play command arrives on a cold-started service whose
   * librespot [Player] has nothing loaded yet.
   */
  fun resumeLastPlaybackIfAvailable(): Boolean {
    val snapshot = lastPlaybackStore.load() ?: return false
    val json = moshi.get().adapter<PlayFromContextPlayerData>().toJson(snapshot.toPlayFromContextPlayerData())
    Log.d("SpPlaybackService", "Cold-resuming ${snapshot.trackUri} in ${snapshot.contextUri} at ${snapshot.positionMs}ms")
    spPlayerManager.reflect().playUsingData(json)
    return true
  }

  override fun onDestroy() {
    if (noisyReceiverRegistered) {
      runCatching { unregisterReceiver(becomingNoisyReceiver) }
      noisyReceiverRegistered = false
    }
    mediaButtonFallbackJob?.cancel()
    mediaButtonFallbackJob = null
    audioFocusManager.abandonFocus()
    eventsListener.release(spPlayerManager.playerNullable())
    mediaLibrarySession.close()
    snapcastManager.stopRuntime()
    super.onDestroy()
  }

  private fun createSession() {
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
        action = ACTION_OPEN_PLAYER
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        putExtra("openPlayer", true)
      },
      PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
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
    ) = mediaLibraryConnector.get().root(controller, params)

    override fun onGetChildren(
      session: MediaLibrarySession,
      controller: MediaSession.ControllerInfo,
      parentId: String,
      page: Int,
      pageSize: Int,
      params: LibraryParams?
    ) = runBlocking { mediaLibraryConnector.get().load(this@SpPlaybackService, parentId, page, pageSize) }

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
    const val ACTION_OPEN_PLAYER = "bruhcollective.itaysonlab.jetispot.ACTION_OPEN_PLAYER"
    private const val MEDIA_BUTTON_FALLBACK_TIMEOUT_MS = 12_000L
  }
}
