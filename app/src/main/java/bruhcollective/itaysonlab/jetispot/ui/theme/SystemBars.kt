package bruhcollective.itaysonlab.jetispot.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

val LocalNowPlayingExpanded = compositionLocalOf { false }

@Composable
fun LightStatusBarIconsEffect(enabled: Boolean) {
    val view = LocalView.current
    val darkTheme = isSystemInDarkTheme()
    if (view.isInEditMode) return

    DisposableEffect(view, enabled, darkTheme) {
        val window = view.context.findWindow()
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.isAppearanceLightStatusBars = !darkTheme && !enabled
        onDispose {
            controller?.isAppearanceLightStatusBars = !darkTheme
        }
    }
}
