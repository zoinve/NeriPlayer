package moe.ouom.neriplayer.ui.screen.host

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

// Adapted from fixed upstream 0dfa1d90, plus stale-origin coverage.
@RunWith(AndroidJUnit4::class)
class HostPredictiveBackTransitionTest {
    @get:Rule val composeRule = createAndroidComposeRule<ComponentActivity>()
    private var selected by mutableStateOf<String?>("detail")
    private var backAllowed by mutableStateOf(true)
    private val seekedBacks = mutableListOf<Boolean>()
    private var visibility = Float.NaN
    private lateinit var transition: Transition<String?>
    private val dispatcher get() = composeRule.activity.onBackPressedDispatcher
    private fun setHost(seekEnabled: Boolean = true) {
        composeRule.setContent {
            transition = rememberHostPredictiveBackTransition(selected, selected != null && backAllowed,
                null, { seekedBacks += it; selected = null }, "test_host", seekEnabled)
            val value by transition.animateFloat({ tween(300, easing = LinearEasing) }, "visibility") {
                if (it == null) 0f else 1f
            }
            visibility = value
        }
        composeRule.waitForIdle()
    }
    private fun event(progress: Float) = BackEventCompat(0f, 0f, progress, BackEventCompat.EDGE_LEFT)
    private fun start(vararg values: Float) {
        composeRule.runOnIdle { dispatcher.dispatchOnBackStarted(event(0f)) }
        values.forEach { value -> composeRule.runOnIdle { dispatcher.dispatchOnBackProgressed(event(value)) } }
        composeRule.waitForIdle()
    }
    @Test fun seeksWithoutNavigating() {
        setHost(); start(0.25f, 0.5f)
        assertEquals("detail", transition.currentState)
        assertNull(transition.targetState)
        assertEquals(0.5f, visibility, 0.02f)
        assertTrue(seekedBacks.isEmpty())
    }
    @Test fun commitFinishesExactlyOnce() {
        setHost(); start(0.4f)
        composeRule.runOnIdle { dispatcher.onBackPressed() }; composeRule.waitForIdle()
        assertEquals(listOf(true), seekedBacks)
        assertNull(transition.currentState); assertNull(transition.targetState)
        assertEquals(0f, visibility, 0.001f)
    }
    @Test fun cancelRestoresWithoutNavigation() {
        setHost(); start(0.6f)
        composeRule.runOnIdle { dispatcher.dispatchOnBackCancelled() }; composeRule.waitForIdle()
        assertTrue(seekedBacks.isEmpty()); assertEquals("detail", selected)
        assertEquals("detail", transition.currentState); assertEquals("detail", transition.targetState)
        assertEquals(1f, visibility, 0.001f)
    }
    @Test fun plainBackKeepsRegularAnimation() {
        setHost(); composeRule.mainClock.autoAdvance = false
        composeRule.runOnIdle { dispatcher.onBackPressed() }
        composeRule.mainClock.advanceTimeByFrame(); composeRule.mainClock.advanceTimeBy(150)
        assertEquals(listOf(false), seekedBacks); assertNull(transition.targetState)
        assertTrue("midway=$visibility", visibility > 0.2f && visibility < 0.8f)
        composeRule.mainClock.autoAdvance = true; composeRule.waitForIdle()
        assertNull(transition.currentState); assertEquals(0f, visibility, 0.001f)
    }
    @Test fun disabledSeekingCommitsWithoutPreview() {
        setHost(false); start(0.5f)
        assertEquals("detail", transition.targetState); assertEquals(1f, visibility, 0.001f)
        composeRule.runOnIdle { dispatcher.onBackPressed() }; composeRule.waitForIdle()
        assertEquals(listOf(false), seekedBacks); assertNull(transition.currentState)
    }
    @Test fun backResumesAfterReenable() {
        setHost()
        composeRule.runOnIdle { backAllowed = false }; composeRule.waitForIdle()
        composeRule.runOnIdle {
            assertFalse(dispatcher.hasEnabledCallbacks()); assertEquals("detail", transition.currentState)
            backAllowed = true
        }
        composeRule.waitForIdle(); start(0.5f)
        composeRule.runOnIdle { dispatcher.onBackPressed() }; composeRule.waitForIdle()
        assertEquals(listOf(true), seekedBacks); assertNull(transition.currentState)
    }
    @Test fun cancelDurationMatchesSeekedShare() {
        assertEquals(150, hostBackCancelDurationMillis(0.5f, 300_000_000L))
        assertEquals(0, hostBackCancelDurationMillis(0f, 300_000_000L))
    }
    @Test fun staleGestureDoesNotCloseNewDetail() {
        setHost(); start(0.5f)
        composeRule.runOnIdle { selected = "replacement-detail" }; composeRule.waitForIdle()
        composeRule.runOnIdle { dispatcher.onBackPressed() }; composeRule.waitForIdle()
        assertEquals("replacement-detail", selected); assertTrue(seekedBacks.isEmpty())
        assertEquals("replacement-detail", transition.currentState)
    }
}
