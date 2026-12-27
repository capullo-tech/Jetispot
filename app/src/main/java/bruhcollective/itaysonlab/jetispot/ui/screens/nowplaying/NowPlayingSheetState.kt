package bruhcollective.itaysonlab.jetispot.ui.screens.nowplaying

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

enum class NowPlayingSheetValue {
    Collapsed,
    Expanded,
}

@Stable
class NowPlayingSheetState(
    initialValue: NowPlayingSheetValue = NowPlayingSheetValue.Collapsed,
) {
    val draggableState = AnchoredDraggableState(
        initialValue = initialValue,
    )

    internal var collapsedOffsetPx by mutableFloatStateOf(0f)
        private set

    fun updateAnchors(containerHeightPx: Float, peekHeightPx: Float) {
        val collapsed = (containerHeightPx - peekHeightPx).coerceAtLeast(1f)
        if (collapsed == collapsedOffsetPx && draggableState.anchors.size == 2) return
        collapsedOffsetPx = collapsed
        draggableState.updateAnchors(
            DraggableAnchors {
                NowPlayingSheetValue.Collapsed at collapsed
                NowPlayingSheetValue.Expanded at 0f
            },
            newTarget = draggableState.targetValue,
        )
    }

    fun offsetPx(): Float {
        val raw = draggableState.offset
        return if (raw.isNaN()) {
            if (draggableState.currentValue == NowPlayingSheetValue.Expanded) 0f else collapsedOffsetPx
        } else {
            raw.coerceIn(0f, collapsedOffsetPx.coerceAtLeast(0f))
        }
    }

    fun progress(): Float {
        val collapsed = collapsedOffsetPx
        if (collapsed <= 0f) {
            return if (draggableState.currentValue == NowPlayingSheetValue.Expanded) 1f else 0f
        }
        val raw = draggableState.offset
        if (raw.isNaN()) {
            return if (draggableState.currentValue == NowPlayingSheetValue.Expanded) 1f else 0f
        }
        return (1f - (raw / collapsed)).coerceIn(0f, 1f)
    }

    val isExpanded: Boolean by derivedStateOf {
        draggableState.currentValue == NowPlayingSheetValue.Expanded
    }

    val isPastHalfway: Boolean by derivedStateOf {
        progress() > 0.5f
    }

    val isFullscreenActive: Boolean by derivedStateOf {
        draggableState.currentValue == NowPlayingSheetValue.Expanded ||
            draggableState.targetValue == NowPlayingSheetValue.Expanded ||
            progress() > 0.001f
    }

    suspend fun expand() {
        draggableState.animateTo(
            targetValue = NowPlayingSheetValue.Expanded,
            animationSpec = sheetSnapAnimationSpec,
        )
    }

    suspend fun collapse() {
        draggableState.animateTo(
            targetValue = NowPlayingSheetValue.Collapsed,
            animationSpec = sheetSnapAnimationSpec,
        )
    }

    companion object {
        val sheetSnapAnimationSpec = spring<Float>(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow,
        )
    }
}

@Composable
fun rememberNowPlayingSheetState(
    initialValue: NowPlayingSheetValue = NowPlayingSheetValue.Collapsed,
): NowPlayingSheetState = remember { NowPlayingSheetState(initialValue) }
