package moe.ouom.neriplayer.core.player

import moe.ouom.neriplayer.core.player.resolver.netease.NeteaseScrobbleTracker
import moe.ouom.neriplayer.data.model.SongItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NeteaseScrobbleTrackerTest {
    private var now = 0L
    private val tracker = NeteaseScrobbleTracker { now }

    @Test
    fun `manual next reports the previous song and actual listened time`() {
        tracker.onSongChanged(song(1))
        tracker.onPlayingChanged(true)
        now = 42_000L

        val report = tracker.onSongChanged(song(2))

        assertEquals(1L, report?.song?.id)
        assertEquals(42_000L, report?.playedMs)
        now = 90_000L // The new song is still loading, not playing.
        assertNull(tracker.onSongChanged(song(3)))
    }

    @Test
    fun `pause and buffering time are excluded across resume`() {
        tracker.onSongChanged(song(1))
        tracker.onPlayingChanged(true)
        now = 12_000L
        tracker.onPlayingChanged(false)
        now = 100_000L
        tracker.onPlayingChanged(true)
        now = 108_000L

        assertEquals(20_000L, tracker.onSongChanged(song(2))?.playedMs)
    }

    @Test
    fun `playing notifications do not reset elapsed listening time`() {
        tracker.onSongChanged(song(1))
        tracker.onPlayingChanged(true)
        now = 10_000L
        tracker.onPlayingChanged(true)
        now = 40_000L

        assertEquals(40_000L, tracker.onTrackEnded()?.playedMs)
    }

    @Test
    fun `natural end followed by next song is reported only once`() {
        tracker.onSongChanged(song(1))
        tracker.onPlayingChanged(true)
        now = 60_000L

        assertEquals(60_000L, tracker.onTrackEnded()?.playedMs)
        assertNull(tracker.onTrackEnded())
        assertNull(tracker.onSongChanged(song(2)))
    }

    @Test
    fun `each repeat cycle has its own listening time`() {
        tracker.onSongChanged(song(1))
        tracker.onPlayingChanged(true)
        now = 60_000L
        assertEquals(60_000L, tracker.onTrackEnded()?.playedMs)
        tracker.onPlayingChanged(true)
        now = 120_000L
        assertEquals(60_000L, tracker.onTrackEnded()?.playedMs)
        assertNull(tracker.onSongChanged(song(2)))
    }

    @Test
    fun `metadata refresh preserves session but explicit replay closes it`() {
        tracker.onSongChanged(song(1))
        tracker.onPlayingChanged(true)
        now = 10_000L
        assertNull(tracker.onSongChanged(song(1).copy(name = "updated")))
        now = 25_000L
        val report = tracker.onSongChanged(song(1), restart = true)
        assertEquals(25_000L, report?.playedMs)
        assertEquals("updated", report?.song?.name)
        assertNull(tracker.onTrackEnded())
    }

    @Test
    fun `unplayed and subsecond switches do not generate zero second uploads`() {
        tracker.onSongChanged(song(1))
        assertNull(tracker.onSongChanged(song(2)))
        tracker.onPlayingChanged(true)
        now = 999L
        assertNull(tracker.onSongChanged(song(3)))
        tracker.onPlayingChanged(true)
        now = 1_999L
        assertEquals(1_000L, tracker.onSongChanged(null)?.playedMs)
        assertNull(tracker.onTrackEnded())
    }

    @Test
    fun `elapsed listening is not replaced by full song duration`() {
        tracker.onSongChanged(song(1).copy(durationMs = 240_000L))
        tracker.onPlayingChanged(true)
        now = 5_000L // Seeking to the end must not fabricate 240 seconds.
        assertEquals(5_000L, tracker.onTrackEnded()?.playedMs)
    }

    private fun song(id: Long) = SongItem(
        id = id,
        name = "song",
        artist = "artist",
        album = "Netease",
        albumId = 0L,
        durationMs = 60_000L,
        coverUrl = "",
        channelId = "netease"
    )
}
