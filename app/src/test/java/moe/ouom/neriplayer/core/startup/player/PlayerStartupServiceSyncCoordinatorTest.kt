package moe.ouom.neriplayer.core.startup.player

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerStartupServiceSyncCoordinatorTest {
    private class Fixture {
        var accepted = false
        var items = true
        var foreground = true
        var ready = false
        var bootstrap: PlayerStartupServiceStart? =
            PlayerStartupServiceStart(PlayerStartupServicePlanner.APP_BOOTSTRAP_SOURCE, true)
        val attempts = mutableListOf<PlayerStartupServiceStart>()
        val coordinator = PlayerStartupServiceSyncCoordinator(
            isServiceReadyForPassiveLocalPlaybackSync = { ready },
            hasItems = { items },
            hasLocalCurrentSong = { true },
            isUsbExclusivePlaybackActiveForForegroundService = { false },
            shouldRunPlaybackServiceInForeground = { foreground },
            currentBootstrapServiceStart = { bootstrap },
            startService = { source, force ->
                attempts += PlayerStartupServiceStart(source, force)
                accepted
            }
        )
    }

    @Test
    fun `forced local request starts immediately without a frame or delay`() = runTest {
        val f = Fixture().apply { accepted = true }
        assertTrue(f.coordinator.requestServiceStart("local_playback_command_play", true))
        assertEquals(0L, testScheduler.currentTime)
        assertEquals(1, f.attempts.size)
    }

    @Test
    fun `ordinary local request retains the 450ms delay`() = runTest {
        val f = Fixture().apply { accepted = true }
        assertTrue(f.coordinator.requestServiceStart("local_playback_command_play", false))
        assertEquals(450L, testScheduler.currentTime)
    }

    @Test
    fun `denied request survives repeated denial and clears after acceptance`() = runTest {
        val f = Fixture()
        assertFalse(f.coordinator.requestServiceStart("local_playback_command_play", true))
        assertNotNull(f.coordinator.pendingServiceStartFlow.value)
        f.coordinator.retryPendingServiceStart()
        assertEquals(2, f.attempts.size)
        assertNotNull(f.coordinator.pendingServiceStartFlow.value)
        f.accepted = true
        f.coordinator.retryPendingServiceStart()
        assertEquals(3, f.attempts.size)
        assertNull(f.coordinator.pendingServiceStartFlow.value)
        f.coordinator.retryPendingServiceStart()
        assertEquals(3, f.attempts.size)
    }

    @Test
    fun `cleared queue invalidates pending startup`() = runTest {
        val f = Fixture()
        f.coordinator.requestServiceStart("local_playback_command_play", true)
        f.items = false
        f.coordinator.retryPendingServiceStart()
        assertEquals(1, f.attempts.size)
        assertNull(f.coordinator.pendingServiceStartFlow.value)
    }

    @Test
    fun `bootstrap retry uses fresh plan and drops removed focus request`() = runTest {
        val f = Fixture()
        f.coordinator.requestServiceStart(PlayerStartupServicePlanner.APP_BOOTSTRAP_SOURCE, true)
        f.bootstrap = PlayerStartupServiceStart(
            PlayerStartupServicePlanner.PREEMPT_AUDIO_FOCUS_BOOTSTRAP_SOURCE, false
        )
        f.coordinator.retryPendingServiceStart()
        assertEquals(f.bootstrap, f.attempts.last())
        f.bootstrap = null
        f.coordinator.retryPendingServiceStart()
        assertEquals(2, f.attempts.size)
        assertNull(f.coordinator.pendingServiceStartFlow.value)
    }

    @Test
    fun `stopped foreground playback invalidates ordinary pending request`() = runTest {
        val f = Fixture()
        f.coordinator.requestServiceStart("local_playback_command_play", true)
        f.foreground = false
        f.coordinator.retryPendingServiceStart()
        assertEquals(1, f.attempts.size)
        assertNull(f.coordinator.pendingServiceStartFlow.value)
    }

    @Test
    fun `ready passive local service clears pending without another start`() = runTest {
        val f = Fixture()
        f.coordinator.requestServiceStart("local_playback_command_play", false)
        f.ready = true
        f.coordinator.retryPendingServiceStart()
        assertEquals(1, f.attempts.size)
        assertNull(f.coordinator.pendingServiceStartFlow.value)
    }
}
