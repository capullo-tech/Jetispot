package bruhcollective.itaysonlab.jetispot.ui.screens.nowplaying.fullscreen

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

@Composable
fun oppositeColorOfSystem(alpha : Float): Color {
    val isSystemInDarkTheme = isSystemInDarkTheme()
    return if (isSystemInDarkTheme) Color.White.copy(alpha = alpha) else Color.Black.copy(alpha = alpha)
}

@Composable
fun systemThemeColor(alpha : Float): Color {
    val isSystemInDarkTheme = isSystemInDarkTheme()
    return if (isSystemInDarkTheme) Color.Black.copy(alpha = alpha) else Color.White.copy(alpha = alpha)
}