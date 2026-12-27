package bruhcollective.itaysonlab.jetispot.ui.screens.yourlibrary2

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import bruhcollective.itaysonlab.jetispot.R
import bruhcollective.itaysonlab.jetispot.core.collection.db.model2.CollectionAlbum
import bruhcollective.itaysonlab.jetispot.core.collection.db.model2.CollectionArtist
import bruhcollective.itaysonlab.jetispot.core.collection.db.model2.CollectionEntry
import bruhcollective.itaysonlab.jetispot.core.collection.db.model2.CollectionPinnedItem
import bruhcollective.itaysonlab.jetispot.core.collection.db.model2.CollectionShow
import bruhcollective.itaysonlab.jetispot.core.collection.db.model2.PredefCeType
import bruhcollective.itaysonlab.jetispot.core.collection.db.model2.rootlist.CollectionRootlistItem
import bruhcollective.itaysonlab.jetispot.ui.shared.ImagePreview
import bruhcollective.itaysonlab.jetispot.ui.shared.PreviewableAsyncImage

private val libraryThumbShape = RoundedCornerShape(8.dp)

@Composable
fun YlUiRenderer(
  item: LibraryUiItem,
  modifier: Modifier
) {
  if (item.isPinned) {
    Row(modifier) {
      val isPredef = item.predefType != null && item.predefType != PredefCeType.ROOTLIST
      if (isPredef) {
        ImagePreview(
          when (item.predefType) {
            PredefCeType.COLLECTION -> Icons.Rounded.Favorite
            PredefCeType.EPISODES -> Icons.Rounded.Podcasts
            PredefCeType.YOUR_EPISODES -> Icons.Rounded.Bookmark
            PredefCeType.ROOTLIST, null -> Icons.Rounded.PlaylistPlay
          },
          true,
          modifier = Modifier
            .size(64.dp)
            .clip(libraryThumbShape)
        )
      } else if (item.imageUrl.isNullOrEmpty()) {
        ImagePreview(
          Icons.Rounded.Photo,
          false,
          modifier = Modifier
            .size(64.dp)
            .clip(libraryThumbShape)
        )
      } else {
        PreviewableAsyncImage(
          imageUrl = item.imageUrl,
          placeholderType = item.imagePlaceholder,
          size = 64.dp,
          modifier = Modifier
            .size(64.dp)
            .clip(libraryThumbShape)
        )
      }

      Column(
        Modifier
          .padding(start = 16.dp)
          .align(Alignment.CenterVertically)
      ) {
        Text(
          text = when (item.predefType) {
            PredefCeType.COLLECTION -> stringResource(R.string.liked_songs)
            PredefCeType.EPISODES -> stringResource(R.string.new_episodes)
            PredefCeType.YOUR_EPISODES -> stringResource(R.string.your_episodes)
            else -> item.title
          },
          maxLines = 1,
          overflow = TextOverflow.Ellipsis
        )
        Row(Modifier.padding(top = 4.dp)) {
          Icon(
            Icons.Rounded.PushPin,
            tint = MaterialTheme.colorScheme.primary,
            contentDescription = null,
            modifier = Modifier
              .size(16.dp)
              .align(Alignment.CenterVertically)
          )
          Text(
            text = when (item.predefType) {
              PredefCeType.COLLECTION -> stringResource(R.string.liked_songs_desc, item.predefDyn)
              PredefCeType.EPISODES -> stringResource(R.string.new_episodes_desc, item.predefDyn)
              PredefCeType.YOUR_EPISODES -> stringResource(R.string.saved_episodes)
              else -> item.subtitle.orEmpty()
            },
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
              .padding(start = 6.dp)
              .align(Alignment.CenterVertically)
          )
        }
      }
    }
  } else {
    YLRGenericItem(
      picUrl = item.imageUrl.orEmpty(),
      picCircle = item.isCircle,
      picPlaceholder = item.imagePlaceholder,
      title = item.title,
      subtitle = item.subtitle,
      modifier = modifier
    )
  }
}

@Composable
fun YlRenderer(
  item: CollectionEntry,
  modifier: Modifier
) {
  when (item) {
    is CollectionPinnedItem -> YLRPinned(item, modifier)
    is CollectionRootlistItem -> YLRRootlist(item, modifier)
    is CollectionAlbum -> YLRAlbum(item, modifier)
    is CollectionArtist -> YLRArtist(item, modifier)
    is CollectionShow -> YLRShow(item, modifier)
    else -> Text(item.toString())
  }
}

@Composable
fun YLRPinned(
  item: CollectionPinnedItem,
  modifier: Modifier
) {
  if (item.predefType == PredefCeType.COLLECTION && item.predefDyn.toIntOrNull() == 0) return

  val ylDelegate = LocalYlDelegate.current
  val cachedOwner = if (item.predefType == PredefCeType.ROOTLIST) {
    ylDelegate.getCachedDisplayName(item.subtitle)
  } else null
  var ownerUsername by remember(item.subtitle) { mutableStateOf(cachedOwner ?: item.subtitle) }

  if (item.predefType == PredefCeType.ROOTLIST && cachedOwner == null) {
    LaunchedEffect(item.subtitle) {
      ownerUsername = ylDelegate.getDisplayName(item.subtitle)
    }
  }

  Row(modifier) {
    val isPredef = item.predefType != null

    if (isPredef && item.predefType != PredefCeType.ROOTLIST) {
      ImagePreview(
        when (item.predefType) {
          PredefCeType.COLLECTION -> Icons.Rounded.Favorite
          PredefCeType.EPISODES -> Icons.Rounded.Podcasts
          PredefCeType.YOUR_EPISODES -> Icons.Rounded.Bookmark
          PredefCeType.ROOTLIST, null -> Icons.Rounded.PlaylistPlay
        },
        true,
        modifier = Modifier
          .size(64.dp)
          .clip(libraryThumbShape)
      )
    } else {
      if (item.picture.isEmpty()) {
        val uri = item.ceUri()
        val cachedPic = ylDelegate.getCachedPinnedRootlistPicture(uri)
        var pic by remember(uri) { mutableStateOf(cachedPic) }

        if (pic == null) {
          LaunchedEffect(uri) {
            pic = ylDelegate.getPinnedRootlistPicture(uri)
          }
        }

        if (pic == null) {
          ImagePreview(
            Icons.Rounded.Photo,
            false,
            modifier = Modifier
              .size(64.dp)
              .clip(libraryThumbShape)
          )
        } else {
          PreviewableAsyncImage(
            imageUrl = pic,
            placeholderType = "playlist",
            size = 64.dp,
            modifier = Modifier
              .size(64.dp)
              .clip(libraryThumbShape)
          )
        }
      } else {
        PreviewableAsyncImage(
          imageUrl = "https://i.scdn.co/image/${item.picture}",
          placeholderType = "playlist",
          size = 64.dp,
          modifier = Modifier
            .size(64.dp)
            .clip(libraryThumbShape)
        )
      }
    }

    Column(
      Modifier
        .padding(start = 16.dp)
        .align(Alignment.CenterVertically)) {
      Text(text = when (item.predefType) {
        PredefCeType.COLLECTION -> stringResource(R.string.liked_songs)
        PredefCeType.EPISODES -> stringResource(R.string.new_episodes)
        PredefCeType.YOUR_EPISODES -> stringResource(R.string.your_episodes)
        else -> item.name
      }, maxLines = 1, overflow = TextOverflow.Ellipsis)
      Row(Modifier.padding(top = 4.dp)) {
        Icon(Icons.Rounded.PushPin, tint = MaterialTheme.colorScheme.primary, contentDescription = null, modifier = Modifier
          .size(16.dp)
          .align(Alignment.CenterVertically))
        Text(
          text = when (item.predefType) {
            PredefCeType.COLLECTION -> stringResource(R.string.liked_songs_desc, item.predefDyn)
            PredefCeType.EPISODES -> stringResource(R.string.new_episodes_desc, item.predefDyn)
            PredefCeType.YOUR_EPISODES -> stringResource(R.string.saved_episodes)
            PredefCeType.ROOTLIST -> ownerUsername
            else -> item.subtitle
          },
          color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier
            .padding(start = 6.dp)
            .align(Alignment.CenterVertically)
        )
      }
    }
  }
}

@Composable
fun YLRRootlist(
  item: CollectionRootlistItem,
  modifier: Modifier
) {
  if (item.name.isEmpty()) return
  val localYlDelegate = LocalYlDelegate.current
  val cachedOwner = localYlDelegate.getCachedDisplayName(item.ownerUsername)
  var playlistOwner by remember(item.ownerUsername) { mutableStateOf(cachedOwner ?: item.ownerUsername) }

  if (cachedOwner == null) {
    LaunchedEffect(item.ownerUsername) {
      playlistOwner = localYlDelegate.getDisplayName(item.ownerUsername)
    }
  }

  YLRGenericItem(
    picUrl = item.picture,
    picCircle = false,
    picPlaceholder = "playlist",
    title = item.name,
    subtitle = playlistOwner,
    modifier = modifier
  )
}

@Composable
fun YLRAlbum(
  item: CollectionAlbum,
  modifier: Modifier
) {
  val artistsText = remember(item.rawArtistsData) {
    item.rawArtistsData.split("|").joinToString { it.split("=")[1] }
  }
  YLRGenericItem(
    picUrl = "https://i.scdn.co/image/${item.picture}",
    picCircle = false,
    picPlaceholder = "album",
    title = item.name,
    subtitle = artistsText,
    modifier = modifier
  )
}

@Composable
fun YLRArtist(
  item: CollectionArtist,
  modifier: Modifier
) {
  YLRGenericItem(
    picUrl = "https://i.scdn.co/image/${item.picture}",
    picCircle = true,
    picPlaceholder = "artist",
    title = item.name,
    subtitle = null,
    modifier = modifier
  )
}

@Composable
fun YLRShow(
  item: CollectionShow,
  modifier: Modifier
) {
  YLRGenericItem(
    picUrl = "https://i.scdn.co/image/${item.picture}",
    picCircle = false,
    picPlaceholder = "podcast",
    title = item.name,
    subtitle = item.publisher,
    modifier = modifier
  )
}

@Composable
fun YLRGenericItem(
  picUrl: String,
  picCircle: Boolean,
  picPlaceholder: String,
  title: String,
  subtitle: String?,
  modifier: Modifier
) {
  Row(modifier) {
    PreviewableAsyncImage(
      imageUrl = picUrl,
      placeholderType = picPlaceholder,
      size = 64.dp,
      modifier = Modifier
        .size(64.dp)
        .clip(if (picCircle) CircleShape else libraryThumbShape)
    )

    Column(
      Modifier
        .padding(start = 16.dp)
        .align(Alignment.CenterVertically)) {
      Text(text = title, maxLines = 1, overflow = TextOverflow.Ellipsis)
      if (!subtitle.isNullOrEmpty()) {
        Text(
          text = subtitle,
          color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.padding(top = 4.dp)
        )
      }
    }
  }
}