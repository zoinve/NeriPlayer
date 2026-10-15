package moe.ouom.neriplayer.core.api.netease

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import moe.ouom.neriplayer.core.logging.NPLogger
import moe.ouom.neriplayer.util.io.readBytesLimited
import moe.ouom.neriplayer.util.network.DynamicProxySelector
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/** Recently played uses startplay feedback, independently of the listening-ranking log upload. */
internal object NeteaseRecentPlayReporter {
    private val revision = MutableStateFlow(0L)
    val updates = revision.asStateFlow()
    internal val httpClient = OkHttpClient.Builder()
        .proxySelector(DynamicProxySelector)
        .callTimeout(15, TimeUnit.SECONDS)
        .build()
    private val queue = NeteaseRecentPlayQueue()

    /** Submit on the playback boundary, before dispatching unrelated IO work. */
    fun enqueue(scope: CoroutineScope, cookies: Map<String, String>, songId: Long, sourceId: String) {
        val sessionCookies = cookies.toMap()
        queue.submit(scope) { report(sessionCookies, songId, sourceId) }
    }

    fun report(
        cookies: Map<String, String>,
        songId: Long,
        sourceId: String,
        client: OkHttpClient = httpClient
    ): Boolean {
        if (songId <= 0L || cookies["MUSIC_U"].isNullOrBlank()) return false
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
        return try {
            val encrypted = NeteaseCrypto.eApiEncrypt(
                "/api/feedback/weblog",
                mapOf("logs" to JSONArray().put(event).toString(), "header" to header, "e_r" to false)
            )
            val body = FormBody.Builder().apply {
                encrypted.forEach { (key, value) -> add(key, value) }
            }.build()
            val request = Request.Builder()
                .url("https://interface.music.163.com/eapi/feedback/weblog")
                .header("Referer", "https://music.163.com")
                .header("User-Agent", "NeteaseMusic/2.1.2 (Macintosh; OS X 10.15)")
                .header("Cookie", requestCookies.entries.joinToString("; ") {
                    "${it.key}=${URLEncoder.encode(it.value, Charsets.UTF_8.name()).replace("+", "%20")}"
                })
                .post(body).build()
            client.newCall(request).execute().use { response ->
                val raw = response.body.byteStream().use { it.readBytesLimited(4L * 1024L * 1024L) }
                val code = runCatching { JSONObject(String(raw, Charsets.UTF_8)).optInt("code", -1) }
                    .getOrDefault(-1)
                val accepted = response.isSuccessful && code == 200
                NPLogger.d("NERI-NeteaseScrobble", "最近播放 startplay 回执: songId=$songId, http=${response.code}, code=$code")
                if (accepted) revision.update { it + 1L }
                accepted
            }
        } catch (error: Exception) {
            if (error is kotlinx.coroutines.CancellationException) throw error
            // Do not log response bodies, request cookies or exception messages containing them.
            NPLogger.w("NERI-NeteaseScrobble", "最近播放 startplay 请求失败: songId=$songId, type=${error.javaClass.simpleName}")
            false
        }
    }
}

internal class NeteaseRecentPlayQueue {
    private var tail: Job? = null

    @Synchronized
    fun submit(scope: CoroutineScope, action: suspend () -> Unit): Job {
        val previous = tail
        return scope.launch {
            previous?.join()
            action()
        }.also { tail = it }
    }
}
