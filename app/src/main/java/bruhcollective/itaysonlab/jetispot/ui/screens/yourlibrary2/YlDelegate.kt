package bruhcollective.itaysonlab.jetispot.ui.screens.yourlibrary2

import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf

@Stable
interface YlDelegate {
    fun getCachedDisplayName(ownerUsername: String): String? = null
    suspend fun getDisplayName(ownerUsername: String): String
    fun getCachedPinnedRootlistPicture(uri: String): String? = null
    suspend fun getPinnedRootlistPicture(uri: String): String?
}

val LocalYlDelegate = staticCompositionLocalOf<YlDelegate> { error("YlDelegate should be initialized") }
