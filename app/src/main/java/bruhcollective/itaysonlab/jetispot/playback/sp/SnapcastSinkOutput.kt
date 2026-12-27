package bruhcollective.itaysonlab.jetispot.playback.sp

import android.util.Log
import androidx.annotation.Keep
import bruhcollective.itaysonlab.jetispot.core.SnapcastManager
import xyz.gianlu.librespot.player.mixing.output.OutputAudioFormat
import xyz.gianlu.librespot.player.mixing.output.SinkException
import xyz.gianlu.librespot.player.mixing.output.SinkOutput
import java.nio.ByteBuffer

@Keep
class SnapcastSinkOutput : SinkOutput {

    @Volatile
    private var active = false

    // Lazily allocated only if the legacy byte[] write(...) overload is invoked directly.
    private var fallbackDirectBuffer: ByteBuffer? = null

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

    override fun supportsDirectBuffer(): Boolean = true

    override fun write(buffer: ByteBuffer, offset: Int, len: Int) {
        if (!active || len <= 0) return
        writeDirectInternal(buffer, offset, len)
    }

    override fun write(buffer: ByteArray, offset: Int, len: Int) {
        if (!active || len <= 0) return

        val direct = ensureFallbackCapacity(len)
        direct.clear()
        direct.put(buffer, offset, len)
        direct.flip()
        writeDirectInternal(direct, 0, len)
    }

    private fun writeDirectInternal(directBuffer: ByteBuffer, baseOffset: Int, len: Int) {
        var pos = 0
        while (pos < len && active) {
            val written = SnapcastManager.writePcmDirect(directBuffer, baseOffset + pos, len - pos)
            when {
                written > 0 -> pos += written
                written == 0 -> {
                    try {
                        Thread.sleep(BACKPRESSURE_SLEEP_MS)
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        return
                    }
                }
                else -> return
            }
        }
    }

    override fun setVolume(volume: Float): Boolean = false

    override fun flush() {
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

    private fun ensureFallbackCapacity(requiredBytes: Int): ByteBuffer {
        val current = fallbackDirectBuffer
        if (current != null && current.capacity() >= requiredBytes) {
            return current
        }
        return ByteBuffer.allocateDirect(maxOf(requiredBytes, INITIAL_DIRECT_BUFFER_BYTES)).also {
            fallbackDirectBuffer = it
        }
    }

    companion object {
        private const val TAG = "SnapcastSinkOutput"
        private const val INITIAL_DIRECT_BUFFER_BYTES = 16 * 1024
        private const val BACKPRESSURE_SLEEP_MS = 5L
    }
}
