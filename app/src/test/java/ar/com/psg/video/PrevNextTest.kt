package ar.com.psg.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PrevNextTest {
    @Test
    fun `PN-04 previous uses the previous script when there is one`() {
        assertEquals(JS_PREVIOUS, previousJs(hasPrevious = true))
    }

    @Test
    fun `PN-05 previous restarts the video when there is none`() {
        assertEquals(JS_RESTART, previousJs(hasPrevious = false))
        assertTrue(JS_RESTART.contains("currentTime=0"))
    }

    @Test
    fun `FIX-04 the side strip has only settings, and only on the app home`() {
        assertEquals(listOf("settings"), mapStrip(onHome = true))
        assertEquals(emptyList<String>(), mapStrip(onHome = false))
    }

    @Test
    fun `MS-01 previous and next show only on a video and with navControls on`() {
        assertEquals(listOf("previous", "next"), mapStrip(onHome = false, onWatch = true, navControls = true))
        assertEquals(emptyList<String>(), mapStrip(onHome = false, onWatch = true, navControls = false))
        assertEquals(emptyList<String>(), mapStrip(onHome = false, onWatch = false, navControls = true))
    }

    @Test
    fun `MS-03 settings button only on the home unless settingsEverywhere is on`() {
        assertEquals(listOf("settings"), mapStrip(onHome = true))
        assertEquals(emptyList<String>(), mapStrip(onHome = false, onWatch = true))
        assertEquals(listOf("settings"), mapStrip(onHome = false, onWatch = true, settingsEverywhere = true))
        assertEquals(
            listOf("previous", "next", "settings"),
            mapStrip(onHome = false, onWatch = true, navControls = true, settingsEverywhere = true),
        )
    }

    @Test
    fun `BK-01 back without history goes to the site start page, then to the app home`() {
        assertEquals("https://portal.app.flow.com.ar/", backFallbackUrl("https://portal.app.flow.com.ar/epg?channelId=1"))
        assertEquals("https://m.youtube.com/", backFallbackUrl("https://m.youtube.com/watch?v=1"))
        assertEquals("https://portal.app.flow.com.ar/", backFallbackUrl("https://portal.app.flow.com.ar/inicio"))
        assertEquals(HOME_URL, backFallbackUrl("https://portal.app.flow.com.ar/"))
        assertEquals(HOME_URL, backFallbackUrl(HOME_URL))
        assertEquals(HOME_URL, backFallbackUrl("not a url"))
    }

    @Test
    fun `ID-01 only a saved https page that is not the app home can be resumed`() {
        assertEquals("https://m.youtube.com/watch?v=1", resumableUrl("https://m.youtube.com/watch?v=1"))
        assertEquals(null, resumableUrl(HOME_URL))
        assertEquals(null, resumableUrl("http://insecure.example/"))
        assertEquals(null, resumableUrl(null))
    }

    @Test
    fun `MS-02 only the sites listed in the media browser can be opened from a media id`() {
        assertEquals("https://www.youtube.com/", mediaSiteUrl("https://www.youtube.com/"))
        assertEquals(null, mediaSiteUrl("https://evil.example/"))
        assertEquals(null, mediaSiteUrl(null))
    }

    @Test
    fun `IS-01 new sites use the container scroll and the existing ones keep the document scroll`() {
        assertTrue(isInnerScrollUrl("https://gradio.clothpath.com/"))
        assertTrue(isInnerScrollUrl("https://app.plex.tv/desktop"))
        assertTrue(isInnerScrollUrl("https://web.stremio.com/"))
        assertTrue(isInnerScrollUrl("https://any-new-site.example/"))
        assertTrue(isInnerScrollUrl("https://web.flow.com.ar/"))
        assertTrue(isInnerScrollUrl("https://portal.app.flow.com.ar/epg?channelId=1"))
        for (u in listOf(
            "https://www.youtube.com/", "https://m.youtube.com/watch?v=1", "https://www.netflix.com/", "https://www.disneyplus.com/",
            "https://www.primevideo.com/", "https://www.hbomax.com/", "https://www.paramountplus.com/", "https://www.directvgo.com/",
            "https://www.tiktok.com/", "https://www.instagram.com/reels/", "https://www.facebook.com/watch/", "https://pluto.tv/watch/live-tv/",
            "https://www.twitch.tv/", "https://tv.apple.com/", "https://www.redbull.tv/epg",
            "https://appassets.androidplatform.net/assets/home.html",
        )) assertFalse(u, isInnerScrollUrl(u))
        assertFalse(isInnerScrollUrl("not a url"))
    }

    @Test
    fun `RB-01 redbull urls are detected and others are not`() {
        assertTrue(isRedbullUrl("https://www.redbull.tv/es_ES/epg"))
        assertTrue(isRedbullUrl("https://redbull.com/x"))
        assertFalse(isRedbullUrl("https://www.youtube.com/watch?v=1"))
        assertFalse(isRedbullUrl("https://notredbull.tv/"))
    }
}

class GesturesListTest {
    @Test
    fun `FIX-03 the gestures screen lists double tap and bar in order`() {
        assertEquals(
            listOf(
                Triple(R.string.gesture_double_tap, R.string.gesture_double_tap_text, R.drawable.ic_forward_10),
                Triple(R.string.gesture_bar, R.string.gesture_bar_text, R.drawable.ic_skip_next),
            ),
            GESTURE_ROWS,
        )
    }
}

class PanelTokensTest {
    @Test
    fun `FIX-05 the car panels share 16 dp corners and a 6 dp bar`() {
        assertEquals(16, PANEL_CORNER_DP)
        assertEquals(6, PANEL_BAR_DP)
    }
}
