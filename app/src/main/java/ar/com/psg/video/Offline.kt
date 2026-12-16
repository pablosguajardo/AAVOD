package ar.com.psg.video

import android.content.Context
import android.graphics.Bitmap
import android.view.View
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout

internal fun isCarSignIn(url: String?) =
    runCatching { java.net.URL(url).host.equals("accounts.google.com", ignoreCase = true) }.getOrDefault(false)

internal fun isNetworkError(code: Int) = code in setOf(
    WebViewClient.ERROR_HOST_LOOKUP, WebViewClient.ERROR_CONNECT, WebViewClient.ERROR_TIMEOUT,
    WebViewClient.ERROR_IO, WebViewClient.ERROR_UNKNOWN,
)

internal open class OfflineRetry(ctx: Context, private val overlay: View) : WebViewClient() {
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var web: WebView? = null
    private var failed = false
    private var released = false
    private val retry = Runnable { if (!released) web?.reload() }
    private val assets = androidx.webkit.WebViewAssetLoader.Builder()
        .addPathHandler("/assets/", androidx.webkit.WebViewAssetLoader.AssetsPathHandler(ctx))
        .build()
    private val connectivity = ctx.getSystemService(android.net.ConnectivityManager::class.java)
    private val network = object : android.net.ConnectivityManager.NetworkCallback() {
        override fun onAvailable(n: android.net.Network) {
            handler.post {
                if (released || !failed) return@post
                handler.removeCallbacks(retry)
                retry.run()
            }
        }
    }

    init {
        connectivity.registerNetworkCallback(
            android.net.NetworkRequest.Builder()
                .addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .addCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                .build(),
            network,
        )
    }

    fun release() {
        released = true
        web = null
        handler.removeCallbacks(retry)
        connectivity.unregisterNetworkCallback(network)
    }

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): android.webkit.WebResourceResponse? {
        val u = request.url
        val path = u.path.orEmpty()
        if (u.host?.endsWith("netflix.com") == true && !Regex("\\.(js|css|png|jpg|svg|woff2?|ico|webp)$").containsMatchIn(path)) {
            // ===================== NETFLIX: BLOQUEO DE PETICIONES DE REPRODUCCION =====================
            // QUE HACE: para hosts *.netflix.com (sin estaticos js/css/imagenes), si la ruta contiene /msl/playapi o /nq/msl_v1
            //   no sale a internet y se responde un 403 falso con cuerpo {} (+ cabecera CORS). Esas rutas son las que usa el
            //   reproductor web de Netflix para pedir manifiesto (licensedmanifest), tokens (pbo_tokens) y licencia DRM (pbo_licenses).
            //   Aplica al WebView del telefono (LoginActivity) y al del auto (PlayerScreen), porque ambos usan OfflineRetry.
            //
            // POR QUE ESTA: SI SE QUITA, SE CIERRA LA SESION DE NETFLIX. NO QUITAR SIN PROBAR.
            //
            // LO OBSERVADO (logs, telefono SM-S938B):
            //   - El login funciona. Las cookies NetflixId y SecureNetflixId estan presentes y no cambian, pero tras entrar a /browse
            //     la siguiente navegacion (Home -> mosaico Netflix) es redirigida por el servidor (302 /browse -> /login -> /ar/login).
            //   - ~5 s despues de cargar /browse la pagina pide sola licensedmanifest / pbo_tokens / pbo_licenses, aunque en el perfil
            //     de Netflix este desactivado "reproducir automaticamente avances".
            //   - En ese momento el DRM del WebView falla: ERROR_DRM_RESOURCE_BUSY, OEMCrypto_Open status=31, session_count_=17.
            //   - Con estas peticiones bloqueadas la sesion se mantiene (probado varias veces).
            //   - Error visible sin el bloqueo: M7121-1957-205064 ("cierra la sesion y reinicia"). Con el bloqueo, al reproducir
            //     un titulo: M7702-1003.
            //
            // INTERPRETACION (NO CONFIRMADA): el reproductor intenta iniciar, el DRM del WebView falla y Netflix invalida la sesion
            //   en el servidor. No se vio el instante exacto en que se invalida.
            //
            // LIMITACION: esto no arregla nada, solo evita que el reproductor lo intente. Por eso Netflix NO reproduce ningun titulo.
            //   Tampoco se probo Netflix en Android Auto.
            //
            // YA PROBADO Y DESCARTADO (sin efecto sobre la sesion ni sobre M7121; todo revertido):
            //   client hints de escritorio (applyDesktopHints), sin X-Requested-With, cookies de terceros, bloquear autoplay por JS
            //   (play()), navegar al mosaico con loadUrl (sin referer), alinear senales JS de escritorio (platform, touch, userAgentData),
            //   desactivar autoplay de avances en el perfil de Netflix.
            //
            // NO CONFIRMADO: que el telefono sea Widevine L3. El log del HAL dice "Level 3 Build Info" pero Chromium crea
            //   MediaDrmBridge con nivel 1; bootloader bloqueado, verifiedbootstate=green. Chrome del mismo telefono tambien falla
            //   al reproducir Netflix (con otro error).
            //
            // PARA SEGUIR (ideas, ninguna probada limpia):
            //   1) Bloquear solo fuera de /watch/ (dejar libre la reproduccion de un titulo). Un intento previo dio M7702-1003 con
            //      ERROR_DRM_RESOURCE_BUSY (17 sesiones DRM), pero ese intento ya venia con el bloqueo en /browse y las sesiones
            //      abiertas pudieron ser consecuencia de eso.
            //   2) Build release firmado (poco probable que influya: el nivel Widevine lo define el hardware/firmware).
            //   3) Probar en otro telefono.
            //   4) Probar Netflix en Android Auto.
            // Los logs AAVODreq / AAVODnav (aca) y AAVODcookies (LoginActivity.kt) se dejaron a proposito para seguir investigando.
            // ===========================================================================================
            val block = path.contains("/msl/playapi") || path.contains("/nq/msl_v1")
            android.util.Log.d("AAVODreq", "${if (block) "BLOCKED " else ""}${request.method} ${u.host}$path main=${request.isForMainFrame}")
            if (block) {
                return android.webkit.WebResourceResponse(
                    "application/json", "utf-8", 403, "Forbidden", mapOf("Access-Control-Allow-Origin" to "*"),
                    java.io.ByteArrayInputStream("{}".toByteArray()),
                )
            }
        }
        return assets.shouldInterceptRequest(u)
    }

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        val url = request.url
        if (request.isForMainFrame && url.host?.contains("netflix.com") == true) {
            android.util.Log.d("AAVODnav", "main redirect=${request.isRedirect} gesture=${request.hasGesture()} ${request.method} ${url.toString().take(100)}")
        }
        if (request.isForMainFrame && url.scheme == "http") {
            view.loadUrl(url.buildUpon().scheme("https").build().toString())
            return true
        }
        return false
    }

    open fun onLoaded(view: WebView) {}

    override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
        if (released) return
        web = view
        failed = false
        handler.removeCallbacks(retry)
    }

    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
        if (request.isForMainFrame) {
            android.util.Log.w("AAVideoOffline", "main frame error ${error.errorCode} '${error.description}' ${request.url}")
        }
        if (released || !request.isForMainFrame || !isNetworkError(error.errorCode)) return
        web = view
        failed = true
        overlay.visibility = View.VISIBLE
        handler.removeCallbacks(retry)
        handler.postDelayed(retry, 5000)
    }

    override fun onPageFinished(view: WebView, url: String?) {
        if (failed) return
        overlay.visibility = View.GONE
        handler.removeCallbacks(retry)
        onLoaded(view)
    }
}

internal fun offlineView(ctx: Context, car: Boolean = false): View = FrameLayout(ctx).apply {
    val dp = ctx.resources.displayMetrics.density
    setBackgroundColor(android.graphics.Color.BLACK)
    visibility = View.GONE
    isClickable = true
    addView(android.widget.ScrollView(ctx).apply {
        isFillViewport = true
        addView(android.widget.LinearLayout(ctx).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER
            setPadding((24 * dp).toInt(), (8 * dp).toInt(), (24 * dp).toInt(), (8 * dp).toInt())
            addView(android.widget.ImageView(ctx).apply {
                setImageResource(R.drawable.ic_wifi_off)
                imageTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.WHITE)
                setPadding(0, 0, 0, (16 * dp).toInt())
            }, if (car) android.widget.LinearLayout.LayoutParams((72 * dp).toInt(), (88 * dp).toInt())
            else android.widget.LinearLayout.LayoutParams((56 * dp).toInt(), (72 * dp).toInt()))
            if (!car) addView(android.widget.ProgressBar(ctx).apply {
                isIndeterminate = true
                indeterminateTintList = android.content.res.ColorStateList.valueOf(android.graphics.Color.WHITE)
            })
            addView(android.widget.TextView(ctx).apply {
                setText(R.string.offline_retrying)
                setTextColor(android.graphics.Color.WHITE)
                textSize = if (car) 24f else 20f
                gravity = android.view.Gravity.CENTER
                setPadding(0, (24 * dp).toInt(), 0, 0)
            }, android.widget.LinearLayout.LayoutParams(-2, -2))
            addView(android.widget.TextView(ctx).apply {
                setText(R.string.offline_hint)
                setTextColor(0xB3FFFFFF.toInt())
                textSize = if (car) 20f else 16f
                gravity = android.view.Gravity.CENTER
                setPadding(0, (8 * dp).toInt(), 0, 0)
            }, android.widget.LinearLayout.LayoutParams(-2, -2))
        }, FrameLayout.LayoutParams(-1, -2))
    }, FrameLayout.LayoutParams(-1, -1))
}
