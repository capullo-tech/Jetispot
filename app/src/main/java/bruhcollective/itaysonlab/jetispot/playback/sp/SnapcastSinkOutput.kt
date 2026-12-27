package bruhcollective.itaysonlab.jetispot.playback.sp

import android.util.Log
import androidx.annotation.Keep
import bruhcollective.itaysonlab.jetispot.core.SnapcastManager
import xyz.gianlu.librespot.player.mixing.output.OutputAudioFormat
import xyz.gianlu.librespot.player.mixing.output.SinkException
import xyz.gianlu.librespot.player.mixing.output.SinkOutput
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

@Keep
class SnapcastSinkOutput : SinkOutput {

    @Volatile
    private var active = false

    @Volatile
    private var bytesPerSec = DEFAULT_BYTES_PER_SEC

    private val backpressureLock = ReentrantLock()
    private val backpressureWake = backpressureLock.newCondition()

    // Lazily allocated only if the legacy byte[] write(...) overload is invoked directly.
    private var fallbackDirectBuffer: ByteBuffer? = null

    override fun start(format: OutputAudioFormat): Boolean {
        if (format.sampleSizeInBits != 16) {
            throw SinkException("Unsupported sample size: ${format.sampleSizeInBits}", null)
        }
        if (format.channels != 2) {
            throw SinkException("Unsupported channel count: ${format.channels}", null)
        }
        val frameBytes = format.channels * (format.sampleSizeInBits / 8)
        bytesPerSec = maxOf(1L, format.sampleRate.toLong() * frameBytes)
        active = true
        SnapcastManager.onAudioOutputStarted(format.sampleRate.toInt())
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
            val remaining = len - pos
            val written = SnapcastManager.writePcmDirect(directBuffer, baseOffset + pos, remaining)
            when {
                written > 0 -> pos += written
                written == 0 -> {
                    // Pace backoff to the remaining audio block duration (8-16 ms) rather than
                    // waking every 5 ms, and wake immediately if stop()/release()/close() is called.
                    val waitMs = ((remaining * 1000L) / bytesPerSec)
                        .coerceIn(MIN_BACKPRESSURE_WAIT_MS, MAX_BACKPRESSURE_WAIT_MS)
                    backpressureLock.withLock {
                        if (!active) return
                        try {
                            backpressureWake.await(waitMs, TimeUnit.MILLISECONDS)
                        } catch (_: InterruptedException) {
                            Thread.currentThread().interrupt()
                            return
                        }
                    }
                }
                else -> return
            }
        }
    }

    override fun setVolume(volume: Float): Boolean = false

    override fun flush() {
    }

    private fun deactivate() {
        active = false
        backpressureLock.withLock {
            backpressureWake.signalAll()
        }
    }

    override fun stop() {
        deactivate()
    }

    override fun release() {
        deactivate()
    }

    override fun close() {
        deactivate()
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
        private const val DEFAULT_BYTES_PER_SEC = 44_100L * 4L
        private const val MIN_BACKPRESSURE_WAIT_MS = 8L
        private const val MAX_BACKPRESSURE_WAIT_MS = 16L
    }
}
