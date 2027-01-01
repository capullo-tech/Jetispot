package bruhcollective.itaysonlab.jetispot.ui.shared

import androidx.compose.foundation.basicMarquee
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun MediumText (
  text: String,
  modifier: Modifier = Modifier,
  color: Color = Color.Unspecified,
  fontWeight: FontWeight = FontWeight.Bold,
  lineHeight: TextUnit = TextUnit.Unspecified,
  maxLines: Int = 1,
  fontSize: TextUnit = 16.sp,
  textAlign: TextAlign? = null,
) {
  Text(text, textAlign = textAlign, color = color, fontSize = fontSize, fontWeight = fontWeight, maxLines = maxLines, lineHeight = lineHeight, overflow = TextOverflow.Ellipsis, modifier = modifier)
}

@Composable
fun Subtext (
  text: String,
  modifier: Modifier = Modifier,
  fontSize: TextUnit = 12.sp,
  maxLines: Int = 2,
  textAlign: TextAlign? = null,
) {
  Text(text, textAlign = textAlign, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f), fontSize = fontSize, lineHeight = 18.sp, maxLines = maxLines, overflow = TextOverflow.Ellipsis, modifier = modifier)
}

@Composable
fun SubtextOverline (
  text: String,
  modifier: Modifier = Modifier
) {
  Text(text, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f), letterSpacing = 2.sp, fontSize = 12.sp, lineHeight = 18.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = modifier)
}

@Composable
fun MarqueeText(
  text: String,
  modifier: Modifier = Modifier,
  textModifier: Modifier = Modifier,
  color: Color = Color.Unspecified,
  fontSize: TextUnit = TextUnit.Unspecified,
  fontStyle: FontStyle? = null,
  fontWeight: FontWeight? = null,
  fontFamily: FontFamily? = null,
  letterSpacing: TextUnit = TextUnit.Unspecified,
  textDecoration: TextDecoration? = null,
  textAlign: TextAlign? = null,
  lineHeight: TextUnit = TextUnit.Unspecified,
  maxLines: Int = 1,
  overflow: TextOverflow = TextOverflow.Ellipsis,
  softWrap: Boolean = true,
  onTextLayout: (TextLayoutResult) -> Unit = {},
  style: TextStyle? = null,
  sideGradientColor: Color = Color.Transparent,
  basicGradientColor: Color = Color.Transparent,
  enabled: Boolean = true,
  iterations: Int = 2,
) {
  val baseStyle = style ?: LocalTextStyle.current
  val resolvedStyle = remember(baseStyle) {
    baseStyle.plus(TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)))
  }
  val finalModifier = if (enabled && iterations > 0) {
    modifier
      .basicMarquee(
        iterations = iterations,
        initialDelayMillis = 1200,
        repeatDelayMillis = 1500,
        velocity = 36.dp,
      )
      .then(textModifier)
  } else {
    modifier.then(textModifier)
  }
  Text(
    text = text,
    textAlign = textAlign,
    modifier = finalModifier,
    color = color,
    fontSize = fontSize,
    fontStyle = fontStyle,
    fontWeight = fontWeight,
    fontFamily = fontFamily,
    letterSpacing = letterSpacing,
    textDecoration = textDecoration,
    lineHeight = lineHeight,
    overflow = overflow,
    softWrap = softWrap,
    maxLines = maxLines,
    onTextLayout = onTextLayout,
    style = resolvedStyle,
  )
}