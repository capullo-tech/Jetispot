package bruhcollective.itaysonlab.jetispot.ui.dac.components_home

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import bruhcollective.itaysonlab.jetispot.ui.dac.DacToolbarActionUi
import bruhcollective.itaysonlab.jetispot.ui.dac.DacToolbarUi
import bruhcollective.itaysonlab.jetispot.ui.dac.LocalDacDelegate
import bruhcollective.itaysonlab.jetispot.ui.ext.dynamicUnpack
import bruhcollective.itaysonlab.jetispot.ui.navigation.LocalNavigationController
import bruhcollective.itaysonlab.jetispot.ui.shared.PreviewableAsyncImage
import com.spotify.home.dac.component.v1.proto.ToolbarItemFeedComponent
import com.spotify.home.dac.component.v1.proto.ToolbarItemListeningHistoryComponent
import com.spotify.home.dac.component.v1.proto.ToolbarItemSettingsComponent
import com.spotify.home.dac.component.v2.proto.ToolbarComponentV2

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DacToolbarBinder(
  toolbar: DacToolbarUi
) {
  TopAppBar(
    title = {
      Text(toolbar.dayPartMessage, fontWeight = FontWeight.SemiBold)
    },
    actions = {
      toolbar.actions.forEach { action ->
        val icon = when (action.kind) {
          DacToolbarActionUi.Kind.Feed -> Icons.Rounded.Notifications
          DacToolbarActionUi.Kind.History -> Icons.Rounded.History
          DacToolbarActionUi.Kind.Settings -> Icons.Rounded.Settings
        }
        ToolbarItem(icon, action.navigateUri, action.title)
      }
    },
    modifier = Modifier.statusBarsPadding(),
    windowInsets = WindowInsets(top = 0.dp),
    navigationIcon = {
      val profileUri = toolbar.profileImageUri
      if (profileUri != null) {
        val navController = LocalNavigationController.current
        IconButton(
          onClick = { navController.navigate("spotify:config") },
          modifier = Modifier.padding(start = 8.dp, end = 6.dp)
        ) {
          PreviewableAsyncImage(
            imageUrl = profileUri,
            placeholderType = "user",
            size = 36.dp,
            modifier = Modifier
              .size(36.dp)
              .border(1.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
              .clip(CircleShape)
          )
        }
      }
    }
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolbarComponent2Binder(
  item: ToolbarComponentV2
) {
  val localDacDelegate = LocalDacDelegate.current
  val unpackedItems = remember(item, localDacDelegate) {
    localDacDelegate.getUnpackedChildren(item) ?: item.itemsList.map { it.dynamicUnpack() }
  }
  TopAppBar(title = {
    Text(item.dayPartMessage, fontWeight = FontWeight.SemiBold)
  }, actions = {
    unpackedItems.forEach { protoItem ->
      when (protoItem) {
        is ToolbarItemFeedComponent -> ToolbarItem(Icons.Rounded.Notifications, protoItem.navigateUri, protoItem.title)
        is ToolbarItemListeningHistoryComponent -> ToolbarItem(Icons.Rounded.History, protoItem.navigateUri, protoItem.title)
        is ToolbarItemSettingsComponent -> ToolbarItem(Icons.Rounded.Settings, protoItem.navigateUri, protoItem.title)
      }
    }
  }, modifier = Modifier.statusBarsPadding(), windowInsets = WindowInsets(top = 0.dp), navigationIcon = {
    val navController = LocalNavigationController.current
    IconButton(onClick = {
      navController.navigate("spotify:config")
    }, modifier = Modifier.padding(start = 8.dp, end = 6.dp)) {
      PreviewableAsyncImage(imageUrl = item.profileButton.imageUri, placeholderType = "user", size = 36.dp, modifier = Modifier.size(36.dp).border(1.dp, MaterialTheme.colorScheme.onSurface, CircleShape).clip(CircleShape))
    }
  })
}

@Composable
private fun ToolbarItem(
  icon: ImageVector,
  navigateTo: String,
  contentDesc: String
) {
  val navController = LocalNavigationController.current

  IconButton(onClick = {
    navController.navigate(navigateTo)
  }) {
    Icon(icon, contentDescription = contentDesc)
  }
}