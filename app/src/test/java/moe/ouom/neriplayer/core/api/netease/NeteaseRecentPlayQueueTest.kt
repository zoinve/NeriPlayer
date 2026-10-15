package moe.ouom.neriplayer.core.api.netease

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class NeteaseRecentPlayQueueTest {
    @Test
    fun `a stalled earlier exit cannot arrive after a later exit`() = runTest {
        val queue = NeteaseRecentPlayQueue()
        val firstResponse = CompletableDeferred<Unit>()
        val arrivals = mutableListOf<String>()
        queue.submit(this) {
            firstResponse.await()
            arrivals += "first-song"
        }
        queue.submit(this) { arrivals += "second-song" }
        runCurrent()
        assertEquals(emptyList<String>(), arrivals)
        firstResponse.complete(Unit)
        runCurrent()
        assertEquals(listOf("first-song", "second-song"), arrivals)
    }

    @Test
    fun `a cancelled request does not strand later valid requests`() = runTest {
        val queue = NeteaseRecentPlayQueue()
        val pending = CompletableDeferred<Unit>()
        val arrivals = mutableListOf<String>()
        val first = queue.submit(this) { pending.await() }
        queue.submit(this) { arrivals += "next-song" }
        runCurrent()
        first.cancel()
        runCurrent()
        assertEquals(listOf("next-song"), arrivals)
    }
}
