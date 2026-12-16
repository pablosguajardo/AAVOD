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

// PRUEBA (solo modo desarrollador, solo telefono): abre una URL con GeckoView (motor de Firefox) en vez del WebView de Android,
// para ver si Netflix reproduce con otro motor. No se usa en Android Auto. Ver comentario de Netflix en Offline.kt.
class GeckoActivity : Activity() {
    private var session: GeckoSession? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val url = intent.dataString ?: "https://www.netflix.com/"
        val view = GeckoView(this)
        // Vista de escritorio: sin esto Netflix muestra la pagina movil ("descarga la app").
        val s = GeckoSession(
            GeckoSessionSettings.Builder()
                .userAgentMode(GeckoSessionSettings.USER_AGENT_MODE_DESKTOP)
                .viewportMode(GeckoSessionSettings.VIEWPORT_MODE_DESKTOP)
                .build(),
        )
        s.permissionDelegate = object : GeckoSession.PermissionDelegate {
            override fun onContentPermissionRequest(
                session: GeckoSession,
                perm: GeckoSession.PermissionDelegate.ContentPermission,
            ): GeckoResult<Int>? {
                android.util.Log.d("AAVODgecko", "permission uri=${perm.uri} type=${perm.permission}")
                val ok = perm.permission == GeckoSession.PermissionDelegate.PERMISSION_MEDIA_KEY_SYSTEM_ACCESS ||
                    perm.permission == GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_AUDIBLE ||
                    perm.permission == GeckoSession.PermissionDelegate.PERMISSION_AUTOPLAY_INAUDIBLE
                return GeckoResult.fromValue(
                    if (ok) GeckoSession.PermissionDelegate.ContentPermission.VALUE_ALLOW
                    else GeckoSession.PermissionDelegate.ContentPermission.VALUE_DENY,
                )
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
        private var runtime: GeckoRuntime? = null

        // consoleOutput: manda console.log de las paginas a logcat (tag GeckoConsole) para leer drm_diag.html.
        fun runtime(ctx: android.content.Context) = runtime ?: GeckoRuntime.create(
            ctx.applicationContext,
            GeckoRuntimeSettings.Builder().consoleOutput(true).build(),
        ).also { runtime = it }
    }
}
