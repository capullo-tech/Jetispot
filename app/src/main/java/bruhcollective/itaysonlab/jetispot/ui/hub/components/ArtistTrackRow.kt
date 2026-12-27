package bruhcollective.itaysonlab.jetispot.ui.hub.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
fun ArtistTrackRow(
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

    Row(
      Modifier
        .clickableHub(item)
        .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            text = (item.custom!!["rowNumber"] as Double).toInt().toString(),
            color = if (isPlayingTrack) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .align(Alignment.CenterVertically)
                .padding(end = 16.dp)
        )

        PreviewableAsyncImage(
            imageUrl = item.images?.main?.uri,
            placeholderType = item.images?.main?.placeholder,
            size = 48.dp,
            modifier = Modifier
              .align(Alignment.CenterVertically)
              .size(48.dp)
        )

        Column(
          Modifier
            .align(Alignment.CenterVertically)
            .padding(start = 16.dp)) {
            var drawnTitle = false

            if (!item.text?.title.isNullOrEmpty()) {
                drawnTitle = true
                MediumText(
                    item.text!!.title!!,
                    fontWeight = if (isPlayingTrack) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isPlayingTrack) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
            }

            if (!item.text?.subtitle.isNullOrEmpty()) {
                Subtext(
                    item.text!!.subtitle!!,
                    modifier = Modifier.padding(top = if (drawnTitle) 4.dp else 8.dp)
                )
            }
        }
    }
}