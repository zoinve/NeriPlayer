package moe.ouom.neriplayer.ui.screen.tab

import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.material3.TopAppBarState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import moe.ouom.neriplayer.ui.screen.tab.settings.page.MiuixSettingsResponsiveDetailScaffold
import moe.ouom.neriplayer.ui.screen.tab.settings.page.SettingsPage
import moe.ouom.neriplayer.ui.screen.tab.settings.page.backTargetPage
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalMaterial3Api::class)
@RunWith(AndroidJUnit4::class)
class SettingsSplitPredictiveBackTest {
    @get:Rule val composeRule = createAndroidComposeRule<ComponentActivity>()
    private var page by mutableStateOf(SettingsPage.UsbExclusive)
    private var backs = 0
    private lateinit var homeList: LazyListState
    private lateinit var detailList: LazyListState
    private var distinctPages = false
    private val pageLists = mutableMapOf<SettingsPage, LazyListState>()
    private val pageBars = mutableMapOf<SettingsPage, TopAppBarState>()
    private val dispatcher get() = composeRule.activity.onBackPressedDispatcher
    private fun setHost() {
        composeRule.setContent {
            homeList = rememberLazyListState(7, 13)
            detailList = rememberLazyListState(5, 11)
            SettingsPage.entries.forEach { value ->
                pageLists[value] = rememberLazyListState(if (value == SettingsPage.Playback) 3 else 0, 33)
                pageBars[value] = rememberTopAppBarState()
            }
            MaterialTheme {
                MiuixSettingsResponsiveDetailScaffold(
                    title = page.name,
                    onBack = { backs++; page = page.backTargetPage() ?: page },
                    listState = if (distinctPages) pageLists.getValue(page) else detailList,
                    topAppBarState = pageBars.getValue(page),
                    detailListStateForPage = { if (distinctPages) pageLists.getValue(it) else detailList },
                    detailTopAppBarStateForPage = { pageBars.getValue(it) },
                    splitLayout = true,
                    selectedPage = page,
                    predictiveBackEnabled = page.backTargetPage() != null,
                    homeListState = homeList,
                    homeTopAppBarState = rememberTopAppBarState(),
                    homeTitle = { Text("Home", Modifier.testTag("left-pane")) },
                    homeContent = {
                        items(40) { Box(Modifier.height(100.dp)) }
                    },
                    detailContent = { shown ->
                        items(if (distinctPages && shown == SettingsPage.UsbExclusive) 2 else if (distinctPages) 5 else 40) { index ->
                            Text("$shown-$index", Modifier.height(if (distinctPages) 1000.dp else 100.dp).testTag("detail-${shown.name}-$index"))
                        }
                    },
                    content = {}
                )
            }
        }
        composeRule.waitForIdle()
    }
    private fun start() {
        composeRule.runOnIdle {
            dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
        }
        composeRule.runOnIdle {
            dispatcher.dispatchOnBackProgressed(BackEventCompat(0f, 0f, 0.5f, BackEventCompat.EDGE_LEFT))
        }
        composeRule.waitForIdle()
    }
    @Test fun cancelKeepsOnePaneAndScroll() {
        setHost()
        val before = listOf(homeList.firstVisibleItemIndex, homeList.firstVisibleItemScrollOffset,
            detailList.firstVisibleItemIndex, detailList.firstVisibleItemScrollOffset)
        start()
        assertEquals(SettingsPage.UsbExclusive, page)
        composeRule.onAllNodesWithTag("left-pane").assertCountEquals(1)
        composeRule.onAllNodesWithTag("detail-UsbExclusive-5").assertCountEquals(1)
        composeRule.onAllNodesWithTag("detail-Playback-5").assertCountEquals(1)
        composeRule.runOnIdle { dispatcher.dispatchOnBackCancelled() }
        composeRule.waitForIdle()
        assertEquals(SettingsPage.UsbExclusive, page)
        assertEquals(0, backs)
        assertEquals(before, listOf(homeList.firstVisibleItemIndex, homeList.firstVisibleItemScrollOffset,
            detailList.firstVisibleItemIndex, detailList.firstVisibleItemScrollOffset))
        composeRule.onAllNodesWithTag("left-pane").assertCountEquals(1)
    }
    @Test fun commitStopsAtPrimaryPage() {
        setHost(); start()
        composeRule.runOnIdle { dispatcher.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(SettingsPage.Playback, page)
        assertEquals(1, backs)
        composeRule.onAllNodesWithTag("left-pane").assertCountEquals(1)
        composeRule.runOnIdle { assertFalse(dispatcher.hasEnabledCallbacks()) }
    }
    @Test fun primarySwitchDoesNotKeepOldDetail() {
        page = SettingsPage.General; setHost()
        composeRule.runOnIdle { page = SettingsPage.Accounts }
        composeRule.waitForIdle()
        composeRule.onAllNodesWithTag("detail-General-5").assertCountEquals(0)
        composeRule.onAllNodesWithTag("detail-Accounts-5").assertCountEquals(1)
        composeRule.onAllNodesWithTag("left-pane").assertCountEquals(1)
    }
    @Test fun unequalPageLengthsKeepSeparateSavedScrollThroughPreviewCancelAndCommit() {
        distinctPages = true
        setHost()
        val usb = pageLists.getValue(SettingsPage.UsbExclusive)
        val playback = pageLists.getValue(SettingsPage.Playback)
        val usbBefore = usb.firstVisibleItemIndex to usb.firstVisibleItemScrollOffset
        val parentBefore = playback.firstVisibleItemIndex to playback.firstVisibleItemScrollOffset
        assertEquals(3, parentBefore.first)
        start()
        composeRule.onAllNodesWithTag("detail-Playback-3").assertCountEquals(1)
        assertEquals(usbBefore, usb.firstVisibleItemIndex to usb.firstVisibleItemScrollOffset)
        assertEquals(parentBefore, playback.firstVisibleItemIndex to playback.firstVisibleItemScrollOffset)
        composeRule.runOnIdle { dispatcher.dispatchOnBackCancelled() }
        composeRule.waitForIdle()
        assertEquals(usbBefore, usb.firstVisibleItemIndex to usb.firstVisibleItemScrollOffset)
        start()
        composeRule.runOnIdle { dispatcher.onBackPressed() }
        composeRule.waitForIdle()
        assertEquals(SettingsPage.Playback, page)
        assertEquals(parentBefore, playback.firstVisibleItemIndex to playback.firstVisibleItemScrollOffset)
        assertEquals(usbBefore, usb.firstVisibleItemIndex to usb.firstVisibleItemScrollOffset)
    }
}
