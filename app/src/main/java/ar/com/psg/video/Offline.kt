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
            // Experimento: bloquea los pedidos de reproduccion (manifest/licencia) para ver si el intento fallido invalida la sesion.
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
