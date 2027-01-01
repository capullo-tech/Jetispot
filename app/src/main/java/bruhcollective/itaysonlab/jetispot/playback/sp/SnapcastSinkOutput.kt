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

    @Volatile
    private var currentFormat: OutputAudioFormat? = null

    @Volatile
    private var usingSnapcast = false

    private val directSink = AndroidSinkOutput()
    private val backpressureLock = ReentrantLock()
    private val backpressureWake = backpressureLock.newCondition()

    // Lazily allocated only if the legacy byte[] write(...) overload is invoked in Snapcast mode.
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
        currentFormat = format
        active = true
        SnapcastManager.onAudioOutputStarted(format.sampleRate.toInt())

        val wantSnapcast = SnapcastManager.shouldUseSnapcastOutput()
        if (wantSnapcast) {
            directSink.release()
            usingSnapcast = true
            Log.i(TAG, "Audio output started in Snapcast mode (${format.sampleRate.toInt()}:${format.sampleSizeInBits}:${format.channels})")
        } else {
            directSink.start(format)
            usingSnapcast = false
            Log.i(TAG, "Audio output started in direct AndroidSinkOutput mode (${format.sampleRate.toInt()}:${format.sampleSizeInBits}:${format.channels}, 0 remote Snapcast clients)")
        }
        return true
    }

    override fun supportsDirectBuffer(): Boolean = true

    override fun write(buffer: ByteBuffer, offset: Int, len: Int) {
        if (!active || len <= 0) return
        if (syncRoutingModeIfNeeded()) {
            writeDirectInternal(buffer, offset, len)
        } else {
            directSink.write(buffer, offset, len)
        }
    }

    override fun write(buffer: ByteArray, offset: Int, len: Int) {
        if (!active || len <= 0) return
        if (syncRoutingModeIfNeeded()) {
            val direct = ensureFallbackCapacity(len)
            direct.clear()
            direct.put(buffer, offset, len)
            direct.flip()
            writeDirectInternal(direct, 0, len)
        } else {
            directSink.write(buffer, offset, len)
        }
    }

    /**
     * Checks whether remote Snapcast clients are connected and switches seamlessly between
     * direct [AndroidSinkOutput] and Snapcast server output on the single AudioSink writer thread.
     *
     * @return `true` if PCM should be routed to Snapcast, `false` for direct [AndroidSinkOutput].
     */
    private fun syncRoutingModeIfNeeded(): Boolean {
        val wantSnapcast = SnapcastManager.shouldUseSnapcastOutput()
        if (wantSnapcast == usingSnapcast) return usingSnapcast

        if (wantSnapcast) {
            directSink.release()
            usingSnapcast = true
            Log.i(TAG, "Switched audio output: Direct AndroidSinkOutput -> Snapcast (remote client connected)")
        } else {
            val fmt = currentFormat
            if (fmt != null) {
                try {
                    directSink.start(fmt)
                    usingSnapcast = false
                    Log.i(TAG, "Switched audio output: Snapcast -> Direct AndroidSinkOutput (0 remote clients)")
                } catch (e: Exception) {
                    Log.w(TAG, "Failed switching back to direct AndroidSinkOutput; staying on Snapcast", e)
                }
            }
        }
        return usingSnapcast
    }

    private fun writeDirectInternal(directBuffer: ByteBuffer, baseOffset: Int, len: Int) {
        var pos = 0
        while (pos < len && active) {
            if (!SnapcastManager.shouldUseSnapcastOutput()) {
                // Remote client disconnected while blocked on Snapcast backpressure; switch immediately
                val fmt = currentFormat
                if (fmt != null) {
                    try {
                        directSink.start(fmt)
                        usingSnapcast = false
                        Log.i(TAG, "Switched audio output mid-write: Snapcast -> Direct AndroidSinkOutput")
                        directSink.write(directBuffer, baseOffset + pos, len - pos)
                        return
                    } catch (e: Exception) {
                        Log.w(TAG, "Mid-write fallback to direct AndroidSinkOutput failed", e)
                    }
                }
            }
            val remaining = len - pos
            val written = SnapcastManager.writePcmDirect(directBuffer, baseOffset + pos, remaining)
            when {
                written > 0 -> pos += written
                written == 0 -> {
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
        if (!usingSnapcast) {
            directSink.flush()
        }
    }

    private fun deactivate() {
        active = false
        directSink.release()
        backpressureLock.withLock {
            backpressureWake.signalAll()
        }
    }

    override fun stop() {
        active = false
        directSink.stop()
        backpressureLock.withLock {
            backpressureWake.signalAll()
        }
    }

    override fun release() {
        deactivate()
    }

    override fun close() {
        deactivate()
        currentFormat = null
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
