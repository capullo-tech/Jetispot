package bruhcollective.itaysonlab.jetispot.ui.hub.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bruhcollective.itaysonlab.jetispot.core.objs.hub.HubItem
import bruhcollective.itaysonlab.jetispot.ui.hub.clickableHub
import bruhcollective.itaysonlab.jetispot.ui.shared.PreviewableAsyncImage

private val fallbackColors = listOf("#148a08", "#e1118c", "#27856a", "#283ea3", "#0d73ec", "#e8115b")
private val findCardShape = RoundedCornerShape(12.dp)
private val findThumbShape = RoundedCornerShape(8.dp)

@Composable
fun FindCard(
    item: HubItem
) {
    val containerColor = remember(item.id, item.custom) {
        val hex = (item.custom?.get("backgroundColor") as? String) ?: fallbackColors.random()
        Color(android.graphics.Color.parseColor(hex))
    }
    val density = LocalDensity.current
    val offsetX = with(density) { 24.dp.toPx() }
    val offsetY = with(density) { 12.dp.toPx() }

    Box(
        modifier = Modifier
            .height(100.dp)
            .fillMaxWidth()
            .clip(findCardShape)
            .background(containerColor)
            .clickableHub(item)
    ) {
        PreviewableAsyncImage(
            imageUrl = item.images?.main?.uri,
            placeholderType = item.images?.background?.placeholder,
            size = 84.dp,
            modifier = Modifier
                .size(84.dp)
                .align(Alignment.BottomEnd)
                .graphicsLayer {
                    translationX = offsetX
                    translationY = offsetY
                    rotationZ = 20f
                }
                .clip(findThumbShape)
        )
        Text(
            text = item.text!!.title!!,
            color = Color.White,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp)
        )
    }
}
