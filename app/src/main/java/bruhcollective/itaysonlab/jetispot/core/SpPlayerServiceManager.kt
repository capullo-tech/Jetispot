package bruhcollective.itaysonlab.jetispot.core

import android.content.Context
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.annotation.FloatRange
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.util.Pair
import androidx.media2.common.SessionPlayer
import bruhcollective.itaysonlab.jetispot.core.lyrics.SpLyricsController
import bruhcollective.itaysonlab.jetispot.core.lyrics.SpLyricsRequester
import bruhcollective.itaysonlab.jetispot.core.objs.player.PfcOptions
import bruhcollective.itaysonlab.jetispot.core.objs.player.PlayFromContextData
import bruhcollective.itaysonlab.jetispot.core.objs.player.PlayFromContextPlayerData
import bruhcollective.itaysonlab.jetispot.playback.helpers.MediaItemWrapper
import bruhcollective.itaysonlab.jetispot.playback.helpers.album
import bruhcollective.itaysonlab.jetispot.playback.helpers.artBitmap
import bruhcollective.itaysonlab.jetispot.playback.helpers.artUri
import bruhcollective.itaysonlab.jetispot.playback.helpers.artist
import bruhcollective.itaysonlab.jetispot.playback.helpers.duration
import bruhcollective.itaysonlab.jetispot.playback.helpers.id
import bruhcollective.itaysonlab.jetispot.playback.helpers.mediaItem
import bruhcollective.itaysonlab.jetispot.playback.helpers.playable
import bruhcollective.itaysonlab.jetispot.playback.helpers.title
import bruhcollective.itaysonlab.jetispot.playback.service.SpPlaybackService
import com.google.common.util.concurrent.ListenableFuture
import com.spotify.metadata.Metadata
import com.squareup.moshi.Moshi
import com.squareup.moshi.adapter
import dagger.Lazy
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

@OptIn(ExperimentalStdlibApi::class)
@Singleton
class SpPlayerServiceManager @Inject constructor(
  @ApplicationContext private val context: Context,
  private val moshiLazy: Lazy<Moshi>,
  val sessionManager: SpSessionManager,
  private val metadataRequesterLazy: Lazy<SpMetadataRequester>,
  private val lastPlaybackStoreLazy: Lazy<LastPlaybackStore>,
  private val coldBootPlaybackResolverLazy: Lazy<ColdBootPlaybackResolver>,
) {
  val metadataRequester: SpMetadataRequester get() = metadataRequesterLazy.get()
  private val moshi: Moshi get() = moshiLazy.get()
  private val lastPlaybackStore: LastPlaybackStore get() = lastPlaybackStoreLazy.get()
  private val coldBootPlaybackResolver: ColdBootPlaybackResolver get() = coldBootPlaybackResolverLazy.get()
  private val impl = SpPlayerServiceImpl(context, this)
  private var extraListeners = mutableListOf<ServiceExtraListener>()
  private var collapsedProgressListener: ((Float) -> Unit)? = null
  private val scope = MainScope()

  private var pendingResume: LastPlaybackStore.Snapshot? = null

  internal var queueIsRestoredStub = false

  private var resumeInFlightSince = 0L
  val isResumeInFlight: Boolean
    get() = resumeInFlightSince != 0L && SystemClock.elapsedRealtime() - resumeInFlightSince < RESUME_IN_FLIGHT_TIMEOUT_MS

  val currentTrack = mutableStateOf(MediaItemWrapper())
  val playbackState = mutableStateOf(PlaybackState.Idle)
  val playbackProgress = mutableStateOf(PlaybackProgress(Pair(0F, 0L)))
  val playbackProgressRange = mutableFloatStateOf(0F)
  val playbackProgressMs = mutableLongStateOf(0L)
  val currentContext = mutableStateOf("")
  val currentContextUri = mutableStateOf("")
  val currentQueue = mutableStateOf<List<Metadata.Track>>(emptyList())
  val currentQueuePosition = mutableStateOf(0)
  val shuffleEnabled = mutableStateOf(false)
  val repeatMode = mutableStateOf(RepeatMode.None)

  @JvmInline
  value class PlaybackProgress(
    private val pairData: Pair<Float, Long>
  ) {
    val progressRange: Float
    @FloatRange(from = 0.0, to = 1.0) get() = pairData.first.coerceIn(0f..1f)

    val progressMilliseconds: Long
    get() = pairData.second
  }

  fun reset() {
    pendingResume = null
    resumeInFlightSince = 0L
    queueIsRestoredStub = false
    currentTrack.value = MediaItemWrapper()
    playbackState.value = PlaybackState.Idle
  }

  fun onAuthFailed() {
    restoreAttempted = false
    reset()
  }

  private var restoreAttempted = false

  fun restoreLastPlayback() {
    if (restoreAttempted) return
    restoreAttempted = true
    if (playbackState.value != PlaybackState.Idle) return

    scope.launch {
      val local = withContext(Dispatchers.IO) {
        val snapshot = lastPlaybackStore.load() ?: return@withContext null
        val cover = lastPlaybackStore.loadCover()?.let { raw ->
          runCatching { BitmapFactory.decodeByteArray(raw, 0, raw.size) }.getOrNull()
        }
        snapshot to buildRestoredMediaItem(snapshot, cover)
      }

      val restored = local ?: withContext(Dispatchers.IO) {
        Log.d("SpPlayerServiceManager", "No last playback saved locally; resolving cold-boot fallback")
        val fallback = coldBootPlaybackResolver.resolveFallback() ?: return@withContext null
        fallback to buildRestoredMediaItem(fallback, cover = null)
      } ?: return@launch

      if (playbackState.value != PlaybackState.Idle) return@launch
      val (snapshot, item) = restored

      Log.i("SpPlayerServiceManager", "Ready for cold-boot playback: ${snapshot.trackUri.ifEmpty { snapshot.contextUri }} in ${snapshot.contextUri} at ${snapshot.positionMs}ms (local=${snapshot.isFromLocalStore})")
      pendingResume = snapshot
      currentTrack.value = MediaItemWrapper(item)
      currentContext.value = snapshot.contextDescription
      currentContextUri.value = snapshot.contextUri
      shuffleEnabled.value = snapshot.shuffle
      repeatMode.value = when {
        snapshot.repeatTrack -> RepeatMode.Track
        snapshot.repeatContext -> RepeatMode.Context
        else -> RepeatMode.None
      }
      setRestoredProgress(snapshot.positionMs, snapshot.durationMs)
      playbackState.value = PlaybackState.Paused

      if (snapshot.trackUri.isEmpty()) return@launch

      val track = withContext(Dispatchers.IO) {
        runCatching { metadataRequester.request { raw(listOf(snapshot.trackUri)) }.tracks[snapshot.trackUri] }.getOrNull()
      } ?: return@launch
      if (pendingResume?.trackUri != snapshot.trackUri) return@launch

      currentQueue.value = listOf(track)
      currentQueuePosition.value = 0
      queueIsRestoredStub = true
      currentTrack.value = MediaItemWrapper(item)
      runExtra { it.onTrackIndexChanged(0) }
    }
  }

  private fun buildRestoredMediaItem(
    snapshot: LastPlaybackStore.Snapshot,
    cover: android.graphics.Bitmap?,
  ) = mediaItem(startTime = 0L, endTime = snapshot.durationMs) {
    id = snapshot.trackUri.ifEmpty { snapshot.contextUri }
    title = snapshot.title.ifEmpty { null }
    artist = snapshot.artist.ifEmpty { null }
    album = snapshot.album.ifEmpty { null }
    duration = snapshot.durationMs
    artBitmap = cover
    artUri = snapshot.artworkUrl
    playable()
  }

  private fun setRestoredProgress(positionMs: Long, durationMs: Long) {
    val range = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    playbackProgressRange.floatValue = range
    playbackProgressMs.longValue = positionMs
    playbackProgress.value = PlaybackProgress(Pair(range, positionMs))
    collapsedProgressListener?.invoke(range)
    runExtra { it.onTrackProgressChanged(positionMs) }
  }

  private fun resumePending(snapshot: LastPlaybackStore.Snapshot, then: String? = null) {
    resumeInFlightSince = SystemClock.elapsedRealtime().coerceAtLeast(1L)

    val data = snapshot.toPlayFromContextPlayerData(includeSeek = then == null)

    impl.awaitService {
      Log.i("SpPlayerServiceManager", "Resuming ${snapshot.trackUri.ifEmpty { snapshot.contextUri }} in ${snapshot.contextUri} at ${snapshot.positionMs}ms")
      setMediaUri(snapshot.contextUri.toUri(), Bundle().also {
        it.putString(SpPlaybackService.EXTRA_PLAY_JSON, moshi.adapter<PlayFromContextPlayerData>().toJson(data))
        if (then != null) it.putString(SpPlaybackService.EXTRA_THEN, then)
      })
    }
  }

  internal fun onPlayerReportedTrack() {
    pendingResume = null
    resumeInFlightSince = 0L
    if (queueIsRestoredStub) {
      queueIsRestoredStub = false
      currentQueue.value = emptyList()
    }
  }

  internal fun onPlayerStartedPlaying() {
    pendingResume = null
  }

  fun play(data: PlayFromContextData) = play(data.uri, data.player)

  fun play(uri: String, data: PlayFromContextPlayerData) {
    pendingResume = null
    resumeInFlightSince = 0L
    if (queueIsRestoredStub) {
      queueIsRestoredStub = false
      currentQueue.value = emptyList()
    }
    val payload = if (data.options != null) data else PlayFromContextPlayerData(
      context = data.context,
      options = PfcOptions(),
      state = data.state,
      play_origin = data.play_origin,
    )
    impl.awaitService {
      Log.i("SpPlayerServiceManager", "Trying to play audio with $uri as URI and $payload as data")
      setMediaUri(uri.toUri(), Bundle().also { it.putString(SpPlaybackService.EXTRA_PLAY_JSON, moshi.adapter<PlayFromContextPlayerData>().toJson(payload)) })
    }
  }

  fun playPause() {
    if (isResumeInFlight) return
    pendingResume?.let { return resumePending(it) }
    impl.awaitService {
      if (playbackState.value == PlaybackState.Playing) {
        this.pause()
      } else {
        this.play()
      }
    }
  }

  fun skipNext() {
    if (isResumeInFlight) return
    pendingResume?.let { return resumePending(it, SpPlaybackService.THEN_SKIP_NEXT) }
    impl.awaitService { this.skipToNextPlaylistItem() }
  }

  fun skipPrevious() {
    if (isResumeInFlight) return
    pendingResume?.let { return resumePending(it, SpPlaybackService.THEN_SKIP_PREVIOUS) }
    impl.awaitService { this.skipToPreviousPlaylistItem() }
  }

  fun skipToQueueIndex(index: Int) {
    if (isResumeInFlight || queueIsRestoredStub) return
    if (index !in currentQueue.value.indices) return
    impl.awaitService { this.skipToPlaylistItem(index) }
  }

  fun toggleShuffle() {
    val next = !shuffleEnabled.value
    shuffleEnabled.value = next
    pendingResume?.let { snapshot ->
      pendingResume = snapshot.copy(shuffle = next)
      if (snapshot.isFromLocalStore) {
        lastPlaybackStore.savePlayerOptions(next, snapshot.repeatContext, snapshot.repeatTrack)
      }
      return
    }
    impl.awaitService {
      setShuffleMode(if (next) SessionPlayer.SHUFFLE_MODE_ALL else SessionPlayer.SHUFFLE_MODE_NONE)
    }
  }

  fun cycleRepeatMode() {
    val next = when (repeatMode.value) {
      RepeatMode.None -> RepeatMode.Context
      RepeatMode.Context -> RepeatMode.Track
      RepeatMode.Track -> RepeatMode.None
    }
    repeatMode.value = next
    pendingResume?.let { snapshot ->
      val repeatContext = next == RepeatMode.Context
      val repeatTrack = next == RepeatMode.Track
      pendingResume = snapshot.copy(repeatContext = repeatContext, repeatTrack = repeatTrack)
      if (snapshot.isFromLocalStore) {
        lastPlaybackStore.savePlayerOptions(snapshot.shuffle, repeatContext, repeatTrack)
      }
      return
    }
    val sessionMode = when (next) {
      RepeatMode.None -> SessionPlayer.REPEAT_MODE_NONE
      RepeatMode.Context -> SessionPlayer.REPEAT_MODE_ALL
      RepeatMode.Track -> SessionPlayer.REPEAT_MODE_ONE
    }
    impl.awaitService { setRepeatMode(sessionMode) }
  }

  fun seekTo(ms: Long) {
    if (isResumeInFlight) return
    pendingResume?.let { snapshot ->
      val position = if (snapshot.durationMs > 0L) ms.coerceIn(0L, snapshot.durationMs) else ms.coerceAtLeast(0L)
      pendingResume = snapshot.copy(positionMs = position)
      if (snapshot.isFromLocalStore) {
        lastPlaybackStore.savePosition(position)
      }
      setRestoredProgress(position, snapshot.durationMs)
      return
    }
    impl.awaitService { this.seekTo(ms) }
  }
  fun setProgressPollingActive(active: Boolean) = impl.setUiActive(active)
  fun setFullscreenExpanded(expanded: Boolean) = impl.setFullscreenExpanded(expanded)
  fun setCollapsedProgressListener(listener: ((Float) -> Unit)?) {
    collapsedProgressListener = listener
    listener?.invoke(playbackProgressRange.floatValue)
  }
  internal fun notifyCollapsedProgress(range: Float) {
    collapsedProgressListener?.invoke(range)
  }

  private companion object {
    const val RESUME_IN_FLIGHT_TIMEOUT_MS = 20_000L
  }

  enum class PlaybackState {
    Idle, Playing, Paused
  }

  enum class RepeatMode {
    None, Context, Track
  }

  interface ServiceExtraListener {
    fun onTrackIndexChanged(new: Int)
    fun onTrackProgressChanged(pos: Long)
  }

  fun registerExtra(l: ServiceExtraListener) { extraListeners.add(l) }
  fun unregisterExtra(l: ServiceExtraListener) { extraListeners.remove(l) }
  fun runExtra(func: (ServiceExtraListener) -> Unit) { extraListeners.forEach(func) }
}