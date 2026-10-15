package moe.ouom.neriplayer.ui

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.test.ext.junit.runners.AndroidJUnit4
import moe.ouom.neriplayer.ui.component.common.NowPlayingBackLayer
import moe.ouom.neriplayer.ui.component.common.NowPlayingOverlayGuard
import androidx.compose.runtime.DisposableEffect
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import moe.ouom.neriplayer.ui.component.common.PredictiveDismissState
import moe.ouom.neriplayer.ui.screen.host.rememberHostPredictiveBackTransition
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NowPlayingPredictiveBackTest {
    @get:Rule val composeRule = createAndroidComposeRule<ComponentActivity>()
    private var open by mutableStateOf(true)
    private var lyrics by mutableStateOf(true)
    private var modal by mutableStateOf(true)
    private val dismiss = PredictiveDismissState()
    private var rootCount = 0
    private var lyricCount = 0
    private var backgroundClicks = 0
    private var lyricFraction = 1f
    private var mounted by mutableStateOf(false)
    private lateinit var navigation: NavHostController
    private val dispatcher get() = composeRule.activity.onBackPressedDispatcher

    private fun setHost() {
        composeRule.setContent {
            LaunchedEffect(open) { if (open) dismiss.reset() }
            Box(Modifier.fillMaxSize().testTag("root")) {
                navigation = rememberNavController()
                NavHost(navigation, "home") {
                    composable("home") {}
                    composable("detail") {}
                }
                LaunchedEffect(Unit) { navigation.navigate("detail") }
                Box(Modifier.fillMaxSize().clickable { backgroundClicks++ })
                NowPlayingOverlayGuard(active = open || mounted, exiting = mounted && !open) {
                AnimatedVisibility(visible = open, exit = slideOutVertically(tween(1000)) { it } + fadeOut(tween(1000))) {
                    DisposableEffect(Unit) { mounted = true; onDispose { mounted = false } }
                    NowPlayingBackLayer(dismiss, open, { rootCount++; open = false }) {
                        val transition = rememberHostPredictiveBackTransition(
                            targetState = lyrics,
                            backEnabled = open && lyrics,
                            backTargetState = false,
                            onBack = { lyricCount++; lyrics = false },
                            label = "test_lyrics"
                        )
                        val fraction by transition.animateFloat(
                            transitionSpec = { tween(300, easing = LinearEasing) },
                            label = "lyrics_fraction"
                        ) {
                            if (it) 1f else 0f
                        }
                        lyricFraction = fraction
                        transition.AnimatedContent { Text(if (it) "Lyrics" else "Player") }
                        BackHandler(enabled = modal) { modal = false }
                    }
                }
                }
            }
        }
        composeRule.waitForIdle()
    }
    private fun start(progress: Float) {
        composeRule.runOnIdle {
            dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
        }
        composeRule.runOnIdle {
            dispatcher.dispatchOnBackProgressed(BackEventCompat(0f, 0f, progress, BackEventCompat.EDGE_LEFT))
        }
        composeRule.waitForIdle()
    }
    private fun finish(cancel: Boolean = false) {
        composeRule.runOnIdle {
            if (cancel) dispatcher.dispatchOnBackCancelled() else dispatcher.onBackPressed()
        }
        composeRule.waitForIdle()
    }
    @Test fun modalClosesBeforeLyricsOrPlayer() {
        setHost(); start(0.5f); finish()
        assertFalse(modal); assertTrue(lyrics); assertTrue(open)
        assertEquals(0, rootCount); assertEquals(0, lyricCount)
    }
    @Test fun lyricCancelRestoresWithoutNavigation() {
        modal = false; setHost(); start(0.5f)
        assertTrue(lyricFraction > 0f && lyricFraction < 1f)
        assertTrue(lyrics); assertTrue(open)
        finish(cancel = true)
        assertEquals(1f, lyricFraction, 0.001f)
        assertEquals(0, lyricCount); assertEquals(0, rootCount)
    }
    @Test fun lyricCommitDoesNotDismissPlayer() {
        modal = false; setHost(); start(0.5f); finish()
        assertFalse(lyrics); assertTrue(open)
        assertEquals(1, lyricCount); assertEquals(0, rootCount)
    }
    @Test fun playerCancelRestoresWithoutDismissal() {
        modal = false; lyrics = false; setHost(); start(0.5f)
        assertEquals(0.5f, dismiss.progress, 0.001f)
        assertTrue(dismiss.revealsUnderlying); assertTrue(open)
        finish(cancel = true)
        assertEquals(0f, dismiss.progress, 0.001f); assertTrue(open)
        assertEquals(0, rootCount)
    }
    @Test fun releasedShapeSurvivesExitAndReopenResetsIt() {
        modal = false; lyrics = false; setHost(); start(0.7f)
        composeRule.mainClock.autoAdvance = false
        finish()
        assertEquals(1, rootCount); assertFalse(open)
        assertEquals(0.7f, dismiss.progress, 0.001f)
        composeRule.mainClock.advanceTimeBy(1200)
        composeRule.runOnIdle { open = true }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertEquals(0f, dismiss.progress, 0.001f)
        assertEquals(1, rootCount)
    }
    @Test fun revealedBackgroundCannotBeClickedDuringExit() {
        modal = false; lyrics = false; setHost(); start(0.8f)
        composeRule.mainClock.autoAdvance = false
        finish()
        composeRule.mainClock.advanceTimeBy(400)
        composeRule.onNodeWithTag("root").performTouchInput { click(Offset(1f, 1f)) }
        assertEquals(0, backgroundClicks)
        composeRule.mainClock.autoAdvance = true
    }
    @Test fun repeatedBackDuringRealSlideExitCannotPopUnderlyingNavigation() {
        modal = false; lyrics = false; setHost()
        composeRule.mainClock.autoAdvance = false
        finish()
        composeRule.mainClock.advanceTimeBy(400)
        finish()
        assertEquals(1, rootCount)
        assertEquals("detail", navigation.currentDestination?.route)
        composeRule.mainClock.autoAdvance = true
    }
}
