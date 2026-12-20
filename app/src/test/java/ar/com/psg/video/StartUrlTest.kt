package ar.com.psg.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartUrlTest {
    private val yt = "https://m.youtube.com/watch?v=abc"

    @Test
    fun `START-01 pending url wins over everything`() {
        assertEquals("https://pluto.tv/x", startUrl(yt, "https://pluto.tv/x", true, "https://www.tiktok.com/"))
    }

    @Test
    fun `START-02 in-memory url is kept`() {
        assertEquals(yt, startUrl(yt, null, true, "https://www.tiktok.com/"))
        assertEquals(yt, startUrl(yt, null, false, null))
    }

    @Test
    fun `START-03 process restarted with resume on restores the saved url`() {
        assertEquals(yt, startUrl("", null, true, yt))
    }

    @Test
    fun `START-04 process restarted with resume off goes home`() {
        assertEquals(HOME_URL, startUrl("", null, false, yt))
    }

    @Test
    fun `START-05 nothing saved or invalid saved url goes home`() {
        assertEquals(HOME_URL, startUrl("", null, true, null))
        assertEquals(HOME_URL, startUrl("", null, true, "http://insecure.example/"))
        assertEquals(HOME_URL, startUrl("", null, true, ""))
    }

    @Test
    fun `START-06 notice only when starting on the home`() {
        assertTrue(noticeDue(HOME_URL))
        assertFalse(noticeDue(yt))
    }
}
