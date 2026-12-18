package bruhcollective.itaysonlab.jetispot.playback.sp

import android.util.Log
import androidx.annotation.Keep
import bruhcollective.itaysonlab.jetispot.core.SnapcastManager
import xyz.gianlu.librespot.player.mixing.output.OutputAudioFormat
import xyz.gianlu.librespot.player.mixing.output.SinkException
import xyz.gianlu.librespot.player.mixing.output.SinkOutput
import java.nio.ByteBuffer

/**
 * Custom librespot-java [SinkOutput] that feeds decoded PCM frames directly into the in-process
 * [SnapcastManager] via a reusable [ByteBuffer.allocateDirect] buffer (replacing the legacy
 * `mkfifo` pipe + external `libsnapserver.so` subprocess).
 *
 * Implements blocking backpressure against [JniPcmStream]'s bounded ring buffer so librespot-java's
 * decoder loop is paced at 1x real-time without dropping audio frames.
 */
@Keep
class SnapcastSinkOutput : SinkOutput {

    @Volatile
    private var active = false

    private var directBuffer: ByteBuffer = ByteBuffer.allocateDirect(INITIAL_DIRECT_BUFFER_BYTES)

    override fun start(format: OutputAudioFormat): Boolean {
        if (format.sampleSizeInBits != 16) {
            throw SinkException("Unsupported sample size: ${format.sampleSizeInBits}", null)
        }
        if (format.channels != 2) {
            throw SinkException("Unsupported channel count: ${format.channels}", null)
        }
        active = true
        SnapcastManager.onAudioOutputStarted()
        Log.i(TAG, "SnapcastSinkOutput started (${format.sampleRate.toInt()}:${format.sampleSizeInBits}:${format.channels})")
        return true
    }

    override fun write(buffer: ByteArray, offset: Int, len: Int) {
        if (!active || len <= 0) return

        ensureCapacity(len)
        directBuffer.clear()
        directBuffer.put(buffer, offset, len)
        directBuffer.flip()

        var pos = 0
        while (pos < len && active) {
            val written = SnapcastManager.writePcmDirect(directBuffer, pos, len - pos)
            when {
                written > 0 -> pos += written
                written == 0 -> {
                    // Ring buffer is full: pace librespot-java's decoder loop cleanly.
                    try {
                        Thread.sleep(BACKPRESSURE_SLEEP_MS)
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        return
                    }
                }
                else -> {
                    // SnapcastServer is not running; drop remaining bytes without stalling shutdown.
                    return
                }
            }
        }
    }

    // Returning false lets librespot-java apply software volume gain in MixingLine before writing
    // PCM to Snapcast, so Spotify Connect volume controls work across all synced Snapcast clients.
    override fun setVolume(volume: Float): Boolean = false

    override fun flush() {
        // JniPcmStream drains at real-time cadence; no local AudioTrack buffer to flush.
    }

    override fun stop() {
        active = false
    }

    override fun release() {
        active = false
    }

    override fun close() {
        active = false
    }

    private fun ensureCapacity(requiredBytes: Int) {
        if (directBuffer.capacity() < requiredBytes) {
            directBuffer = ByteBuffer.allocateDirect(requiredBytes)
        }
    }

    companion object {
        private const val TAG = "SnapcastSinkOutput"
        private const val INITIAL_DIRECT_BUFFER_BYTES = 16 * 1024
        private const val BACKPRESSURE_SLEEP_MS = 5L
    }
}
