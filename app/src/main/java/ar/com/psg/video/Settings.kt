package ar.com.psg.video

import android.content.Context
import android.content.SharedPreferences

internal val QUALITIES = linkedMapOf(
    "auto" to R.string.quality_auto, "small" to R.string.quality_240, "medium" to R.string.quality_360,
    "large" to R.string.quality_480, "hd720" to R.string.quality_720, "hd1080" to R.string.quality_1080,
    "hd1440" to R.string.quality_1440, "hd2160" to R.string.quality_2160,
)

internal class Choice(val key: String, val title: Int, val options: Map<String, Int>, val default: String)
internal class Flag(val key: String, val title: Int, val default: Boolean = true)

internal val QUALITY = Choice("quality", R.string.quality_title, QUALITIES, "medium")
internal val TEXT_ZOOM = Choice(
    "textZoom", R.string.text_size_title,
    linkedMapOf("100" to R.string.zoom_100, "115" to R.string.zoom_115, "130" to R.string.zoom_130, "150" to R.string.zoom_150),
    "130",
)
internal val CHOICES = listOf(QUALITY, TEXT_ZOOM)
internal val FLAGS = listOf(
    Flag("audioWhileMoving", R.string.flag_audio_while_moving, default = false),
    Flag("autoplay", R.string.flag_autoplay),
    Flag("background", R.string.flag_background),
    Flag("navOverlay", R.string.flag_nav_overlay),
    Flag("resumeOnReconnect", R.string.flag_resume_on_reconnect),
    Flag("navControls", R.string.flag_nav_controls, default = false),
    Flag("showPlayPause", R.string.flag_play_pause),
    Flag("settingsEverywhere", R.string.flag_settings_everywhere, default = false),
)

internal val CAR_SETTINGS = listOf(
    QUALITY.key to R.drawable.ic_high_quality,
    "navOverlay" to R.drawable.ic_navigation,
    "resumeOnReconnect" to R.drawable.ic_history,
)

internal val PHONE_GROUPS = listOf(
    R.string.group_playback to listOf("quality", "autoplay"),
    R.string.group_car to listOf(
        "audioWhileMoving", "background", "navOverlay", "resumeOnReconnect", "navControls", "showPlayPause", "settingsEverywhere", "textZoom",
    ),
)
internal val SETTING_ICONS = mapOf(
    "quality" to R.drawable.ic_high_quality, "autoplay" to R.drawable.ic_skip_next,
    "audioWhileMoving" to R.drawable.ic_headphones,
    "background" to R.drawable.ic_picture_in_picture_alt, "textZoom" to R.drawable.ic_format_size,
    "navOverlay" to R.drawable.ic_navigation, "resumeOnReconnect" to R.drawable.ic_history,
    "navControls" to R.drawable.ic_skip_next, "settingsEverywhere" to R.drawable.ic_settings,
    "showPlayPause" to R.drawable.ic_play_arrow,
)
internal val SWITCH_SUMMARIES = mapOf(
    "audioWhileMoving" to R.string.summary_audio_while_moving,
    "autoplay" to R.string.summary_autoplay,
    "background" to R.string.summary_background,
    "navOverlay" to R.string.summary_nav_overlay, "resumeOnReconnect" to R.string.summary_resume_on_reconnect,
    "navControls" to R.string.summary_nav_controls, "settingsEverywhere" to R.string.summary_settings_everywhere,
    "showPlayPause" to R.string.summary_play_pause,
)

internal fun Context.label(c: Choice, key: String) = getString(c.options.getValue(key))

internal fun prefs(ctx: Context) = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
internal fun choice(prefs: SharedPreferences, c: Choice) = prefs.getString(c.key, null)?.takeIf { it in c.options } ?: c.default
internal fun setChoice(prefs: SharedPreferences, c: Choice, v: String) {
    if (v in c.options) prefs.edit().putString(c.key, v).apply()
}
internal fun flag(prefs: SharedPreferences, key: String) =
    prefs.getBoolean(key, FLAGS.find { it.key == key }?.default ?: true)
internal fun setFlag(prefs: SharedPreferences, key: String, on: Boolean) = prefs.edit().putBoolean(key, on).apply()

internal val HOME_MENU = listOf(
    Triple("https://m.youtube.com", R.string.home_home, R.drawable.ic_home),
    Triple("https://m.youtube.com/feed/subscriptions", R.string.subscriptions, R.drawable.ic_subscriptions),
    Triple("https://m.youtube.com/feed/history", R.string.history, R.drawable.ic_history),
    Triple("https://m.youtube.com/feed/playlists", R.string.playlists, R.drawable.ic_video_library),
)

// Modo desarrollador: valor global para mostrar cosas solo de prueba (p. ej. mosaicos con la clase "dev-only" de home.html).
// Se activa/desactiva con DEV_TAPS toques sobre la fila "Version" de Ajustes. No va en FLAGS: flag() devuelve true para claves desconocidas.
internal const val DEV_TAPS = 7
internal fun developerMode(ctx: Context) = prefs(ctx).getBoolean("developerMode", false)
internal fun setDeveloperMode(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("developerMode", on).apply()

internal fun choice(ctx: Context, c: Choice) = choice(prefs(ctx), c)
internal fun setChoice(ctx: Context, c: Choice, v: String) = setChoice(prefs(ctx), c, v)
internal fun flag(ctx: Context, key: String) = flag(prefs(ctx), key)
internal fun setFlag(ctx: Context, key: String, on: Boolean) = setFlag(prefs(ctx), key, on)
