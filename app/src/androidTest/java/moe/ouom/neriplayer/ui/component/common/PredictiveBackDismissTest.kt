package moe.ouom.neriplayer.ui.component.common

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

// Adapted from fixed upstream 0dfa1d90, executed on an Android device.
@RunWith(AndroidJUnit4::class)
class PredictiveBackDismissTest {
    @get:Rule val composeRule = createAndroidComposeRule<ComponentActivity>()
    private val state = PredictiveDismissState()
    private var enabled by mutableStateOf(true)
    private var dismissals = 0
    private val dispatcher get() = composeRule.activity.onBackPressedDispatcher
    private fun setHandler() {
        composeRule.setContent { PredictiveDismissHandler(state, enabled) { dismissals++ } }
        composeRule.waitForIdle()
    }
    private fun event(progress: Float, edge: Int = BackEventCompat.EDGE_LEFT) =
        BackEventCompat(0f, 0f, progress, edge)
    private fun start(progress: Float, edge: Int = BackEventCompat.EDGE_LEFT) {
        composeRule.runOnIdle { dispatcher.dispatchOnBackStarted(event(0f, edge)) }
        composeRule.runOnIdle { dispatcher.dispatchOnBackProgressed(event(progress, edge)) }
        composeRule.waitForIdle()
    }
    @Test fun progressAndEdgeDoNotDismiss() {
        setHandler(); start(0.4f, BackEventCompat.EDGE_RIGHT)
        assertEquals(0.4f, state.progress, 0.001f)
        assertEquals(BackEventCompat.EDGE_RIGHT, state.swipeEdge)
        assertEquals(0, dismissals)
    }
    @Test fun commitKeepsReleasedShapeUntilReset() {
        setHandler(); start(0.7f)
        composeRule.runOnIdle { dispatcher.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(1, dismissals)
        assertEquals(0.7f, state.progress, 0.001f)
        composeRule.runOnIdle { state.reset() }
        assertEquals(0f, state.progress, 0f)
    }
    @Test fun cancelRestoresWithoutDismissal() {
        setHandler(); start(0.6f)
        composeRule.runOnIdle { dispatcher.dispatchOnBackCancelled() }
        composeRule.waitForIdle()
        assertEquals(0, dismissals)
        assertEquals(0f, state.progress, 0.001f)
    }
    @Test fun disabledHandlerLeavesBackToParent() {
        enabled = false; setHandler()
        composeRule.runOnIdle { assertFalse(dispatcher.hasEnabledCallbacks()); enabled = true }
        composeRule.waitForIdle()
        composeRule.runOnIdle { assertTrue(dispatcher.hasEnabledCallbacks()) }
    }
    @Test fun transformFollowsProgressAndEdge() {
        val idle = predictiveDismissTransform(0f, BackEventCompat.EDGE_LEFT, 1000f, 56f, 16f)
        assertEquals(PredictiveDismissTransform(1f, 0f, 0f), idle)
        val full = predictiveDismissTransform(1f, BackEventCompat.EDGE_LEFT, 1000f, 56f, 16f)
        assertEquals(0.9f, full.scale, 0.0001f)
        assertEquals(34f, full.translationX, 0.0001f)
        assertEquals(56f, full.cornerRadius, 0.0001f)
        val right = predictiveDismissTransform(0.5f, BackEventCompat.EDGE_RIGHT, 1000f, 56f, 16f)
        assertEquals(0.95f, right.scale, 0.0001f)
        assertEquals(-17f, right.translationX, 0.0001f)
        assertEquals(28f, right.cornerRadius, 0.0001f)
        assertEquals(full, predictiveDismissTransform(3f, BackEventCompat.EDGE_LEFT, 1000f, 56f, 16f))
        assertEquals(idle, predictiveDismissTransform(-1f, BackEventCompat.EDGE_LEFT, 1000f, 56f, 16f))
        assertEquals(0f, predictiveDismissTransform(1f, BackEventCompat.EDGE_LEFT, 200f, 56f, 16f).translationX, 0f)
    }
}
