package moe.ouom.neriplayer.platform.netease.api.client

import moe.ouom.neriplayer.platform.netease.api.crypto.NeteaseCrypto
import okhttp3.FormBody
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import kotlin.random.Random

// The playback reporter already serializes song exits. Use its session and cancellable transport.
internal fun buildRecentPlayRequest(cookies: Map<String, String>, songId: Long, sourceId: String): Request {
    require(songId > 0 && !cookies["MUSIC_U"].isNullOrBlank())
    val event = JSONObject().apply {
        put("action", "startplay")
        put("json", JSONObject().apply {
            put("id", songId.toString())
            put("type", "song")
            put("mainsite", "1")
            put("mainsiteWeb", "1")
            put("content", "id=$sourceId")
        })
    }
    // Request-local compatibility context: never change persisted login/device cookies.
    val now = System.currentTimeMillis()
    val header = linkedMapOf(
        "osver" to (cookies["osver"] ?: "15.5"),
        "deviceId" to cookies["deviceId"].orEmpty(),
        "os" to "osx",
        "appver" to (cookies["appver"] ?: "3.1.10.5100"),
        "versioncode" to (cookies["versioncode"] ?: "140"),
        "mobilename" to cookies["mobilename"].orEmpty(),
        "buildver" to (cookies["buildver"] ?: (now / 1_000L).toString()),
        "resolution" to (cookies["resolution"] ?: "1920x1080"),
        "__csrf" to cookies["__csrf"].orEmpty(),
        "channel" to (cookies["channel"] ?: "netease"),
        "requestId" to "${now}_${Random.nextInt(1_000).toString().padStart(4, '0')}"
    )
    for (name in listOf("MUSIC_U", "MUSIC_A", "NMTID")) {
        cookies[name]?.let { header[name] = it }
    }
    val requestCookies = cookies + header
    val encrypted = NeteaseCrypto.eApiEncrypt(
        "/api/feedback/weblog",
        mapOf("logs" to JSONArray().put(event).toString(), "header" to header, "e_r" to false)
    )
    val body = FormBody.Builder().apply {
        encrypted.forEach { (key, value) -> add(key, value) }
    }.build()
    return Request.Builder()
        .url("https://interface.music.163.com/eapi/feedback/weblog")
        .header("Referer", "https://music.163.com")
        .header("User-Agent", "NeteaseMusic/2.1.2 (Macintosh; OS X 10.15)")
        .header("Cookie", requestCookies.entries.joinToString("; ") {
            "${it.key}=${URLEncoder.encode(it.value, Charsets.UTF_8.name()).replace("+", "%20")}"
        })
        .post(body).build()
}
