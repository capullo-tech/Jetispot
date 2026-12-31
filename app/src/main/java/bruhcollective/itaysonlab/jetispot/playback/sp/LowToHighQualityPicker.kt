package bruhcollective.itaysonlab.jetispot.playback.sp

import bruhcollective.itaysonlab.jetispot.core.util.Log
import com.spotify.metadata.Metadata
import xyz.gianlu.librespot.audio.decoders.AudioQuality
import xyz.gianlu.librespot.audio.decoders.NativeDecoders
import xyz.gianlu.librespot.audio.decoders.VorbisOnlyAudioQuality
import xyz.gianlu.librespot.audio.format.AudioQualityPicker
import xyz.gianlu.librespot.audio.format.SuperAudioFormat

class LowToHighQualityPicker(
  private val preferredQualityProvider: () -> AudioQuality
): AudioQualityPicker {
  companion object {
    private val ORDER = arrayOf(AudioQuality.LOW, AudioQuality.NORMAL, AudioQuality.HIGH, AudioQuality.VERY_HIGH, AudioQuality.FLAC)
    private val SUPPORTED_FORMATS = buildList {
      add(SuperAudioFormat.VORBIS)
      add(SuperAudioFormat.MP3)
      if (NativeDecoders.isAvailable()) {
        add(SuperAudioFormat.FLAC)
        add(SuperAudioFormat.AAC)
        add(SuperAudioFormat.EXTENDED_AAC)
      }
    }

    private fun formatPriority(format: SuperAudioFormat): Int = when (format) {
      SuperAudioFormat.FLAC -> 0
      SuperAudioFormat.VORBIS -> 1
      SuperAudioFormat.MP3 -> 2
      SuperAudioFormat.AAC -> 3
      SuperAudioFormat.EXTENDED_AAC -> 4
    }
  }

  private fun List<Metadata.AudioFile>.filterSupported() = filter { it.hasFileId() && it.hasFormat() }
    .filter { SUPPORTED_FORMATS.contains(SuperAudioFormat.get(it.format)) }
    .sortedBy { formatPriority(SuperAudioFormat.get(it.format)) }

  override fun getFile(files: MutableList<Metadata.AudioFile>): Metadata.AudioFile? {
    val preferred = preferredQualityProvider()
    Log.d("LtHQP", "available quality: ${files.joinToString { it.format.name }}, preferred: ${preferred.name}")
    val preferredFiles = preferred.getMatches(files).filterSupported()
    if (preferredFiles.isNotEmpty()) {
      Log.d("LtHQP", "=> found: ${preferredFiles.joinToString { it.format.name }}")
      return preferredFiles[0]
    }

    Log.d("LtHQP", "=> not found, searching for closest fallback")
    val preferredIdx = ORDER.indexOf(preferred).takeIf { it >= 0 } ?: (ORDER.size - 1)
    // Prefer closest lower quality first (e.g. FLAC -> VERY_HIGH -> HIGH -> NORMAL),
    // then search upward only if no lower supported format exists (e.g. LOW AAC -> NORMAL Vorbis).
    for (i in (preferredIdx - 1) downTo 0) {
      val aq = ORDER[i]
      val matches = aq.getMatches(files).filterSupported()
      if (matches.isNotEmpty()) {
        Log.d("LtHQP", "=> [${aq.name}] found: ${matches.joinToString { it.format.name }}")
        return matches[0]
      }
    }
    for (i in (preferredIdx + 1) until ORDER.size) {
      val aq = ORDER[i]
      val matches = aq.getMatches(files).filterSupported()
      if (matches.isNotEmpty()) {
        Log.d("LtHQP", "=> [${aq.name}] found: ${matches.joinToString { it.format.name }}")
        return matches[0]
      }
    }
    Log.d("LtHQP", "=> still not found")
    return null
  }
}