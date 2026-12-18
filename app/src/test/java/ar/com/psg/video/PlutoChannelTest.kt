package ar.com.psg.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlutoChannelTest {
    private val base = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0.6478.71 Mobile Safari/537.36"

    @Test
    fun `PLUTO-01 pluto urls are recognised`() {
        assertTrue(isPlutoUrl("https://pluto.tv/latam/live-tv/5f1a2b3c4d"))
        assertTrue(isPlutoUrl("https://www.pluto.tv/"))
    }

    @Test
    fun `PLUTO-02 other sites are not pluto`() {
        assertFalse(isPlutoUrl("https://example.com/pluto.tv"))
        assertFalse(isPlutoUrl("https://notpluto.tv/"))
        assertFalse(isPlutoUrl("not a url"))
    }

    @Test
    fun `PLUTO-03 every site including pluto gets the desktop user agent`() {
        assertEquals(desktopUa(base), userAgentFor("https://pluto.tv/latam/live-tv/abc", base))
        // PRUEBA (2026-12-17): en el auto youtube.com usa el UA propio del WebView (movil); si se revierte la prueba, volver a desktopUa(base).
        assertEquals(base, userAgentFor("https://www.youtube.com/", base))
        assertEquals(desktopUa(base), userAgentFor(HOME_URL, base))
    }
}
