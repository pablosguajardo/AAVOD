package ar.com.psg.video

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UiPolishTest {
    @Test
    fun `NAV-03 home menu lists the four pages with icons`() {
        assertEquals(
            listOf(
                Triple("https://m.youtube.com", R.string.home_home, R.drawable.ic_home),
                Triple("https://m.youtube.com/feed/subscriptions", R.string.subscriptions, R.drawable.ic_subscriptions),
                Triple("https://m.youtube.com/feed/history", R.string.history, R.drawable.ic_history),
                Triple("https://m.youtube.com/feed/playlists", R.string.playlists, R.drawable.ic_video_library),
            ),
            HOME_MENU,
        )
    }

    @Test
    fun `CSET-01 car settings are quality navigation resume`() {
        assertEquals(
            listOf(
                "quality" to R.drawable.ic_high_quality,
                "navOverlay" to R.drawable.ic_navigation,
                "resumeOnReconnect" to R.drawable.ic_history,
            ),
            CAR_SETTINGS,
        )
    }

    @Test
    fun `PSET-01 phone groups and order`() {
        assertEquals(
            listOf(
                R.string.group_playback to listOf("quality", "autoplay"),
                R.string.group_car to listOf(
                    "audioWhileMoving", "background", "navOverlay", "resumeOnReconnect", "navControls", "showPlayPause", "settingsEverywhere", "textZoom",
                ),
            ),
            PHONE_GROUPS,
        )
    }

    @Test
    fun `PSET-02 every phone setting has its icon`() {
        val expected = mapOf(
            "quality" to R.drawable.ic_high_quality,
            "audioWhileMoving" to R.drawable.ic_headphones,
            "background" to R.drawable.ic_picture_in_picture_alt,
            "textZoom" to R.drawable.ic_format_size, "navOverlay" to R.drawable.ic_navigation,
            "resumeOnReconnect" to R.drawable.ic_history, "autoplay" to R.drawable.ic_skip_next,
            "navControls" to R.drawable.ic_skip_next, "settingsEverywhere" to R.drawable.ic_settings,
            "showPlayPause" to R.drawable.ic_play_arrow,
        )
        PHONE_GROUPS.flatMap { it.second }.forEach { key -> assertEquals(key, expected[key], SETTING_ICONS[key]) }
        assertEquals(expected.keys, PHONE_GROUPS.flatMap { it.second }.toSet())
    }

    @Test
    fun `PSET-03 every switch has its summary`() {
        val expected = mapOf(
            "audioWhileMoving" to R.string.summary_audio_while_moving,
            "background" to R.string.summary_background,
            "navOverlay" to R.string.summary_nav_overlay,
            "resumeOnReconnect" to R.string.summary_resume_on_reconnect,
            "autoplay" to R.string.summary_autoplay,
            "navControls" to R.string.summary_nav_controls,
            "settingsEverywhere" to R.string.summary_settings_everywhere,
            "showPlayPause" to R.string.summary_play_pause,
        )
        assertEquals(expected.keys, FLAGS.map { it.key }.toSet())
        FLAGS.forEach { f -> assertEquals(f.key, expected[f.key], SWITCH_SUMMARIES[f.key]) }
    }

    @Test
    fun `PSET-04 keys and defaults`() {
        assertEquals(
            mapOf(
                "quality" to ("medium" to listOf("auto", "small", "medium", "large", "hd720", "hd1080", "hd1440", "hd2160")),
                "textZoom" to ("130" to listOf("100", "115", "130", "150")),
            ),
            CHOICES.associate { it.key to (it.default to it.options.keys.toList()) },
        )
        assertEquals(
            mapOf(
                "audioWhileMoving" to false,
                "background" to true, "navOverlay" to true,
                "resumeOnReconnect" to true, "autoplay" to true,
                "navControls" to false, "settingsEverywhere" to false, "showPlayPause" to true,
            ),
            FLAGS.associate { it.key to it.default },
        )
        val shown = PHONE_GROUPS.flatMap { it.second }
        assertEquals(shown.size, shown.toSet().size)
        assertEquals((CHOICES.map { it.key } + FLAGS.map { it.key }).toSet(), shown.toSet())
        val saved = MemoryPrefs().apply {
            map["quality"] = "hd720"; map["textZoom"] = "100"; map["background"] = false
        }
        assertEquals("hd720", choice(saved, QUALITY))
        assertEquals("100", choice(saved, TEXT_ZOOM))
        assertEquals(false, flag(saved, "background"))
    }

    @Test
    fun `SIGN-04 banner shows only while signed out and not closed`() {
        assertTrue(bannerShown(signedIn = false, closedWhileSignedOut = false))
        assertFalse(bannerShown(signedIn = false, closedWhileSignedOut = true))
        assertFalse(bannerShown(signedIn = true, closedWhileSignedOut = false))
        assertFalse(bannerShown(signedIn = true, closedWhileSignedOut = true))
        val prefs = MemoryPrefs()
        assertFalse(signInChanged(prefs, false))
        assertTrue(bannerShown(false, bannerClosed(prefs)))
    }

    @Test
    fun `SIGN-06 closing lasts until the sign-in state changes`() {
        val prefs = MemoryPrefs()
        signInChanged(prefs, false)
        closeBanner(prefs)
        assertFalse(bannerShown(false, bannerClosed(prefs)))
        assertFalse(signInChanged(prefs, false))
        assertFalse(signInChanged(prefs, false))
        assertFalse(bannerShown(false, bannerClosed(prefs)))
        assertTrue(signInChanged(prefs, true))
        assertFalse(bannerShown(true, bannerClosed(prefs)))
        assertFalse(signInChanged(prefs, true))
        assertFalse(signInChanged(prefs, false))
        assertTrue(bannerShown(false, bannerClosed(prefs)))
        closeBanner(prefs)
        signInChanged(prefs, true)
        signInChanged(prefs, false)
        assertTrue(bannerShown(false, bannerClosed(prefs)))
    }

    @Test
    fun `sideways drag off a video scrolls the chip bar`() {
        assertTrue(dragScrollsChips(onWatch = false, dx = 30f, dy = 5f))
        assertFalse(dragScrollsChips(onWatch = false, dx = 5f, dy = 30f))
        assertFalse(dragScrollsChips(onWatch = true, dx = 30f, dy = 5f))
        assertTrue(jsScrollChips(-40).contains("scrollBy(-40,0)"))
    }
}
