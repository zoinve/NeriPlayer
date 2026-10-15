package moe.ouom.neriplayer.core.player.resolver.netease

import kotlinx.coroutines.launch
import moe.ouom.neriplayer.core.api.netease.NeteaseScrobbleReporter
import moe.ouom.neriplayer.core.api.netease.NeteaseRecentPlayReporter
import moe.ouom.neriplayer.core.di.AppContainer
import moe.ouom.neriplayer.core.logging.NPLogger
import moe.ouom.neriplayer.core.player.PlayerManager
import moe.ouom.neriplayer.data.model.SongItem

/**
 * 网易云听歌上报入口。
 *
 * 切歌、自然结束或单曲循环回绕时调用 [reportNeteaseScrobbleIfNeeded]，
 * 把这首歌以 PLV + PLD 记录上报到网易云，使其计入用户网易云听歌排行。
 *
 * 仅在以下条件下上报：
 * - 歌曲是网易云来源 (channelId == "netease" 或 album 以 "Netease" 开头)
 * - 网易云已登录 (MUSIC_U 存在)
 * - 歌曲有合法的网易云歌曲 ID
 */
internal fun PlayerManager.reportNeteaseScrobbleIfNeeded(snapshot: NeteaseScrobbleSnapshot?) {
    val song = snapshot?.song ?: return
    if (!isNeteaseScrobbleCandidate(song)) return

    val client = AppContainer.neteaseClient
    if (!client.hasLogin()) return

    val cookies = runCatching { client.getCookies() }.getOrNull() ?: return
    if (cookies["MUSIC_U"].isNullOrBlank()) return

    val songId = resolveNeteaseScrobbleSongId(song) ?: return
    val durationMs = maxOf(song.durationMs, _playbackDurationMs.value).coerceAtLeast(0L)
    val audioInfo = currentPlaybackAudioInfoFlow.value
    val bitrate = audioInfo?.bitrateKbps?.coerceAtLeast(1) ?: 320
    val level = resolveNeteaseScrobbleLevel(audioInfo?.qualityKey)
    val playedMs = snapshot.playedMs.coerceIn(0L, durationMs)
    if (playedMs < 1_000L) return

    val scope = ioScope
    // Preserve playback-exit order even if individual network calls are slow.
    NeteaseRecentPlayReporter.enqueue(
        scope = scope,
        cookies = cookies,
        songId = songId,
        sourceId = song.albumId.takeIf { it > 0L }?.toString() ?: songId.toString()
    )
    scope.launch {
        val success = NeteaseScrobbleReporter.report(
            cookies = cookies,
            songId = songId,
            bitrate = bitrate,
            level = level,
            totalTimeMs = durationMs,
            playedMs = playedMs,
            sourceId = song.albumId.takeIf { it > 0L }?.toString() ?: songId.toString(),
            sourceName = "list",
            client = null,
            http1Client = null
        )
        if (!success) {
            NPLogger.d(
                "NERI-NeteaseScrobble",
                "听歌上报未成功 (可能未登录或风控): song=$songId"
            )
        }
    }
}

internal fun PlayerManager.isNeteaseScrobbleCandidate(song: SongItem): Boolean {
    if (song.id <= 0L) return false
    val isNeteaseChannel = song.channelId.equals("netease", ignoreCase = true)
    val isNeteaseAlbum = song.album.startsWith(PlayerManager.NETEASE_SOURCE_TAG, ignoreCase = true)
    return isNeteaseChannel || isNeteaseAlbum
}

private fun resolveNeteaseScrobbleSongId(song: SongItem): Long? {
    if (song.id > 0L) return song.id
    val audioId = song.audioId?.toLongOrNull()
    if (audioId != null && audioId > 0L) return audioId
    return null
}

private fun resolveNeteaseScrobbleLevel(qualityKey: String?): String {
    val normalized = qualityKey?.trim()?.lowercase().orEmpty()
    return when (normalized) {
        "standard", "higher", "exhigh", "lossless", "hires", "jyeffect", "sky", "jymaster" ->
            normalized
        else -> "exhigh"
    }
}
