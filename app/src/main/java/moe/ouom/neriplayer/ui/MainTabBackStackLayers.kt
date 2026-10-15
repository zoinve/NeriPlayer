package moe.ouom.neriplayer.ui

import androidx.compose.runtime.Composable

@Composable
internal fun MainTabBackStackLayers(
    navigation: @Composable () -> Unit,
    predictiveBack: @Composable () -> Unit,
    retainedTabs: @Composable () -> Unit
) {
    // Back dispatch is last-registered first; visual layering stays with callers' zIndex.
    navigation()
    predictiveBack()
    retainedTabs()
}
