package bruhcollective.itaysonlab.jetispot.core.lyrics

import android.util.Log
import bruhcollective.itaysonlab.jetispot.core.api.SpColorLyricsApi
import bruhcollective.itaysonlab.jetispot.core.metadata_db.SpMetadataDb
import com.spotify.lyrics.v2.lyrics.proto.ColorLyricsResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SpLyricsRequester @Inject constructor(
  private val spMetadataDb: SpMetadataDb,
  private val spColorLyricsApi: SpColorLyricsApi
) {
  suspend fun request(track: String) = withContext(Dispatchers.IO) {
    val uri = "lyrics:$track"

    if (spMetadataDb.contains(uri)) {
      val cached = runCatching {
        ColorLyricsResponse.parseFrom(spMetadataDb.get(uri))
      }.onFailure { e ->
        Log.w("SpLyricsRequester", "Failed to parse cached lyrics for $track; refetching", e)
      }.getOrNull()

      if (cached != null) {
        return@withContext cached
      }
    }

    val response = try {
      spColorLyricsApi.getLyrics(spotifyId = track)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w("SpLyricsRequester", "Failed to fetch lyrics for $track", e)
      return@withContext null
    }

    if (response.hasLyrics()) {
      spMetadataDb.put(uri, response.toByteArray())
      return@withContext response
    } else {
      return@withContext null
    }
  }
}