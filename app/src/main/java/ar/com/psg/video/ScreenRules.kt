package ar.com.psg.video

// Tira lateral del auto (junto al mapa). Anterior y siguiente solo sobre un video y con la opcion "navControls" activa (por defecto no).
// Ajustes solo en la home, salvo que "settingsEverywhere" este activa (por defecto no). El host admite hasta cuatro.
internal fun mapStrip(onHome: Boolean, onWatch: Boolean = false, navControls: Boolean = false, settingsEverywhere: Boolean = false) =
    listOfNotNull(
        "previous".takeIf { onWatch && navControls },
        "next".takeIf { onWatch && navControls },
        "settings".takeIf { onHome || settingsEverywhere },
    )

@Suppress("UNUSED_PARAMETER")
internal fun stripsPinned(onWatch: Boolean, playing: Boolean, carApi: Int) = carApi >= 4

internal fun stripsShown(w: Int, h: Int, area: List<Int>?, stable: List<Int>?, widest: List<Int>?): Boolean {
    if (area == null || stable == null || widest == null || webViewBounds(w, h, area) != listOf(0, 0, w, h)) return false
    val (l, t, r, b) = area
    val (sl, st, sr, sb) = stable
    return l >= sl && t >= st && r <= sr && b <= sb && span(area) < span(widest)
}

internal fun widerArea(widest: List<Int>?, area: List<Int>?) =
    if (area == null || widest != null && span(widest) >= span(area)) widest else area

private fun span(a: List<Int>) = (a[2] - a[0]).toLong() * (a[3] - a[1])

internal fun stripsUp(byArea: Boolean, pinned: Boolean, areaEverUp: Boolean, fills: Boolean) =
    byArea || pinned && !areaEverUp && fills

internal fun stripsJs(shown: Boolean) = "document.documentElement.classList.toggle('yta-strips',$shown)"

internal fun previousJs(hasPrevious: Boolean) = if (hasPrevious) JS_PREVIOUS else JS_RESTART

internal fun endCountdownDue(ended: Boolean, autonav: Boolean?, endedForMs: Long) =
    ended && (autonav == false || endedForMs >= 10_000)

internal const val GESTURE_HINT_SESSIONS = 3

internal fun isTiktokUrl(url: String) =
    runCatching { java.net.URI(url).host.orEmpty().let { it == "tiktok.com" || it.endsWith(".tiktok.com") } }.getOrDefault(false)

internal fun parseCaptchaPoint(json: String?, density: Float, left: Int, top: Int): List<Float>? {
    val parts = json?.trim()?.removeSurrounding("[", "]")?.split(',')?.mapNotNull { it.trim().toFloatOrNull() }
    if (json == null || !json.trim().startsWith("[") || parts == null || parts.size != 2) return null
    return listOf(parts[0] * density + left, parts[1] * density + top)
}

// Sitios con el arrastre de siempre (webView.scrollBy sobre el documento). Es la unica lista a tocar: cualquier sitio que NO este aqui
// (incluidos los que se agreguen a la home de ahora en mas) usa jsInnerScroll, que mueve la ventana si el documento tiene scroll y, si no,
// el contenedor desplazable mas grande (apps web como Plex o Stremio).
internal val DOCUMENT_SCROLL_HOSTS = listOf(
    "youtube.com", "netflix.com", "disneyplus.com", "disney.com", "primevideo.com", "amazon.com", "hbomax.com", "max.com",
    "paramountplus.com", "directvgo.com", "apple.com", "tiktok.com", "instagram.com", "facebook.com", "twitch.tv",
    "pluto.tv", "redbull.tv", "redbull.com", "shaka-player-demo.appspot.com", "shaka-project.github.io", "appassets.androidplatform.net",
)

internal fun isInnerScrollUrl(url: String) =
    runCatching {
        val u = java.net.URI(url)
        val h = u.host.orEmpty()
        (u.scheme == "https" || u.scheme == "http") && h.isNotEmpty() && DOCUMENT_SCROLL_HOSTS.none { h == it || h.endsWith(".$it") }
    }.getOrDefault(false)

// Red Bull TV: su barra de progreso no responde a toques simulados, asi que alli se salta con currentTime (ver PlayerScreen).
internal fun isRedbullUrl(url: String) =
    runCatching { java.net.URI(url).host.orEmpty().let { it == "redbull.tv" || it.endsWith(".redbull.tv") || it == "redbull.com" || it.endsWith(".redbull.com") } }.getOrDefault(false)

internal fun isYoutubeUrl(url: String) =
    runCatching { java.net.URI(url).host.orEmpty().let { it == "youtube.com" || it.endsWith(".youtube.com") } }.getOrDefault(false)

internal fun prefWithAutoplay(pref: String?, on: Boolean): String {
    val parts = pref.orEmpty().split('&').filter { it.isNotEmpty() }
    val f5 = parts.firstOrNull { it.startsWith("f5=") }?.substring(3)?.toLongOrNull(16) ?: 0x20000L
    val next = if (on) f5 and 0x10000L.inv() else f5 or 0x10000L
    return (parts.filterNot { it.startsWith("f5=") } + "f5=${next.toString(16)}").joinToString("&")
}

@Suppress("UNUSED_PARAMETER")
internal fun autonavState(reported: Int, setting: Boolean) = setting
