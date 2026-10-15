package moe.ouom.neriplayer.core.api.netease

import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import moe.ouom.neriplayer.util.network.DynamicProxySelector
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

class NeteaseRecentPlayReporterTest {
    // Missing/wrong startplay, the wrong encryption path or losing the login must fail this test.
    @Test
    fun `sends authenticated startplay not a fabricated completed play`() {
        val cookies = linkedMapOf(
            "MUSIC_U" to "test-session", "os" to "android",
            "__csrf" to "test-csrf", "deviceId" to "test-device"
        )
        var sent: Request? = null
        val client = responseClient { request ->
            sent = request
            200 to """{"code":200}"""
        }
        val revision = NeteaseRecentPlayReporter.updates.value

        assertTrue(NeteaseRecentPlayReporter.report(cookies, 123L, "456", client))

        val request = requireNotNull(sent)
        assertEquals("https://interface.music.163.com/eapi/feedback/weblog", request.url.toString())
        assertEquals("POST", request.method)
        assertTrue(request.header("Cookie").orEmpty().contains("MUSIC_U=test-session"))
        assertTrue(request.header("Cookie").orEmpty().contains("os=osx"))
        assertEquals("android", cookies["os"])
        val plain = decrypt((request.body as FormBody).value(0))
        val parts = plain.split("-36cd479b6b5-")
        assertEquals("/api/feedback/weblog", parts[0])
        val payload = JSONObject(parts[1])
        val header = payload.getJSONObject("header")
        assertEquals("test-session", header.getString("MUSIC_U"))
        assertEquals("osx", header.getString("os"))
        assertEquals("test-csrf", header.getString("__csrf"))
        assertEquals("test-device", header.getString("deviceId"))
        assertTrue(header.getString("appver").isNotBlank())
        assertTrue(header.getString("requestId").isNotBlank())
        assertFalse(payload.getBoolean("e_r"))
        val logs = JSONArray(JSONObject(parts[1]).getString("logs"))
        assertEquals(1, logs.length())
        val event = logs.getJSONObject(0)
        assertEquals("startplay", event.getString("action"))
        val data = event.getJSONObject("json")
        assertEquals("123", data.getString("id"))
        assertEquals("song", data.getString("type"))
        assertEquals("1", data.getString("mainsite"))
        assertEquals("1", data.getString("mainsiteWeb"))
        assertEquals("id=456", data.getString("content"))
        assertFalse(data.has("time"))
        assertFalse(data.has("end"))
        assertEquals(revision + 1L, NeteaseRecentPlayReporter.updates.value)
    }

    @Test
    fun `transport respects live proxy bypass without attaching a mutable account cookie jar`() {
        val previous = ProxySelector.getDefault()
        val bypass = DynamicProxySelector.bypassProxy
        val proxy = Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", 9999))
        try {
            ProxySelector.setDefault(object : ProxySelector() {
                override fun select(uri: URI?) = listOf(proxy)
                override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) = Unit
            })
            val selector = NeteaseRecentPlayReporter.httpClient.proxySelector
            DynamicProxySelector.bypassProxy = true
            assertEquals(listOf(Proxy.NO_PROXY), selector.select(URI("https://interface.music.163.com")))
            DynamicProxySelector.bypassProxy = false
            assertEquals(listOf(proxy), selector.select(URI("https://interface.music.163.com")))
            assertTrue(NeteaseRecentPlayReporter.httpClient.cookieJar.loadForRequest(
                "https://interface.music.163.com".toHttpUrl()
            ).isEmpty())
        } finally {
            DynamicProxySelector.bypassProxy = bypass
            ProxySelector.setDefault(previous)
        }
    }

    @Test
    fun `device context is safely encoded in HTTP cookies but retained in encrypted header`() {
        var sent: Request? = null
        val client = responseClient { request ->
            sent = request
            200 to """{"code":200}"""
        }
        assertTrue(NeteaseRecentPlayReporter.report(
            mapOf("MUSIC_U" to "test-session", "mobilename" to "测试设备 A"), 123L, "456", client
        ))
        val request = requireNotNull(sent)
        assertTrue(request.header("Cookie").orEmpty().contains("mobilename=%E6%B5%8B%E8%AF%95%E8%AE%BE%E5%A4%87%20A"))
        val payload = JSONObject(decrypt((request.body as FormBody).value(0)).split("-36cd479b6b5-")[1])
        assertEquals("测试设备 A", payload.getJSONObject("header").getString("mobilename"))
    }

    @Test
    fun `rejects HTTP application and malformed failures without publishing refresh`() {
        for ((status, body) in listOf(
            403 to """{"code":200}""",
            200 to """{"code":301}""",
            200 to """{"code":500}""",
            200 to """{"data":{}}""",
            200 to "not-json"
        )) {
            val revision = NeteaseRecentPlayReporter.updates.value
            assertFalse(NeteaseRecentPlayReporter.report(
                mapOf("MUSIC_U" to "test-session"), 123L, "456", responseClient { status to body }
            ))
            assertEquals(revision, NeteaseRecentPlayReporter.updates.value)
        }
    }

    @Test
    fun `transport failure does not masquerade as accepted history`() {
        val client = OkHttpClient.Builder().addInterceptor { throw IOException("offline") }.build()
        val revision = NeteaseRecentPlayReporter.updates.value
        assertFalse(NeteaseRecentPlayReporter.report(mapOf("MUSIC_U" to "test-session"), 123L, "456", client))
        assertEquals(revision, NeteaseRecentPlayReporter.updates.value)
    }

    @Test
    fun `no login or invalid song never sends a playback event`() {
        val client = OkHttpClient.Builder().addInterceptor { error("Unexpected upload") }.build()
        assertFalse(NeteaseRecentPlayReporter.report(emptyMap(), 123L, "456", client))
        assertFalse(NeteaseRecentPlayReporter.report(mapOf("MUSIC_U" to " "), 123L, "456", client))
        assertFalse(NeteaseRecentPlayReporter.report(mapOf("MUSIC_U" to "test-session"), 0L, "456", client))
    }

    private fun responseClient(reply: (Request) -> Pair<Int, String>): OkHttpClient =
        OkHttpClient.Builder().addInterceptor { chain ->
            val (status, body) = reply(chain.request())
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(status).message("test").body(body.toResponseBody()).build()
        }.build()

    private fun decrypt(hex: String): String {
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec("e82ckenh8dichen8".toByteArray(), "AES"))
        return String(cipher.doFinal(hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()), Charsets.UTF_8)
    }
}
