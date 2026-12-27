package bruhcollective.itaysonlab.jetispot.ui.screens.nowplaying.fullscreen

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import bruhcollective.itaysonlab.jetispot.core.util.SpUtils
import bruhcollective.itaysonlab.jetispot.ui.screens.nowplaying.NowPlayingViewModel
import bruhcollective.itaysonlab.jetispot.ui.shared.ImagePreview
import coil.compose.AsyncImage
import com.spotify.metadata.Metadata
import kotlin.math.roundToInt

private const val GRADIENT_TEX_W = 128
private const val GRADIENT_TEX_H = 256

private fun renderRadialGradientBitmap(startColor: Int, endColor: Int): ImageBitmap {
  val bmp = Bitmap.createBitmap(GRADIENT_TEX_W, GRADIENT_TEX_H, Bitmap.Config.ARGB_8888)
  val canvas = AndroidCanvas(bmp)
  val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG).apply {
    shader = RadialGradient(
      GRADIENT_TEX_W * 0.2f,
      GRADIENT_TEX_H * 0.55f,
      GRADIENT_TEX_W * 1.3f,
      startColor,
      endColor,
      Shader.TileMode.CLAMP,
    )
  }
  canvas.drawRect(0f, 0f, GRADIENT_TEX_W.toFloat(), GRADIENT_TEX_H.toFloat(), paint)
  return bmp.asImageBitmap()
}

@Composable
fun NowPlayingBackground(
  viewModel: NowPlayingViewModel,
  modifier: Modifier,
) {
  val currentColor = viewModel.currentBgColor.value
  val dominantColorAsBg = animateColorAsState(
    targetValue = if (currentColor == Color.Transparent) MaterialTheme.colorScheme.surface else currentColor,
    label = "nowPlayingBgColor",
  )
  val isSystemInDarkTheme = isSystemInDarkTheme()
  val endColor = if (isSystemInDarkTheme) Color.Black else Color.White

  Spacer(
    modifier.drawWithCache {
      val startArgb = dominantColorAsBg.value.toArgb()
      val endArgb = endColor.toArgb()
      val gradientBitmap = renderRadialGradientBitmap(startArgb, endArgb)
      val dstSize = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt().coerceAtLeast(1))
      onDrawBehind {
        drawImage(
          image = gradientBitmap,
          dstOffset = IntOffset.Zero,
          dstSize = dstSize,
          filterQuality = FilterQuality.Low,
        )
      }
    }
  )
}

@Composable
fun NowPlayingBackgroundItem(
  track: Metadata.Track,
  modifier: Modifier,
) {
  Box(modifier) {
    ImagePreview("track", Modifier.fillMaxSize())
    AsyncImage(
      model = SpUtils.getImageUrl(track.album.coverGroup.imageList.find { it.size == Metadata.Image.Size.LARGE }?.fileId),
      contentDescription = null,
      modifier = Modifier.fillMaxSize(),
      contentScale = ContentScale.Crop,
    )
  }
}