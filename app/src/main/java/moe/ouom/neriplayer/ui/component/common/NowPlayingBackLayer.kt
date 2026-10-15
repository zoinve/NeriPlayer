package moe.ouom.neriplayer.ui.component.common

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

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
