package bruhcollective.itaysonlab.jetispot.core.lyrics

import bruhcollective.itaysonlab.jetispot.core.objs.lyrics.LrcLibTrack
import com.spotify.lyrics.v2.lyrics.proto.ColorLyricsResponse
import com.spotify.lyrics.v2.lyrics.proto.LyricsResponse
import com.spotify.lyrics.v2.lyrics.proto.LyricsResponse.LyricsLine

object LrcParser {
  private val TIMESTAMP_REGEX = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
  private val OFFSET_REGEX = Regex("""\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)
  private val INLINE_TIMESTAMP_REGEX = Regex("""<\d{1,3}:\d{2}(?:[.:]\d{1,3})?>""")
  private val METADATA_TAG_REGEX = Regex("""^\[[a-zA-Z]+:.*]$""")

  private val EDITION_KEYWORDS =
    """remaster(?:ed)?|feat\.?|ft\.?|featuring|with\s+[^)\]]+|radio\s+edit|single\s+version|album\s+version|deluxe(?:\s+edition)?|bonus(?:\s+track)?|mono|stereo|explicit|clean|from\s+[^)\]]+|anniversary(?:\s+edition)?|reissue|original\s+mix"""

  private val PAREN_EDITION_REGEX = Regex(
    """\s*[(\[](?:[^)\]]*\b(?:$EDITION_KEYWORDS)\b[^)\]]*)[)\]]""",
    RegexOption.IGNORE_CASE,
  )

  private val DASH_EDITION_REGEX = Regex(
    """\s+-\s+.*\b(?:$EDITION_KEYWORDS)\b.*$""",
    RegexOption.IGNORE_CASE,
  )

  private val NON_ALNUM_REGEX = Regex("""[^\p{L}\p{Nd}]+""")

  fun toColorLyrics(track: LrcLibTrack): ColorLyricsResponse? {
    if (track.instrumental) return null

    track.syncedLyrics
      ?.takeIf { it.isNotBlank() }
      ?.let { parseSynced(it, track.id) }
      ?.let { return it }

    track.plainLyrics
      ?.takeIf { it.isNotBlank() }
      ?.let { parsePlain(it, track.id) }
      ?.let { return it }

    return null
  }

  fun parseSynced(lrc: String, providerLyricsId: Long = 0L): ColorLyricsResponse? {
    var offsetMs = 0L
    val parsed = mutableListOf<Pair<Long, String>>()

    for (rawLine in lrc.lineSequence()) {
      val trimmed = rawLine.trim()
      if (trimmed.isEmpty()) continue

      OFFSET_REGEX.find(trimmed)?.let { match ->
        offsetMs = match.groupValues[1].toLongOrNull() ?: 0L
        continue
      }

      val matches = TIMESTAMP_REGEX.findAll(trimmed).toList()
      if (matches.isEmpty()) {
        if (METADATA_TAG_REGEX.matches(trimmed)) continue
        continue
      }

      val words = TIMESTAMP_REGEX.replace(trimmed, "")
        .let { INLINE_TIMESTAMP_REGEX.replace(it, "") }
        .trim()

      for (match in matches) {
        val minutes = match.groupValues[1].toLongOrNull() ?: continue
        val seconds = match.groupValues[2].toLongOrNull() ?: continue
        val fractionRaw = match.groupValues[3]
        val millis = when (fractionRaw.length) {
          0 -> 0L
          1 -> (fractionRaw.toLongOrNull() ?: 0L) * 100L
          2 -> (fractionRaw.toLongOrNull() ?: 0L) * 10L
          else -> fractionRaw.take(3).toLongOrNull() ?: 0L
        }
        val rawTimeMs = minutes * 60_000L + seconds * 1_000L + millis
        val effectiveTimeMs = (rawTimeMs - offsetMs).coerceAtLeast(0L)
        parsed.add(effectiveTimeMs to words)
      }
    }

    if (parsed.none { it.second.isNotBlank() }) return null

    parsed.sortBy { it.first }
    val lines = parsed.map { (timeMs, words) ->
      LyricsLine.newBuilder()
        .setStartTimeMs(timeMs)
        .setWords(words)
        .build()
    }

    return buildResponse(
      syncType = LyricsResponse.SyncType.LINE_SYNCED,
      lines = lines,
      providerLyricsId = providerLyricsId,
    )
  }

  fun parsePlain(plain: String, providerLyricsId: Long = 0L): ColorLyricsResponse? {
    val cleaned = plain.lineSequence()
      .map { it.trim() }
      .toList()
      .dropWhile { it.isBlank() }
      .dropLastWhile { it.isBlank() }

    if (cleaned.none { it.isNotBlank() }) return null

    val lines = mutableListOf<LyricsLine>()
    var previousBlank = false
    for (line in cleaned) {
      val blank = line.isBlank()
      if (blank && previousBlank) continue
      previousBlank = blank
      lines.add(
        LyricsLine.newBuilder()
          .setStartTimeMs(0L)
          .setWords(line)
          .build()
      )
    }

    return buildResponse(
      syncType = LyricsResponse.SyncType.UNSYNCED,
      lines = lines,
      providerLyricsId = providerLyricsId,
    )
  }

  fun normalizeTrackTitle(raw: String): String {
    val cleaned = raw
      .let { PAREN_EDITION_REGEX.replace(it, "") }
      .let { DASH_EDITION_REGEX.replace(it, "") }
      .trim()
    return cleaned.ifEmpty { raw.trim() }
  }

  fun normalizeAlbumName(raw: String): String {
    val cleaned = raw
      .let { PAREN_EDITION_REGEX.replace(it, "") }
      .let { DASH_EDITION_REGEX.replace(it, "") }
      .trim()
    return cleaned.ifEmpty { raw.trim() }
  }

  fun normalizeForComparison(raw: String): String =
    NON_ALNUM_REGEX.replace(raw.lowercase(), " ").trim()

  private fun buildResponse(
    syncType: LyricsResponse.SyncType,
    lines: List<LyricsLine>,
    providerLyricsId: Long,
  ): ColorLyricsResponse {
    return ColorLyricsResponse.newBuilder()
      .setLyrics(
        LyricsResponse.newBuilder()
          .setSyncType(syncType)
          .setProvider("lrclib")
          .setProviderDisplayName("LRCLIB")
          .apply {
            if (providerLyricsId > 0L) {
              setProviderLyricsId(providerLyricsId.toString())
            }
          }
          .addAllLines(lines)
      )
      .build()
  }
}
