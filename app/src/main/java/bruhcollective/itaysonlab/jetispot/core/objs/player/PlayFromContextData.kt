package bruhcollective.itaysonlab.jetispot.core.objs.player

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
class PlayFromContextData (
  val uri: String,
  val player: PlayFromContextPlayerData,
)

@JsonClass(generateAdapter = true)
class PlayFromContextPlayerData (
  val context: PfcContextData? = null,
  val options: PfcOptions? = PfcOptions(),
  val state: PfcState? = null,
  val play_origin: Map<String, String> = mapOf(),
)

@JsonClass(generateAdapter = true)
class PfcContextData (
  val url: String? = null,
  val uri: String,
  val metadata: PfcContextMetadata? = null
)

@JsonClass(generateAdapter = true)
class PfcOptions (
  val skip_to: PfcOptSkipTo? = null,
  val player_options_override: PfcStateOptions? = null,
  val seek_to: Long? = null,
)

@JsonClass(generateAdapter = true)
class PfcContextMetadata (
  val context_description: String? = null,
)

@JsonClass(generateAdapter = true)
class PfcOptSkipTo (
  val page_index: Int? = null,
  val track_uri: String? = null,
  val track_uid: String? = null,
  val track_index: Int? = null,
)

@JsonClass(generateAdapter = true)
class PfcState (
  val options: PfcStateOptions? = null
)

@JsonClass(generateAdapter = true)
class PfcStateOptions (
  val shuffling_context: Boolean = false,
  // null leaves the player's current repeat mode untouched
  val repeating_context: Boolean? = null,
  val repeating_track: Boolean? = null,
)