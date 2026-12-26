package ar.com.psg.video

import android.content.Context
import android.content.Intent
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Bundle
import android.webkit.WebView
import androidx.car.app.CarAppService
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.connection.CarConnection
import androidx.car.app.validation.HostValidator
import kotlin.concurrent.thread

class VideoCarAppService : CarAppService() {
    override fun createHostValidator() = HostValidator.ALLOW_ALL_HOSTS_VALIDATOR

    override fun onCreate() {
        super.onCreate()
        if (!watchingConnection) CarConnection(applicationContext).type.observeForever { onCarConnection(it, flag(applicationContext, "resumeOnReconnect")) }
        watchingConnection = true
    }

    override fun onCreateSession() = object : Session() {
        init { if (notifyOnSession(applicationContext.installWarningNow())) applicationContext.notifyWrongInstall() }

        override fun onCreateScreen(intent: Intent): Screen = PlayerScreen(carContext)
    }
}

internal var sharedSession: MediaSession? = null

internal var pageUrl = ""

internal const val MEDIA_TAG = "AAVODmedia"

// Diagnostico (sin cambio de comportamiento): resume una tecla de medios recibida por la sesion.
internal fun mediaKeySummary(i: Intent): String {
    @Suppress("DEPRECATION")
    val k = i.getParcelableExtra<android.view.KeyEvent>(Intent.EXTRA_KEY_EVENT) ?: return "sin KeyEvent"
    return "${android.view.KeyEvent.keyCodeToString(k.keyCode)} act=${k.action} rep=${k.repeatCount} flags=${k.flags} src=${k.source} dev=${k.deviceId}"
}

internal fun onCarConnection(type: Int, resume: Boolean = false) {
    // runCatching: en los tests JVM android.util.Log no esta disponible.
    runCatching { android.util.Log.d(MEDIA_TAG, "onCarConnection type=$type resume=$resume carLink=${carLink != null} pending=${pendingUrl != null} sessionActive=${sharedSession?.isActive}") }
    if (type != CarConnection.CONNECTION_TYPE_NOT_CONNECTED || resume) return
    pageUrl = ""
    resumeAt = null
    sharedSession?.setMetadata(null)
    sharedSession?.setPlaybackState(if (pendingUrl != null) waitingForCar() else playbackState(false))
}

private var watchingConnection = false

internal var pendingUrl: String? = null

internal var resumeAt: Pair<String, Int>? = null

internal var carLink: PlayerScreen? = null

internal fun webViewBounds(w: Int, h: Int, area: List<Int>?): List<Int> {
    val full = listOf(0, 0, w, h)
    val (l, t, r, b) = area ?: return full
    val bounds = listOf(
        if (l > w / 3) l.coerceAtMost(w) else 0,
        if (t > h / 3) t.coerceAtMost(h) else 0,
        if (w - r > w / 3) r.coerceAtLeast(0) else w,
        if (h - b > h / 3) b.coerceAtLeast(0) else h,
    )
    return if (bounds[0] < bounds[2] && bounds[1] < bounds[3]) bounds else full
}

// Sin pantalla del auto: no hace nada (igual que antes), pero deja rastro de que la tecla llego a nuestra sesion.
internal val idleCallback = object : MediaSession.Callback() {
    override fun onMediaButtonEvent(i: Intent): Boolean {
        android.util.Log.d(MEDIA_TAG, "IDLE onMediaButtonEvent ${mediaKeySummary(i)} carLink=${carLink != null}")
        return super.onMediaButtonEvent(i)
    }

    override fun onPlay() { android.util.Log.d(MEDIA_TAG, "IDLE onPlay") }
    override fun onPause() { android.util.Log.d(MEDIA_TAG, "IDLE onPause") }
    override fun onPlayFromMediaId(mediaId: String?, extras: Bundle?) {
        android.util.Log.d(MEDIA_TAG, "IDLE onPlayFromMediaId id=$mediaId")
        mediaSiteUrl(mediaId)?.let(::waitForCar)
    }
    override fun onSkipToNext() { android.util.Log.d(MEDIA_TAG, "IDLE onSkipToNext") }
    override fun onSkipToPrevious() { android.util.Log.d(MEDIA_TAG, "IDLE onSkipToPrevious") }
}

internal fun waitForCar(url: String) {
    pendingUrl = url
    sharedSession?.setPlaybackState(waitingForCar())
}

private lateinit var appContext: Context

internal fun waitingForCar() = PlaybackState.Builder()
    .setState(PlaybackState.STATE_ERROR, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 0f)
    .setErrorMessage(appContext.getString(R.string.open_car_to_play))
    .build()

internal fun carPlaying() = carLink?.hasPlayer == true

internal fun mediaSession(ctx: Context) = sharedSession
    ?: MediaSession(ctx.applicationContext.also { appContext = it }, "AA-Video-on-Demand").also {
        it.setCallback(idleCallback)
        it.setPlaybackState(playbackState(false))
        it.isActive = true
        sharedSession = it
        android.util.Log.d(MEDIA_TAG, "MediaSession creada pid=${android.os.Process.myPid()} token=${it.sessionToken}")
    }

internal const val REWIND = "rewind"
internal const val FORWARD = "forward"

internal fun playbackState(playing: Boolean, positionMs: Long = PlaybackState.PLAYBACK_POSITION_UNKNOWN, rate: Float = 1f): PlaybackState =
    PlaybackState.Builder()
        .setActions(
            PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                PlaybackState.ACTION_PLAY_FROM_MEDIA_ID or PlaybackState.ACTION_PLAY_FROM_SEARCH
        )
        .addCustomAction(PlaybackState.CustomAction.Builder(REWIND, appContext.getString(R.string.rewind_10), R.drawable.ic_rewind).build())
        .addCustomAction(PlaybackState.CustomAction.Builder(FORWARD, appContext.getString(R.string.forward_10), R.drawable.ic_forward).build())
        .setState(if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, positionMs, rate)
        .build()
