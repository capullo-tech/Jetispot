package bruhcollective.itaysonlab.jetispot.ui.hub.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.LinkInteractionListener
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bruhcollective.itaysonlab.jetispot.R
import bruhcollective.itaysonlab.jetispot.core.objs.hub.HubItem
import bruhcollective.itaysonlab.jetispot.ui.hub.LocalHubScreenDelegate
import bruhcollective.itaysonlab.jetispot.ui.hub.components.essentials.EntityActionStrip
import bruhcollective.itaysonlab.jetispot.ui.navigation.LocalNavigationController
import bruhcollective.itaysonlab.jetispot.ui.shared.MediumText
import bruhcollective.itaysonlab.jetispot.ui.shared.PreviewableAsyncImage
import bruhcollective.itaysonlab.jetispot.ui.shared.navClickable
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun PlaylistHeader(
    item: HubItem
) {
    val darkTheme = isSystemInDarkTheme()
    val dominantColor = remember { mutableStateOf(Color.Transparent) }
    val dominantColorAsBg = animateColorAsState(dominantColor.value)
    val delegate = LocalHubScreenDelegate.current

    LaunchedEffect(Unit) {
        withContext(Dispatchers.Default) {
            if (dominantColor.value != Color.Transparent) return@withContext
            dominantColor.value = delegate.calculateDominantColor(item.images?.main?.uri.toString(), darkTheme)
        }
    }

    val coverSize = (LocalConfiguration.current.screenWidthDp * 0.7).dp
    Column(
        Modifier
            .fillMaxHeight()
            .fillMaxWidth()
            .drawBehind {
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(dominantColorAsBg.value, Color.Transparent)
                    )
                )
            }
            .padding(top = 16.dp)
            .statusBarsPadding()
    ) {
        PreviewableAsyncImage(
            imageUrl = item.images?.main?.uri,
            placeholderType = "playlist",
            size = coverSize,
            modifier = Modifier
                .size(coverSize)
                .align(Alignment.CenterHorizontally)
                .padding(bottom = 8.dp)
        )

        MediumText(
            text = item.text?.title!!, fontSize = 21.sp, modifier = Modifier
                .padding(horizontal = 16.dp)
                .padding(top = 8.dp)
        )

        val subtitle = item.text.subtitle
        if (!subtitle.isNullOrEmpty()) {
            PlaylistDescription(
                html = subtitle,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                fontSize = 12.sp,
                lineHeight = 18.sp,
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .padding(top = 8.dp)
            )
        }

        PlaylistHeaderAdditionalInfo(item.custom)
        EntityActionStrip(delegate, item)
    }
}

@Composable
fun LargePlaylistHeader(
    item: HubItem
) {
    val delegate = LocalHubScreenDelegate.current

    Column {
        Box(
            Modifier
                .fillMaxWidth()
                .height(240.dp)
        ) {
            AsyncImage(
                model = item.images?.main?.uri,
                contentScale = ContentScale.Crop,
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
            )

            Box(
                Modifier
                    .background(
                        brush = Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.55f),
                            0.35f to Color.Transparent,
                            0.45f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.85f)
                        )
                    )
                    .fillMaxSize()
            )

            MediumText(
                text = item.text?.title!!,
                color = Color.White,
                fontSize = 48.sp,
                lineHeight = 52.sp,
                maxLines = 2,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 8.dp)
                    .semantics { heading() }
            )
        }

        val subtitle = item.text?.subtitle
        if (!subtitle.isNullOrEmpty()) {
            PlaylistDescription(
                html = subtitle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                modifier = Modifier
                    .padding(horizontal = 16.dp)
                    .padding(top = 16.dp)
            )
        }

        PlaylistHeaderAdditionalInfo(item.custom)
        EntityActionStrip(delegate, item)
    }
}

@Composable
private fun PlaylistDescription(
    html: String,
    color: Color,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    modifier: Modifier = Modifier
) {
    val navController = LocalNavigationController.current
    val linkColor = MaterialTheme.colorScheme.primary
    val linkStyles = remember(linkColor) {
        TextLinkStyles(
            style = SpanStyle(
                color = linkColor,
                fontWeight = FontWeight.Medium
            ),
            pressedStyle = SpanStyle(
                color = linkColor,
                fontWeight = FontWeight.Medium,
                textDecoration = TextDecoration.Underline
            )
        )
    }
    val linkListener = remember(navController) {
        LinkInteractionListener { link ->
            val url = (link as? LinkAnnotation.Url)?.url ?: return@LinkInteractionListener
            if (url.startsWith("spotify:")) {
                navController.navigate(url)
            } else if (url.startsWith("http://") || url.startsWith("https://")) {
                navController.openInBrowser(url)
            }
        }
    }
    val annotated = remember(html, linkStyles, linkListener) {
        AnnotatedString.fromHtml(
            htmlString = html,
            linkStyles = linkStyles,
            linkInteractionListener = linkListener
        )
    }

    Text(
        text = annotated,
        color = color,
        fontSize = fontSize,
        lineHeight = lineHeight,
        modifier = modifier
    )
}

@Composable
fun PlaylistHeaderAdditionalInfo(
    custom: Map<String, Any>?
) {
    custom ?: return

    val ownerPic = remember(custom) { custom["owner_pic"] as String }
    val ownerName = remember(custom) { custom["owner_name"] as String }
    val likesCount = remember(custom) { custom["likes_count"] as Long }
    val totalDuration = remember(custom) { custom["total_duration"] as String }

    Spacer(modifier = Modifier.height(12.dp))

    Row(Modifier
        .navClickable(
            enableRipple = false
        ) { navController -> navController.navigate(custom["owner_username"] as String) }
        .fillMaxWidth()
        .padding(horizontal = 16.dp)) {
        PreviewableAsyncImage(
            imageUrl = ownerPic,
            placeholderType = "user",
            size = 32.dp,
            modifier = Modifier
                .clip(CircleShape)
                .size(32.dp)
        )

        MediumText(
            text = ownerName, fontSize = 13.sp, modifier = Modifier
                .align(Alignment.CenterVertically)
                .padding(start = 12.dp)
        )
    }

    Spacer(modifier = Modifier.height(12.dp))

    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
    ) {
        Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(26.dp))

        Text(
            text = stringResource(id = R.string.likes_dot, likesCount, totalDuration),
            fontSize = 12.sp,
            maxLines = 1,
            modifier = Modifier
                .align(Alignment.CenterVertically)
                .padding(start = 8.dp)
        )
    }

    Spacer(modifier = Modifier.height(6.dp))
}