package moe.ouom.neriplayer.ui.component.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.activity.compose.BackHandler

@Composable
internal fun NowPlayingOverlayGuard(
    active: Boolean, exiting: Boolean, content: @Composable BoxScope.() -> Unit
) {
    // This guard must be outside AnimatedVisibility: neither its pointer barrier nor
    // its exit-only back consumer may slide/fade with the visual player subtree.
    BackHandler(enabled = exiting) {}
    Box(Modifier.fillMaxSize()) {
        if (active) Box(Modifier.fillMaxSize().blockUnderlyingTouches())
        content()
    }
}

@Composable
internal fun NowPlayingBackLayer(
    state: PredictiveDismissState,
    enabled: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    PredictiveDismissHandler(state, enabled, onDismiss)
    Box(modifier.fillMaxSize().blockUnderlyingTouches()) {
        Box(Modifier.fillMaxSize().predictiveDismissTransform(state), content = content)
    }
}
