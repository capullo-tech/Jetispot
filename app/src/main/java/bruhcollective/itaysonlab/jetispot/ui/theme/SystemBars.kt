package bruhcollective.itaysonlab.jetispot.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

/** Whether the fullscreen now-playing sheet currently covers the screen content. */
val LocalNowPlayingExpanded = compositionLocalOf { false }

/**
 * Forces light (white) status bar icons while [enabled] is true, e.g. while a screen
 * draws dark imagery behind the status bar in light theme. Restores the theme default
 * when disabled or when leaving composition.
 */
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
