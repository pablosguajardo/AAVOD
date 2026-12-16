package ar.com.psg.video

import android.app.Activity
import android.os.Bundle
import android.widget.FrameLayout
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.WebRequestError

// PRUEBA (solo modo desarrollador, solo telefono): abre una URL con GeckoView (motor de Firefox) en vez del WebView de Android,
// para ver si Netflix reproduce con otro motor. No se usa en Android Auto. Ver docs/NETFLIX-DRM.md.
// Logs (tag AAVODgecko): UA, permisos, navegacion, errores de carga, caidas y el resultado de drm_diag.html (via alert()).
class GeckoActivity : Activity() {
    private var session: GeckoSession? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val url = intent.dataString ?: "https://www.netflix.com/"
        val view = GeckoView(this)
        // UA de Firefox de escritorio en Windows con la MISMA version que el motor (GeckoView 152). Sin override, Gecko manda
        // un UA de Linux/Android segun el modo. El UA real se imprime en el log de drm_diag.html ("UA: ...").
        val s = GeckoSession(
            GeckoSessionSettings.Builder()
                .userAgentMode(GeckoSessionSettings.USER_AGENT_MODE_DESKTOP)
                .viewportMode(GeckoSessionSettings.VIEWPORT_MODE_DESKTOP)
                .apply { if (USE_UA_OVERRIDE) userAgentOverride(FIREFOX_WINDOWS_UA) }
                .build(),
        )
        android.util.Log.d(TAG, "open url=$url uaOverride=$USE_UA_OVERRIDE ua=${if (USE_UA_OVERRIDE) FIREFOX_WINDOWS_UA else "(el de Gecko, modo escritorio)"}")
        s.permissionDelegate = object : GeckoSession.PermissionDelegate {
            override fun onContentPermissionRequest(
                session: GeckoSession,
                perm: GeckoSession.PermissionDelegate.ContentPermission,
            ): GeckoResult<Int>? {
                val ok = perm.permission == GeckoSession.PermissionDelegate.PERMISSION_MEDIA_KEY_SYSTEM_ACCESS ||
                    perm.permission == GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_AUDIBLE ||
                    perm.permission == GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE
                android.util.Log.d(TAG, "permission uri=${perm.uri} type=${perm.permission} allow=$ok")
                return GeckoResult.fromValue(
                    if (ok) GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
                    else GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY,
                )
            }
        }
        // drm_diag.html llama a alert() con el resultado completo (la consola de las paginas no llega a logcat). Se vuelca linea a linea.
        s.promptDelegate = object : GeckoSession.PromptDelegate {
            override fun onAlertPrompt(
                session: GeckoSession,
                prompt: GeckoSession.PromptDelegate.AlertPrompt,
            ): GeckoResult<GeckoSession.PromptDelegate.PromptResponse>? {
                prompt.message.orEmpty().lines().forEach { android.util.Log.d(TAG, "alert: $it") }
                return GeckoResult.fromValue(prompt.dismiss())
            }
        }
        s.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                android.util.Log.d(TAG, "pageStart $url")
            }

            override fun onPageStop(session: GeckoSession, success: Boolean) {
                android.util.Log.d(TAG, "pageStop success=$success")
            }
        }
        s.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest,
            ): GeckoResult<org.mozilla.geckoview.AllowOrDeny>? {
                android.util.Log.d(TAG, "loadRequest ${request.uri.take(120)} redirect=${request.isRedirect}")
                return null
            }

            override fun onLoadError(session: GeckoSession, uri: String?, error: WebRequestError): GeckoResult<String>? {
                android.util.Log.e(TAG, "loadError uri=$uri code=${error.code} category=${error.category}")
                return null
            }
        }
        s.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onCrash(session: GeckoSession) {
                android.util.Log.e(TAG, "content process CRASH")
            }

            override fun onKill(session: GeckoSession) {
                android.util.Log.e(TAG, "content process KILLED")
            }
        }
        s.open(runtime(this))
        view.setSession(s)
        session = s
        // Respeta barras del sistema y recorte de pantalla (si no, el encabezado tapa la pagina).
        val root = FrameLayout(this).apply { addView(view, FrameLayout.LayoutParams(-1, -1)) }
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(
                androidx.core.view.WindowInsetsCompat.Type.systemBars() or
                    androidx.core.view.WindowInsetsCompat.Type.displayCutout(),
            )
            v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
            androidx.core.view.WindowInsetsCompat.CONSUMED
        }
        setContentView(root)
        s.loadUri(url)
    }

    override fun onDestroy() {
        session?.close()
        session = null
        super.onDestroy()
    }

    private companion object {
        const val TAG = "AAVODgecko"

        // Con el override la sesion de Netflix se perdia al reabrir (hipotesis: lo causa el UA forzado). false = UA propio de Gecko.
        const val USE_UA_OVERRIDE = false
        const val FIREFOX_WINDOWS_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:152.0) Gecko/20100101 Firefox/152.0"
        private var runtime: GeckoRuntime? = null

        // consoleOutput: manda los mensajes internos de Gecko a logcat (tag GeckoConsole).
        fun runtime(ctx: android.content.Context) = runtime ?: GeckoRuntime.create(
            ctx.applicationContext,
            GeckoRuntimeSettings.Builder().consoleOutput(true).build(),
        ).also { runtime = it }
    }
}
