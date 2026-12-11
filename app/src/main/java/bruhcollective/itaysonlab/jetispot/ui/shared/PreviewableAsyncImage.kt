package bruhcollective.itaysonlab.jetispot.ui.shared

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage

@Composable
fun PreviewableAsyncImage (
  imageUrl: String?,
  placeholderType: String?,
  modifier: Modifier
) {
  if (imageUrl.isNullOrEmpty() || imageUrl == "https://i.scdn.co/image/" || imageUrl.startsWith("spotify:mosaic")) {
    Box(modifier) {
      ImagePreview(placeholderType, Modifier.fillMaxSize())
    }
  } else {
    var isLoaded by remember(imageUrl) { mutableStateOf(false) }

    Box(modifier) {
      if (!isLoaded) {
        ImagePreview(placeholderType, Modifier.fillMaxSize())
      }
      AsyncImage(
        model = imageUrl,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        onSuccess = { isLoaded = true },
        modifier = Modifier.fillMaxSize()
      )
    }
  }
}

@Composable
fun PreviewableSyncImage (
  imageBitmap: ImageBitmap?,
  placeholderType: String?,
  modifier: Modifier
) {
  if (imageBitmap != null) {
    Image(bitmap = imageBitmap, contentScale = ContentScale.Crop, contentDescription = null, modifier = modifier)
  } else {
    ImagePreview(placeholderType, modifier)
  }
}

@Stable
@Composable
fun ImagePreview (
  of: String?,
  modifier: Modifier
) {
  ImagePreview(
    if (of != "none") placeholderToIcon(of) else null,
    false,
    modifier
  )
}

@Stable
@Composable
fun ImagePreview (
  of: ImageVector?,
  colorful: Boolean,
  modifier: Modifier
) {
  Surface(tonalElevation = if (colorful) 0.dp else 8.dp, color = if (colorful) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface, modifier = modifier) {
    if (of != null) {
      Box(Modifier.fillMaxSize()) {
        Icon(imageVector = of, tint = if (colorful) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, contentDescription = null, modifier = Modifier.fillMaxSize().padding(8.dp))
      }
    }
  }
}

private fun placeholderToIcon (type: String?) = when (type) {
  "artist" -> Icons.Rounded.Mic
  "album" -> Icons.Rounded.Album
  "podcasts" -> Icons.Rounded.Podcasts
  "playlist" -> Icons.Rounded.PlaylistPlay
  "user" -> Icons.Rounded.Person
  else -> Icons.Rounded.Audiotrack
}