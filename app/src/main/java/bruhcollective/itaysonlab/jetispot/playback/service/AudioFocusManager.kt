package bruhcollective.itaysonlab.jetispot.playback.service

import android.content.Context
import android.media.AudioManager
import androidx.core.content.getSystemService
import androidx.media.AudioAttributesCompat
import androidx.media.AudioFocusRequestCompat
import androidx.media.AudioManagerCompat
import bruhcollective.itaysonlab.jetispot.core.SpPlayerManager
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AudioFocusManager @Inject constructor(
  @ApplicationContext private val appContext: Context,
  private val spPlayerManager: SpPlayerManager,
) : AudioManager.OnAudioFocusChangeListener {
  private val audioManager = appContext.getSystemService<AudioManager>()!!

  @Volatile
  private var pausedByTransientLoss = false

  @Volatile
  private var ducked = false

  private val audioAttributes = AudioAttributesCompat.Builder().apply {
    setUsage(AudioAttributesCompat.USAGE_MEDIA)
    setContentType(AudioAttributesCompat.CONTENT_TYPE_MUSIC)
  }.build()

  private val focusRequest = AudioFocusRequestCompat.Builder(AudioManagerCompat.AUDIOFOCUS_GAIN).apply {
    setAudioAttributes(audioAttributes)
    setOnAudioFocusChangeListener(this@AudioFocusManager)
  }.build()

  fun requestFocus() {
    pausedByTransientLoss = false
    restoreDuckIfNeeded()
    AudioManagerCompat.requestAudioFocus(audioManager, focusRequest)
  }

  fun abandonFocus(fromPause: Boolean = false) {
    // Keep the focus listener registered during a transient loss (e.g. phone call) so
    // AUDIOFOCUS_GAIN still fires to resume playback when the interruption ends.
    if (fromPause && pausedByTransientLoss) return
    pausedByTransientLoss = false
    restoreDuckIfNeeded()
    AudioManagerCompat.abandonAudioFocusRequest(audioManager, focusRequest)
  }

  private fun restoreDuckIfNeeded() {
    if (ducked) {
      ducked = false
      spPlayerManager.playerNullable()?.volumeUp(DUCK_VOLUME_DELTA)
    }
  }

  override fun onAudioFocusChange(focusChange: Int) {
    val player = spPlayerManager.playerNullable()
    when (focusChange) {
      AudioManager.AUDIOFOCUS_LOSS -> {
        pausedByTransientLoss = false
        restoreDuckIfNeeded()
        player?.pause()
        AudioManagerCompat.abandonAudioFocusRequest(audioManager, focusRequest)
      }
      AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
        val wasPlaying = runCatching {
          player?.stateWrapper?.state?.let { it.isPlaying && !it.isPaused } == true
        }.getOrDefault(false)
        pausedByTransientLoss = wasPlaying
        if (wasPlaying) {
          player?.pause()
        }
      }
      AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
        if (!ducked && player != null) {
          ducked = true
          player.volumeDown(DUCK_VOLUME_DELTA)
        }
      }
      AudioManager.AUDIOFOCUS_GAIN -> {
        restoreDuckIfNeeded()
        if (pausedByTransientLoss) {
          pausedByTransientLoss = false
          player?.play()
        }
      }
    }
  }

  private companion object {
    const val DUCK_VOLUME_DELTA = 24 // out of 64 steps
  }
}