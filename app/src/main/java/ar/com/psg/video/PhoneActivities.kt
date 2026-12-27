package ar.com.psg.video

import android.app.Activity
import android.content.Intent
import android.media.session.MediaController
import android.os.Bundle

internal fun Activity.locationAnswered() {
    if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == android.content.pm.PackageManager.PERMISSION_GRANTED)
        prefs(this).edit().putLong("locationGrantedAt", System.currentTimeMillis()).apply()
}

internal fun Activity.requestLocation() {
    if (checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED)
        requestPermissions(arrayOf(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION), 1)
}

@Suppress("DEPRECATION")
class SettingsActivity : Activity() {
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) =
        locationAnswered()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setTitle(R.string.settings)
        actionBar?.setDisplayHomeAsUpEnabled(true)
        // Con edge-to-edge forzado (targetSdk alto) la lista se dibuja bajo la barra de estado y la barra de accion: las primeras filas
        // quedaban tapadas. Se compensa a mano, como en LoginActivity (barras del sistema + altura de la barra de accion).
        val bar = obtainStyledAttributes(intArrayOf(android.R.attr.actionBarSize)).run { getDimensionPixelSize(0, 0).also { recycle() } }
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(findViewById<android.view.View>(android.R.id.content)) { v, insets ->
            val bars = insets.getInsets(
                androidx.core.view.WindowInsetsCompat.Type.systemBars() or androidx.core.view.WindowInsetsCompat.Type.displayCutout(),
            )
            v.setPadding(bars.left, bars.top + bar, bars.right, bars.bottom)
            androidx.core.view.WindowInsetsCompat.CONSUMED
        }
        if (savedInstanceState == null) {
            fragmentManager.beginTransaction().replace(android.R.id.content, Prefs()).commit()
        }
    }

    override fun onNavigateUp(): Boolean {
        finish()
        return true
    }

    class Prefs : android.preference.PreferenceFragment() {
        private var devTaps = 0
        private var devLastTap = 0L
        private var devToast: android.widget.Toast? = null
        // Un solo aviso: cada toque cancela el anterior, asi no se encolan y el contador sale al instante.
        private fun devToast(ctx: android.content.Context, text: String) {
            devToast?.cancel()
            devToast = android.widget.Toast.makeText(ctx, text, android.widget.Toast.LENGTH_SHORT).also { it.show() }
        }

        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            preferenceManager.sharedPreferencesName = "settings"
            val ctx = activity
            val screen = preferenceManager.createPreferenceScreen(ctx)
            preferenceScreen = screen
            // Fila "Verificar alertas", siempre visible. Con las alertas activas no hace nada; si no, pide el permiso. Android deja de
            // mostrar el dialogo tras dos rechazos: en ese caso (o si estan bloqueadas en el sistema) abre los ajustes de la app.
            android.preference.Preference(ctx).apply {
                key = "notifications"
                order = -1
                setTitle(R.string.notif_setting_title)
                setSummary(R.string.notif_setting_summary)
                setOnPreferenceClickListener {
                    if (notificationsOn(ctx)) return@setOnPreferenceClickListener true
                    val perm = android.Manifest.permission.POST_NOTIFICATIONS
                    val missing = android.os.Build.VERSION.SDK_INT >= 33 &&
                        ctx.checkSelfPermission(perm) != android.content.pm.PackageManager.PERMISSION_GRANTED
                    val asked = prefs(ctx).getBoolean("notifAsked", false)
                    if (missing && (!asked || shouldShowRequestPermissionRationale(perm))) {
                        prefs(ctx).edit().putBoolean("notifAsked", true).apply()
                        requestPermissions(arrayOf(perm), 3)
                    } else {
                        ctx.startActivity(
                            Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName),
                        )
                    }
                    true
                }
                screen.addPreference(this)
            }
            fun category(title: Int) = android.preference.PreferenceCategory(ctx).also {
                it.setTitle(title)
                screen.addPreference(it)
            }
            fun list(c: Choice) = android.preference.ListPreference(ctx).apply {
                key = c.key
                setTitle(c.title)
                setDialogTitle(c.title)
                entries = c.options.values.map { ctx.getString(it) }.toTypedArray()
                entryValues = c.options.keys.toTypedArray()
                setDefaultValue(c.default)
                value = choice(ctx, c)
                summary = "%s"
            }
            fun switch(f: Flag) = android.preference.SwitchPreference(ctx).apply {
                key = f.key
                setTitle(f.title)
                setDefaultValue(f.default)
                if (f.key == "audioWhileMoving") setOnPreferenceChangeListener { _, on ->
                    if (on == true) ctx.requestLocation()
                    true
                }
                if (f.key == "navOverlay") setOnPreferenceChangeListener { _, on ->
                    if (on == true && !ctx.navAccess()) ctx.startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                    true
                }
            }

            val tint = ctx.obtainStyledAttributes(intArrayOf(android.R.attr.colorControlNormal)).run {
                getColorStateList(0).also { recycle() }
            }
            PHONE_GROUPS.forEach { (title, keys) ->
                category(title).apply {
                    keys.forEach { key ->
                        val c = CHOICES.find { it.key == key }
                        val p = if (c != null) list(c) else switch(FLAGS.first { it.key == key }).apply {
                            setSummary(SWITCH_SUMMARIES.getValue(key))
                        }
                        p.icon = ctx.getDrawable(SETTING_ICONS.getValue(key))!!.mutate().apply { setTintList(tint) }
                        p.isSingleLineTitle = false
                        addPreference(p)
                    }
                }
            }

            // Modo desarrollador (Settings.kt: developerMode). DEV_TAPS toques seguidos sobre "Version" lo ACTIVAN; una vez activo
            // aparece un switch para desactivarlo (al apagarlo el switch desaparece). La clave "developerMode" es la misma que lee developerMode().
            // Nombre de paquete (para ver si la app fue renombrada): solo con modo desarrollador, justo debajo de "Version".
            val pkgPref = android.preference.Preference(ctx).apply {
                key = "package"
                setTitle(R.string.dev_package_title)
                summary = ctx.packageName
                isSelectable = false
            }
            val devSwitch = android.preference.SwitchPreference(ctx).apply {
                key = "developerMode"
                setTitle(R.string.dev_mode_title)
                setSummary(R.string.dev_mode_summary)
                setDefaultValue(false)
                isChecked = developerMode(ctx)
                setOnPreferenceChangeListener { _, on ->
                    if (on == false) {
                        devToast(ctx, ctx.getString(R.string.dev_disabled_toast))
                        // El valor se guarda al volver true; el switch se quita despues de eso.
                        android.os.Handler(android.os.Looper.getMainLooper()).post {
                            screen.removePreference(pkgPref)
                            screen.removePreference(this)
                        }
                    }
                    true
                }
            }
            val version = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull().orEmpty()
            android.preference.Preference(ctx).apply {
                key = "version"
                setTitle(R.string.dev_version_title)
                summary = version
                setOnPreferenceClickListener {
                    if (developerMode(ctx)) return@setOnPreferenceClickListener true
                    val now = android.os.SystemClock.uptimeMillis()
                    devTaps = if (now - devLastTap > 500) 1 else devTaps + 1
                    devLastTap = now
                    if (devTaps >= DEV_TAPS) {
                        devTaps = 0
                        setDeveloperMode(ctx, true)
                        devSwitch.isChecked = true
                        screen.addPreference(pkgPref)
                        screen.addPreference(devSwitch)
                        devToast(ctx, ctx.getString(R.string.dev_enabled_toast))
                    } else if (devTaps >= 3) {
                        devToast(ctx, ctx.getString(R.string.dev_remaining_toast, DEV_TAPS - devTaps))
                    }
                    true
                }
                screen.addPreference(this)
            }
            if (developerMode(ctx)) {
                screen.addPreference(pkgPref)
                screen.addPreference(devSwitch)
            }
        }

        override fun onResume() {
            super.onResume()
            val p = findPreference("navOverlay") as? android.preference.SwitchPreference ?: return
            p.isChecked = navSwitchShown(flag(activity, "navOverlay"), activity.navAccess())
        }
    }
}
