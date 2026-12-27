package moe.ouom.neriplayer.platform.netease.api.client

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NeteaseRecentPlayRequestTest {
    @Test
    fun `recent request uses a private cookie context and encodes device names`() {
        val cookies = mapOf("MUSIC_U" to "test-session", "os" to "android", "mobilename" to "手机 1")
        val request = buildRecentPlayRequest(cookies, 123, "456")
        assertEquals("/eapi/feedback/weblog", request.url.encodedPath)
        assertEquals("POST", request.method)
        val header = request.header("Cookie").orEmpty()
        assertTrue(header.contains("os=osx"))
        assertTrue(header.contains("mobilename=%E6%89%8B%E6%9C%BA%201"))
        assertEquals("android", cookies["os"])
    }

    @Test(expected = IllegalArgumentException::class)
    fun `signed out request is rejected before transport`() {
        buildRecentPlayRequest(emptyMap(), 123, "456")
    }
}
