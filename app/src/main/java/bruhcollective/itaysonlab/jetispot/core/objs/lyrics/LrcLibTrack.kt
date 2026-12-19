package bruhcollective.itaysonlab.jetispot.core.objs.lyrics

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class LrcLibTrack(
  val id: Long = 0L,
  val trackName: String? = null,
  val artistName: String? = null,
  val albumName: String? = null,
  val duration: Double? = null,
  val instrumental: Boolean = false,
  val plainLyrics: String? = null,
  val syncedLyrics: String? = null,
)
