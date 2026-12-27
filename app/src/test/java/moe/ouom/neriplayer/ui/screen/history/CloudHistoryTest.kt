package moe.ouom.neriplayer.ui.screen.history

import org.junit.Assert.assertEquals
import org.junit.Test

class CloudHistoryTest {
    @Test
    fun `weekly and lifetime counts stay separate even in a combined response`() {
        val raw = """{"code":200,
            "weekData":[{"playCount":3,"song":{"id":7,"name":"Seven"}}],
            "allData":[{"playCount":19,"song":{"id":7,"name":"Seven"}}]}"""
        assertEquals(3, parseCloudHistory(HistorySource.WEEK, raw).rows.single().playCount)
        assertEquals(19, parseCloudHistory(HistorySource.ALL, raw).rows.single().playCount)
    }

    @Test
    fun `recent queue follows newest playable songs and keeps repeat rows distinct`() {
        val raw = """{"code":200,"data":{"list":[
            {"playTime":2,"data":{"id":2,"name":"Two"}},
            {"playTime":5,"banned":true,"data":{"id":3,"name":"Three"}},
            {"playTime":4,"resourceType":"VIDEO","data":{"id":4,"name":"Four"}},
            {"playTime":1,"data":{"id":1,"name":"One"}},
            {"playTime":3,"data":{"id":1,"name":"One"}}]}}"""
        val snapshot = parseCloudHistory(HistorySource.RECENT, raw)
        assertEquals(listOf(1L, 2L, 1L), snapshot.songs.map { it.id })
        assertEquals(3, snapshot.rows.map { it.itemKey }.distinct().size)
    }
}
