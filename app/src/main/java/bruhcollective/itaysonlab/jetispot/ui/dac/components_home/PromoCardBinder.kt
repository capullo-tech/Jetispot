package bruhcollective.itaysonlab.jetispot.ui.dac.components_home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import bruhcollective.itaysonlab.jetispot.ui.dac.DacUiItem
import bruhcollective.itaysonlab.jetispot.ui.ext.compositeSurfaceElevation
import bruhcollective.itaysonlab.jetispot.ui.monet.ColorToScheme
import bruhcollective.itaysonlab.jetispot.ui.navigation.LocalNavigationController
import bruhcollective.itaysonlab.jetispot.ui.shared.MediumText
import bruhcollective.itaysonlab.jetispot.ui.shared.PreviewableAsyncImage
import bruhcollective.itaysonlab.jetispot.ui.shared.Subtext
import bruhcollective.itaysonlab.jetispot.ui.shared.dynamic_blocks.DynamicPlayButton
import bruhcollective.itaysonlab.jetispot.ui.shared.navClickable
import com.spotify.dac.player.v1.proto.PlayCommand
import com.spotify.home.dac.component.v1.proto.PromoCardHomeComponent

@Composable
fun PromoCardUiBinder(
    item: DacUiItem.PromoCard
) {
    PromoCardContent(
        title = item.title,
        subtitle = item.subtitle,
        gradientColorInt = item.gradientColorInt,
        navigateUri = item.navigateUri,
        logoImageUri = item.logoImageUri,
        imagePlaceholder = item.imagePlaceholder,
        playCommand = item.playCommand,
    )
}

@Composable
fun PromoCardBinder(
    item: PromoCardHomeComponent
) {
    val imagePlaceholder = remember(item.navigateUri) {
        item.navigateUri.split(":").getOrNull(1) ?: "playlist"
    }
    val parsedColor = remember(item.gradientColor) {
        if (item.gradientColor.isEmpty()) null
        else runCatching { android.graphics.Color.parseColor("#${item.gradientColor}") }.getOrNull()
    }
    PromoCardContent(
        title = item.title,
        subtitle = item.subtitle,
        gradientColorInt = parsedColor,
        navigateUri = item.navigateUri,
        logoImageUri = item.logoImageUri,
        imagePlaceholder = imagePlaceholder,
        playCommand = item.playCommand,
    )
}

@Composable
private fun PromoCardContent(
    title: String,
    subtitle: String,
    gradientColorInt: Int?,
    navigateUri: String,
    logoImageUri: String,
    imagePlaceholder: String,
    playCommand: PlayCommand,
) {
    val curScheme = MaterialTheme.colorScheme
    val isDark = isSystemInDarkTheme()
    val navController = LocalNavigationController.current
    val colorScheme = remember(gradientColorInt, isDark, curScheme) {
        gradientColorInt?.let { ColorToScheme.getCached(it, isDark) ?: ColorToScheme.convertSync(it, isDark) }
            ?: curScheme
    }
    val containerColor = remember(colorScheme) { colorScheme.compositeSurfaceElevation(3.dp) }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = containerColor,
            contentColor = colorScheme.onSurface,
        ),
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .fillMaxWidth()
            .clickable { navController.navigate(navigateUri) }
    ) {
        Column(Modifier.padding(16.dp)) {
            Row {
                PreviewableAsyncImage(
                    imageUrl = logoImageUri,
                    placeholderType = imagePlaceholder,
                    size = 140.dp,
                    modifier = Modifier
                        .fillMaxHeight()
                        .size(140.dp)
                )

                Spacer(modifier = Modifier.width(8.dp))

                Column {
                    MediumText(text = title, maxLines = 2)
                    Spacer(modifier = Modifier.height(8.dp))
                    Subtext(text = subtitle)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                DynamicPlayButton(
                    command = playCommand,
                    navigateUri = navigateUri,
                    containerColor = colorScheme.primary,
                    contentColor = colorScheme.onPrimary,
                    modifier = Modifier.size(42.dp)
                )
            }
        }
    }
}