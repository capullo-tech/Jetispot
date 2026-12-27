package bruhcollective.itaysonlab.jetispot.core

import bruhcollective.itaysonlab.jetispot.proto.AudioQuality

data class SnapcastCodecProfile(
    val codec: String,
    val chunkMs: Int,
    val sampleFormat: String = DEFAULT_SAMPLE_FORMAT,
) {
    val codecName: String
        get() = codec.substringBefore(':')

    companion object {
        const val DEFAULT_SAMPLE_RATE = 44_100
        const val DEFAULT_SAMPLE_FORMAT = "${DEFAULT_SAMPLE_RATE}:16:2"

        // flac:2 uses 1152-frame (26.1 ms) blocks instead of flac:3's 4096-frame (92.9 ms) blocks,
        // preventing client-side AAudio underruns while benefiting from verify=0 in lib-snapcast-android.
        const val FLAC_CODEC = "flac:2"
        const val FLAC_CHUNK_MS = 20

        const val OPUS_LOW_CODEC = "opus:BITRATE:64000,COMPLEXITY:3"
        const val OPUS_NORMAL_CODEC = "opus:BITRATE:96000,COMPLEXITY:3"
        const val OPUS_HIGH_CODEC = "opus:BITRATE:160000,COMPLEXITY:3"
        const val OPUS_VERY_HIGH_CODEC = "opus:BITRATE:320000,COMPLEXITY:5"
        const val OPUS_CHUNK_MS = 40

        fun sampleFormatFor(sampleRate: Int): String {
            val safeRate = if (sampleRate > 0) sampleRate else DEFAULT_SAMPLE_RATE
            return "$safeRate:16:2"
        }

        fun forQuality(
            quality: AudioQuality,
            sampleRate: Int = DEFAULT_SAMPLE_RATE,
            supportedServerCodecs: Collection<String>? = null,
        ): SnapcastCodecProfile {
            val format = sampleFormatFor(sampleRate)
            val opusSupported = supportedServerCodecs == null || supportedServerCodecs.contains("opus")
            val flacSupported = supportedServerCodecs == null || supportedServerCodecs.contains("flac")

            val preferred = when (quality) {
                AudioQuality.LOW -> SnapcastCodecProfile(OPUS_LOW_CODEC, OPUS_CHUNK_MS, format)
                AudioQuality.NORMAL -> SnapcastCodecProfile(OPUS_NORMAL_CODEC, OPUS_CHUNK_MS, format)
                AudioQuality.HIGH -> SnapcastCodecProfile(OPUS_HIGH_CODEC, OPUS_CHUNK_MS, format)
                AudioQuality.VERY_HIGH -> SnapcastCodecProfile(OPUS_VERY_HIGH_CODEC, OPUS_CHUNK_MS, format)
                AudioQuality.FLAC -> SnapcastCodecProfile(FLAC_CODEC, FLAC_CHUNK_MS, format)
                AudioQuality.UNRECOGNIZED -> SnapcastCodecProfile(OPUS_VERY_HIGH_CODEC, OPUS_CHUNK_MS, format)
            }

            if (preferred.codecName == "opus" && !opusSupported) {
                return if (flacSupported) {
                    SnapcastCodecProfile(FLAC_CODEC, FLAC_CHUNK_MS, format)
                } else {
                    SnapcastCodecProfile("pcm", OPUS_CHUNK_MS, format)
                }
            }
            if (preferred.codecName == "flac" && !flacSupported) {
                return SnapcastCodecProfile("pcm", OPUS_CHUNK_MS, format)
            }
            return preferred
        }
    }
}
