package moe.ouom.neriplayer.ui.component.common

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// Adapted from upstream 0dfa1d90; no player or navigation ownership here.
@Stable
internal class PredictiveDismissState {
    var progress by mutableFloatStateOf(0f)
    var swipeEdge by mutableIntStateOf(BackEventCompat.EDGE_LEFT)
    val revealsUnderlying get() = progress > 0f
    internal var settleJob: Job? = null
    fun reset() { settleJob?.cancel(); progress = 0f }
}
internal data class PredictiveDismissTransform(val scale: Float, val translationX: Float, val cornerRadius: Float)
internal fun predictiveDismissTransform(progress: Float, swipeEdge: Int, widthPx: Float,
    maxCornerRadiusPx: Float, edgeMarginPx: Float): PredictiveDismissTransform {
    val fraction = progress.coerceIn(0f, 1f)
    val direction = if (swipeEdge == BackEventCompat.EDGE_RIGHT) -1f else 1f
    return PredictiveDismissTransform(1f - 0.1f * fraction,
        direction * (widthPx / 20f - edgeMarginPx).coerceAtLeast(0f) * fraction,
        maxCornerRadiusPx * fraction)
}
@Composable internal fun rememberPredictiveDismissState() = remember { PredictiveDismissState() }
@Composable internal fun rememberRevealsUnderlying(state: PredictiveDismissState): Boolean {
    val reveals by remember(state) { derivedStateOf { state.revealsUnderlying } }
    return reveals
}
@Composable internal fun PredictiveDismissHandler(state: PredictiveDismissState, enabled: Boolean = true, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    PredictiveBackHandler(enabled) { events ->
        state.settleJob?.cancel()
        try {
            events.collect { state.swipeEdge = it.swipeEdge; state.progress = it.progress.coerceIn(0f, 1f) }
            currentOnDismiss()
        } catch (cancelled: CancellationException) {
            state.settleJob = scope.launch {
                animate(state.progress, 0f, animationSpec = tween(200)) { value, _ -> state.progress = value }
            }
            throw cancelled
        }
    }
}
internal fun Modifier.predictiveDismissTransform(state: PredictiveDismissState): Modifier = graphicsLayer {
    val transform = predictiveDismissTransform(state.progress, state.swipeEdge, size.width, 28.dp.toPx(), 8.dp.toPx())
    scaleX = transform.scale
    scaleY = transform.scale
    translationX = transform.translationX
    shape = RoundedCornerShape(transform.cornerRadius)
    clip = transform.cornerRadius > 0f
}
