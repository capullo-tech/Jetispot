package bruhcollective.itaysonlab.jetispot.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.view.Window
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.google.accompanist.systemuicontroller.rememberSystemUiController

private tailrec fun Context.findWindow(): Window? =
  when (this) {
    is Activity -> window
    is ContextWrapper -> baseContext.findWindow()
    else -> null
  }

@Composable
fun ApplicationTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  content: @Composable () -> Unit
) {
  val window = LocalView.current.context.findWindow()
  val view = LocalView.current
  val sysUiController = rememberSystemUiController(window)

  // window?.let { WindowCompat.getInsetsController(it, view).isAppearanceLightStatusBars = darkTheme }

  LaunchedEffect(sysUiController, darkTheme) {
    sysUiController.setSystemBarsColor(color = Color.Transparent, darkIcons = !darkTheme)
  }

  val baseShapes = MaterialTheme.shapes
  val shapes = remember(baseShapes) {
    baseShapes.copy(extraSmall = RoundedCornerShape(8.dp))
  }

  MaterialTheme(
    colorScheme = provideColorScheme(darkTheme),
    shapes = shapes,
    content = content
  )
}

@Composable
private fun provideColorScheme(darkTheme: Boolean): ColorScheme {
  return when {
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (darkTheme) {
      dynamicDarkColorScheme(LocalContext.current)
    } else {
      dynamicLightColorScheme(LocalContext.current)
    }

    else -> if (darkTheme) {
      darkColorScheme()
    } else {
      lightColorScheme()
    }
  }
}
