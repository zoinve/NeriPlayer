package moe.ouom.neriplayer.core.player.resolver.netease

import moe.ouom.neriplayer.data.model.SongItem
import moe.ouom.neriplayer.data.model.stableKey

internal data class NeteaseScrobbleSnapshot(val song: SongItem, val playedMs: Long)

internal class NeteaseScrobbleTracker(private val nowElapsedMs: () -> Long) {
    private var song: SongItem? = null
    private var segmentStartMs: Long? = null
    private var listenedMs = 0L

    @Synchronized
    fun onSongChanged(song: SongItem?, restart: Boolean = false): NeteaseScrobbleSnapshot? {
        if (!restart && this.song?.stableKey() == song?.stableKey()) {
            this.song = song
            return null
        }
        val snapshot = onTrackEnded()
        this.song = song
        return snapshot
    }

    @Synchronized
    fun onPlayingChanged(playing: Boolean) {
        if (playing) {
            if (song != null && segmentStartMs == null) segmentStartMs = nowElapsedMs()
        } else {
            collectActiveSegment()
            segmentStartMs = null
        }
    }

    @Synchronized
    fun onTrackEnded(): NeteaseScrobbleSnapshot? {
        collectActiveSegment()
        val snapshot = song?.takeIf { listenedMs >= 1_000L }
            ?.let { NeteaseScrobbleSnapshot(it, listenedMs) }
        listenedMs = 0L
        segmentStartMs = null
        return snapshot
    }

    private fun collectActiveSegment() {
        val start = segmentStartMs ?: return
        val now = nowElapsedMs()
        listenedMs += (now - start).coerceAtLeast(0L)
        segmentStartMs = now
    }
}
