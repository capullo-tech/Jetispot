package bruhcollective.itaysonlab.jetispot.ui.dac

import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import com.google.protobuf.MessageLite
import com.spotify.dac.player.v1.proto.PlayCommand

@Stable
interface DacDelegate {
  fun dispatchPlay(command: PlayCommand)
  suspend fun updateRootlistImage(
    uri: String,
    image: String,
    overwrite: Boolean
  )
  fun getUnpackedChildren(parent: MessageLite): List<MessageLite>? = null
}

val LocalDacDelegate = staticCompositionLocalOf<DacDelegate> { error("DacDelegate should be initialized") }
