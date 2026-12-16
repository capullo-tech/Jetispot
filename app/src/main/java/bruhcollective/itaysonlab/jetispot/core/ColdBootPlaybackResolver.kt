package bruhcollective.itaysonlab.jetispot.core

import android.util.Log
import bruhcollective.itaysonlab.jetispot.core.api.SpInternalApi
import bruhcollective.itaysonlab.jetispot.core.collection.SpCollectionManager
import bruhcollective.itaysonlab.jetispot.core.collection.db.LocalCollectionDao
import bruhcollective.itaysonlab.jetispot.core.objs.hub.HubEvent
import bruhcollective.itaysonlab.jetispot.core.objs.hub.HubItem
import bruhcollective.itaysonlab.jetispot.core.objs.hub.HubResponse
import bruhcollective.itaysonlab.jetispot.core.util.SpUtils
import com.spotify.metadata.Metadata
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Resolves a playable fallback item on cold boot when [LastPlaybackStore] has no locally saved track yet.
 * Priority: Spotify Listening History -> Liked Songs -> Rootlist playlists.
 */
@Singleton
class ColdBootPlaybackResolver @Inject constructor(
  private val sessionManager: SpSessionManager,
  private val internalApi: SpInternalApi,
  private val metadataRequester: SpMetadataRequester,
  private val localCollectionDao: LocalCollectionDao,
  private val collectionManager: SpCollectionManager,
) {
  data class HistoryCandidate(
    val contextUri: String,
    val contextDescription: String,
    val trackUri: String,
    val title: String,
    val artist: String,
    val artworkUrl: String?,
  )

  suspend fun resolveFallback(): LastPlaybackStore.Snapshot? {
    val session = runCatching { sessionManager.awaitSession() }.getOrElse { th ->
      Log.w(TAG, "Skipping cold-boot fallback: session unavailable (${th.message})")
      return null
    }

    resolveFromListeningHistory()?.let { return it }
    resolveFromLikedSongs(session.username())?.let { return it }
    resolveFromRootlist()?.let { return it }

    Log.d(TAG, "No fallback item found for cold-boot playback")
    return null
  }

  private suspend fun resolveFromListeningHistory(): LastPlaybackStore.Snapshot? {
    val history = runCatching { internalApi.getListeningHistory() }.getOrElse { th ->
      Log.w(TAG, "Listening history fallback failed: ${th.message}")
      return null
    }

    val candidate = extractFromListeningHistory(history) ?: return null
    Log.i(TAG, "Resolved cold-boot fallback from listening history: ${candidate.trackUri.ifEmpty { candidate.contextUri }} in ${candidate.contextUri}")

    val trackMeta = if (candidate.trackUri.startsWith("spotify:track:")) {
      runCatching { metadataRequester.request { raw(listOf(candidate.trackUri)) }.tracks[candidate.trackUri] }.getOrNull()
    } else {
      null
    }

    val episodeMeta = if (candidate.trackUri.startsWith("spotify:episode:")) {
      runCatching { metadataRequester.request { raw(listOf(candidate.trackUri)) }.episodes[candidate.trackUri] }.getOrNull()
    } else {
      null
    }

    val title = trackMeta?.name?.ifEmpty { null }
      ?: episodeMeta?.name?.ifEmpty { null }
      ?: candidate.title
    val artist = trackMeta?.artistList?.takeIf { it.isNotEmpty() }?.joinToString(", ") { it.name }
      ?: candidate.artist
    val album = trackMeta?.album?.name.orEmpty()
    val durationMs = trackMeta?.duration?.toLong()
      ?: episodeMeta?.duration?.toLong()
      ?: 0L
    val artworkUrl = candidate.artworkUrl?.takeIf { it.isNotEmpty() }
      ?: trackMeta?.let { meta ->
        val fileId = meta.album.coverGroup.imageList.find { it.size == Metadata.Image.Size.DEFAULT }?.fileId
          ?: meta.album.coverGroup.imageList.firstOrNull()?.fileId
        SpUtils.getImageUrl(fileId)
      }

    return LastPlaybackStore.Snapshot(
      contextUri = candidate.contextUri,
      contextDescription = candidate.contextDescription,
      trackUri = candidate.trackUri,
      title = title,
      artist = artist,
      album = album,
      durationMs = durationMs,
      positionMs = 0L,
      shuffle = false,
      repeatContext = false,
      repeatTrack = false,
      artworkUrl = artworkUrl,
      isFromLocalStore = false,
    )
  }

  private suspend fun resolveFromLikedSongs(username: String): LastPlaybackStore.Snapshot? {
    val track = runCatching {
      localCollectionDao.getTracks().firstOrNull() ?: run {
        collectionManager.performScanIfEmpty("collection")
        localCollectionDao.getTracks().firstOrNull()
      }
    }.getOrElse { th ->
      Log.w(TAG, "Liked songs fallback failed: ${th.message}")
      return null
    } ?: return null

    val contextUri = "spotify:user:$username:collection"
    Log.i(TAG, "Resolved cold-boot fallback from liked songs: ${track.uri}")

    return LastPlaybackStore.Snapshot(
      contextUri = contextUri,
      contextDescription = "",
      trackUri = track.uri,
      title = track.name,
      artist = parseRawArtists(track.rawArtistsData).ifEmpty { track.mainArtistName },
      album = track.albumName,
      durationMs = track.duration.toLong().coerceAtLeast(0L),
      positionMs = 0L,
      shuffle = false,
      repeatContext = false,
      repeatTrack = false,
      artworkUrl = track.picture.takeIf { it.isNotEmpty() }?.let { "https://i.scdn.co/image/$it" },
      isFromLocalStore = false,
    )
  }

  private suspend fun resolveFromRootlist(): LastPlaybackStore.Snapshot? {
    val playlist = runCatching { localCollectionDao.getRootlist().firstOrNull() }.getOrElse { th ->
      Log.w(TAG, "Rootlist fallback failed: ${th.message}")
      return null
    } ?: return null

    if (!playlist.uri.startsWith("spotify:")) return null
    Log.i(TAG, "Resolved cold-boot fallback from rootlist: ${playlist.uri}")

    return LastPlaybackStore.Snapshot(
      contextUri = playlist.uri,
      contextDescription = playlist.name,
      trackUri = "",
      title = playlist.name,
      artist = playlist.ownerUsername,
      album = "",
      durationMs = 0L,
      positionMs = 0L,
      shuffle = false,
      repeatContext = false,
      repeatTrack = false,
      artworkUrl = playlist.picture.takeIf { it.isNotEmpty() }?.let {
        if (it.startsWith("http")) it else "https://i.scdn.co/image/$it"
      },
      isFromLocalStore = false,
    )
  }

  companion object {
    private const val TAG = "ColdBootPlaybackResolver"

    internal fun extractFromListeningHistory(response: HubResponse): HistoryCandidate? {
      return findFirstPlayable(response.body)
    }

    private fun findFirstPlayable(items: List<HubItem>): HistoryCandidate? {
      for (item in items) {
        val playEvent = item.events?.click as? HubEvent.PlayFromContext
        if (playEvent != null) {
          val data = playEvent.data
          val contextUri = data.player.context?.uri?.takeIf { it.startsWith("spotify:") }
            ?: data.uri.takeIf { it.startsWith("spotify:") }
          if (contextUri != null) {
            val trackUri = data.player.options?.skip_to?.track_uri?.takeIf { it.startsWith("spotify:") }
              ?: data.uri.takeIf { it.startsWith("spotify:track:") || it.startsWith("spotify:episode:") }
              ?: ""
            return HistoryCandidate(
              contextUri = contextUri,
              contextDescription = data.player.context?.metadata?.context_description.orEmpty(),
              trackUri = trackUri,
              title = item.text?.title.orEmpty(),
              artist = item.text?.subtitle.orEmpty(),
              artworkUrl = item.images?.main?.uri?.takeIf { it.isNotEmpty() },
            )
          }
        }
        val children = item.children
        if (!children.isNullOrEmpty()) {
          findFirstPlayable(children)?.let { return it }
        }
      }
      return null
    }

    internal fun parseRawArtists(rawArtistsData: String): String {
      if (rawArtistsData.isEmpty()) return ""
      return rawArtistsData.split("|")
        .mapNotNull { entry -> entry.substringAfter("=", "").takeIf { it.isNotEmpty() } }
        .joinToString(", ")
    }
  }
}
