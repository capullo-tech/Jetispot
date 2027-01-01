package bruhcollective.itaysonlab.jetispot.playback.sp

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import androidx.annotation.FloatRange
import androidx.annotation.VisibleForTesting
import okio.IOException
import xyz.gianlu.librespot.player.mixing.output.OutputAudioFormat
import xyz.gianlu.librespot.player.mixing.output.SinkException
import xyz.gianlu.librespot.player.mixing.output.SinkOutput
import java.nio.ByteBuffer

class AndroidSinkOutput : SinkOutput {
  @Volatile
  private var track: AudioTrack? = null
  @Volatile
  private var lastVolume = -1F
  private val lifecycleLock = Any()

  override fun start(format: OutputAudioFormat): Boolean {
    if (format.sampleSizeInBits != 16) throw SinkException("Unsupported SampleSize", null)
    if (format.channels < 1 || format.channels > 2) throw SinkException("Unsupported Number of Channels", null)

    val sampleRate = format.sampleRate.toInt()
    val channelMask = if (format.channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
    val frameBytes = format.channels * (format.sampleSizeInBits / 8)

    val minBufferSize = AudioTrack.getMinBufferSize(
      sampleRate,
      channelMask,
      AudioFormat.ENCODING_PCM_16BIT
    )
    if (minBufferSize <= 0) {
      throw SinkException("Invalid AudioTrack minBufferSize=$minBufferSize for $sampleRate Hz", null)
    }

    val targetBufferBytes = ((sampleRate.toLong() * frameBytes * TARGET_BUFFER_MS) / 1000L).toInt()
    val bufferSize = maxOf(minBufferSize * 2, targetBufferBytes)

    val audioAttributes = AudioAttributes.Builder()
      .setUsage(AudioAttributes.USAGE_MEDIA)
      .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
      .build()

    val audioFormat = AudioFormat.Builder()
      .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
      .setSampleRate(sampleRate)
      .setChannelMask(channelMask)
      .build()

    val created = try {
      AudioTrack.Builder()
        .setAudioAttributes(audioAttributes)
        .setAudioFormat(audioFormat)
        .setBufferSizeInBytes(bufferSize)
        .setTransferMode(AudioTrack.MODE_STREAM)
        .build()
    } catch (e: UnsupportedOperationException) {
      throw SinkException("AudioTrack creation failed in Sink: ", e.cause)
    }

    synchronized(lifecycleLock) {
      releaseTrackLocked()
      if (lastVolume != -1F) created.setVolume(lastVolume)
      created.play()
      track = created
    }
    return true
  }

  override fun supportsDirectBuffer(): Boolean = true

  override fun write(buffer: ByteBuffer, offset: Int, len: Int) {
    val audioTrack = track ?: return
    if (len <= 0) return

    buffer.position(offset)
    buffer.limit(offset + len)
    var remaining = len
    while (remaining > 0) {
      if (track !== audioTrack) return
      val written = try {
        audioTrack.write(buffer, remaining, AudioTrack.WRITE_BLOCKING)
      } catch (_: IllegalStateException) {
        return
      }
      if (written < 0) {
        if (track !== audioTrack) return
        throwTrackWriteError(written)
      }
      if (written == 0) break
      remaining -= written
    }
  }

  override fun write(buffer: ByteArray, offset: Int, len: Int) {
    val audioTrack = track ?: return
    if (len <= 0) return
    val res = try {
      audioTrack.write(buffer, offset, len, AudioTrack.WRITE_BLOCKING)
    } catch (_: IllegalStateException) {
      return
    }
    if (res < 0 && track === audioTrack) throwTrackWriteError(res)
  }

  private fun throwTrackWriteError(code: Int): Nothing {
    when (code) {
      AudioTrack.ERROR -> throw IOException("Generic Operation Failure while writing Track")
      AudioTrack.ERROR_BAD_VALUE -> throw IOException("Invalid value used while writing Track")
      AudioTrack.ERROR_DEAD_OBJECT -> throw IOException("Track Object has died in the meantime")
      AudioTrack.ERROR_INVALID_OPERATION -> throw IOException("Failure due to improper use of Track Object methods")
      else -> throw IOException("Unknown AudioTrack write error: $code")
    }
  }

  override fun flush() {
    synchronized(lifecycleLock) {
      val audioTrack = track ?: return
      runCatching {
        if (audioTrack.playState == AudioTrack.PLAYSTATE_PLAYING) {
          audioTrack.pause()
          audioTrack.flush()
          audioTrack.play()
        } else {
          audioTrack.flush()
        }
      }
    }
  }

  override fun setVolume(@FloatRange(from = 0.0, to = 1.0) volume: Float): Boolean {
    lastVolume = volume
    track?.let { runCatching { it.setVolume(volume) } }
    return true
  }

  override fun release() {
    synchronized(lifecycleLock) {
      releaseTrackLocked()
    }
  }

  override fun stop() {
    synchronized(lifecycleLock) {
      val audioTrack = track ?: return
      runCatching {
        if (audioTrack.playState != AudioTrack.PLAYSTATE_STOPPED) {
          audioTrack.stop()
        }
      }
    }
  }

  override fun close() {
    release()
  }

  private fun releaseTrackLocked() {
    val old = track ?: return
    track = null
    runCatching {
      if (old.playState != AudioTrack.PLAYSTATE_STOPPED) {
        old.pause()
        old.flush()
        old.stop()
      }
    }
    runCatching { old.release() }
  }

  @VisibleForTesting
  fun getPlayState() = track?.playState

  private companion object {
    const val TARGET_BUFFER_MS = 60L
  }
}
