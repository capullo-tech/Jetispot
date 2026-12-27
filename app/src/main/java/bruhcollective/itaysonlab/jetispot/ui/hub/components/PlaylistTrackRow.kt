package bruhcollective.itaysonlab.jetispot.ui.hub.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import bruhcollective.itaysonlab.jetispot.core.objs.hub.HubEvent
import bruhcollective.itaysonlab.jetispot.core.objs.hub.HubItem
import bruhcollective.itaysonlab.jetispot.ui.hub.LocalPlayerServiceManager
import bruhcollective.itaysonlab.jetispot.ui.hub.clickableHub
import bruhcollective.itaysonlab.jetispot.ui.shared.MediumText
import bruhcollective.itaysonlab.jetispot.ui.shared.PreviewableAsyncImage
import bruhcollective.itaysonlab.jetispot.ui.shared.Subtext

@Composable
fun PlaylistTrackRow(
    item: HubItem
) {
    val playerManager = LocalPlayerServiceManager.current
    val trackUri = remember(item) {
        (item.events?.click as? HubEvent.PlayFromContext)?.data?.let {
            it.player.options?.skip_to?.track_uri ?: it.uri
        }
    }
    val isPlayingTrack by remember(trackUri, playerManager) {
        derivedStateOf {
            !trackUri.isNullOrEmpty() && playerManager?.currentTrack?.value?.id == trackUri
        }
    }

    val artists = remember(item) {
        if (!item.text?.subtitle.isNullOrEmpty()) {
            item.text!!.subtitle!!
        } else if (item.custom?.get("artists") != null) {
            (item.custom["artists"] as List<Map<String, Any>>).joinToString { it["name"].toString() }
        } else {
            ""
        }
    }

    Row(
        Modifier
            .clickableHub(item)
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        PreviewableAsyncImage(
            imageUrl = item.images?.main?.uri,
            placeholderType = "track",
            size = 48.dp,
            modifier = Modifier
                .align(
                    Alignment.CenterVertically
                )
                .size(48.dp)
        )

        Column(
            Modifier
                .padding(
                    start = 16.dp
                )
                .align(Alignment.CenterVertically)
        ) {
            var drawnTitle = false

            if (!item.text?.title.isNullOrEmpty()) {
                drawnTitle = true
                MediumText(
                    item.text!!.title!!,
                    fontWeight = if (isPlayingTrack) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isPlayingTrack) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
            }

            Subtext(
                artists,
                modifier = Modifier.padding(top = if (drawnTitle) 4.dp else 8.dp),
                maxLines = 1,
            )
        }
    }

}