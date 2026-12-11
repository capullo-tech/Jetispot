package bruhcollective.itaysonlab.jetispot.ui.shared

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import bruhcollective.itaysonlab.jetispot.ui.ext.compositeSurfaceElevation
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Scale
import coil.transform.RoundedCornersTransformation

private var cachedPlaceholderColor: Color = Color.Unspecified
private var cachedPlaceholderPainter: ColorPainter? = null

@Composable
private fun rememberPlaceholderPainter(): ColorPainter {
  val color = MaterialTheme.colorScheme.compositeSurfaceElevation(8.dp)
  val cached = cachedPlaceholderPainter
  if (cached != null && cachedPlaceholderColor == color) {
    return cached
  }
  return ColorPainter(color).also {
    cachedPlaceholderColor = color
    cachedPlaceholderPainter = it
  }
}

@Composable
fun PreviewableAsyncImage(
  imageUrl: String?,
  placeholderType: String?,
  modifier: Modifier,
  size: Dp = Dp.Unspecified,
  cornerRadius: Dp = 0.dp,
) {
  if (imageUrl.isNullOrEmpty() || imageUrl == "https://i.scdn.co/image/" || imageUrl.startsWith("spotify:mosaic")) {
    ImagePreview(placeholderType, modifier)
  } else {
    val context = LocalContext.current
    val density = LocalDensity.current
    val placeholderPainter = rememberPlaceholderPainter()
    val sizePx = if (size != Dp.Unspecified) with(density) { size.roundToPx() } else 0
    val cornerRadiusPx = if (cornerRadius > 0.dp) with(density) { cornerRadius.toPx() } else 0f

    val request = remember(context, imageUrl, sizePx, cornerRadiusPx) {
      ImageRequest.Builder(context)
        .data(imageUrl)
        .crossfade(false)
        .apply {
          if (sizePx > 0) {
            size(sizePx, sizePx)
            scale(Scale.FILL)
          }
          if (cornerRadiusPx > 0f) {
            transformations(RoundedCornersTransformation(cornerRadiusPx))
          }
        }
        .build()
    }

    AsyncImage(
      model = request,
      contentDescription = null,
      placeholder = placeholderPainter,
      error = placeholderPainter,
      fallback = placeholderPainter,
      contentScale = ContentScale.Crop,
      modifier = modifier
    )
  }
}

@Composable
fun PreviewableSyncImage(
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
fun ImagePreview(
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
fun ImagePreview(
  of: ImageVector?,
  colorful: Boolean,
  modifier: Modifier
) {
  val bgColor = if (colorful) {
    MaterialTheme.colorScheme.primary
  } else {
    MaterialTheme.colorScheme.compositeSurfaceElevation(8.dp)
  }
  Box(modifier.background(bgColor)) {
    if (of != null) {
      Icon(
        imageVector = of,
        tint = if (colorful) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        contentDescription = null,
        modifier = Modifier
          .fillMaxSize()
          .padding(8.dp)
      )
    }
  }
}

private fun placeholderToIcon(type: String?) = when (type) {
  "artist" -> Icons.Rounded.Mic
  "album" -> Icons.Rounded.Album
  "podcasts" -> Icons.Rounded.Podcasts
  "playlist" -> Icons.Rounded.PlaylistPlay
  "user" -> Icons.Rounded.Person
  else -> Icons.Rounded.Audiotrack
}
