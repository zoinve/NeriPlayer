package moe.ouom.neriplayer.ui.component.common

import androidx.compose.runtime.staticCompositionLocalOf

// Identity denotes a scene's uninterrupted ownership interval. Re-enabling a scene
// creates a new token, so an old in-flight gesture cannot become valid again.
internal class PredictiveBackOwnership(val enabled: Boolean)

internal val LocalPredictiveBackOwnership = staticCompositionLocalOf {
    PredictiveBackOwnership(enabled = true)
}
