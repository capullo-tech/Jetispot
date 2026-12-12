package bruhcollective.itaysonlab.jetispot.core

import android.os.Looper
import bruhcollective.itaysonlab.jetispot.playback.service.refl.SpReflect
import bruhcollective.itaysonlab.jetispot.playback.sp.LowToHighQualityPicker
import bruhcollective.itaysonlab.jetispot.playback.sp.SnapcastSinkOutput
import bruhcollective.itaysonlab.jetispot.proto.AudioNormalization
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import xyz.gianlu.librespot.audio.decoders.AudioQuality
import xyz.gianlu.librespot.player.Player
import xyz.gianlu.librespot.player.PlayerConfiguration
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SpPlayerManager @Inject constructor(
  private val sessionManager: SpSessionManager,
  private val configurationManager: SpConfigurationManager,
  private val snapcastManager: SnapcastManager,
) {
  @Volatile
  private var _player: Player? = null
  private var _playerReflect: SpReflect? = null
  private val playerLock = Any()
  @Volatile
  private var playerReady = CompletableDeferred<Player>()

  fun reflect(): SpReflect {
    _player ?: error("Player not yet created!")

    if (_playerReflect == null) {
      _playerReflect = SpReflect { _player!! }
    }

    return _playerReflect!!
  }

  fun isPlayerAvailable () = _player != null
  fun playerNullable() = _player

  private fun protoQualityToLibrespot(src: bruhcollective.itaysonlab.jetispot.proto.AudioQuality) = when (src) {
    bruhcollective.itaysonlab.jetispot.proto.AudioQuality.LOW -> AudioQuality.LOW
    bruhcollective.itaysonlab.jetispot.proto.AudioQuality.NORMAL -> AudioQuality.NORMAL
    bruhcollective.itaysonlab.jetispot.proto.AudioQuality.HIGH -> AudioQuality.HIGH
    bruhcollective.itaysonlab.jetispot.proto.AudioQuality.VERY_HIGH -> AudioQuality.VERY_HIGH
    bruhcollective.itaysonlab.jetispot.proto.AudioQuality.FLAC -> AudioQuality.FLAC
    else -> AudioQuality.VERY_HIGH
  }

  fun createPlayer() {
    if (_player != null) return
    verifyNotMainThread {
      synchronized(playerLock) {
        if (_player != null) return@synchronized
        snapcastManager.start { _player }
        val created = Player(PlayerConfiguration.Builder().apply {
          setOutput(PlayerConfiguration.AudioOutput.CUSTOM)
          setOutputClass(SnapcastSinkOutput::class.java.name)

          val config = configurationManager.syncPlayerConfig()
          setCrossfadeDuration(config.crossfade)
          setEnableNormalisation(config.normalization)
          setAutoplayEnabled(config.autoplay)
          setPreloadEnabled(config.preload)

          setPreferredQualityPicker(LowToHighQualityPicker {
            protoQualityToLibrespot(configurationManager.syncPlayerConfig().preferredQuality)
          })

          setPreferredQuality(protoQualityToLibrespot(config.preferredQuality))

          setNormalisationPregain(when (config.normalizationLevel) {
            AudioNormalization.QUIET -> -5f
            AudioNormalization.BALANCED -> 3f
            AudioNormalization.LOUD -> 6f
            else -> 3f
          })

          //setVolumeSteps(100)
          //setInitialVolume(100)
        }.build(), sessionManager.session)
        _player = created
        snapcastManager.attachPlayer(created)
        if (playerReady.isCompleted) {
          playerReady = CompletableDeferred(created)
        } else {
          playerReady.complete(created)
        }
      }
    }
  }

  fun player(): Player {
    _player?.let { return it }
    if (Looper.getMainLooper() == Looper.myLooper()) {
      error("Player not yet created!")
    }
    return runBlocking { withTimeout(20_000L) { playerReady.await() } }
  }

  fun release () = verifyNotMainThread {
    synchronized(playerLock) {
      _player?.close()
      _player = null
      _playerReflect = null
      playerReady = CompletableDeferred()
      snapcastManager.stop()
    }
  }

  //

  private fun <T> verifyNotMainThread (block: () -> T): T {
    if (Looper.getMainLooper() == Looper.myLooper()) throw IllegalStateException("This should be run only on the non-UI thread!")
    return block()
  }
}