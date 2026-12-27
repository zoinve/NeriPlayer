package moe.ouom.neriplayer.ui.screen.nowplaying

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

class PhonePortraitCoverTest {
    @Test
    fun `compact and tall screens reserve room for controls`() {
        assertEquals(216f, phonePortraitCoverSize(360.dp, 680.dp, true).value, 0.01f)
        assertEquals(280.8f, phonePortraitCoverSize(360.dp, 760.dp, false).value, 0.01f)
        assertEquals(336f, phonePortraitCoverSize(400.dp, 800.dp, false).value, 0.01f)
    }
}
