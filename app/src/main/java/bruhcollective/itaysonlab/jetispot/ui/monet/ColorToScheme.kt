package bruhcollective.itaysonlab.jetispot.ui.monet

import androidx.annotation.ColorInt
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import bruhcollective.itaysonlab.jetispot.ui.monet.google.scheme.Scheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

object ColorToScheme {
  private val cache = ConcurrentHashMap<Long, ColorScheme>()

  private fun cacheKey(@ColorInt color: Int, dark: Boolean): Long {
    return (color.toLong() shl 1) or if (dark) 1L else 0L
  }

  fun getCached(@ColorInt color: Int, dark: Boolean): ColorScheme? {
    return cache[cacheKey(color, dark)]
  }

  fun convertSync(@ColorInt color: Int, dark: Boolean): ColorScheme {
    return cache.computeIfAbsent(cacheKey(color, dark)) {
      val scheme = if (dark) Scheme.dark(color) else Scheme.light(color)
      ColorScheme(
        primary = scheme.primary.color(),
        onPrimary = scheme.onPrimary.color(),
        primaryContainer = scheme.primaryContainer.color(),
        onPrimaryContainer = scheme.onPrimaryContainer.color(),
        inversePrimary = scheme.inversePrimary.color(),
        secondary = scheme.secondary.color(),
        onSecondary = scheme.onSecondary.color(),
        secondaryContainer = scheme.secondaryContainer.color(),
        onSecondaryContainer = scheme.onSecondaryContainer.color(),
        tertiary = scheme.tertiary.color(),
        onTertiary = scheme.onTertiary.color(),
        tertiaryContainer = scheme.tertiaryContainer.color(),
        onTertiaryContainer = scheme.onTertiaryContainer.color(),
        background = scheme.background.color(),
        onBackground = scheme.onBackground.color(),
        surface = scheme.surface.color(),
        onSurface = scheme.onSurface.color(),
        surfaceVariant = scheme.surfaceVariant.color(),
        onSurfaceVariant = scheme.onSurfaceVariant.color(),
        surfaceTint = scheme.primary.color(), // defaults to primary, source: https://github.com/flutter/flutter/pull/100153
        inverseSurface = scheme.inverseSurface.color(),
        inverseOnSurface = scheme.inverseOnSurface.color(),
        error = scheme.error.color(),
        onError = scheme.onError.color(),
        errorContainer = scheme.errorContainer.color(),
        onErrorContainer = scheme.onErrorContainer.color(),
        outline = scheme.outline.color(),
        outlineVariant = scheme.outlineVariant.color(),
        scrim = scheme.scrim.color(),
      )
    }
  }

  suspend fun convert(@ColorInt color: Int, dark: Boolean): ColorScheme {
    getCached(color, dark)?.let { return it }
    return withContext(Dispatchers.Default) {
      convertSync(color, dark)
    }
  }
}

private fun Int.color() = Color(this)
