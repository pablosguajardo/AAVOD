package ar.com.psg.video

import android.content.Intent
import androidx.annotation.OptIn
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.annotations.ExperimentalCarApi
import androidx.car.app.media.MediaPlaybackManager
import androidx.car.app.media.model.MediaPlaybackTemplate
import androidx.car.app.model.Header
import androidx.car.app.model.Template
import androidx.car.app.validation.HostValidator
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

// PRUEBA (rama test/media-category): declarar la app tambien como CarAppService de categoria MEDIA, como hace Spotify
// (com.spotify.carapplibrary.androidauto.AndroidAutoService). Hipotesis: Android Auto solo manda el "play" de autoplay al reconectar
// a apps registradas como de medios. La pantalla de navegacion (VideoCarAppService) no se toca.
class MediaCarAppService : CarAppService() {
    override fun createHostValidator() = HostValidator.ALLOW_ALL_HOSTS_VALIDATOR

    override fun onCreateSession() = object : Session() {
        init {
            // La doc de Car App Library pide registrar el token en el Session (ON_CREATE), no en la pantalla.
            lifecycle.addObserver(LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_CREATE) registerToken(carContext)
            })
        }

        override fun onCreateScreen(intent: Intent): Screen {
            android.util.Log.d(MEDIA_TAG, "MediaCarAppService onCreateScreen")
            return MediaPlaybackScreen(carContext)
        }

        // Al abrir desde la tarjeta de medios del sistema (SHOW_MEDIA_PLAYBACK) ya se muestra la unica pantalla.
        override fun onNewIntent(intent: Intent) {
            android.util.Log.d(MEDIA_TAG, "MediaCarAppService onNewIntent action=${intent.action}")
        }
    }
}

@OptIn(ExperimentalCarApi::class)
private fun registerToken(ctx: CarContext) {
    runCatching {
        val token = android.support.v4.media.session.MediaSessionCompat.Token.fromToken(mediaSession(ctx).sessionToken)
        ctx.getCarService(MediaPlaybackManager::class.java).registerMediaPlaybackToken(token)
        android.util.Log.d(MEDIA_TAG, "MediaCarAppService token registrado")
    }.onFailure { android.util.Log.d(MEDIA_TAG, "MediaCarAppService registerMediaPlaybackToken fallo: $it") }
}

@OptIn(ExperimentalCarApi::class)
class MediaPlaybackScreen(ctx: CarContext) : Screen(ctx) {
    override fun onGetTemplate(): Template =
        MediaPlaybackTemplate.Builder().setHeader(Header.Builder().setTitle("AA Video on Demand").build()).build()
}
