package bruhcollective.itaysonlab.jetispot.ui.hub

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import bruhcollective.itaysonlab.jetispot.core.objs.hub.HubEvent
import bruhcollective.itaysonlab.jetispot.core.objs.hub.HubItem
import bruhcollective.itaysonlab.jetispot.core.util.Log
import bruhcollective.itaysonlab.jetispot.ui.navigation.NavigationController
import bruhcollective.itaysonlab.jetispot.ui.shared.navAndHubClickable
import bruhcollective.itaysonlab.jetispot.ui.shared.navClickable

object HubEventHandler {
  fun handle (navController: NavigationController, delegate: HubScreenDelegate, event: HubEvent) {
    when (event) {
      is HubEvent.NavigateToUri -> {
        if (event.data.uri.startsWith("http")) {
          navController.openInBrowser(event.data.uri)
        } else {
          navController.navigate(event.data.uri)
        }
      }

      is HubEvent.PlayFromContext -> delegate.play(event.data)

      HubEvent.Unknown -> {}
    }
  }
}

@Composable
fun Modifier.clickableHub(item: HubItem): Modifier {
  val clickEvent = item.events?.click
  return navAndHubClickable(enabled = clickEvent != null) { navController, delegate ->
    if (clickEvent != null) {
      HubEventHandler.handle(navController, delegate, clickEvent)
    }
  }
}