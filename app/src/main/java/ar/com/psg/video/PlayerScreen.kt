package ar.com.psg.video

import android.app.Presentation
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.car.app.AppManager
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarIcon
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.net.URL
import kotlin.concurrent.thread

internal const val HOME_URL = "https://appassets.androidplatform.net/assets/home.html"

internal val DRM_HOSTS = listOf(
    "youtube.com", "netflix.com", "disneyplus.com", "disney.com", "primevideo.com", "amazon.com",
    "hbomax.com", "max.com", "paramountplus.com", "directvgo.com", "apple.com", "flow.com.ar",
    "shaka-player-demo.appspot.com", "shaka-project.github.io", // Mosaico "DRM Test" (solo modo desarrollador): sin esto la demo ve widevine=null.
    "appassets.androidplatform.net", // assets propios de la app (drm_diag.html, mosaico "DRM Diag"): sin esto la pagina ve widevine=null.
)

internal fun grantProtectedMedia(request: android.webkit.PermissionRequest) {
    val host = request.origin.host.orEmpty()
    val ok = DRM_HOSTS.any { host == it || host.endsWith(".$it") }
    val wanted = request.resources.filter { it == android.webkit.PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID }
    android.util.Log.d("AAVODdrm", "onPermissionRequest origin=${request.origin} resources=${request.resources.toList()} hostOk=$ok wanted=${wanted.size}")
    if (ok && wanted.isNotEmpty()) request.grant(wanted.toTypedArray()) else request.deny()
}

internal fun desktopUa(defaultUa: String?): String {
    val version = Regex("Chrome/(\\d+(?:\\.\\d+){3})").find(defaultUa.orEmpty())?.groupValues?.get(1) ?: "124.0.0.0"
    return "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$version Safari/537.36"
}

internal fun mobileUa(defaultUa: String?): String {
    val version = Regex("Chrome/(\\d+(?:\\.\\d+){3})").find(defaultUa.orEmpty())?.groupValues?.get(1) ?: "124.0.0.0"
    return "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$version Mobile Safari/537.36"
}

// Destino de "atras" cuando no hay historial: la pagina inicial del sitio actual; si ya esta ahi (o no es una URL web), la home de la app.
internal fun backFallbackUrl(url: String): String = runCatching {
    val u = java.net.URI(url)
    val web = u.scheme == "https" || u.scheme == "http"
    if (web && !u.authority.isNullOrEmpty() && !url.startsWith(HOME_URL) && (u.path.orEmpty().length > 1 || u.query != null)) {
        "${u.scheme}://${u.authority}/"
    } else HOME_URL
}.getOrDefault(HOME_URL)

internal fun isPlutoUrl(url: String) =
    runCatching { java.net.URI(url).host.orEmpty().let { it == "pluto.tv" || it.endsWith(".pluto.tv") } }.getOrDefault(false)

// URL con la que arranca la pantalla del auto: la pendiente manda; si no, la de memoria; si no (proceso reiniciado) la guardada
// cuando "resumeOnReconnect" esta activo; si no, la home.
internal fun startUrl(current: String, pending: String?, resume: Boolean, saved: String?): String =
    pending ?: current.ifEmpty { if (resume) saved?.takeIf { it.startsWith("https://") }.orEmpty() else "" }.ifEmpty { HOME_URL }

// El aviso de seguridad del auto solo se muestra al arrancar en la home.
internal fun noticeDue(url: String) = url.startsWith(HOME_URL)

// PRUEBA (2026-12-17, pedida por el usuario): en el auto youtube.com usa el UA movil propio del WebView; el resto, desktopUa.
// isYoutubeUrl vive en ScreenRules.kt.
internal fun userAgentFor(url: String, defaultUa: String?) =
    if (isYoutubeUrl(url)) defaultUa.orEmpty() else desktopUa(defaultUa)

internal fun applyDesktopHints(settings: android.webkit.WebSettings) {
    if (!WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) return
    val full = Regex("Chrome/(\\d+(?:\\.\\d+){3})").find(settings.userAgentString.orEmpty())?.groupValues?.get(1) ?: "124.0.0.0"
    val major = full.substringBefore('.')
    fun brand(name: String, v: String, f: String) =
        androidx.webkit.UserAgentMetadata.BrandVersion.Builder().setBrand(name).setMajorVersion(v).setFullVersion(f).build()
    val meta = androidx.webkit.UserAgentMetadata.Builder()
        .setBrandVersionList(listOf(brand("Chromium", major, full), brand("Google Chrome", major, full), brand("Not_A Brand", "24", "24.0.0.0")))
        .setPlatform("Linux")
        .setPlatformVersion("6.5.0")
        .setMobile(false)
        .setModel("")
        .setArchitecture("x86")
        .setBitness(64)
        .build()
    androidx.webkit.WebSettingsCompat.setUserAgentMetadata(settings, meta)
}

class PlayerScreen(ctx: CarContext) : Screen(ctx), SurfaceCallback {
    private var baseUa: String? = null

    private fun load(url: String) {
        val wv = webView ?: return
        wv.settings.userAgentString = userAgentFor(url, baseUa)
        wv.loadUrl(url)
    }

    private var display: VirtualDisplay? = null
    private var displaySize: List<Int>? = null
    private var presentation: Presentation? = null
    private var webView: WebView? = null
    private var root: FrameLayout? = null
    private var area: List<Int>? = null
    private var stable: List<Int>? = null
    private var widest: List<Int>? = null
    private var areaEverUp = false
    private var confirmAt = 0L
    private var client: OfflineRetry? = null
    private var exitFullscreen: WebChromeClient.CustomViewCallback? = null
    private var playing = false
    private var lastTimeAt = -10_000L
    private var endedAt = 0L
    private var hasPrevious = false
    private var hasNext = false
    private var neighborsOf: String? = null
    private var autonav: Boolean? = null
    private var nextSent = false
    private var end: EndPanel? = null
    private var endCounting = false
    private val goHome = Runnable {
        stopEnd()
        pageUrl = HOME_URL
        load(pageUrl)
    }
    // Pantalla completa: se recuerda en prefs ("wasFullscreen") y se restaura al empezar a reproducir tras reanudar. tearingDown evita
    // borrar el recuerdo cuando el cierre de la pantalla completa lo provoca el apagado del auto (teardown) y no el usuario.
    private var restoreFs = false
    private var tearingDown = false
    private var hintShown = false
    private var hint: GestureHint? = null
    private var toggleShown = false
    private var positionMs = PlaybackState.PLAYBACK_POSITION_UNKNOWN
    private var durationMs = 0L
    private var rate = 1f
    private var published = 0L
    private var meta: MediaMetadata? = null
    private var metaKey = ""
    private var cover: AudioCover? = null
    private var skip: SkipBubble? = null
    private var dragSeeking: Boolean? = null
    private var dragChips = false
    private var dragId: String? = null
    private var dragStartMs = 0L
    private var dragFingerX = 0f
    private var dragSumX = 0f
    private var dragSumY = 0f
    private var dragLastDy = 0f
    private val dragTimes = ArrayList<Long>()
    private val dragDys = ArrayList<Float>()
    private var dragTargetMs = 0L
    private val endDrag = Runnable {
        if (dragSeeking == true) {
            android.util.Log.d("AAVideoDrag", "end native=$nativeDown targetMs=$dragTargetMs")
            if (nativeDown) endNative()
        }
        if (captchaMode) {
            if (captchaPoint != null) captchaTouch(MotionEvent.ACTION_UP)
            captchaMode = false
            captchaPoint = null
        }
        dragSeeking = null
        dragSumX = 0f
        dragSumY = 0f
        dragLastDy = 0f
        dragTimes.clear()
        dragDys.clear()
    }
    private val lift = Runnable {
        val v = dragVelocity(dragTimes, dragDys)
        dragTimes.clear()
        dragDys.clear()
        if (kotlin.math.abs(v) < LIFT_MIN_SPEED) return@Runnable
        startFling(pageFlingY(dragSeeking, dragChips, dragSumX, dragSumY, dragLastDy, v))
    }
    private val ui = android.os.Handler(android.os.Looper.getMainLooper())
    private val fling = android.widget.OverScroller(ctx, android.view.animation.DecelerateInterpolator())
    private var flingSeq = 0
    private val flingProbe = android.widget.Scroller(ctx)
    private val flingStep = object : Runnable {
        override fun run() {
            val wv = webView ?: return
            val y = fling.currY
            if (!fling.computeScrollOffset()) return
            val dy = fling.currY - y
            if (dy != 0 && !wv.canScrollVertically(dy)) return fling.forceFinished(true)
            wv.scrollBy(0, dy)
            wv.postOnAnimation(this)
        }
    }
    private var nav: NavCard? = null
    private val navChanged = { showNav() }
    private val navPref = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            "navOverlay" -> showNav()
            "navControls", "settingsEverywhere", "showPlayPause" -> invalidate()
            "textZoom" -> webView?.settings?.textZoom = choice(carContext, TEXT_ZOOM).toInt()
            "audioWhileMoving", "locationGrantedAt" -> {
                listenSpeed()
                updateCover()
            }
            "quality" -> applyPlayback()
            "autoplay" -> applyAutoplay()
        }
    }
    private val speed = SpeedWatch(ctx) { updateCover() }

    private val wheelTick = Runnable { wheel.tick() }
    private val wheel: WheelKeys = WheelKeys({ ui.postDelayed(wheelTick, it) }, { ui.removeCallbacks(wheelTick) }) {
        when (it) {
            Wheel.NEXT -> { android.util.Log.d("AAVODwheel", "NEXT webView=${webView != null} url=${pageUrl.take(60)}"); stepNext() }
            Wheel.PREVIOUS -> { android.util.Log.d("AAVODwheel", "PREVIOUS webView=${webView != null} url=${pageUrl.take(60)}"); stepPrevious() }
            Wheel.FORWARD -> js(jsSeekBy(10))
            Wheel.BACK -> js(jsSeekBy(-10))
        }
    }

    private val session = mediaSession(ctx).apply {
        setCallback(object : MediaSession.Callback() {
            override fun onMediaButtonEvent(i: Intent): Boolean {
                android.util.Log.d(MEDIA_TAG, "CAR onMediaButtonEvent ${mediaKeySummary(i)} webView=${webView != null} playing=$playing")
                @Suppress("DEPRECATION")
                val k = i.getParcelableExtra<android.view.KeyEvent>(Intent.EXTRA_KEY_EVENT) ?: return super.onMediaButtonEvent(i)
                val down = k.action == android.view.KeyEvent.ACTION_DOWN
                val long = k.flags and android.view.KeyEvent.FLAG_LONG_PRESS != 0
                return wheel.key(down, k.keyCode, k.repeatCount, long) || super.onMediaButtonEvent(i)
            }
            override fun onPlay() {
                android.util.Log.d(MEDIA_TAG, "CAR onPlay webView=${webView != null} url=${pageUrl.take(60)}")
                if (!openHomeTile()) js(mediaJs("play", JS_PLAY))
            }
            override fun onPause() {
                android.util.Log.d(MEDIA_TAG, "CAR onPause webView=${webView != null} url=${pageUrl.take(60)}")
                if (!openHomeTile()) js(mediaJs("pause", JS_PAUSE))
            }
            // Sitio elegido en el navegador de medios de AA (ver MEDIA_SITES): se abre en la pantalla del auto.
            override fun onPlayFromMediaId(mediaId: String?, extras: Bundle?) {
                android.util.Log.d(MEDIA_TAG, "CAR onPlayFromMediaId id=$mediaId webView=${webView != null} url=${pageUrl.take(60)}")
                mediaSiteUrl(mediaId)?.let(::open)
            }
            // Declarado como en yt-auto (PLAY_FROM_SEARCH): por voz solo se reanuda la reproduccion, no se busca contenido.
            override fun onPlayFromSearch(query: String?, extras: Bundle?) {
                android.util.Log.d(MEDIA_TAG, "CAR onPlayFromSearch query=$query")
                if (!openHomeTile()) js(mediaJs("play", JS_PLAY))
            }
            override fun onSkipToNext() { android.util.Log.d("AAVODwheel", "onSkipToNext"); stepNext() }
            override fun onSkipToPrevious() { android.util.Log.d("AAVODwheel", "onSkipToPrevious"); stepPrevious() }
            override fun onSeekTo(pos: Long) { js(jsSeekTo(pos / 1000.0)) }
            override fun onCustomAction(action: String, extras: Bundle?) {
                when (action) {
                    REWIND -> js(jsSeekBy(-10))
                    FORWARD -> js(jsSeekBy(10))
                }
            }
        })
    }

    init {
        carLink = this
        stopRadio(ctx) // si la radio sonaba sin pantalla, radio.html retoma ahora con la pantalla del auto
        cancelOpenCar(ctx) // la pantalla ya esta abierta: el aviso de "abrir la app" sobra
        android.util.Log.d(MEDIA_TAG, "PlayerScreen init pid=${android.os.Process.myPid()} sessionActive=${session.isActive}")
        ctx.getCarService(AppManager::class.java).setSurfaceCallback(this)
        restoreFs = pendingUrl == null && flag(ctx, "resumeOnReconnect") && prefs(ctx).getBoolean("wasFullscreen", false)
        pageUrl = startUrl(pageUrl, pendingUrl, flag(ctx, "resumeOnReconnect"), prefs(ctx).getString("lastUrl", null))
        pendingUrl = null
        if (pageUrl.startsWith(HOME_URL)) restoreFs = false
        setPlaying(false)
        listenSpeed()
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                android.util.Log.d(MEDIA_TAG, "PlayerScreen onDestroy playing=$playing sessionActive=${session.isActive}")
                // Antes de destruir el WebView: su "pause" de cierre no debe pisar el estado de la radio (ver saveRadio).
                if (carLink === this@PlayerScreen) carLink = null
                stopSpeed()
                teardown()
                session.setCallback(idleCallback)
                session.setPlaybackState(playbackState(radioToResume(carContext) != null))
            }
        })
    }

    val hasPlayer get() = webView != null

    private fun listenSpeed() {
        if (!flag(carContext, "audioWhileMoving")) return stopSpeed()
        speed.start()
    }

    private fun stopSpeed() {
        speed.stop()
        updateCover()
    }

    private fun updateCover() {
        val on = speed.moving && flag(carContext, "audioWhileMoving")
        cover?.update(on, meta?.getString(MediaMetadata.METADATA_KEY_TITLE).orEmpty(), meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART))
        placeEnd()
    }

    private fun open(url: String) {
        if (!lifecycle.currentState.isAtLeast(Lifecycle.State.CREATED)) return waitForCar(url)
        stopEnd()
        pageUrl = url
        val wv = webView
        if (wv != null) load(url) else sharedSession?.setPlaybackState(waitingForCar())
    }

    fun reload() { webView?.reload() }

    fun applyPlayback() {
        js(JS_APPLY_QUALITY)
    }

    private fun js(code: String) { webView?.evaluateJavascript(code, null) }

    // Siguiente/anterior del volante. En YouTube (vista movil, sin botones de lista) "siguiente" no hace nada y "anterior" hace
    // lo mismo que el boton fijo de atras de la pantalla. En los demas sitios se mantiene el comportamiento de siempre.
    private fun onIptv() = pageUrl.contains("/assets/iptv.html")

    // Radio (assets/radio.html) reproduce con un Audio, no con <video>: sus comandos van por __lsMedia(cmd) en la pagina.
    private fun onRadio() = pageUrl.contains("/assets/radio.html")

    private fun mediaJs(cmd: String, fallback: String) = if (onRadio()) "typeof __lsMedia==='function'&&__lsMedia('$cmd')" else fallback

    // En la pantalla IPTV, atras cierra primero el video o el selector (iptvBack); si no habia nada abierto, navega normal.
    private fun goBackOrIptv() {
        val wv = webView ?: return
        if (onRadio()) return wv.evaluateJavascript("(typeof __lsBack==='function')&&__lsBack()") { if (it != "true") back() }
        if (!onIptv()) return back()
        wv.evaluateJavascript("(typeof iptvBack==='function')&&iptvBack()") { if (it != "true") back() }
    }

    // Atras del WebView; sin historial (p. ej. el auto se apago y volvio a arrancar en la misma pagina) va a la pagina inicial del sitio.
    private fun back() {
        val wv = webView ?: return
        if (wv.canGoBack()) return wv.goBack()
        pageUrl = backFallbackUrl(pageUrl)
        load(pageUrl)
    }

    private fun stepNext() {
        if (onRadio()) return js(mediaJs("next", ""))
        if (onIptv()) return js("typeof iptvStep==='function'&&iptvStep(1)")
        js(JS_NEXT)
    }

    private fun stepPrevious() {
        if (onRadio()) return js(mediaJs("prev", ""))
        if (onIptv()) return js("typeof iptvStep==='function'&&iptvStep(-1)")
        if (!isYoutubeUrl(pageUrl)) return js(previousJs(hasPrevious))
        // YouTube: el script prueba el video anterior de la lista (MediaSession, boton o API del reproductor) y, si no hay, vuelve atras.
        stopEnd()
        js(JS_RESTART)
    }

    // En la home de la app, "play" del volante abre el mosaico marcado con siguiente/anterior. Devuelve true si estamos en la home.
    private fun openHomeTile(): Boolean {
        if (!pageUrl.startsWith(HOME_URL)) return false
        android.util.Log.d("AAVODwheel", "PLAY en la home")
        js(JS_HOME_OPEN)
        return true
    }

    // Restaura la pantalla completa: un toque real (gesto de usuario) en el centro y enseguida requestFullscreen() sobre el video.
    private fun enterFullscreen() {
        val (w, h) = displaySize ?: return
        val (l, t, r, b) = webViewBounds(w, h, area)
        android.util.Log.d("AAVODfs", "restore tap ${(l + r) / 2},${(t + b) / 2} url=${pageUrl.take(60)}")
        tap(((l + r) / 2).toFloat(), ((t + b) / 2).toFloat())
        ui.postDelayed({ js(JS_FULLSCREEN) }, 150)
    }

    private fun setPlaying(p: Boolean) {
        // EXPERIMENTO: la pausa que provoca el apagado del auto (sin superficie) no se publica en la sesion de medios. Hipotesis: Android Auto
        // reanuda con "play" la app que figuraba sonando al desconectar (Spotify lo recibe, nosotros no).
        if (!p && playing && onRadio() && display?.surface == null) {
            android.util.Log.d(MEDIA_TAG, "setPlaying false ignorado: pausa del apagado en la radio, la sesion sigue en reproduccion")
            return
        }
        val visible = display?.surface != null && cover?.shown != true && screenManager.top === this
        if (p) stopEnd()
        if (p && restoreFs && display?.surface != null) {
            restoreFs = false
            ui.postDelayed({ if (webView != null && exitFullscreen == null) enterFullscreen() }, 1500)
        }
        if (p && takeGestureHint(prefs(carContext), onWatch, visible, hintShown)) {
            hintShown = true
            hint?.show()
        }
        android.util.Log.d(MEDIA_TAG, "setPlaying $playing -> $p onWatch=$onWatch url=${pageUrl.take(60)} sessionActive=${session.isActive}")
        playing = p
        published = SystemClock.elapsedRealtime()
        session.setPlaybackState(playbackState(p, positionMs, rate))
        invalidate()
        dropVideoIfGone()
    }

    private fun setNeighbors(prev: Boolean, next: Boolean) {
        if (prev == hasPrevious && next == hasNext) return
        hasPrevious = prev
        hasNext = next
        invalidate()
    }

    private fun applyAutoplay() {
        val cm = CookieManager.getInstance()
        val pref = cm.getCookie("https://m.youtube.com").orEmpty().split("; ").firstOrNull { it.startsWith("PREF=") }?.substring(5)
        cm.setCookie(
            "https://m.youtube.com",
            "PREF=${prefWithAutoplay(pref, flag(carContext, "autoplay"))}; Domain=.youtube.com; Path=/; Max-Age=63072000; Secure",
        )
    }

    private fun setEnded(e: Boolean, an: Int, video: String) {
        autonav = autonavState(an, flag(carContext, "autoplay"))
        endedAt = if (!e) 0L else endedAt.takeIf { it > 0 } ?: SystemClock.uptimeMillis()
        val due = endCountdownDue(e, autonav, SystemClock.uptimeMillis() - endedAt)
        val seen = screenManager.top === this && display?.surface != null
        if (!e || !seen) stopEnd() else if (due && !endCounting) startEnd()
    }

    private fun startEnd() {
        val panel = end ?: return
        endCounting = true
        panel.setText(carContext.getString(R.string.going_home, carContext.getString(R.string.home_home)))
        placeEnd()
        panel.show()
        ui.removeCallbacks(goHome)
        ui.postDelayed(goHome, 5000)
    }

    private fun stopEnd() {
        if (!endCounting) return
        endCounting = false
        ui.removeCallbacks(goHome)
        end?.hide()
        placeEnd()
    }

    private fun placeEnd() {
        val overCover = endCounting && cover?.shown == true
        cover?.hideArt(overCover)
        end?.place(overCover)
    }

    private fun dropVideoIfGone() {
        if (onRadio()) return
        if (metaKey.isEmpty() || playing || onWatch) return
        meta = null
        metaKey = ""
        durationMs = 0L
        positionMs = PlaybackState.PLAYBACK_POSITION_UNKNOWN
        session.setMetadata(null)
        session.setPlaybackState(playbackState(false))
        updateCover()
    }

    private fun setTime(id: String, seconds: Int, duration: Int, playbackRate: Float) {
        val wasWatching = onWatch
        lastTimeAt = SystemClock.uptimeMillis()
        if (!wasWatching) invalidate()
        val now = SystemClock.elapsedRealtime()
        val expected = positionMs + if (playing) ((now - published) * rate).toLong() else 0L
        positionMs = seconds * 1000L
        if (playbackRate != rate || kotlin.math.abs(positionMs - expected) > 1500) {
            rate = playbackRate
            published = now
            session.setPlaybackState(playbackState(playing, positionMs, rate))
        } else {
            positionMs = expected
        }
        val ms = duration * 1000L
        if (ms > 0 && ms != durationMs) {
            durationMs = ms
            meta?.let { session.setMetadata(MediaMetadata.Builder(it).putLong(MediaMetadata.METADATA_KEY_DURATION, ms).build()) }
        }
    }

    private fun setMeta(title: String, artist: String, art: String) {
        val key = "$title|$artist|$art"
        if (key == metaKey) return
        metaKey = key
        durationMs = 0L
        fun publish(bmp: Bitmap?) {
            if (metaKey != key || !lifecycle.currentState.isAtLeast(Lifecycle.State.CREATED)) return
            meta = MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
                .apply { bmp?.let { putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, it) } }
                .apply { if (durationMs > 0) putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs) }
                .build()
            session.setMetadata(meta)
            updateCover()
        }
        publish(null)
        if (!art.startsWith("https://")) return
        thread {
            val bmp = runCatching {
                val full = URL(art).openStream().use(BitmapFactory::decodeStream)
                val (w, h) = artSize(full.width, full.height)
                if (w != full.width || h != full.height) Bitmap.createScaledBitmap(full, w, h, true) else full
            }.getOrNull()
            carContext.mainExecutor.execute { publish(bmp) }
        }
    }

    private fun icon(id: Int) = CarIcon.Builder(IconCompat.createWithResource(carContext, id)).build()

    private fun goTo(url: String) {
        pageUrl = url
        load(url)
        screenManager.popToRoot()
    }

    private var stripWatch = false

    private fun mapAction(key: String): Action = when (key) {
        "previous" -> Action.Builder().setIcon(icon(R.drawable.ic_skip_previous)).setOnClickListener { stepPrevious() }.build()
        "next" -> Action.Builder().setIcon(icon(R.drawable.ic_skip_next)).setOnClickListener { stepNext() }.build()
        else -> Action.Builder()
            .setIcon(icon(R.drawable.ic_settings))
            .setOnClickListener {
                stopEnd()
                screenManager.push(SettingsScreen(carContext, onGo = ::goTo) {
                    webView?.settings?.textZoom = choice(carContext, TEXT_ZOOM).toInt()
                    applyPlayback()
                    listenSpeed()
                    updateCover()
                    showNav()
                    invalidate()
                })
            }
            .build()
    }

    // Crea el boton de una barra de Android Auto a partir de su clave ("back", "home", "toggle" o "settings").
    private fun stripAction(key: String): Action = when (key) {
        "back" -> Action.Builder().setIcon(icon(R.drawable.ic_arrow_back)).setOnClickListener {
            stopEnd()
            exitFullscreen?.onCustomViewHidden() ?: goBackOrIptv()
        }.build()
        "home" -> Action.Builder().setIcon(icon(R.drawable.ic_home)).setOnClickListener {
            // Siempre a home.html, este donde este el usuario (video en pantalla completa incluido).
            stopEnd()
            exitFullscreen?.onCustomViewHidden()
            webView?.stopLoading()
            pageUrl = HOME_URL
            load(pageUrl)
        }.build()
        "toggle" -> Action.Builder()
            .setIcon(icon(if (playing) R.drawable.ic_pause else R.drawable.ic_play_arrow))
            .setOnClickListener { js(mediaJs("toggle", JS_TOGGLE)) }
            .build()
        else -> mapAction(key)
    }

    private var pin = false

    private fun ActionStrip.Builder.add(a: Action) =
        addAction(if (pin) Action.Builder(a).setFlags(Action.FLAG_IS_PERSISTENT).build() else a)

    private var noticeShown = false

    override fun onGetTemplate(): androidx.car.app.model.Template {
        if (!noticeShown) {
            noticeShown = true
            if (noticeDue(pageUrl))
                ui.post { if (lifecycle.currentState.isAtLeast(Lifecycle.State.CREATED)) screenManager.push(CarNoticeScreen(carContext)) }
        }
        val pinned = stripsPinned(onWatch, playing, carContext.carAppApiLevel)
        if (pinned != pin) { pin = pinned; fitToArea() }
        toggleShown = playing || onWatch || onRadio()
        stripWatch = onWatch
        val actionKeys = listOfNotNull("back", "home", "toggle".takeIf { toggleShown && flag(carContext, "showPlayPause") })
        val mapKeys = mapStrip(pageUrl.startsWith(HOME_URL), onWatch, flag(carContext, "navControls"), flag(carContext, "settingsEverywhere"))
        return NavigationTemplate.Builder()
            .setActionStrip(ActionStrip.Builder().apply { for (key in actionKeys) add(stripAction(key)) }.build())
            .apply {
                if (mapKeys.isNotEmpty()) setMapActionStrip(ActionStrip.Builder().apply { for (key in mapKeys) add(stripAction(key)) }.build())
            }
            .build()
    }

    override fun onSurfaceAvailable(container: SurfaceContainer) {
        val surface = container.surface ?: return
        val size = listOf(container.width, container.height, container.dpi)
        if (display != null && size == displaySize) {
            display?.surface = surface
            return
        }
        teardown()
        val dm = carContext.getSystemService(DisplayManager::class.java)
        val vd = dm.createVirtualDisplay("youtube", container.width, container.height, container.dpi, surface, 0)
        display = vd
        displaySize = size
        presentation = Presentation(carContext, vd.display, android.R.style.Theme_DeviceDefault_NoActionBar).apply {
            val frame = FrameLayout(context)
            val offline = offlineView(context, car = true)
            val wv = WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.mediaPlaybackRequiresUserGesture = false
                settings.textZoom = choice(carContext, TEXT_ZOOM).toInt()
                baseUa = settings.userAgentString
                settings.userAgentString = userAgentFor(pageUrl, baseUa)
                // TODO: Netflix. Estas lineas (client hints de escritorio y sin X-Requested-With) se probaron en el telefono y NO
                //  cambiaron nada: ni el error M7121-1957-205064 ni el cierre de sesion. Se dejan comentadas por si se retoma la prueba.
                //  Lo verificado: en /browse la pagina intenta reproducir sola, el DRM del WebView falla (ERROR_DRM_RESOURCE_BUSY)
                //  y Netflix cierra la sesion (ver el bloqueo en Offline.kt; si se quita, se cierra la sesion). El telefono ES Widevine
                //  L1 (MediaDrm) y el nivel de robustez del WebView NO explica el fallo. En AA todavia no se probo Netflix.
                //  Bloquear solo fuera de /watch/ ya se probo (sigue M7702-1003). Pendientes: otro telefono y Android Auto.
                //  Resumen vigente: docs/NETFLIX-DRM.md
                // applyDesktopHints(settings)
                // if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
                //     androidx.webkit.WebSettingsCompat.setRequestedWithHeaderOriginAllowList(settings, emptySet())
                // }
                addJavascriptInterface(object {
                    @JavascriptInterface
                    fun playing(p: Boolean) = carContext.mainExecutor.execute { setPlaying(p) }

                    @JavascriptInterface
                    fun quality() = choice(carContext, QUALITY)

                    @JavascriptInterface
                    fun saveQuality(q: String) = setChoice(carContext, QUALITY, q)

                    @JavascriptInterface
                    fun time(id: String, t: Int, dur: Int, rate: Float) = carContext.mainExecutor.execute { setTime(id, t, dur, rate) }

                    @JavascriptInterface
                    fun flag(key: String) = flag(carContext, key)

                    @JavascriptInterface
                    fun neighbors(prev: Boolean, next: Boolean) = carContext.mainExecutor.execute { setNeighbors(prev, next) }

                    @JavascriptInterface
                    fun ended(e: Boolean, autonav: Int, video: String) = carContext.mainExecutor.execute { setEnded(e, autonav, video) }

                    @JavascriptInterface
                    fun meta(title: String, artist: String, art: String) =
                        carContext.mainExecutor.execute { setMeta(title, artist, art) }

                    @JavascriptInterface
                    fun captcha(up: Boolean) { captchaUp = up }

                    // radio.html: ultima emisora y si suena, para reanudarla sin pantalla (ver Radio.kt)
                    @JavascriptInterface
                    fun radio(url: String, name: String, info: String, playing: Boolean) = carContext.mainExecutor.execute {
                        // Sin superficie (el auto se apago) la pausa no es del usuario: la genera el propio apagado antes de onDestroy.
                        if (playing || this@PlayerScreen.display?.surface != null) saveRadio(carContext, url, name, info, playing)
                        else android.util.Log.d(RADIO_TAG, "pausa sin pantalla ignorada (no se guarda como pausa del usuario)")
                    }
                }, "yta")
                addJavascriptInterface(IptvBridge(carContext), "iptv")
                webViewClient = object : OfflineRetry(carContext, offline) {
                    override fun onLoaded(view: WebView) {
                        logCookies("car", view.url)
                        view.evaluateJavascript(PAGE_JS, null)
                        fitToArea()
                    }

                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        val target = request.url.toString()
                        if (request.isForMainFrame && view.settings.userAgentString != userAgentFor(target, baseUa)) {
                            load(target)
                            return true
                        }
                        if (!request.isForMainFrame || !isCarSignIn(request.url.toString())) return super.shouldOverrideUrlLoading(view, request)
                        if (screenManager.top !is SignInScreen) screenManager.push(SignInScreen(carContext))
                        return true
                    }

                    override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                        super.doUpdateVisitedHistory(view, url, isReload)
                        url ?: return
                        val ua = userAgentFor(url, baseUa)
                        if (view.settings.userAgentString != ua) {
                            view.settings.userAgentString = ua
                            view.reload()
                        }
                        pageUrl = url
                        if (url.startsWith("https://")) prefs(carContext).edit().putString("lastUrl", url).apply()
                        invalidate()
                        dropVideoIfGone()
                    }
                }
                client = webViewClient as OfflineRetry
                webChromeClient = object : WebChromeClient() {
                    private var custom: View? = null

                    override fun onPermissionRequest(request: android.webkit.PermissionRequest) = grantProtectedMedia(request)

                    // Reenvia a logcat los console.log "AAVOD ..." de las paginas: en la build firmada (no debuggable) la consola no sale sola.
                    override fun onConsoleMessage(m: android.webkit.ConsoleMessage): Boolean {
                        if (!m.message().contains("AAVOD")) return false
                        android.util.Log.d("AAVODjs", m.message().take(300))
                        return true
                    }

                    override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                        custom = view
                        exitFullscreen = callback
                        prefs(carContext).edit().putBoolean("wasFullscreen", true).apply()
                        android.util.Log.d("AAVODfs", "entered")
                        frame.addView(view, 1)
                        fitToArea()
                    }

                    override fun onHideCustomView() {
                        custom?.let(frame::removeView)
                        custom = null
                        exitFullscreen = null
                        if (!tearingDown) prefs(carContext).edit().putBoolean("wasFullscreen", false).apply()
                        android.util.Log.d("AAVODfs", "left tearingDown=$tearingDown")
                    }
                }
                if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                    val start = carContext.assets.open("page_start.js").bufferedReader().use { it.readText() }
                    WebViewCompat.addDocumentStartJavaScript(
                        this, start, setOf("https://www.youtube.com", "https://m.youtube.com"),
                    )
                }
                loadUrl(pageUrl)
            }
            webView = wv
            root = frame
            frame.addView(wv)
            frame.addView(SkipBubble(context, ui).also { skip = it }.view)
            frame.addView(GestureHint(context, ui).also { hint = it }.view)
            frame.addView(offline)
            frame.addView(AudioCover(context).also { cover = it }.view)
            frame.addView(NavCard(context).also { nav = it }.view)
            frame.addView(EndPanel(context).also { end = it }.view)
            onNavChanged = navChanged
            prefs(carContext).registerOnSharedPreferenceChangeListener(navPref)
            showNav()
            updateCover()
            fitToArea()
            setContentView(frame)
            show()
        }
    }

    override fun onSurfaceDestroyed(container: SurfaceContainer) {
        android.util.Log.d(MEDIA_TAG, "onSurfaceDestroyed playing=$playing background=${flag(carContext, "background")}")
        display?.surface = null
        stopEnd()
        if (!flag(carContext, "background")) js(JS_PAUSE)
    }

    private fun teardown() {
        tearingDown = true
        client?.release()
        client = null
        webView?.destroy()
        presentation?.dismiss()
        display?.release()
        webView = null
        root = null
        cover = null
        skip?.release()
        ui.removeCallbacks(wheelTick)
        ui.removeCallbacks(endDrag)
        ui.removeCallbacks(lift)
        dragSeeking = null
        captchaMode = false
        captchaPoint = null
        nativeDown = false
        hint?.release()
        hint = null
        ui.removeCallbacks(goHome)
        endCounting = false
        end = null
        if (onNavChanged === navChanged) onNavChanged = null
        prefs(carContext).unregisterOnSharedPreferenceChangeListener(navPref)
        nav = null
        stopFling()
        skip = null
        exitFullscreen = null
        presentation = null
        display = null
        displaySize = null
        widest = null
        areaEverUp = false
        tearingDown = false
    }

    override fun onStableAreaChanged(stableArea: android.graphics.Rect) {
        stable = stableArea.run { listOf(left, top, right, bottom) }
        fitToArea()
    }

    override fun onVisibleAreaChanged(visibleArea: android.graphics.Rect) {
        area = visibleArea.run { listOf(left, top, right, bottom) }
        val (w, h) = displaySize ?: return
        widest = widerArea(widest, area)
        fitToArea()
        val now = SystemClock.uptimeMillis()
        if (webViewBounds(w, h, area) != listOf(0, 0, w, h) && now - confirmAt > 2000) {
            confirmAt = now
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                if (lifecycle.currentState.isAtLeast(Lifecycle.State.CREATED)) invalidate()
            }, 500)
        }
    }

    private fun fitToArea() {
        val frame = root ?: return
        val (w, h) = displaySize ?: return
        val byArea = stripsShown(w, h, area, stable, widest)
        areaEverUp = areaEverUp || byArea
        js(stripsJs(stripsUp(byArea, pin, areaEverUp, webViewBounds(w, h, area) == listOf(0, 0, w, h))))
        val (l, t, r, b) = webViewBounds(w, h, area)
        for (i in 0 until frame.childCount) {
            frame.getChildAt(i).layoutParams = FrameLayout.LayoutParams(r - l, b - t).apply {
                leftMargin = l
                topMargin = t
            }
        }
    }

    private fun geometry(then: (Geometry) -> Unit) {
        val wv = webView ?: return
        val (w, h) = displaySize ?: return
        val (l, t) = webViewBounds(w, h, area)
        wv.evaluateJavascript(JS_GEOMETRY) {
            android.util.Log.d("AAVideoDrag", "geometry ${pageUrl.take(60)} -> $it")
            then(parseGeometry(it, wv.resources.displayMetrics.density, l, t))
        }
    }

    private val onWatch get() = SystemClock.uptimeMillis() - lastTimeAt < 1500

    override fun onScale(focusX: Float, focusY: Float, scaleFactor: Float) {
        touched()
        if (scaleFactor != 2f || !onWatch) return
        geometry { g ->
            val skip = doubleTapSkip(onWatch, scaleFactor, focusX, focusY, g.player)
            if (skip == 0) return@geometry
            js(jsSeekBy(skip))
            val (w, h) = displaySize ?: return@geometry
            this.skip?.show(skip, webViewBounds(w, h, area), area) { carContext.getString(R.string.seek_seconds, it) }
        }
    }

    private fun showNav() {
        val card = nav ?: return
        val turn = navToShow(prefs(carContext), navFeed)
        card.show(turn, turn?.let { runCatching { carContext.packageManager.getApplicationIcon(it.app) }.getOrNull() })
    }

    private fun touched() {
        hint?.dismiss()
    }

    override fun onScroll(distanceX: Float, distanceY: Float) {
        touched()
        ui.removeCallbacks(endDrag)
        ui.postDelayed(endDrag, 300)
        if (dragSeeking == null) {
            dragSeeking = dragSeeks(onWatch, durationMs, -distanceX, distanceY)
            android.util.Log.d("AAVideoDrag", "start onWatch=$onWatch durMs=$durationMs dx=$distanceX dy=$distanceY seeks=$dragSeeking ${pageUrl.take(40)}")
            captchaMode = false
            captchaPoint = null
            captchaDx = 0f
            if (isTiktokUrl(pageUrl) && captchaUp && kotlin.math.abs(distanceX) > kotlin.math.abs(distanceY)) {
                captchaMode = true
                dragSeeking = false
                askCaptcha()
            }
            dragChips = dragScrollsChips(onWatch, distanceX, distanceY)
            dragStartMs = positionMs.coerceAtLeast(0)
            dragFingerX = 0f
            stopFling()
            if (dragSeeking == true) geometry { g ->
                if (dragSeeking == true && g.durationMs > 0) {
                    dragStartMs = g.positionMs
                    val bar = g.bar
                    if (bar != null) startNative(bar, g.positionMs, g.durationMs)
                    showDrag()
                }
            }
        }
        if (captchaMode) {
            captchaDx -= distanceX
            if (captchaPoint != null) captchaTouch(MotionEvent.ACTION_MOVE)
            return
        }
        if (dragChips) return js(jsScrollChips((distanceX / (webView?.resources?.displayMetrics?.density ?: 1f)).toInt()))
        if (dragSeeking != true) {
            dragSumX += kotlin.math.abs(distanceX)
            dragSumY += kotlin.math.abs(distanceY)
            dragLastDy = recentDy(dragLastDy, distanceY)
            dragTimes += android.os.SystemClock.uptimeMillis()
            dragDys += distanceY
            if (dragTimes.size > 20) { dragTimes.removeAt(0); dragDys.removeAt(0) }
            ui.removeCallbacks(lift)
            ui.postDelayed(lift, liftDelay(dragTimes))
            if (flinging) stopFling()
            if (isPlutoUrl(pageUrl)) {
                val d = webView?.resources?.displayMetrics?.density ?: 1f
                js(jsPageScroll((distanceX / d).toInt(), (distanceY / d).toInt()))
            } else if (isInnerScrollUrl(pageUrl)) {
                val d = webView?.resources?.displayMetrics?.density ?: 1f
                js(jsInnerScroll((distanceX / d).toInt(), (distanceY / d).toInt()))
            } else {
                webView?.scrollBy(distanceX.toInt(), distanceY.toInt())
            }
            return
        }
        dragFingerX -= distanceX
        showDrag()
    }

    override fun onFling(velocityX: Float, velocityY: Float) {
        ui.removeCallbacks(lift)
        val vy = pageFlingY(dragSeeking, dragChips, dragSumX, dragSumY, dragLastDy, velocityY)
        if (dragSeeking != true) {
            ui.removeCallbacks(endDrag)
            endDrag.run()
        }
        startFling(vy)
    }

    private fun startFling(vy: Int) {
        val wv = webView ?: return
        if (vy == 0) return
        if (!isHomeUrl(pageUrl)) {
            fling.fling(0, 0, 0, vy, 0, 0, -1_000_000, 1_000_000)
            wv.postOnAnimation(flingStep)
            return
        }
        flingProbe.fling(0, 0, 0, vy, 0, 0, -1_000_000, 1_000_000)
        val freePx = flingProbe.finalY
        val ms = flingProbe.duration.coerceAtLeast(250)
        flingProbe.forceFinished(true)
        val seq = ++flingSeq
        flingAsking = true
        wv.postOnAnimation {
            wv.postOnAnimation {
                if (seq != flingSeq || webView !== wv) return@postOnAnimation
                wv.evaluateJavascript(JS_ROWS) { json ->
                    if (seq != flingSeq || webView !== wv) return@evaluateJavascript
                    flingAsking = false
                    val snap = rowSnap(json, freePx, wv.resources.displayMetrics.density)
                    if (snap == null) fling.fling(0, 0, 0, vy, 0, 0, -1_000_000, 1_000_000) else fling.startScroll(0, 0, 0, snap, ms)
                    wv.postOnAnimation(flingStep)
                }
            }
        }
    }

    private var flingAsking = false
    private val flinging get() = flingAsking || !fling.isFinished

    private fun stopFling() {
        flingSeq++
        flingAsking = false
        fling.forceFinished(true)
    }

    private fun showDrag() {
        val (w, h) = displaySize ?: return
        val (l, _, r) = webViewBounds(w, h, area)
        dragTargetMs = dragTargetMs(dragStartMs, dragFingerX, (r - l).toFloat(), durationMs)
        if (nativeDown) moveNative()
    }

    private var nativeDown = false
    private var nativeBar: List<Float> = emptyList()
    private var nativeTime = 0L

    private fun nativeTouch(action: Int, x: Float) {
        val target = root ?: return
        val y = (nativeBar[1] + nativeBar[3]) / 2
        val e = MotionEvent.obtain(nativeTime, SystemClock.uptimeMillis(), action, x, y, 0)
        target.dispatchTouchEvent(e)
        e.recycle()
    }

    private fun nativeX(ms: Long) = nativeBar[0] + (ms.toFloat() / durationMs.coerceAtLeast(1)).coerceIn(0f, 1f) * (nativeBar[2] - nativeBar[0])

    private fun startNative(bar: List<Float>, positionMs: Long, duration: Long) {
        nativeBar = bar
        nativeTime = SystemClock.uptimeMillis()
        nativeDown = true
        nativeTouch(MotionEvent.ACTION_DOWN, bar[0] + (positionMs.toFloat() / duration).coerceIn(0f, 1f) * (bar[2] - bar[0]))
    }

    private fun moveNative() = nativeTouch(MotionEvent.ACTION_MOVE, nativeX(dragTargetMs))

    private fun endNative() {
        nativeTouch(MotionEvent.ACTION_UP, nativeX(dragTargetMs))
        nativeDown = false
    }

    @Volatile
    private var captchaUp = false
    private var captchaMode = false
    private var captchaPoint: List<Float>? = null
    private var captchaDx = 0f
    private var captchaTime = 0L

    private fun captchaTouch(action: Int) {
        val target = root ?: return
        val p = captchaPoint ?: return
        val e = MotionEvent.obtain(captchaTime, SystemClock.uptimeMillis(), action, p[0] + captchaDx, p[1], 0)
        target.dispatchTouchEvent(e)
        e.recycle()
    }

    private fun askCaptcha() {
        val wv = webView ?: return
        val size = displaySize ?: return
        val (l, t) = webViewBounds(size[0], size[1], area)
        val d = wv.resources.displayMetrics.density
        wv.evaluateJavascript(JS_CAPTCHA) { json ->
            if (!captchaMode) return@evaluateJavascript
            val p = parseCaptchaPoint(json, d, l, t)
            if (p == null) {
                captchaMode = false
                return@evaluateJavascript
            }
            captchaPoint = p
            captchaTime = SystemClock.uptimeMillis()
            captchaTouch(MotionEvent.ACTION_DOWN)
            if (captchaDx != 0f) captchaTouch(MotionEvent.ACTION_MOVE)
        }
    }

    override fun onClick(x: Float, y: Float) {
        touched()
        if (flinging) return stopFling()
        if (endCounting) return goHome.run()
        val wv = webView
        val size = displaySize
        if (wv != null && size != null && isPlutoUrl(pageUrl)) {
            val (l, t) = webViewBounds(size[0], size[1], area)
            val d = wv.resources.displayMetrics.density
            wv.evaluateJavascript(jsClickAt(((x - l) / d).toInt(), ((y - t) / d).toInt())) { if (it != "true") tap(x, y) }
            return
        }
        tap(x, y)
    }

    private fun tap(x: Float, y: Float) {
        val target = root ?: return
        val t = SystemClock.uptimeMillis()
        for (action in intArrayOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val e = MotionEvent.obtain(t, t, action, x, y, 0)
            target.dispatchTouchEvent(e)
            e.recycle()
        }
    }
}
