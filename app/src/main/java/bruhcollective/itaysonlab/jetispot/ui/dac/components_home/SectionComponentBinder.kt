package bruhcollective.itaysonlab.jetispot.ui.dac.components_home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import bruhcollective.itaysonlab.jetispot.ui.dac.DacCarouselCardUi
import bruhcollective.itaysonlab.jetispot.ui.dac.LocalDacDelegate
import bruhcollective.itaysonlab.jetispot.ui.ext.dynamicUnpack
import bruhcollective.itaysonlab.jetispot.ui.navigation.LocalNavigationController
import bruhcollective.itaysonlab.jetispot.ui.shared.MediumText
import bruhcollective.itaysonlab.jetispot.ui.shared.PreviewableAsyncImage
import bruhcollective.itaysonlab.jetispot.ui.shared.Subtext
import bruhcollective.itaysonlab.jetispot.ui.shared.navClickable
import com.spotify.home.dac.component.v1.proto.AlbumCardMediumComponent
import com.spotify.home.dac.component.v1.proto.ArtistCardMediumComponent
import com.spotify.home.dac.component.v1.proto.EpisodeCardMediumComponent
import com.spotify.home.dac.component.v1.proto.PlaylistCardMediumComponent
import com.spotify.home.dac.component.v1.proto.SectionComponent
import com.spotify.home.dac.component.v1.proto.ShowCardMediumComponent

private val podcastCardShape = RoundedCornerShape(12.dp)

@Composable
fun CarouselSectionBinder(
  cards: List<DacCarouselCardUi>
) {
  LazyRow(
    contentPadding = PaddingValues(horizontal = 16.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    modifier = Modifier.fillMaxWidth()
  ) {
    items(
      items = cards,
      key = { it.key },
      contentType = { it.imagePlaceholder }
    ) { card ->
      MediumCard(
        title = card.title,
        subtitle = card.subtitle,
        navigateUri = card.navigateUri,
        imageUri = card.imageUri,
        imagePlaceholder = card.imagePlaceholder
      )
    }
  }
}

@Composable
fun SectionComponentBinder(
  item: SectionComponent
) {
  val localDacDelegate = LocalDacDelegate.current

  val list = remember(item, localDacDelegate) {
    localDacDelegate.getUnpackedChildren(item) ?: item.componentsList.map { it.dynamicUnpack() }
  }
  LazyRow(
    contentPadding = PaddingValues(horizontal = 16.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    modifier = Modifier.fillMaxWidth()
  ) {
    itemsIndexed(
      items = list,
      key = { index, listItem ->
        when (listItem) {
          is AlbumCardMediumComponent -> "album_${listItem.navigateUri}_$index"
          is PlaylistCardMediumComponent -> "playlist_${listItem.navigateUri}_$index"
          is ArtistCardMediumComponent -> "artist_${listItem.navigateUri}_$index"
          is EpisodeCardMediumComponent -> "episode_${listItem.navigateUri}_$index"
          is ShowCardMediumComponent -> "show_${listItem.navigateUri}_$index"
          else -> "${listItem.javaClass.simpleName}_$index"
        }
      },
      contentType = { _, listItem -> listItem.javaClass.simpleName }
    ) { _, listItem ->
      when (listItem) {
        is AlbumCardMediumComponent -> MediumCard(
          title = listItem.title,
          subtitle = listItem.subtitle,
          navigateUri = listItem.navigateUri,
          imageUri = listItem.imageUri,
          imagePlaceholder = "album"
        )

        is PlaylistCardMediumComponent -> MediumCard(
          title = listItem.title,
          subtitle = listItem.subtitle,
          navigateUri = listItem.navigateUri,
          imageUri = listItem.imageUri,
          imagePlaceholder = "playlist"
        )

        is ArtistCardMediumComponent -> MediumCard(
          title = listItem.title,
          subtitle = listItem.subtitle,
          navigateUri = listItem.navigateUri,
          imageUri = listItem.imageUri,
          imagePlaceholder = "artist"
        )

        is EpisodeCardMediumComponent -> MediumCard(
          title = listItem.title,
          subtitle = listItem.subtitle,
          navigateUri = listItem.navigateUri,
          imageUri = listItem.imageUri,
          imagePlaceholder = "podcasts"
        )

        is ShowCardMediumComponent -> MediumCard(
          title = listItem.title,
          subtitle = listItem.subtitle,
          navigateUri = listItem.navigateUri,
          imageUri = listItem.imageUri,
          imagePlaceholder = "podcasts"
        )
      }
    }
  }
}

@Composable
fun MediumCard(
  title: String,
  subtitle: String,
  navigateUri: String,
  imageUri: String,
  imagePlaceholder: String
) {
  val navController = LocalNavigationController.current
  val size = 160.dp
  val imageModifier = when (imagePlaceholder) {
    "artist" -> Modifier.size(size).clip(CircleShape)
    "podcasts" -> Modifier.size(size).clip(podcastCardShape)
    else -> Modifier.size(size)
  }
  val textAlignment = if (imagePlaceholder == "artist") Alignment.CenterHorizontally else Alignment.Start

  Column(
    Modifier
      .width(size)
      .clickable { navController.navigate(navigateUri) }) {
    var drawnTitle = false

    PreviewableAsyncImage(
      imageUrl = imageUri,
      placeholderType = imagePlaceholder,
      size = size,
      modifier = imageModifier
    )

    if (title.isNotEmpty()) {
      drawnTitle = true
      MediumText(title, modifier = Modifier.padding(top = 8.dp).align(textAlignment))
    }

    if (subtitle.isNotEmpty()) {
      Subtext(subtitle, modifier = Modifier.padding(top = if (drawnTitle) 4.dp else 8.dp).align(textAlignment))
    }
  }
}
