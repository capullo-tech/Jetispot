package bruhcollective.itaysonlab.jetispot.core.api

import bruhcollective.itaysonlab.jetispot.core.objs.lyrics.LrcLibTrack
import retrofit2.http.GET
import retrofit2.http.Query

interface LrcLibApi {
  @GET("/api/get")
  suspend fun getLyrics(
    @Query("artist_name") artistName: String,
    @Query("track_name") trackName: String,
    @Query("album_name") albumName: String? = null,
    @Query("duration") durationSeconds: Int? = null,
  ): LrcLibTrack

  @GET("/api/search")
  suspend fun searchLyrics(
    @Query("track_name") trackName: String,
    @Query("artist_name") artistName: String? = null,
  ): List<LrcLibTrack>
}
