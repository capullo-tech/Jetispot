package bruhcollective.itaysonlab.jetispot.core

import android.content.Context
import bruhcollective.itaysonlab.jetispot.core.objs.player.PfcContextData
import bruhcollective.itaysonlab.jetispot.core.objs.player.PfcContextMetadata
import bruhcollective.itaysonlab.jetispot.core.objs.player.PfcOptSkipTo
import bruhcollective.itaysonlab.jetispot.core.objs.player.PfcOptions
import bruhcollective.itaysonlab.jetispot.core.objs.player.PfcStateOptions
import bruhcollective.itaysonlab.jetispot.core.objs.player.PlayFromContextPlayerData
import com.tencent.mmkv.MMKV
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LastPlaybackStore @Inject constructor(
  @ApplicationContext private val appContext: Context,
) {
  private val kv by lazy { MMKV.mmkvWithID("last_playback") }
  private val coverFile get() = File(appContext.filesDir, COVER_FILE)

  @Volatile
  private var latestContextDescription: Pair<String, String>? = null

  data class Snapshot(
    val contextUri: String,
    val contextDescription: String,
    val trackUri: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val positionMs: Long,
    val shuffle: Boolean,
    val repeatContext: Boolean,
    val repeatTrack: Boolean,
    val artworkUrl: String? = null,
    val isFromLocalStore: Boolean = true,
  ) {
    fun toPlayFromContextPlayerData(includeSeek: Boolean = true): PlayFromContextPlayerData {
      val resumeAsSingleTrack = includeSeek &&
        contextUri.startsWith("spotify:station:") &&
        trackUri.startsWith("spotify:track:")
      val effectiveContextUri = if (resumeAsSingleTrack) trackUri else contextUri
      return PlayFromContextPlayerData(
        context = PfcContextData(
          url = "context://$effectiveContextUri",
          uri = effectiveContextUri,
          metadata = contextDescription.takeIf { it.isNotEmpty() && !resumeAsSingleTrack }
            ?.let { PfcContextMetadata(context_description = it) },
        ),
        options = PfcOptions(
          skip_to = trackUri.takeIf { it.isNotEmpty() && !resumeAsSingleTrack }?.let { PfcOptSkipTo(track_uri = it) },
          player_options_override = PfcStateOptions(
            shuffling_context = shuffle,
            repeating_context = repeatContext,
            repeating_track = repeatTrack,
          ),
          seek_to = positionMs.takeIf { includeSeek && it > 0L },
        ),
      )
    }
  }

  fun saveTrack(
    contextUri: String,
    trackUri: String,
    title: String,
    artist: String,
    album: String,
    durationMs: Long,
    positionMs: Long,
    shuffle: Boolean,
    repeatContext: Boolean,
    repeatTrack: Boolean,
    cover: ByteArray?,
  ) {
    if (kv.decodeString(K_CONTEXT_URI) != contextUri) {
      val matchingDesc = latestContextDescription?.takeIf { it.first == contextUri }?.second
      if (matchingDesc != null) {
        kv.encode(K_CONTEXT_DESCRIPTION, matchingDesc)
      } else {
        kv.removeValueForKey(K_CONTEXT_DESCRIPTION)
      }
    }
    kv.encode(K_CONTEXT_URI, contextUri)
    kv.encode(K_TRACK_URI, trackUri)
    kv.encode(K_TITLE, title)
    kv.encode(K_ARTIST, artist)
    kv.encode(K_ALBUM, album)
    kv.encode(K_DURATION, durationMs)
    kv.encode(K_POSITION, positionMs)
    kv.encode(K_SHUFFLE, shuffle)
    kv.encode(K_REPEAT_CONTEXT, repeatContext)
    kv.encode(K_REPEAT_TRACK, repeatTrack)
    runCatching {
      if (cover != null && cover.isNotEmpty()) coverFile.writeBytes(cover) else coverFile.delete()
    }
  }

  fun saveContextDescription(contextUri: String, description: String) {
    latestContextDescription = contextUri to description
    if (kv.decodeString(K_CONTEXT_URI) == contextUri) {
      kv.encode(K_CONTEXT_DESCRIPTION, description)
    }
  }

  fun savePosition(positionMs: Long) {
    if (positionMs >= 0) kv.encode(K_POSITION, positionMs)
  }

  fun savePlayerOptions(shuffle: Boolean, repeatContext: Boolean, repeatTrack: Boolean) {
    kv.encode(K_SHUFFLE, shuffle)
    kv.encode(K_REPEAT_CONTEXT, repeatContext)
    kv.encode(K_REPEAT_TRACK, repeatTrack)
  }

  fun saveProgress(positionMs: Long, shuffle: Boolean, repeatContext: Boolean, repeatTrack: Boolean) {
    savePosition(positionMs)
    savePlayerOptions(shuffle, repeatContext, repeatTrack)
  }

  fun load(): Snapshot? {
    val contextUri = kv.decodeString(K_CONTEXT_URI).orEmpty()
    val trackUri = kv.decodeString(K_TRACK_URI).orEmpty()
    if (!contextUri.startsWith("spotify:") || !trackUri.startsWith("spotify:")) return null

    val durationMs = kv.decodeLong(K_DURATION, 0L)
    var positionMs = kv.decodeLong(K_POSITION, 0L).coerceAtLeast(0L)
    if (durationMs > 0 && positionMs >= durationMs - END_THRESHOLD_MS) positionMs = 0L

    return Snapshot(
      contextUri = contextUri,
      contextDescription = kv.decodeString(K_CONTEXT_DESCRIPTION).orEmpty(),
      trackUri = trackUri,
      title = kv.decodeString(K_TITLE).orEmpty(),
      artist = kv.decodeString(K_ARTIST).orEmpty(),
      album = kv.decodeString(K_ALBUM).orEmpty(),
      durationMs = durationMs,
      positionMs = positionMs,
      shuffle = kv.decodeBool(K_SHUFFLE, false),
      repeatContext = kv.decodeBool(K_REPEAT_CONTEXT, false),
      repeatTrack = kv.decodeBool(K_REPEAT_TRACK, false),
    )
  }

  fun loadCover(): ByteArray? = runCatching { coverFile.takeIf { it.exists() }?.readBytes() }.getOrNull()

  fun clear() {
    kv.clearAll()
    runCatching { coverFile.delete() }
  }

  private companion object {
    const val COVER_FILE = "last_playback_cover"
    const val END_THRESHOLD_MS = 3_000L

    const val K_CONTEXT_URI = "context_uri"
    const val K_CONTEXT_DESCRIPTION = "context_description"
    const val K_TRACK_URI = "track_uri"
    const val K_TITLE = "title"
    const val K_ARTIST = "artist"
    const val K_ALBUM = "album"
    const val K_DURATION = "duration"
    const val K_POSITION = "position"
    const val K_SHUFFLE = "shuffle"
    const val K_REPEAT_CONTEXT = "repeat_context"
    const val K_REPEAT_TRACK = "repeat_track"
  }
}
