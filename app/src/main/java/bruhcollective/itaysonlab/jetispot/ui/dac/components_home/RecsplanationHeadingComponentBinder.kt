package bruhcollective.itaysonlab.jetispot.ui.dac.components_home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bruhcollective.itaysonlab.jetispot.ui.dac.DacUiItem
import bruhcollective.itaysonlab.jetispot.ui.shared.MediumText
import bruhcollective.itaysonlab.jetispot.ui.shared.PreviewableAsyncImage
import bruhcollective.itaysonlab.jetispot.ui.shared.SubtextOverline
import bruhcollective.itaysonlab.jetispot.ui.shared.navClickable
import com.spotify.home.dac.component.heading.v1.proto.RecsplanationHeadingSingleTextComponent
import com.spotify.home.dac.component.v1.proto.RecsplanationHeadingComponent
import kotlin.math.abs

@Composable
fun RecsplanationHeadingUiBinder(
  item: DacUiItem.RecsplanationHeading
) {
  RecsplanationHeadingContent(
    title = item.title,
    subtitle = item.subtitle,
    navigateUri = item.navigateUri,
    imageUri = item.imageUri,
  )
}

@Composable
fun RecsplanationHeadingComponentBinder(
  item: RecsplanationHeadingComponent
) {
  RecsplanationHeadingContent(
    title = item.title,
    subtitle = item.subtitle,
    navigateUri = item.navigateUri,
    imageUri = item.imageUri,
  )
}

@Composable
private fun RecsplanationHeadingContent(
  title: String,
  subtitle: String,
  navigateUri: String,
  imageUri: String,
) {
  Row(Modifier.padding(vertical = 8.dp).navClickable { navController ->
    navController.navigate(navigateUri)
  }.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth()) {
    PreviewableAsyncImage(
      imageUrl = imageUri,
      placeholderType = "none",
      size = 48.dp,
      modifier = Modifier
        .size(48.dp)
        .clip(CircleShape)
    )

    Column(Modifier.padding(horizontal = 12.dp).align(Alignment.CenterVertically)) {
      SubtextOverline(subtitle.uppercase(), modifier = Modifier)
      MediumText(title, modifier = Modifier.padding(top = 2.dp), fontSize = 21.sp)
    }
  }
}

@Composable
fun RecsplanationHeadingSingleTextUiBinder(
  item: DacUiItem.RecsplanationSingleText
) {
  RecsplanationHeadingSingleTextContent(
    rawText = item.text,
    startInclusive = item.startInclusive,
    endExclusive = item.endExclusive,
    navigateUri = item.navigateUri,
    imageUri = item.imageUri,
  )
}

@Composable
fun RecsplanationHeadingSingleTextComponentBinder(
  item: RecsplanationHeadingSingleTextComponent
) {
  RecsplanationHeadingSingleTextContent(
    rawText = item.highlightedText.text,
    startInclusive = item.highlightedText.startInclusive,
    endExclusive = item.highlightedText.endExclusive,
    navigateUri = item.navigateUri,
    imageUri = item.imageUri,
  )
}

@Composable
private fun RecsplanationHeadingSingleTextContent(
  rawText: String,
  startInclusive: Int,
  endExclusive: Int,
  navigateUri: String,
  imageUri: String,
) {
  val text = remember(rawText, startInclusive, endExclusive) {
    val first = rawText.take(startInclusive)
    val second = rawText.substring(startInclusive, endExclusive)
    val third = rawText.takeLast(abs(rawText.length - (first.length + second.length)))

    buildAnnotatedString {
      append(first)
      withStyle(style = SpanStyle(fontWeight = FontWeight.SemiBold)) {
        append(second)
      }
      append(third)
    }
  }

  Row(Modifier.padding(vertical = 8.dp).navClickable { navController ->
    navController.navigate(navigateUri)
  }.padding(horizontal = 16.dp, vertical = 8.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    if (imageUri.isNotEmpty()) {
      PreviewableAsyncImage(
        imageUrl = imageUri,
        placeholderType = "none",
        size = 24.dp,
        modifier = Modifier
          .size(24.dp)
          .clip(CircleShape)
      )

      Spacer(Modifier.width(8.dp))
    }

    Text(text, fontSize = 16.sp)
  }
}