package bruhcollective.itaysonlab.jetispot.ui.screens.nowplaying

import android.content.Context
import androidx.collection.LruCache
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.ViewModel
import bruhcollective.itaysonlab.jetispot.R
import bruhcollective.itaysonlab.jetispot.core.SpPlayerServiceManager
import bruhcollective.itaysonlab.jetispot.core.api.SpPartnersApi
import bruhcollective.itaysonlab.jetispot.core.collection.SpCollectionManager
import bruhcollective.itaysonlab.jetispot.core.collection.db.LocalCollectionDao
import bruhcollective.itaysonlab.jetispot.core.lyrics.SpLyricsController
import bruhcollective.itaysonlab.jetispot.core.util.SpUtils
import bruhcollective.itaysonlab.jetispot.ui.ext.blendWith
import bruhcollective.itaysonlab.jetispot.ui.navigation.NavigationController
import bruhcollective.itaysonlab.jetispot.ui.screens.BottomSheet
import com.spotify.metadata.Metadata
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.*
import xyz.gianlu.librespot.common.Utils
import xyz.gianlu.librespot.metadata.TrackId
import javax.inject.Inject

@HiltViewModel
class NowPlayingViewModel @Inject constructor(
  private val spPlayerServiceManager: SpPlayerServiceManager,
  private val spPartnersApi: SpPartnersApi,
  val spLyricsController: SpLyricsController,
  private val localCollectionDao: LocalCollectionDao,
  private val spCollectionManager: SpCollectionManager,
) : ViewModel(), SpPlayerServiceManager.ServiceExtraListener, CoroutineScope by MainScope() {
  var queueButtonParams by mutableStateOf(Offset.Zero)
  var lyricsCardParams by mutableStateOf(Offset.Zero to IntSize(0, 0))

  val currentTrack get() = spPlayerServiceManager.currentTrack
  val currentPosition get() = spPlayerServiceManager.playbackProgress
  val currentProgressRange get() = spPlayerServiceManager.playbackProgressRange
  val currentProgressMs get() = spPlayerServiceManager.playbackProgressMs
  val currentState get() = spPlayerServiceManager.playbackState
  val currentContext get() = spPlayerServiceManager.currentContext
  val currentContextUri get() = spPlayerServiceManager.currentContextUri
  val currentQueue get() = spPlayerServiceManager.currentQueue
  val currentQueuePosition get() = spPlayerServiceManager.currentQueuePosition
  val shuffleEnabled get() = spPlayerServiceManager.shuffleEnabled
  val repeatMode get() = spPlayerServiceManager.repeatMode
  val currentBgColor = mutableStateOf(Color.Transparent)
  val isCurrentTrackLiked = mutableStateOf(false)

  var uiOnTrackIndexChanged: (Int) -> Unit = {}

  private val imageCache = LruCache<String, Color>(10)
  private var imageColorTask: Job? = null
  private var likedTrackJob: Job? = null
  private var fullscreenVisible: Boolean = false
  private var loadedExtrasForTrackKey: String? = null

  private fun getCurrentTrackAsMetadata(): Metadata.Track? =
    currentQueue.value.getOrNull(currentQueuePosition.value)

  fun skipPrevious() = spPlayerServiceManager.skipPrevious()
  fun togglePlayPause() = spPlayerServiceManager.playPause()
  fun skipNext() = spPlayerServiceManager.skipNext()
  fun seekTo(ms: Long) = spPlayerServiceManager.seekTo(ms)
  fun skipToQueueIndex(index: Int) = spPlayerServiceManager.skipToQueueIndex(index)
  fun toggleShuffle() = spPlayerServiceManager.toggleShuffle()
  fun cycleRepeatMode() = spPlayerServiceManager.cycleRepeatMode()

  fun observeLikedState(trackUri: String) {
    likedTrackJob?.cancel()
    if (!trackUri.startsWith("spotify:track:")) {
      isCurrentTrackLiked.value = false
      return
    }
    val hexId = runCatching { TrackId.fromUri(trackUri).hexId() }.getOrNull()
    if (hexId == null) {
      isCurrentTrackLiked.value = false
      return
    }
    likedTrackJob = launch {
      localCollectionDao.subscribeOnTrack(hexId).collect { list ->
        isCurrentTrackLiked.value = list.isNotEmpty()
      }
    }
  }

  fun toggleCurrentTrackLiked() {
    val uri = currentTrack.value.id
    if (!uri.startsWith("spotify:track:")) return
    isCurrentTrackLiked.value = !isCurrentTrackLiked.value
    launch(Dispatchers.IO) {
      runCatching { spCollectionManager.toggle(uri) }
    }
  }

  fun navigateToSource(scope: CoroutineScope, sheetState: NowPlayingSheetState, navigationController: NavigationController) {
    val uri = currentContextUri.value
    if (uri.isEmpty()) return
    val parts = uri.split(":").drop(1).let { if (it.firstOrNull() == "user") it.drop(2) else it }
    val navigable = parts.firstOrNull() in setOf("collection", "playlist", "album", "artist", "show")
    if (!navigable) return
    scope.launch { sheetState.collapse() }
    navigationController.navigate(uri)
  }

  fun navigateToArtist(scope: CoroutineScope, sheetState: NowPlayingSheetState, navigationController: NavigationController) {
    val track = getCurrentTrackAsMetadata() ?: return
    scope.launch { sheetState.collapse() }
    navigationController.navigate(
      BottomSheet.JumpToArtist, mapOf(
        "artistIdsAndRoles" to track.artistWithRoleList.joinToString("|") { Utils.bytesToHex(it.toByteString()) }
      )
    )
  }

  init {
    spPlayerServiceManager.registerExtra(this)
    val initialTrackId = currentTrack.value.id
    if (initialTrackId.isNotEmpty()) {
      observeLikedState(initialTrackId)
    }
    val initialIndex = currentQueuePosition.value
    if (initialIndex in currentQueue.value.indices) {
      onTrackIndexChanged(initialIndex)
    }
  }

  override fun onCleared() {
    likedTrackJob?.cancel()
    imageColorTask?.cancel()
    spPlayerServiceManager.unregisterExtra(this)
  }

  fun setFullscreenVisible(visible: Boolean) {
    if (fullscreenVisible == visible) return
    fullscreenVisible = visible
    spPlayerServiceManager.setFullscreenExpanded(visible)
    if (visible) {
      val index = currentQueuePosition.value
      val track = currentQueue.value.getOrNull(index)
      if (track != null) {
        loadFullscreenTrackExtrasIfNeeded(track)
      }
      spLyricsController.setProgress(currentProgressMs.longValue)
    }
  }

  private fun loadFullscreenTrackExtrasIfNeeded(track: Metadata.Track) {
    val key = Utils.bytesToHex(track.gid)
    if (key == loadedExtrasForTrackKey) return
    loadedExtrasForTrackKey = key

    spLyricsController.setSong(track, currentProgressMs.longValue)

    imageColorTask?.cancel()
    imageColorTask = launch(Dispatchers.IO) {
      currentBgColor.value = calculateDominantColor(
        spPartnersApi,
        SpUtils.getImageUrl(track.album.coverGroup.imageList.find { it.size == Metadata.Image.Size.LARGE }?.fileId)
          ?: return@launch,
        false
      ).blendWith(Color.Black, 0.1f)
    }
  }

  override fun onTrackIndexChanged(new: Int) {
    val track = currentQueue.value.getOrNull(new) ?: return
    uiOnTrackIndexChanged.invoke(new)
    observeLikedState(currentTrack.value.id)

    if (fullscreenVisible) {
      loadFullscreenTrackExtrasIfNeeded(track)
    } else {
      loadedExtrasForTrackKey = null
    }
  }

  override fun onTrackProgressChanged(pos: Long) {
    if (fullscreenVisible) {
      spLyricsController.setProgress(pos)
    }
  }

  fun getHeaderTitle(): Int {
    if (currentContextUri.value == "") return R.string.playing_src_unknown
    var uriSeparated = currentContextUri.value.split(":").drop(1)
    if (uriSeparated.firstOrNull() == "user") uriSeparated = uriSeparated.drop(2)
    return when (uriSeparated.firstOrNull()) {
      "collection" -> R.string.playing_src_library
      "playlist" -> R.string.playing_src_playlist
      "album" -> R.string.playing_src_album
      "artist" -> R.string.playing_src_artist
      "search" -> R.string.playing_src_search
      "station" -> R.string.playing_src_station
      "track" -> R.string.playing_src_track
      "show", "episode" -> R.string.playing_src_show
      else -> R.string.playing_src_unknown
    }
  }

  fun getHeaderText(context: Context): String {
    val uri = currentContextUri.value
    return when {
      uri.contains("collection") -> context.getString(R.string.liked_songs)
      uri.startsWith("spotify:track:") -> currentContext.value.ifEmpty { currentTrack.value.album }
      uri.startsWith("spotify:album:") -> currentContext.value.ifEmpty { currentTrack.value.album }
      uri.startsWith("spotify:station:") -> currentContext.value.ifEmpty { currentTrack.value.album }
      else -> currentContext.value
    }
  }

  fun seekToLyricLineByIndex(index: Int) {
    if (!spLyricsController.currentLyricsSynced) return
    val targetMs = spLyricsController.currentLyricsLines.getOrNull(index)?.startTimeMs ?: return
    seekTo(targetMs)
  }

  fun seekToLyricsLineByTime(time: Long) {
    if (!spLyricsController.currentLyricsSynced) return
    val index = spLyricsController.currentLyricsLines.indexOfLast { it.startTimeMs <= time }
    val targetMs = spLyricsController.currentLyricsLines.getOrNull(index)?.startTimeMs ?: return
    seekTo(targetMs)
  }

  suspend fun calculateDominantColor(
    partnersApi: SpPartnersApi,
    url: String,
    dark: Boolean
  ): Color {
    return try {
      if (imageCache[url] != null) {
        return imageCache[url]!!
      }

      val apiResult =
        partnersApi.fetchExtractedColors(variables = "{\"uris\":[\"$url\"]}").data.extractedColors[0].let {
          if (dark) it.colorRaw else it.colorDark
        }.hex

      Color(android.graphics.Color.parseColor(apiResult)).also { imageCache.put(url, it) }
    } catch (e: Exception) {
      Color.Transparent
    }
  }
}