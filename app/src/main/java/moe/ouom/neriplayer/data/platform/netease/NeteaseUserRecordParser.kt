package moe.ouom.neriplayer.data.platform.netease

import moe.ouom.neriplayer.data.model.NeteaseArtistSummary
import moe.ouom.neriplayer.data.model.SongItem
import moe.ouom.neriplayer.ui.viewmodel.artist.parseNeteaseArtistSummaries
import org.json.JSONArray
import org.json.JSONObject

/**
 * 网易云听歌排行 (user/record) 响应解析。
 *
 * 响应结构:
 * ```
 * {
 *   "code": 200,
 *   "weekData": [ { "song": {...}, "score": 100, "playCount": 3 }, ... ],
 *   "allData": [ { "song": {...}, "score": 100, "playCount": 3 }, ... ]
 * }
 * ```
 */
data class NeteaseUserRecordEntry(
    val song: SongItem,
    val score: Long,
    val playCount: Int
)

data class NeteaseRecentPlayEntry(
    val song: SongItem,
    val playTime: Long
)

internal fun parseNeteaseUserRecord(raw: String): List<NeteaseUserRecordEntry> {
    val root = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyList()
    if (root.optInt("code", -1) != 200) return emptyList()

    // 周排行优先展示；网易云接口同时返回 weekData 和 allData
    val weekData = root.optJSONArray("weekData")
    if (weekData != null && weekData.length() > 0) {
        return parseNeteaseUserRecordArray(weekData)
    }
    return parseNeteaseUserRecordArray(root.optJSONArray("allData"))
}

internal fun parseNeteaseUserRecordWeek(raw: String): List<NeteaseUserRecordEntry> {
    val root = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyList()
    if (root.optInt("code", -1) != 200) return emptyList()
    return parseNeteaseUserRecordArray(root.optJSONArray("weekData"))
}

internal fun parseNeteaseUserRecordAll(raw: String): List<NeteaseUserRecordEntry> {
    val root = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyList()
    if (root.optInt("code", -1) != 200) return emptyList()
    return parseNeteaseUserRecordArray(root.optJSONArray("allData"))
}

private fun parseNeteaseUserRecordArray(array: JSONArray?): List<NeteaseUserRecordEntry> {
    if (array == null) return emptyList()
    return buildList(array.length()) {
        for (index in 0 until array.length()) {
            val entry = array.optJSONObject(index) ?: continue
            val songJson = entry.optJSONObject("song") ?: continue
            val song = parseNeteaseRecordSong(songJson) ?: continue
            add(
                NeteaseUserRecordEntry(
                    song = song,
                    score = entry.optLong("score", 0L),
                    playCount = entry.optInt("playCount", 0)
                )
            )
        }
    }
}

/**
 * 解析最近播放-歌曲 (weapi /play-record/song/list) 响应。
 *
 * 响应结构:
 * ```
 * {
 *   "code": 200,
 *   "data": {
 *     "total": 100,
 *     "list": [
 *       { "resourceId": "1", "playTime": 1680530816264, "resourceType": "SONG",
 *         "data": { ...完整歌曲 JSON (ar/al/dt)... } }
 *     ]
 *   }
 * }
 * ```
 */
internal fun parseNeteaseRecentPlaySongs(raw: String): List<NeteaseRecentPlayEntry> {
    val root = runCatching { JSONObject(raw) }.getOrNull() ?: return emptyList()
    if (root.optInt("code", -1) != 200) return emptyList()
    val list = root.optJSONObject("data")?.optJSONArray("list") ?: return emptyList()
    return buildList(list.length()) {
        for (index in 0 until list.length()) {
            val entry = list.optJSONObject(index) ?: continue
            if (entry.optString("resourceType").uppercase().let { it.isNotEmpty() && it != "SONG" }) {
                continue
            }
            val songJson = entry.optJSONObject("data") ?: continue
            val song = parseNeteaseRecordSong(songJson) ?: continue
            if (entry.optBoolean("banned", false)) continue
            add(NeteaseRecentPlayEntry(song = song, playTime = entry.optLong("playTime", 0L)))
        }
    }.sortedByDescending { it.playTime }
}

private fun parseNeteaseRecordSong(song: JSONObject): SongItem? {
    val songId = song.optLong("id", 0L)
    val name = song.optString("name", "")
    if (songId <= 0L || name.isBlank()) return null

    val artistItems = parseNeteaseArtistSummaries(song.optJSONArray("ar"))
        .ifEmpty { parseNeteaseArtistSummaries(song.optJSONArray("artists")) }
    val album = song.optJSONObject("al") ?: song.optJSONObject("album")
    val albumName = album?.optString("name", "").orEmpty()
    return SongItem(
        id = songId,
        name = name,
        artist = artistItems.joinToString(" / ") { it.name },
        album = albumName,
        albumId = album?.optLong("id", 0L) ?: 0L,
        durationMs = song.optLong("dt", 0L),
        coverUrl = album?.optString("picUrl", "")
            ?.replaceFirst("http://", "https://")
            ?.takeIf { it.isNotBlank() },
        channelId = "netease",
        audioId = songId.toString(),
        neteaseArtists = artistItems
    )
}