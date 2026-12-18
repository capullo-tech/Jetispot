package bruhcollective.itaysonlab.jetispot.ui.shared.dynamic_blocks

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import bruhcollective.itaysonlab.jetispot.core.SpPlayerServiceManager
import bruhcollective.itaysonlab.jetispot.ui.dac.LocalDacDelegate
import bruhcollective.itaysonlab.jetispot.ui.hub.LocalPlayerServiceManager
import bruhcollective.itaysonlab.jetispot.ui.navigation.LocalNavigationController
import com.spotify.dac.player.v1.proto.PlayCommand

@Composable
fun DynamicPlayButton(
    command: PlayCommand,
    modifier: Modifier = Modifier,
    navigateUri: String? = null
) {
    val dacDelegate = LocalDacDelegate.current
    val navController = LocalNavigationController.current
    val playerManager = LocalPlayerServiceManager.current
    val isThisContextActive = !navigateUri.isNullOrEmpty() &&
        playerManager != null &&
        playerManager.currentContextUri.value == navigateUri &&
        playerManager.playbackState.value != SpPlayerServiceManager.PlaybackState.Idle
    val isThisContextPlaying = isThisContextActive &&
        playerManager.playbackState.value == SpPlayerServiceManager.PlaybackState.Playing

    FilledIconButton(
        onClick = {
            if (isThisContextActive) {
                playerManager.playPause()
            } else {
                dacDelegate.dispatchPlay(command)
                if (!navigateUri.isNullOrEmpty()) {
                    navController.navigate(navigateUri)
                }
            }
        },
        modifier = modifier.clip(CircleShape)
    ) {
        Icon(
            imageVector = if (isThisContextPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            contentDescription = null
        )
    }
}