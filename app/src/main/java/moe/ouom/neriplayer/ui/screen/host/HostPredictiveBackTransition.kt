package moe.ouom.neriplayer.ui.screen.host

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import moe.ouom.neriplayer.ui.component.common.LocalPredictiveBackOwnership
import moe.ouom.neriplayer.ui.component.common.PredictiveBackOwnership

private data class HostBackGesture<S>(
    val origin: S, val target: S, val progress: Float, val owner: PredictiveBackOwnership
)

// Adapted from upstream 0dfa1d90, with stale navigation ownership protection.
@Composable internal fun <S> rememberHostPredictiveBackTransition(
    targetState: S, backEnabled: Boolean, backTargetState: S,
    onBack: (Boolean) -> Unit, label: String, seekEnabled: Boolean = true
): Transition<S> {
    val state = remember { SeekableTransitionState(targetState) }
    val transition = rememberTransition(state, label)
    var gesture by remember { mutableStateOf<HostBackGesture<S>?>(null) }
    val currentTarget by rememberUpdatedState(targetState)
    val currentBackTarget by rememberUpdatedState(backTargetState)
    val currentEnabled by rememberUpdatedState(backEnabled)
    val currentSeekEnabled by rememberUpdatedState(seekEnabled)
    val currentOnBack by rememberUpdatedState(onBack)
    val ownership = LocalPredictiveBackOwnership.current
    val currentOwnership by rememberUpdatedState(ownership)
    PredictiveBackHandler(backEnabled && ownership.enabled) { events ->
        val origin = currentTarget
        val backTarget = currentBackTarget
        val originOwner = currentOwnership
        val seek = currentSeekEnabled
        fun ownsGesture() = currentEnabled && currentTarget == origin && currentBackTarget == backTarget &&
            currentOwnership === originOwner && currentOwnership.enabled
        var seeked = false
        try {
            events.collect { event ->
                if (ownsGesture() && seek) {
                    gesture = HostBackGesture(origin, backTarget, event.progress.coerceIn(0f, 1f), originOwner)
                    seeked = true
                } else gesture = null
            }
            gesture = null
            if (ownsGesture()) currentOnBack(seeked)
        } catch (cancelled: CancellationException) {
            gesture = null
            throw cancelled
        }
    }
    val active = gesture?.takeIf {
        backEnabled && ownership.enabled && it.owner === ownership &&
            it.origin == targetState && it.target == backTargetState
    }
    if (active != null) {
        LaunchedEffect(active) { state.seekTo(active.progress, active.target) }
    } else {
        LaunchedEffect(targetState) {
            if (state.currentState != targetState) state.animateTo(targetState)
            else if (state.targetState != targetState) {
                val start = state.fraction
                coroutineScope {
                    animate(start, 0f, animationSpec = tween(hostBackCancelDurationMillis(start, transition.totalDurationNanos))) {
                        value, _ -> launch { state.seekTo(value) }
                    }
                }
                state.snapTo(targetState)
            }
        }
    }
    return transition
}
internal fun hostBackCancelDurationMillis(fraction: Float, totalDurationNanos: Long) =
    (fraction * totalDurationNanos / 1_000_000L).roundToInt()
