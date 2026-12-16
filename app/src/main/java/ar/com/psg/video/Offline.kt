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
    private val appCtx = ctx.applicationContext
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var web: WebView? = null
    private var failed = false
    private var released = false
    @Volatile
    private var currentUrl = ""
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
            // MEDIDO (diagnostico AAVODdrm en LoginActivity.kt, 2026-12-15, Samsung S25 Ultra SM-S938B):
            //   - Nativo (MediaDrm): securityLevel=L1, maxHdcp=HDCP-2.3, numberOfOpenSessions=0, maxNumberOfSessions=30.
            //     El telefono ES L1 (el log del HAL "Level 3 Build Info" era enganoso).
            //   - WebView, en netflix.com, requestMediaKeySystemAccess('com.widevine.alpha') con robustness:
            //     HW_SECURE_ALL=NO, HW_SECURE_DECODE=NO, HW_SECURE_CRYPTO=NO, SW_SECURE_DECODE=NO, SW_SECURE_CRYPTO=OK.
            //     O sea: el WebView solo ofrece a la pagina robustez de software (equivale a L3) aunque el hardware sea L1.
            //   - Hipotesis (NO verificada): Netflix recibe L3 del WebView y por eso falla la reproduccion (M7121 / M7702).
            //   - DESCARTADO: que falte el permiso. WebChromeClient.onPermissionRequest recibe PROTECTED_MEDIA_ID de https://www.netflix.com/
            //     y grantProtectedMedia lo concede (hostOk=true) muchas veces (log AAVODdrm). Despues de concederlo, el test EME sigue
            //     dando solo SW_SECURE_CRYPTO=OK (se repite en cada carga de Netflix y a los +4 s: logs "drm eme" y "drm eme+4s").
            //   - Observado una vez: en una carga el test a +4 s dio TODO NO (tambien SW_SECURE_CRYPTO). Causa desconocida.
            //   - Se desconoce POR QUE el WebView no ofrece L1. Hipotesis (NO verificada): limitacion de Android WebView con los
            //     decodificadores seguros (hardware-secure).
            //   - No cuadra: el sistema dice maximo 30 sesiones y en los logs fallo con session_count_=17.
            //   - CHROME del mismo telefono (pagina https://shaka-player-demo.appspot.com/support.html, reportado por el usuario):
            //     video con SW_SECURE_CRYPTO, SW_SECURE_DECODE, HW_SECURE_CRYPTO, HW_SECURE_DECODE y HW_SECURE_ALL; audio solo SW_SECURE_CRYPTO.
            //     Chrome SI ofrece nivel hardware para video; el WebView de la app NO.
            //   - CONFIRMADO con la pagina de soporte de Shaka abierta DENTRO del WebView de la app (mosaico "Test" de home.html, 2026-12-16):
            //     "com.widevine.alpha": videoRobustnessLevels=[SW_SECURE_CRYPTO], audioRobustnessLevels=[SW_SECURE_CRYPTO],
            //     minHdcpVersions=[], encryptionSchemes=[cenc, cbcs]. Coincide con el test EME en netflix.com: el WebView solo ofrece software.
            //     Ojo: si NO se concede PROTECTED_MEDIA_ID a ese host (shaka-project.github.io, al que redirige la demo), la pagina ve
            //     "com.widevine.alpha": null. Por eso shaka-player-demo.appspot.com y shaka-project.github.io estan en DRM_HOSTS
            //     (PlayerScreen.kt), para el mosaico "DRM Test" que solo se ve con el modo desarrollador activo (Ajustes > Version x7).
            //   - Hipotesis (NO verificada) de la causa: el WebView de Android no soporta la ruta de decodificacion hardware-secure
            //     (secure video path) que exige HW_SECURE_*, y por eso no la ofrece. No hay ajuste de WebView/WebSettings que lo cambie.
            //   - Aclaracion del test: la primera version de DRM_EME_JS pedia la MISMA robustez para audio y video, y el audio solo
            //     admite SW_SECURE_CRYPTO, asi que fallaba por el audio. Se corrigio (audio fijo SW_SECURE_CRYPTO, video variable) y el
            //     WebView dio igual: solo SW_SECURE_CRYPTO=OK para video, tambien a +4 s. Ver si es limitacion de Android System WebView.
            //   - Salvedades: el test del WebView usa avc1.42E01E en netflix.com y el de Shaka usa otros codecs/origen; no es una comparacion
            //     identica. Falta repetir el mismo test EME en Chrome (mismo codec) para descartar diferencias del test.
            //   - Chrome del mismo telefono tambien falla al reproducir Netflix (con otro error), asi que HW en Chrome no garantiza que reproduzca.
            //   - CORRECCION (2026-12-16, reportado por el usuario): Chrome de escritorio (Windows) ofrece solo SW_SECURE_CRYPTO/SW_SECURE_DECODE
            //     y Netflix FUNCIONA ahi; ademas el mosaico "Shaka Player" (demo con stream Widevine) REPRODUCE OK dentro del WebView de la
            //     app. Por lo tanto: el nivel de robustez solo-software NO explica M7121/M7702, y el DRM del WebView funciona. Las hipotesis
            //     marcadas arriba como "Netflix recibe L3 y por eso falla" quedan DESCARTADAS. Lo medido que si queda: Netflix falla al
            //     crear la sesion DRM (OEMCrypto_Open status=31, session_count_=17, "Cannot create MediaCrypto Session") antes de pedir
            //     licencia; la causa concreta es desconocida y parece especifica de Netflix en este WebView (Netflix abre muchas
            //     sesiones/MediaKeys en rafagas al probar configuraciones). Ideas sin probar: comparar con Netflix en otro WebView/telefono,
            //     y ver si Netflix reacciona a senales de Android WebView que no fueron las probadas.
            //     Mosaicos de prueba "DRM Test" y "Shaka Player" (home.html, solo modo desarrollador): se dejan a pedido del usuario.
            //   - DIAGNOSTICO "DRM Diag" (assets/drm_diag.html, mosaico dev-only, 2026-12-16, dentro del WebView de la app):
            //     * Robustez x codec (H264 baseline/high, HEVC, VP9, AV1): SIEMPRE HW_SECURE_ALL/DECODE/CRYPTO=NO, SW_SECURE_DECODE=NO,
            //       SW_SECURE_CRYPTO=OK, robustez vacia=OK. SW_SECURE_DECODE falla tambien con H264: no depende del codec.
            //     * Variantes: persistentState=required OK, distinctiveIdentifier=required OK, initDataTypes con keyids/webm OK, cbcs OK,
            //       sessionTypes persistent-license = NotSupportedError.
            //     * HDCP (MediaKeys.getStatusForPolicy): TODAS las versiones 1.0 a 2.3 devuelven "output-restricted" (incluida 1.0).
            //       Coincide con minHdcpVersions=[] en la demo de Shaka y con MediaDrm nativo hdcpLevel=Disconnected (sin pantalla externa).
            //       Chrome de escritorio Windows reporta minHdcpVersions=["1.0"]. NO esta comprobado si Chrome de Android en este mismo
            //       telefono reporta [] o ["1.0"] (falta que el usuario lo mire en la pagina de soporte de Shaka). Si tambien da [], la
            //       diferencia es del telefono (sin pantalla HDCP) y no del WebView.
            //     * No se sabe si estas diferencias (SW_SECURE_DECODE ausente, HDCP restringido) influyen en Netflix: el fallo medido es
            //       OEMCrypto_Open status=31 al crear la sesion, antes de pedir licencia. La app no puede cambiar estos valores.
            //   - PRUEBA CON GECKOVIEW 152 (GeckoActivity.kt, mosaicos dev-only "Netflix (Gecko)" y "Gecko: ...", 2026-12-16, solo telefono):
            //     * Los previews de Netflix se ven y se oyen (con el WebView no). Gecko usa MediaDrm del sistema (log WVCdm, L1 inicializa).
            //     * En el log de esa corrida: 0 fallos "OEMCrypto_Open failed" (el WebView los daba con session_count_=17).
            //     * Aun asi, al reproducir Netflix da F7111-1957-205064 ("sesion vencida") y, tras cerrar sesion y reintentar,
            //       F7121-1957-205064. El sufijo 1957-205064 es el MISMO que el M7121-1957-205064 del WebView, con otro motor.
            //       Hipotesis (NO verificada): el rechazo viene del servidor de Netflix (senales de dispositivo/navegador movil u otra
            //       causa) y no del motor ni del DRM del WebView. Cambiar de motor no lo resolvio.
            //     * La consola de las paginas no llego a logcat con Gecko: no se leyo el resultado de "Gecko: DRM Diag" (solo se sabe que
            //       termino con FIN en pantalla). GeckoView 156+ exige compileSdk 37.1+ (el SDK instalado llega a 37.0): se usa 152.
            //       El AAR de GeckoView (~250 MB) esta en ~/.m2 porque Gradle no confia en el certificado de maven.mozilla.org en esta red.
            //   - Bootloader bloqueado, verifiedbootstate=green.
            //
            // PARA SEGUIR (ideas, ninguna probada limpia). Ya se sabe: telefono L1, Chrome ofrece HW_SECURE_* para video y el WebView
            //   de la app solo SW_SECURE_CRYPTO. Lo mas informativo ahora:
            //   0) Repetir en Chrome el MISMO test EME (mismo codec avc1.42E01E, sobre netflix.com) para confirmar que la diferencia
            //      es real. Cambiar el proveedor de WebView NO es viable en este telefono: dumpsys webviewupdate (2026-12-16) muestra un
            //      unico proveedor valido, com.google.android.webview 159.0.8154.58; beta/dev/canary/com.android.webview no estan
            //      instalados y Chrome no figura como proveedor posible. La app tampoco define los niveles de robustez: los decide el
            //      motor del WebView (no hay ajuste en WebSettings/androidx.webkit). Hipotesis (NO verificada): el WebView no ofrece la
            //      ruta de decodificacion segura por hardware que exige HW_SECURE_*; y en Android Auto (pantalla virtual) el contenido
            //      protegido probablemente tampoco se veria aunque la ofreciera.
            //   1) PROBADO (2026-12-16): bloquear solo fuera de /watch/ (currentUrl) y dejar libre la reproduccion. Resultado: al
            //      reproducir un titulo sigue M7702-1003 y la sesion SE MANTIENE. En el log, con la app recien abierta, /browse no dio
            //      errores de DRM; el unico OEMCrypto_Open failed (status=31, session_count_=17, ERROR_DRM_RESOURCE_BUSY) salio al
            //      intentar reproducir, antes de pedir la licencia (falla "Cannot create MediaCrypto Session").
            //      En una corrida anterior (sin cerrar la app) esos errores aparecian ya en la 2.a visita a /browse.
            //      session_count_=17 es SIEMPRE el mismo valor, incluso en un proceso recien arrancado: no crece. Se desconoce quien
            //      ocupa esas sesiones (otras apps, el servicio DRM o un limite del hardware). numberOfOpenSessions por MediaDrm propio
            //      da siempre 0 (solo mide la instancia propia, no la del WebView), asi que no sirve para investigarlo.
            //      dumpsys media.drm no existe en este telefono. Conclusion: desbloquear /watch/ no arregla M7702-1003.
            //   2) Build release firmado (poco probable que influya: el nivel Widevine lo define el hardware/firmware).
            //   3) Probar en otro telefono.
            //   4) Probar Netflix en Android Auto.
            // Los logs AAVODreq / AAVODnav (aca) y AAVODcookies (LoginActivity.kt) se dejaron a proposito para seguir investigando.
            // ===========================================================================================
            // El bloqueo vale solo fuera de /watch/ (currentUrl): en /watch/ las peticiones pasan (ver "PROBADO" arriba). Se deja asi porque
            // la sesion se mantiene y el error al reproducir es el mismo que con el bloqueo total.
            val block = (path.contains("/msl/playapi") || path.contains("/nq/msl_v1")) && !currentUrl.contains("netflix.com/watch")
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

    // Enlaces propios de la app (esquema aavod://, p. ej. aavod://gecko del mosaico dev-only). Por defecto se ignoran (auto).
    open fun onAppLink(view: WebView, url: android.net.Uri) {}

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        val url = request.url
        if (url.scheme == "aavod") {
            if (request.isForMainFrame) onAppLink(view, url)
            return true
        }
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

    // Modo desarrollador (Settings.kt): agrega la clase "dev" al body de la home para mostrar los mosaicos "dev-only" de home.html.
    fun applyDeveloperHome(view: WebView) {
        if (view.url?.startsWith(HOME_URL) != true) return
        view.evaluateJavascript("document.body&&document.body.classList.toggle('dev',${developerMode(appCtx)})", null)
    }

    override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
        currentUrl = url.orEmpty()
    }

    override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
        currentUrl = url.orEmpty()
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
        applyDeveloperHome(view)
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
