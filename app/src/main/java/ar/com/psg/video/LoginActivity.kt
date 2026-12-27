package ar.com.psg.video

import android.app.Activity
import android.content.Intent
import android.content.SharedPreferences
import android.media.session.MediaController
import android.net.Uri
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.widget.FrameLayout
import java.net.URL
import org.json.JSONObject
import kotlin.concurrent.thread

private const val RELEASES_API = "https://api.github.com/repos/pablosguajardo/AAVOD/releases/latest"

internal fun isNewer(tag: String, current: String): Boolean {
    fun parts(v: String) = v.trim().trimStart('v', 'V').split('.').map { p -> p.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
    val a = parts(tag)
    val b = parts(current)
    for (i in 0 until maxOf(a.size, b.size)) {
        val x = a.getOrElse(i) { 0 }
        val y = b.getOrElse(i) { 0 }
        if (x != y) return x > y
    }
    return false
}

internal fun bannerShown(signedIn: Boolean, closedWhileSignedOut: Boolean) = !signedIn && !closedWhileSignedOut
internal fun takeGestureHint(prefs: SharedPreferences, onWatch: Boolean, visible: Boolean, shownThisSession: Boolean): Boolean {
    if (!onWatch || !visible || shownThisSession) return false
    val shown = prefs.getInt("gestureHints", if (prefs.getBoolean("gestureHintShown", false)) 1 else 0)
    if (shown >= GESTURE_HINT_SESSIONS) return false
    prefs.edit().putInt("gestureHints", shown + 1).apply()
    return true
}

internal fun safetyPending(prefs: SharedPreferences) = !prefs.getBoolean("safetyAccepted", false)
internal fun acceptSafety(prefs: SharedPreferences) = prefs.edit().putBoolean("safetyAccepted", true).apply()

internal fun logCookies(who: String, url: String?) {
    val u = url ?: return
    if (!u.contains("netflix.com")) return
    val pairs = CookieManager.getInstance().getCookie("https://www.netflix.com").orEmpty()
        .split("; ").filter { it.isNotBlank() }
    val names = pairs.map { it.substringBefore('=') }
    val session = pairs.filter { it.startsWith("NetflixId=") || it.startsWith("SecureNetflixId=") }
        .map { "${it.substringBefore('=')}:len=${it.substringAfter('=').length}:h=${it.substringAfter('=').hashCode()}" }
    android.util.Log.d("AAVODcookies", "$who url=${u.take(80)} netflix cookies=${names.size} session=$session $names")
}

// Diagnostico DRM (tag AAVODdrm): nivel Widevine que ve la app via MediaDrm. Ver comentario de Netflix en Offline.kt.
internal fun logDrmInfo() {
    val drm = runCatching { android.media.MediaDrm(java.util.UUID.fromString("edef8ba9-79d6-4ace-a3c8-27dcd51d21ed")) }
        .onFailure { android.util.Log.d("AAVODdrm", "MediaDrm Widevine no disponible: $it") }.getOrNull() ?: return
    val props = listOf("securityLevel", "maxSecurityLevel", "vendor", "version", "description", "hdcpLevel", "maxHdcpLevel",
        "numberOfOpenSessions", "maxNumberOfSessions", "systemId")
    android.util.Log.d("AAVODdrm", "native " + props.joinToString(" ") { p ->
        "$p=" + runCatching { drm.getPropertyString(p) }.getOrDefault("?")
    })
    drm.close()
}

// Diagnostico DRM: que robustez de Widevine acepta el WebView (HW_SECURE_ALL = L1 ... SW_SECURE_CRYPTO = L3). Sale por consola (chromium).
private const val DRM_EME_JS =
    "(async()=>{const r=[];for(const rb of ['HW_SECURE_ALL','HW_SECURE_DECODE','HW_SECURE_CRYPTO','SW_SECURE_DECODE','SW_SECURE_CRYPTO']){" +
        "try{await navigator.requestMediaKeySystemAccess('com.widevine.alpha',[{initDataTypes:['cenc'],videoCapabilities:" +
        "[{contentType:'video/mp4; codecs=\"avc1.42E01E\"',robustness:rb}],audioCapabilities:" +
        "[{contentType:'audio/mp4; codecs=\"mp4a.40.2\"',robustness:'SW_SECURE_CRYPTO'}]}]);r.push(rb+'=OK')}catch(e){r.push(rb+'=NO')}}" +
        "console.log('AAVOD drm eme '+r.join(' '))})()"

internal fun bannerClosed(prefs: SharedPreferences) = prefs.getBoolean("bannerClosed", false)
internal fun closeBanner(prefs: SharedPreferences) = prefs.edit().putBoolean("bannerClosed", true).apply()

internal fun signInChanged(prefs: SharedPreferences, signedIn: Boolean): Boolean {
    val was = prefs.getBoolean("signedIn", signedIn)
    val edit = prefs.edit().putBoolean("signedIn", signedIn)
    if (was != signedIn) edit.putBoolean("bannerClosed", false)
    edit.apply()
    return !was && signedIn
}

private const val SIGN_IN_URL = "https://accounts.google.com/ServiceLogin?service=youtube&uilel=3&passive=true&continue=" +
    "https%3A%2F%2Fwww.youtube.com%2Fsignin%3Faction_handle_signin%3Dtrue%26app%3Dm%26next%3D%252F"

class LoginActivity : Activity() {
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) =
        locationAnswered()

    // UA por defecto del WebView. Con el UA de escritorio inventado Google rechaza el login (2026-12-17, verificado: con el UA propio
    // funciona), asi que solo accounts.google.com lo usa. El resto (Disney, etc.) sigue con desktopUa: quitar "Mobile" al UA propio
    // no alcanza, Disney pidio la app (HIPOTESIS: por el token Android).
    private var phoneBaseUa: String? = null

    private fun uaFor(url: String?): String = if (isCarSignIn(url)) phoneBaseUa.orEmpty() else desktopUa(phoneBaseUa)

    private fun loadWithUa(view: WebView, url: String) {
        val ua = uaFor(url)
        if (view.settings.userAgentString != ua) view.settings.userAgentString = ua
        view.loadUrl(url)
    }

    private var client: OfflineRetry? = null
    private var web: WebView? = null
    private var bar: RemoteBar? = null
    private var banner: View? = null
    private var installBanner: View? = null
    private val car by lazy { MediaController(this, mediaSession(this).sessionToken) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        logDrmInfo()
        actionBar?.apply {
            val dp = resources.displayMetrics.density
            val px = (32 * dp).toInt()
            val bmp = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888)
            getDrawable(R.mipmap.ic_launcher)!!.apply { setBounds(0, 0, px, px) }.draw(android.graphics.Canvas(bmp))
            setIcon(android.graphics.drawable.LayerDrawable(arrayOf(android.graphics.drawable.BitmapDrawable(resources, bmp)))
                .apply { setLayerInsetEnd(0, (12 * dp).toInt()) })
            setDisplayShowHomeEnabled(true)
        }
        val offline = offlineView(this)
        val barBox = FrameLayout(this)
        val retrying = object : OfflineRetry(this, offline) {
            override fun onLoaded(view: WebView) {
                CookieManager.getInstance().flush()
                logCookies("phone", view.url)
                if (view.url?.contains("netflix.com") == true) {
                    view.evaluateJavascript(DRM_EME_JS, null)
                    view.postDelayed({ view.evaluateJavascript(DRM_EME_JS.replace("drm eme", "drm eme+4s"), null) }, 4000)
                }
                checkSignIn()
            }

            override fun shouldOverrideUrlLoading(view: WebView, request: android.webkit.WebResourceRequest): Boolean {
                val target = request.url.toString()
                if (request.isForMainFrame && request.url.scheme == "https" && view.settings.userAgentString != uaFor(target)) {
                    loadWithUa(view, target)
                    return true
                }
                return super.shouldOverrideUrlLoading(view, request)
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                barBox.visibility = if (isCarSignIn(url)) View.GONE else View.VISIBLE
                bar?.setOnHome(url == null || url.startsWith(HOME_URL))
            }
        }.also { client = it }
        bar = RemoteBar(this, car).also { barBox.addView(it) }
        val page = FrameLayout(this).apply {
            addView(WebView(context).also { web = it }.apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                phoneBaseUa = settings.userAgentString
                settings.userAgentString = desktopUa(phoneBaseUa)
                // TODO: Netflix. Estas 3 lineas (client hints de escritorio y sin X-Requested-With) se probaron y NO cambiaron nada:
                //  ni el error M7121-1957-205064 ni el cierre de sesion. Se dejan comentadas por si se retoma la prueba
                //  (mismas 3 lineas que en PlayerScreen.kt).
                //  Lo verificado: en /browse la pagina intenta reproducir sola, el DRM del WebView falla (ERROR_DRM_RESOURCE_BUSY)
                //  y Netflix cierra la sesion (ver el bloqueo en Offline.kt). El telefono ES Widevine L1 (MediaDrm), y el nivel de
                //  robustez del WebView NO explica el fallo. Bloquear solo fuera de /watch/ ya se probo: sigue M7702-1003.
                //  Resumen vigente y pendientes (otro telefono, Android Auto): docs/NETFLIX-DRM.md
                // EXPERIMENTO (2026-12-17): el login de Google/YouTube pasó a dar "no puedes acceder, el navegador o la app podría no ser segura"
                //  sin cambios de código en esa zona. HIPOTESIS (no verificada): Google detecta el WebView por X-Requested-With y por
                //  userAgentData (mobile=true, Android WebView) que contradice al UA de escritorio. Si no ayuda, volver a comentar estas líneas.
                //  (experimento revertido: no cambió nada con UA de escritorio, la prueba ahora es solo el UA)
                // applyDesktopHints(settings)
                // if (androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
                //     androidx.webkit.WebSettingsCompat.setRequestedWithHeaderOriginAllowList(settings, emptySet())
                // }
                settings.mediaPlaybackRequiresUserGesture = true
                webChromeClient = object : android.webkit.WebChromeClient() {
                    override fun onPermissionRequest(request: android.webkit.PermissionRequest) = grantProtectedMedia(request)
                }
                addJavascriptInterface(IptvBridge(this@LoginActivity), "iptv")
                webViewClient = retrying
                // Sonda de solo lectura (assets/net_probe.js): registra configs EME, createSession y respuestas de reproduccion en /watch.
                // Solo con modo desarrollador (se evalua al abrir la app) y solo en netflix.com. Salida: logcat "AAVOD net ...".
                if (developerMode(this@LoginActivity) &&
                    androidx.webkit.WebViewFeature.isFeatureSupported(androidx.webkit.WebViewFeature.DOCUMENT_START_SCRIPT)
                ) {
                    val probe = assets.open("net_probe.js").bufferedReader().use { it.readText() }
                    androidx.webkit.WebViewCompat.addDocumentStartJavaScript(this, probe, setOf("https://www.netflix.com"))
                }
                loadUrl(HOME_URL)
            })
            addView(offline)
        }
        setContentView(android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            addView(installBanner().also { installBanner = it })
            addView(signInBanner().also { banner = it })
            addView(page, android.widget.LinearLayout.LayoutParams(-1, 0, 1f))
            addView(barBox)
            androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(this) { v, insets ->
                val bars = insets.getInsets(
                    androidx.core.view.WindowInsetsCompat.Type.systemBars() or
                        androidx.core.view.WindowInsetsCompat.Type.displayCutout()
                )
                v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                androidx.core.view.WindowInsetsCompat.CONSUMED
            }
        })
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            onBackInvokedDispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT) { handleBack() }
        }
        checkSignIn()
        if (safetyPending(prefs(this))) showSafety()
        if (savedInstanceState == null) {
            checkUpdate()
            if (flag(this, "audioWhileMoving")) requestLocation()
        }
    }

    override fun onResume() {
        super.onResume()
        installBanner?.let { old ->
            val parent = old.parent as? android.view.ViewGroup ?: return@let
            val at = parent.indexOfChild(old)
            parent.removeView(old)
            parent.addView(installBanner().also { installBanner = it }, at)
        }
        web?.let { client?.applyDeveloperHome(it) }
        checkSignIn()
    }

    private fun installBanner() = android.widget.LinearLayout(this).apply {
        val dp = resources.displayMetrics.density
        gravity = android.view.Gravity.CENTER_VERTICAL
        setBackgroundColor(context.barBg())
        setPadding((12 * dp).toInt(), (8 * dp).toInt(), 0, (8 * dp).toInt())
        val white = android.content.res.ColorStateList.valueOf(context.barFg())
        val (title, text) = installTextsNow()
        addView(android.widget.ImageView(context).apply {
            setImageResource(R.drawable.ic_flag)
            imageTintList = white
        })
        addView(android.widget.LinearLayout(context).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding((12 * dp).toInt(), 0, (8 * dp).toInt(), 0)
            addView(android.widget.TextView(context).apply {
                setText(title)
                setTextColor(context.barFg())
                typeface = android.graphics.Typeface.DEFAULT_BOLD
            })
            addView(android.widget.TextView(context).apply {
                setText(text)
                setTextColor(context.barFgSoft())
            })
            addView(android.widget.Button(context, null, android.R.attr.borderlessButtonStyle).apply {
                setText(R.string.install_open_aaai)
                setOnClickListener { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(AAAI_RELEASES))) }
                setPadding(0, 0, 0, 0)
                minWidth = 0
                minimumWidth = 0
            })
        }, android.widget.LinearLayout.LayoutParams(0, -2, 1f))
        addView(android.widget.ImageButton(context).apply {
            setImageResource(R.drawable.ic_close)
            imageTintList = white
            contentDescription = getString(R.string.install_ignore)
            setBackgroundResource(obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackgroundBorderless)).run {
                getResourceId(0, 0).also { recycle() }
            })
            minimumWidth = (48 * dp).toInt()
            minimumHeight = (48 * dp).toInt()
            setOnClickListener {
                prefs(this@LoginActivity).edit().putLong("installIgnoredAt", installedAt()).apply()
                checkSignIn()
            }
        })
    }

    private fun signInBanner() = android.widget.LinearLayout(this).apply {
        val dp = resources.displayMetrics.density
        gravity = android.view.Gravity.CENTER_VERTICAL
        setBackgroundColor(context.barBg())
        setPadding((12 * dp).toInt(), (4 * dp).toInt(), 0, (4 * dp).toInt())
        val white = android.content.res.ColorStateList.valueOf(context.barFg())
        addView(android.widget.ImageView(context).apply {
            setImageResource(R.drawable.ic_account_circle)
            imageTintList = white
        })
        addView(android.widget.TextView(context).apply {
            setText(R.string.banner_text)
            setTextColor(context.barFg())
            setPadding((12 * dp).toInt(), 0, (8 * dp).toInt(), 0)
        }, android.widget.LinearLayout.LayoutParams(0, -2, 1f))
        addView(android.widget.Button(context, null, android.R.attr.borderlessButtonStyle).apply {
            setText(R.string.banner_signin)
            setOnClickListener { web?.let { loadWithUa(it, SIGN_IN_URL) } }
        })
        addView(android.widget.ImageButton(context).apply {
            setImageResource(R.drawable.ic_close)
            imageTintList = white
            contentDescription = getString(R.string.close)
            setBackgroundResource(obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackgroundBorderless)).run {
                getResourceId(0, 0).also { recycle() }
            })
            minimumWidth = (48 * dp).toInt()
            minimumHeight = (48 * dp).toInt()
            setOnClickListener {
                closeBanner(prefs(this@LoginActivity))
                checkSignIn()
            }
        })
    }

    private fun checkSignIn() {
        val signedIn = true
        val p = prefs(this)
        if (signInChanged(p, signedIn)) {
            CookieManager.getInstance().flush()
            android.widget.Toast.makeText(this, R.string.signed_in_toast, android.widget.Toast.LENGTH_LONG).show()
            carLink?.reload()
        }
        val install = installWarningNow()
        installBanner?.visibility = if (install) View.VISIBLE else View.GONE
        banner?.visibility = if (!install && bannerShown(signedIn, bannerClosed(p))) View.VISIBLE else View.GONE
        // Se pide una sola vez al abrir la app (las alertas para abrir la app en el auto la necesitan); luego se puede activar desde Ajustes.
        if (android.os.Build.VERSION.SDK_INT >= 33 && !p.getBoolean("notifAsked", false) &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            p.edit().putBoolean("notifAsked", true).apply()
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 2)
        }
    }

    private fun showSafety() {
        android.app.AlertDialog.Builder(this)
            .setTitle(R.string.safety_title)
            .setMessage(getString(R.string.safety_text) + "\n\n" + getString(R.string.phone_notice))
            .setCancelable(false)
            .setPositiveButton(R.string.safety_accept) { _, _ -> acceptSafety(prefs(this)) }
            .show()
    }

    private fun checkUpdate() = thread {
        val release = runCatching {
            JSONObject(URL(RELEASES_API).openStream().bufferedReader().use { it.readText() })
        }.getOrNull() ?: return@thread
        val tag = release.optString("tag_name")
        val page = release.optString("html_url").takeIf { it.startsWith("https://github.com/") } ?: return@thread
        val current = packageManager.getPackageInfo(packageName, 0).versionName ?: return@thread
        if (!isNewer(tag, current) || prefs(this).getString("skippedUpdate", null) == tag) return@thread
        runOnUiThread {
            if (isFinishing || isDestroyed) return@runOnUiThread
            android.app.AlertDialog.Builder(this)
                .setTitle(getString(R.string.update_title, tag))
                .setMessage(R.string.update_message)
                .setPositiveButton(R.string.update_download) { _, _ -> startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(page))) }
                .setNegativeButton(R.string.update_skip) { _, _ -> prefs(this).edit().putString("skippedUpdate", tag).apply() }
                .show()
        }
    }

    override fun onDestroy() {
        bar?.release()
        client?.release()
        web?.destroy()
        super.onDestroy()
    }

    override fun onPause() {
        super.onPause()
        CookieManager.getInstance().flush()
        carLink?.reload()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        val tint = obtainStyledAttributes(intArrayOf(android.R.attr.colorControlNormal)).run {
            getColorStateList(0).also { recycle() }
        }
        fun add(id: Int, title: String, icon: Int) = menu.add(Menu.NONE, id, id, title)
            .setIcon(getDrawable(icon)!!.mutate().apply { setTintList(tint) })
            .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
        add(MENU_BACK, "Volver", R.drawable.ic_arrow_back)
        add(MENU_HOME, "Home", R.drawable.ic_home)
        add(MENU_SETTINGS, getString(R.string.settings), R.drawable.ic_settings)
        return true
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            MENU_BACK -> backIptvFirst { web?.takeIf { it.canGoBack() }?.goBack() }
            MENU_HOME -> web?.loadUrl(HOME_URL)
            else -> startActivity(Intent(this, SettingsActivity::class.java))
        }
        return true
    }

    private var lastBackAt = 0L

    // En la pantalla IPTV, atras cierra primero el video o el selector (iptvBack); si no habia nada abierto, ejecuta `otherwise`.
    private fun backIptvFirst(otherwise: () -> Unit) {
        val w = web
        val url = w?.url.orEmpty()
        val fn = when {
            url.contains("/assets/iptv.html") -> "iptvBack"
            url.contains("/assets/radio.html") -> "__lsBack"
            else -> return otherwise()
        }
        w!!.evaluateJavascript("(typeof $fn==='function')&&$fn()") { if (it != "true") otherwise() }
    }

    private fun handleBack() = backIptvFirst { handleBackDefault() }

    private fun handleBackDefault() {
        val w = web
        val url = w?.url.orEmpty()
        if (w != null && !url.startsWith(HOME_URL)) {
            if (w.canGoBack()) w.goBack() else w.loadUrl(HOME_URL)
            return
        }
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastBackAt < 2000) finish()
        else {
            lastBackAt = now
            android.widget.Toast.makeText(this, R.string.press_back_again, android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() = handleBack()

    private companion object {
        const val MENU_BACK = 1
        const val MENU_HOME = 2
        const val MENU_SETTINGS = 3
    }
}
