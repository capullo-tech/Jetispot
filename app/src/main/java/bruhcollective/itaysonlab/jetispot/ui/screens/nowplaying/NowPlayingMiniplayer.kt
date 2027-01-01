package bruhcollective.itaysonlab.jetispot.ui.screens.nowplaying

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import bruhcollective.itaysonlab.jetispot.R
import bruhcollective.itaysonlab.jetispot.core.SpPlayerServiceManager
import bruhcollective.itaysonlab.jetispot.ui.ext.compositeSurfaceElevation
import bruhcollective.itaysonlab.jetispot.ui.shared.PlayPauseButton
import bruhcollective.itaysonlab.jetispot.ui.shared.PreviewableAsyncImage
import bruhcollective.itaysonlab.jetispot.ui.shared.PreviewableSyncImage

private val miniplayerShape = RoundedCornerShape(16.dp, 16.dp, 0.dp, 0.dp)

val LocalMiniplayerProgressOverlay = staticCompositionLocalOf<MiniplayerProgressOverlay?> { null }

@Stable
class MiniplayerProgressOverlay(
    private val view: MiniplayerProgressView,
) {
    private var lastHeightPx = -1
    private var lastTopPx = Float.NaN

    fun setColors(trackArgb: Int, progressArgb: Int) {
        view.setColors(trackArgb, progressArgb)
    }

    fun setProgress(value: Float) {
        view.setProgress(value)
    }

    fun setBounds(topPx: Float, heightPx: Int) {
        if (heightPx <= 0) return
        if (heightPx != lastHeightPx) {
            lastHeightPx = heightPx
            val lp = view.layoutParams as? FrameLayout.LayoutParams
                ?: FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, heightPx)
            if (lp.height != heightPx) {
                lp.height = heightPx
                view.layoutParams = lp
            }
        }
        if (topPx != lastTopPx) {
            lastTopPx = topPx
            view.translationY = topPx
        }
    }

    fun setVisible(visible: Boolean) {
        val target = if (visible) View.VISIBLE else View.GONE
        if (view.visibility != target) {
            view.visibility = target
        }
    }
}

@Composable
fun NowPlayingMiniplayer(
    viewModel: NowPlayingViewModel,
    modifier: Modifier,
    useNativeProgressOverlay: Boolean = true,
    overlayTopOffsetPx: Float = 0f,
) {
    val bgColor = MaterialTheme.colorScheme.compositeSurfaceElevation(8.dp)
    val progressColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.surfaceVariant
    val progressColorArgb = progressColor.toArgb()
    val trackColorArgb = trackColor.toArgb()
    val overlay = LocalMiniplayerProgressOverlay.current
    val useOverlay = overlay != null && useNativeProgressOverlay && overlayTopOffsetPx > 0f
    val density = LocalDensity.current
    val miniplayerHeightPx = with(density) { 72.dp.roundToPx() }
    val barHeightPx = with(density) { 2.dp.roundToPx() }.coerceAtLeast(1)

    if (overlay != null) {
        SideEffect {
            overlay.setColors(trackColorArgb, progressColorArgb)
            if (useOverlay) {
                overlay.setBounds(overlayTopOffsetPx + miniplayerHeightPx - barHeightPx, barHeightPx)
            }
            overlay.setVisible(useOverlay)
        }
        DisposableEffect(overlay) {
            onDispose {
                overlay.setVisible(false)
            }
        }
    }

    Box(
        modifier = modifier
            .background(bgColor, miniplayerShape)
    ) {
            if (!useOverlay) {
                Spacer(
                    modifier = Modifier
                        .height(2.dp)
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .drawBehind {
                            drawRect(color = trackColor)
                            val frac = viewModel.currentProgressRange.floatValue.coerceIn(0f, 1f)
                            if (frac > 0f) {
                                drawRect(
                                    color = progressColor,
                                    size = Size(size.width * frac, size.height)
                                )
                            }
                        }
                )
            }
            Row(
                Modifier
                    .fillMaxHeight()
                    .padding(horizontal = 16.dp)
            ) {
                val track = viewModel.currentTrack.value
                val artworkModifier = Modifier
                    .size(48.dp)
                    .align(Alignment.CenterVertically)
                    .clip(RoundedCornerShape(8.dp))
                val artworkBitmap = track.artworkCompose
                val artworkUri = track.artworkUri
                if (artworkBitmap != null) {
                    PreviewableSyncImage(
                        artworkBitmap,
                        placeholderType = "track",
                        modifier = artworkModifier
                    )
                } else if (!artworkUri.isNullOrEmpty()) {
                    PreviewableAsyncImage(
                        imageUrl = artworkUri,
                        placeholderType = "track",
                        size = 48.dp,
                        modifier = artworkModifier
                    )
                } else {
                    PreviewableSyncImage(
                        null,
                        placeholderType = "track",
                        modifier = artworkModifier
                    )
                }

                Column(
                    Modifier
                        .weight(2f)
                        .padding(horizontal = 14.dp)
                        .align(Alignment.CenterVertically),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        if (track.title == "Unknown Title") stringResource(
                            id = R.string.unknown_title
                        ) else track.title,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Text(
                        if (track.artist == "Unknown Artist") stringResource(
                            id = R.string.unknown_artist
                        ) else track.artist,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        fontSize = 12.sp,
                    )
                }

                Surface(
                    modifier = Modifier
                        .width(64.dp)
                        .fillMaxHeight()
                        .padding(vertical = 12.dp),
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(0.1f),
                    shape = CircleShape
                ) {
                    PlayPauseButton(
                        viewModel.currentState.value == SpPlayerServiceManager.PlaybackState.Playing,
                        MaterialTheme.colorScheme.onSecondaryContainer.copy(0.85f),
                        Modifier
                            .width(56.dp)
                            .align(Alignment.CenterVertically)
                            .clickable { viewModel.togglePlayPause() }
                    )
                }
            }
        }
}

class MiniplayerProgressView(context: Context) : View(context) {
    private val trackPaint = Paint()
    private val progressPaint = Paint()
    private var progress: Float = 0f

    fun setColors(trackArgb: Int, progressArgb: Int) {
        if (trackPaint.color != trackArgb || progressPaint.color != progressArgb) {
            trackPaint.color = trackArgb
            progressPaint.color = progressArgb
            invalidate()
        }
    }

    fun setProgress(value: Float) {
        val clamped = value.coerceIn(0f, 1f)
        if (clamped != progress) {
            progress = clamped
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        canvas.drawRect(0f, 0f, w, h, trackPaint)
        if (progress > 0f) {
            canvas.drawRect(0f, 0f, w * progress, h, progressPaint)
        }
    }
}