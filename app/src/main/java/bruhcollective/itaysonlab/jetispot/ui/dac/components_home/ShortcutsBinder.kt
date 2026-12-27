package bruhcollective.itaysonlab.jetispot.ui.dac.components_home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bruhcollective.itaysonlab.jetispot.ui.dac.DacShortcutUi
import bruhcollective.itaysonlab.jetispot.ui.dac.LocalDacDelegate
import bruhcollective.itaysonlab.jetispot.ui.ext.compositeSurfaceElevation
import bruhcollective.itaysonlab.jetispot.ui.ext.dynamicUnpack
import bruhcollective.itaysonlab.jetispot.ui.navigation.LocalNavigationController
import bruhcollective.itaysonlab.jetispot.ui.shared.PreviewableAsyncImage
import bruhcollective.itaysonlab.jetispot.ui.shared.navClickable
import com.spotify.home.dac.component.v1.proto.AlbumCardShortcutComponent
import com.spotify.home.dac.component.v1.proto.ArtistCardShortcutComponent
import com.spotify.home.dac.component.v1.proto.EpisodeCardShortcutComponent
import com.spotify.home.dac.component.v1.proto.PlaylistCardShortcutComponent
import com.spotify.home.dac.component.v1.proto.ShortcutsSectionComponent
import com.spotify.home.dac.component.v1.proto.ShowCardShortcutComponent

private val shortcutCardShape = RoundedCornerShape(12.dp)

@Composable
fun ShortcutRowBinder(
    left: DacShortcutUi,
    right: DacShortcutUi?,
) {
    val containerColor = MaterialTheme.colorScheme.compositeSurfaceElevation(3.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 8.dp)
    ) {
        Box(
            Modifier
                .weight(1f)
                .padding(end = if (right != null) 8.dp else 0.dp)
        ) {
            ShortcutComponentBinder(
                navigateUri = left.navigateUri,
                imageUrl = left.imageUri,
                imagePlaceholder = left.imagePlaceholder,
                title = left.title,
                containerColor = containerColor,
            )
        }
        if (right != null) {
            Box(Modifier.weight(1f)) {
                ShortcutComponentBinder(
                    navigateUri = right.navigateUri,
                    imageUrl = right.imageUri,
                    imagePlaceholder = right.imagePlaceholder,
                    title = right.title,
                    containerColor = containerColor,
                )
            }
        }
    }
}

@Composable
fun ShortcutsBinder(
    item: ShortcutsSectionComponent
) {
    val localDacDelegate = LocalDacDelegate.current
    val containerColor = MaterialTheme.colorScheme.compositeSurfaceElevation(3.dp)

    val chunkedShortcuts = remember(item, localDacDelegate) {
        (localDacDelegate.getUnpackedChildren(item) ?: item.shortcutsList.map { it.dynamicUnpack() }).chunked(2)
    }

    chunkedShortcuts.forEach { pairs ->
        Row(
            Modifier
                .padding(horizontal = 16.dp)
                .padding(bottom = 8.dp)
        ) {
            pairs.forEachIndexed { xIdx, xItem ->
                Box(
                    Modifier
                        .weight(1f)
                        .padding(end = if (xIdx == 0 && pairs.size == 2) 8.dp else 0.dp)) {
                    when (xItem) {
                        is AlbumCardShortcutComponent -> ShortcutComponentBinder(
                            xItem.navigateUri,
                            xItem.imageUri,
                            "album",
                            xItem.title,
                            containerColor
                        )
                        is PlaylistCardShortcutComponent -> ShortcutComponentBinder(
                            xItem.navigateUri,
                            xItem.imageUri,
                            "playlist",
                            xItem.title,
                            containerColor
                        )
                        is ShowCardShortcutComponent -> ShortcutComponentBinder(
                            xItem.navigateUri,
                            xItem.imageUri,
                            "podcasts",
                            xItem.title,
                            containerColor
                        )
                        is ArtistCardShortcutComponent -> ShortcutComponentBinder(
                            xItem.navigateUri,
                            xItem.imageUri,
                            "artist",
                            xItem.title,
                            containerColor
                        )
                        is EpisodeCardShortcutComponent -> ShortcutComponentBinder(
                            xItem.navigateUri,
                            xItem.imageUri,
                            "podcasts",
                            xItem.title,
                            containerColor
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ShortcutComponentBinder(
    navigateUri: String,
    imageUrl: String,
    imagePlaceholder: String,
    title: String,
    containerColor: Color,
) {
    val navController = LocalNavigationController.current
    Row(
        Modifier
            .height(56.dp)
            .fillMaxWidth()
            .clip(shortcutCardShape)
            .background(containerColor)
            .clickable { navController.navigate(navigateUri) }
    ) {
        PreviewableAsyncImage(
            imageUrl = imageUrl,
            placeholderType = imagePlaceholder,
            size = 56.dp,
            modifier = Modifier.size(56.dp)
        )
        Text(
            title,
            fontSize = 13.sp,
            lineHeight = 18.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.CenterVertically)
                .padding(horizontal = 8.dp)
                .fillMaxWidth(),
        )
    }
}
