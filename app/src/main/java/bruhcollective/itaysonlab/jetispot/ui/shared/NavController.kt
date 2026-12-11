package bruhcollective.itaysonlab.jetispot.ui.shared

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import bruhcollective.itaysonlab.jetispot.ui.hub.HubScreenDelegate
import bruhcollective.itaysonlab.jetispot.ui.hub.LocalHubScreenDelegate
import bruhcollective.itaysonlab.jetispot.ui.navigation.LocalNavigationController
import bruhcollective.itaysonlab.jetispot.ui.navigation.NavigationController

@Composable
fun Modifier.navClickable(
    enabled: Boolean = true,
    enableRipple: Boolean = true,
    onClick: (NavigationController) -> Unit
): Modifier {
    val navController = LocalNavigationController.current

    return if (enableRipple) {
        this.clickable(enabled = enabled) {
            onClick(navController)
        }
    } else {
        this.clickable(
            enabled = enabled,
            indication = null,
            interactionSource = remember { MutableInteractionSource() },
        ) {
            onClick(navController)
        }
    }
}

@Composable
fun Modifier.navAndHubClickable(
    enabled: Boolean = true,
    enableRipple: Boolean = true,
    onClick: (NavigationController, HubScreenDelegate) -> Unit
): Modifier {
    val navController = LocalNavigationController.current
    val hubScreenDelegate = LocalHubScreenDelegate.current

    return if (enableRipple) {
        this.clickable(enabled = enabled) {
            onClick(navController, hubScreenDelegate)
        }
    } else {
        this.clickable(
            enabled = enabled,
            indication = null,
            interactionSource = remember { MutableInteractionSource() },
        ) {
            onClick(navController, hubScreenDelegate)
        }
    }
}
