package bruhcollective.itaysonlab.jetispot.core.lyrics

import android.util.Log
import bruhcollective.itaysonlab.jetispot.core.api.LrcLibApi
import bruhcollective.itaysonlab.jetispot.core.api.SpColorLyricsApi
import bruhcollective.itaysonlab.jetispot.core.metadata_db.SpMetadataDb
import bruhcollective.itaysonlab.jetispot.core.objs.lyrics.LrcLibTrack
import com.spotify.lyrics.v2.lyrics.proto.ColorLyricsResponse
import com.spotify.lyrics.v2.lyrics.proto.LyricsResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

data class LyricsTrackQuery(
  val trackId: String,
  val title: String,
  val artists: List<String>,
  val album: String,
  val durationMs: Long,
  val hasSpotifyLyrics: Boolean,
)

@Singleton
class SpLyricsRequester @Inject constructor(
  private val spMetadataDb: SpMetadataDb,
  private val spColorLyricsApi: SpColorLyricsApi,
  private val lrcLibApi: LrcLibApi,
) {
  private val unavailableIds = ConcurrentHashMap.newKeySet<String>()

  suspend fun request(query: LyricsTrackQuery): ColorLyricsResponse? = withContext(Dispatchers.IO) {
    val uri = "lyrics:${query.trackId}"

    if (spMetadataDb.contains(uri)) {
      val cached = runCatching {
        ColorLyricsResponse.parseFrom(spMetadataDb.get(uri))
      }.onFailure { e ->
        Log.w(TAG, "Failed to parse cached lyrics for ${query.trackId}; refetching", e)
      }.getOrNull()

      if (cached != null && cached.hasLyrics() && cached.lyrics.linesList.any { it.words.isNotBlank() }) {
        return@withContext cached
      }
    }

    if (unavailableIds.contains(query.trackId)) {
      return@withContext null
    }

    var hadTransientError = false

    // 1. Primary source: Spotify color-lyrics (when metadata indicates availability)
    if (query.hasSpotifyLyrics) {
      when (val spotifyResult = fetchSpotifyLyrics(query.trackId)) {
        is FetchResult.Found -> {
          spMetadataDb.put(uri, spotifyResult.response.toByteArray())
          return@withContext spotifyResult.response
        }
        FetchResult.NotFound -> Unit
        FetchResult.TransientError -> hadTransientError = true
      }
    }

    // 2. Fallback source: LRCLIB
    when (val lrcResult = fetchLrcLibLyrics(query)) {
      is FetchResult.Found -> {
        spMetadataDb.put(uri, lrcResult.response.toByteArray())
        return@withContext lrcResult.response
      }
      FetchResult.NotFound -> Unit
      FetchResult.TransientError -> hadTransientError = true
    }

    if (!hadTransientError) {
      unavailableIds.add(query.trackId)
    }

    return@withContext null
  }

  private suspend fun fetchSpotifyLyrics(trackId: String): FetchResult {
    return try {
      val response = spColorLyricsApi.getLyrics(spotifyId = trackId)
      if (response.hasLyrics() && response.lyrics.linesList.any { it.words.isNotBlank() }) {
        FetchResult.Found(response)
      } else {
        FetchResult.NotFound
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: HttpException) {
      Log.w(TAG, "Spotify lyrics HTTP ${e.code()} for $trackId")
      if (e.code() == 404) FetchResult.NotFound else FetchResult.TransientError
    } catch (e: Exception) {
      Log.w(TAG, "Failed to fetch Spotify lyrics for $trackId", e)
      FetchResult.TransientError
    }
  }

  private suspend fun fetchLrcLibLyrics(query: LyricsTrackQuery): FetchResult {
    val primaryArtist = query.artists.firstOrNull { it.isNotBlank() }?.trim() ?: return FetchResult.NotFound
    val rawTitle = query.title.trim()
    if (rawTitle.isEmpty()) return FetchResult.NotFound

    val rawAlbum = query.album.trim()
    val durationSec = (query.durationMs / 1000L).toInt().takeIf { it > 0 }
    val normalizedTitle = LrcParser.normalizeTrackTitle(rawTitle)
    val normalizedAlbum = LrcParser.normalizeAlbumName(rawAlbum)

    var hadTransientError = false
    var plainFallback: ColorLyricsResponse? = null

    // Attempt A: exact metadata match
    when (val exact = getLrcLibTrack(primaryArtist, rawTitle, rawAlbum.ifEmpty { null }, durationSec)) {
      is LrcGetResult.Hit -> {
        if (exact.track.instrumental) return FetchResult.NotFound
        val parsed = LrcParser.toColorLyrics(exact.track)
        if (parsed != null) {
          if (parsed.lyrics.syncType != LyricsResponse.SyncType.UNSYNCED) {
            return FetchResult.Found(parsed)
          }
          plainFallback = parsed
        }
      }
      LrcGetResult.NotFound -> Unit
      LrcGetResult.TransientError -> hadTransientError = true
    }

    // Attempt B: stripped remaster/edition suffix match
    if (normalizedTitle != rawTitle || normalizedAlbum != rawAlbum) {
      when (val cleaned = getLrcLibTrack(primaryArtist, normalizedTitle, normalizedAlbum.ifEmpty { null }, durationSec)) {
        is LrcGetResult.Hit -> {
          if (cleaned.track.instrumental && plainFallback == null) return FetchResult.NotFound
          val parsed = LrcParser.toColorLyrics(cleaned.track)
          if (parsed != null) {
            if (parsed.lyrics.syncType != LyricsResponse.SyncType.UNSYNCED) {
              return FetchResult.Found(parsed)
            }
            if (plainFallback == null) plainFallback = parsed
          }
        }
        LrcGetResult.NotFound -> Unit
        LrcGetResult.TransientError -> hadTransientError = true
      }
    }

    // Attempt C: search fallback with strict title/artist/duration verification
    when (val search = searchLrcLibTracks(normalizedTitle, primaryArtist)) {
      is LrcSearchResult.Results -> {
        val candidate = selectBestCandidate(
          candidates = search.tracks,
          normalizedQueryTitle = LrcParser.normalizeForComparison(normalizedTitle),
          normalizedQueryArtists = query.artists.mapNotNull {
            LrcParser.normalizeForComparison(it).takeIf { norm -> norm.isNotEmpty() }
          },
          durationSec = durationSec,
        )
        val parsed = candidate?.let { LrcParser.toColorLyrics(it) }
        if (parsed != null) {
          if (parsed.lyrics.syncType != LyricsResponse.SyncType.UNSYNCED || plainFallback == null) {
            return FetchResult.Found(parsed)
          }
        }
      }
      LrcSearchResult.TransientError -> hadTransientError = true
    }

    if (plainFallback != null) {
      return FetchResult.Found(plainFallback)
    }

    return if (hadTransientError) FetchResult.TransientError else FetchResult.NotFound
  }

  private suspend fun getLrcLibTrack(
    artist: String,
    title: String,
    album: String?,
    durationSec: Int?,
  ): LrcGetResult {
    return try {
      LrcGetResult.Hit(
        lrcLibApi.getLyrics(
          artistName = artist,
          trackName = title,
          albumName = album,
          durationSeconds = durationSec,
        )
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: HttpException) {
      if (e.code() == 404) {
        LrcGetResult.NotFound
      } else {
        Log.w(TAG, "LRCLIB /api/get HTTP ${e.code()} for $artist - $title")
        LrcGetResult.TransientError
      }
    } catch (e: Exception) {
      Log.w(TAG, "LRCLIB /api/get failed for $artist - $title", e)
      LrcGetResult.TransientError
    }
  }

  private suspend fun searchLrcLibTracks(
    title: String,
    artist: String,
  ): LrcSearchResult {
    return try {
      LrcSearchResult.Results(
        lrcLibApi.searchLyrics(
          trackName = title,
          artistName = artist,
        )
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w(TAG, "LRCLIB /api/search failed for $artist - $title", e)
      LrcSearchResult.TransientError
    }
  }

  private fun selectBestCandidate(
    candidates: List<LrcLibTrack>,
    normalizedQueryTitle: String,
    normalizedQueryArtists: List<String>,
    durationSec: Int?,
  ): LrcLibTrack? {
    if (candidates.isEmpty() || normalizedQueryTitle.isEmpty()) return null

    return candidates
      .asSequence()
      .filter { !it.instrumental }
      .filter { !it.syncedLyrics.isNullOrBlank() || !it.plainLyrics.isNullOrBlank() }
      .filter { candidate ->
        val candidateArtist = LrcParser.normalizeForComparison(candidate.artistName.orEmpty())
        candidateArtist.isNotEmpty() && normalizedQueryArtists.any { targetArtist ->
          candidateArtist == targetArtist ||
            candidateArtist.contains(targetArtist) ||
            targetArtist.contains(candidateArtist)
        }
      }
      .filter { candidate ->
        val candidateTitle = LrcParser.normalizeForComparison(
          LrcParser.normalizeTrackTitle(candidate.trackName.orEmpty())
        )
        candidateTitle == normalizedQueryTitle ||
          candidateTitle.startsWith("$normalizedQueryTitle ") ||
          normalizedQueryTitle.startsWith("$candidateTitle ")
      }
      .filter { candidate ->
        if (durationSec == null || candidate.duration == null) {
          true
        } else {
          val delta = abs(candidate.duration - durationSec)
          val maxDelta = if (!candidate.syncedLyrics.isNullOrBlank()) {
            MAX_SYNCED_DURATION_DELTA_SEC
          } else {
            MAX_PLAIN_DURATION_DELTA_SEC
          }
          delta <= maxDelta
        }
      }
      .minWithOrNull(
        compareBy<LrcLibTrack>(
          { if (!it.syncedLyrics.isNullOrBlank()) 0 else 1 },
          { candidate ->
            if (durationSec != null && candidate.duration != null) {
              abs(candidate.duration - durationSec)
            } else {
              Double.MAX_VALUE
            }
          },
        )
      )
  }

  private sealed interface FetchResult {
    data class Found(val response: ColorLyricsResponse) : FetchResult
    data object NotFound : FetchResult
    data object TransientError : FetchResult
  }

  private sealed interface LrcGetResult {
    data class Hit(val track: LrcLibTrack) : LrcGetResult
    data object NotFound : LrcGetResult
    data object TransientError : LrcGetResult
  }

  private sealed interface LrcSearchResult {
    data class Results(val tracks: List<LrcLibTrack>) : LrcSearchResult
    data object TransientError : LrcSearchResult
  }

  companion object {
    private const val TAG = "SpLyricsRequester"
    private const val MAX_SYNCED_DURATION_DELTA_SEC = 10.0
    private const val MAX_PLAIN_DURATION_DELTA_SEC = 18.0
  }
}
