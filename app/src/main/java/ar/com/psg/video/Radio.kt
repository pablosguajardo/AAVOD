package ar.com.psg.video

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.MediaPlayer
import android.media.session.PlaybackState
import android.os.Build
import android.os.IBinder

// Radio sin pantalla del auto: radio.html avisa (yta.radio) la emisora y si sonaba; si el auto reconecta y la pantalla del auto no existe,
// RadioService reproduce ese stream con un MediaPlayer (solo audio). Al abrirse la pantalla del auto se detiene y radio.html retoma.
internal const val RADIO_TAG = "AAVODradio"

internal fun saveRadio(ctx: Context, url: String, name: String, info: String, playing: Boolean) {
    android.util.Log.d(RADIO_TAG, "saveRadio playing=$playing name=$name https=${url.startsWith("https://")}")
    // Al destruirse la pantalla del auto el WebView dispara un "pause" que no es del usuario: sin pantalla no se pisa "sonaba".
    if (!playing && carLink == null) return
    // Solo https: viene de una pagina, no se reproduce cualquier cosa.
    if (!url.startsWith("https://")) return
    prefs(ctx).edit().putString("radioUrl", url).putString("radioName", name).putString("radioInfo", info)
        .putBoolean("radioPlaying", playing).apply()
    // La tarjeta nativa de Android Auto necesita titulo y subtitulo en la sesion (gearhead: "Invalid metadata, no title and subtitle").
    if (playing) {
        sharedSession?.setMetadata(
            MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, name).putString(MediaMetadata.METADATA_KEY_ARTIST, info).build(),
        )
    }
}

// Ultima emisora guardada (url, nombre, info), sonara o no, o null.
internal fun radioStation(ctx: Context): Triple<String, String, String>? {
    val p = prefs(ctx)
    val url = p.getString("radioUrl", null)?.takeIf { it.startsWith("https://") } ?: return null
    return Triple(url, p.getString("radioName", "").orEmpty(), p.getString("radioInfo", "").orEmpty())
}

// Lo ultimo que se uso en la pantalla del auto fue la radio. Si fue otro sitio (p. ej. YouTube), nunca se arranca la radio sola.
internal fun lastWasRadio(ctx: Context) = prefs(ctx).getString("lastUrl", null)?.contains("/assets/radio.html") == true

// La radio sonaba cuando se corto el auto (y lo ultimo usado era la radio): datos para reanudarla o null.
internal fun radioToResume(ctx: Context): Triple<String, String, String>? =
    if (prefs(ctx).getBoolean("radioPlaying", false) && lastWasRadio(ctx)) radioStation(ctx) else null

// Play/anterior/siguiente sin pantalla: orden explicita del usuario. Arranca la ultima emisora si lo ultimo que se uso fue la radio,
// aunque estuviera pausada. Devuelve true si la inicio.
internal fun startRadioFromKey(ctx: Context): Boolean {
    val lastIsRadio = lastWasRadio(ctx)
    android.util.Log.d(RADIO_TAG, "startRadioFromKey carLink=${carLink != null} lastIsRadio=$lastIsRadio station=${radioStation(ctx)?.second}")
    if (carLink != null || !lastIsRadio || radioStation(ctx) == null) return false
    prefs(ctx).edit().putBoolean("radioPlaying", true).apply()
    runCatching { ctx.startForegroundService(Intent(ctx, RadioService::class.java)) }
        .onFailure { android.util.Log.d(RADIO_TAG, "no se pudo iniciar el servicio: $it") }
    return true
}

internal fun startRadioIfWasPlaying(ctx: Context) {
    android.util.Log.d(RADIO_TAG, "startRadioIfWasPlaying carLink=${carLink != null} toResume=${radioToResume(ctx)?.second}")
    if (carLink != null || radioToResume(ctx) == null) return
    val station = radioToResume(ctx) ?: return
    runCatching { ctx.startForegroundService(Intent(ctx, RadioService::class.java)) }
        .onFailure {
            // Al conectar el auto no hay ventana ni evento de media: Android 12+ rechaza el servicio en primer plano.
            // Se reproduce dentro del proceso (que Android Auto mantiene enlazado mientras el auto esta conectado).
            android.util.Log.d(RADIO_TAG, "no se pudo iniciar el servicio: $it; reproduccion directa")
            RadioFallback.start(ctx.applicationContext, station.first, station.second, station.third)
        }
}

internal fun stopRadio(ctx: Context) {
    RadioFallback.stop(ctx.applicationContext)
    ctx.stopService(Intent(ctx, RadioService::class.java))
}

// Reproduccion sin servicio: solo cuando el sistema no deja iniciar RadioService (ver startRadioIfWasPlaying).
private object RadioFallback {
    private var player: MediaPlayer? = null
    private var focus: AudioFocusRequest? = null
    private var waiting: android.net.ConnectivityManager.NetworkCallback? = null
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())

    private fun clearWait(ctx: Context) {
        val cb = waiting ?: return
        waiting = null
        runCatching { ctx.getSystemService(android.net.ConnectivityManager::class.java).unregisterNetworkCallback(cb) }
    }

    // Al conectar el auto el proceso puede no tener red todavia: se espera a que aparezca (maximo 2 minutos) y recien ahi se arranca.
    private fun waitForNetwork(ctx: Context, url: String, name: String, info: String) {
        val cm = ctx.getSystemService(android.net.ConnectivityManager::class.java)
        val cb = object : android.net.ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: android.net.Network) {
                handler.post {
                    if (waiting !== this) return@post
                    android.util.Log.d(RADIO_TAG, "red disponible: se inicia la reproduccion directa")
                    clearWait(ctx)
                    begin(ctx, url, name, info)
                }
            }
        }
        waiting = cb
        android.util.Log.d(RADIO_TAG, "sin red: se espera a que aparezca")
        runCatching { cm.registerDefaultNetworkCallback(cb) }.onFailure {
            android.util.Log.d(RADIO_TAG, "no se pudo esperar la red ($it)")
            waiting = null
        }
        handler.postDelayed({
            if (waiting === cb) {
                android.util.Log.d(RADIO_TAG, "sin red tras 2 minutos: se abandona la espera")
                clearWait(ctx)
            }
        }, 120_000)
    }

    fun start(ctx: Context, url: String, name: String, info: String) {
        stop(ctx)
        // Diagnostico: la conexion del MediaPlayer fallo en segundo plano sin mensaje; se registra el estado de la red al iniciar.
        runCatching {
            val cm = ctx.getSystemService(android.net.ConnectivityManager::class.java)
            val net = cm.activeNetwork
            val caps = cm.getNetworkCapabilities(net)
            android.util.Log.d(
                RADIO_TAG,
                "red al iniciar: activa=${net != null} internet=${caps?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)} " +
                    "validada=${caps?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_VALIDATED)} " +
                    "ahorroDatos=${cm.restrictBackgroundStatus}",
            )
        }.onFailure { android.util.Log.d(RADIO_TAG, "red al iniciar: no se pudo leer ($it)") }
        if (ctx.getSystemService(android.net.ConnectivityManager::class.java).activeNetwork == null) {
            waitForNetwork(ctx, url, name, info)
            return
        }
        begin(ctx, url, name, info)
    }

    private fun begin(ctx: Context, url: String, name: String, info: String) {
        val am = ctx.getSystemService(AudioManager::class.java)
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
        focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener { if (it == AudioManager.AUDIOFOCUS_LOSS) stop(ctx) }.build()
        am.requestAudioFocus(focus!!)
        player = MediaPlayer().apply {
            setAudioAttributes(attrs)
            setOnPreparedListener {
                android.util.Log.d(RADIO_TAG, "reproduccion directa lista")
                it.start()
            }
            setOnErrorListener { _, what, extra ->
                android.util.Log.d(RADIO_TAG, "reproduccion directa error $what/$extra")
                stop(ctx)
                true
            }
            runCatching { setDataSource(url); prepareAsync() }
                .onFailure { android.util.Log.d(RADIO_TAG, "reproduccion directa fuente: $it"); stop(ctx) }
        }
        sharedSession?.setMetadata(
            MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, name).putString(MediaMetadata.METADATA_KEY_ARTIST, info).build(),
        )
        sharedSession?.setPlaybackState(playbackState(true))
    }

    fun stop(ctx: Context) {
        clearWait(ctx)
        val p = player ?: return
        player = null
        runCatching { p.release() }
        focus?.let { ctx.getSystemService(AudioManager::class.java).abandonAudioFocusRequest(it) }
        focus = null
    }
}

class RadioService : Service() {
    private var player: MediaPlayer? = null
    private var focus: AudioFocusRequest? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val (url, name, info) = radioStation(this) ?: return stopSelfAndNotSticky()
        android.util.Log.d(RADIO_TAG, "start $name")
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("radio", getString(R.string.flag_resume_on_reconnect), NotificationManager.IMPORTANCE_LOW))
        val n = Notification.Builder(this, "radio").setSmallIcon(R.drawable.ic_headphones).setContentTitle(name).setContentText(info).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK) else startForeground(7, n)
        play(url)
        publish(name, info)
        return START_NOT_STICKY
    }

    private fun stopSelfAndNotSticky(): Int { stopSelf(); return START_NOT_STICKY }

    private fun play(url: String) {
        player?.release()
        val am = getSystemService(AudioManager::class.java)
        val attrs = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
        focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener { if (it == AudioManager.AUDIOFOCUS_LOSS) stopSelf() }.build()
        am.requestAudioFocus(focus!!)
        player = MediaPlayer().apply {
            setAudioAttributes(attrs)
            setOnPreparedListener { it.start() }
            setOnErrorListener { _, what, extra -> android.util.Log.d(RADIO_TAG, "error $what/$extra"); stopSelf(); true }
            runCatching { setDataSource(url); prepareAsync() }.onFailure { android.util.Log.d(RADIO_TAG, "fuente: $it"); stopSelf() }
        }
    }

    // La tarjeta nativa de Android Auto muestra la emisora que suena.
    private fun publish(name: String, info: String) {
        sharedSession?.setMetadata(
            MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, name).putString(MediaMetadata.METADATA_KEY_ARTIST, info).build(),
        )
        sharedSession?.setPlaybackState(playbackState(true))
    }

    override fun onDestroy() {
        android.util.Log.d(RADIO_TAG, "stop")
        player?.release()
        player = null
        focus?.let { getSystemService(AudioManager::class.java).abandonAudioFocusRequest(it) }
        super.onDestroy()
    }
}
