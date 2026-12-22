package ar.com.psg.video

import org.junit.Assert.assertTrue
import org.junit.Test

class MediaSessionStepTest {
    @Test
    fun `MS-01 next calls the youtube nexttrack handler when the site registered one`() {
        assertTrue(JS_NEXT.contains("window.__ytaMS"))
        assertTrue(JS_NEXT.contains("'nexttrack'"))
        assertTrue(JS_NEXT.contains("youtube"))
    }

    @Test
    fun `MS-03 in a youtube list next and previous use the player api, restart stays as fallback`() {
        assertTrue(JS_NEXT.contains("nextVideo"))
        assertTrue(JS_NEXT.contains("list="))
        assertTrue(JS_RESTART.contains("previousVideo"))
        assertTrue(JS_RESTART.contains("currentTime=0"))
    }

    @Test
    fun `HOME-01 on the app home next and previous move the selected tile and play opens it`() {
        assertTrue(JS_NEXT.contains("assets/home.html"))
        assertTrue(JS_NEXT.contains("classList.add('sel')"))
        assertTrue(JS_RESTART.contains("assets/home.html"))
        assertTrue(JS_HOME_OPEN.contains("assets/home.html"))
        assertTrue(JS_HOME_OPEN.contains("s.click()"))
    }

    @Test
    fun `FS-01 fullscreen script requests fullscreen on the player container and resumes the video`() {
        assertTrue(JS_FULLSCREEN.contains("requestFullscreen"))
        assertTrue(JS_FULLSCREEN.contains("webkitRequestFullscreen"))
        assertTrue(JS_FULLSCREEN.contains("AAVOD fs"))
        assertTrue(JS_FULLSCREEN.contains("v.play()"))
    }

    @Test
    fun `MS-02 restart calls the previoustrack handler first and still restarts the video otherwise`() {
        assertTrue(JS_RESTART.contains("'previoustrack'"))
        assertTrue(JS_RESTART.contains("currentTime=0"))
    }
}
