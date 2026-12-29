package ar.com.psg.video

import android.content.Intent
import androidx.annotation.OptIn
import androidx.car.app.CarAppService
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.annotations.ExperimentalCarApi
import androidx.car.app.media.MediaPlaybackManager
import androidx.car.app.model.Header
import androidx.car.app.model.Template
import androidx.car.app.media.model.MediaPlaybackTemplate
import androidx.car.app.validation.HostValidator

// PRUEBA (rama test/media-category): declarar la app tambien como CarAppService de categoria MEDIA, como hace Spotify
// (com.spotify.carapplibrary.androidauto.AndroidAutoService). Hipotesis: Android Auto solo manda el "play" de autoplay al reconectar
// a apps registradas como de medios. La pantalla de navegacion (VideoCarAppService) no se toca.
class MediaCarAppService : CarAppService() {
    override fun createHostValidator() = HostValidator.ALLOW_ALL_HOSTS_VALIDATOR

    override fun onCreateSession() = object : Session() {
        override fun onCreateScreen(intent: Intent): Screen {
            android.util.Log.d(MEDIA_TAG, "MediaCarAppService onCreateScreen")
            return MediaPlaybackScreen(carContext)
        }
    }
}

@OptIn(ExperimentalCarApi::class)
class MediaPlaybackScreen(ctx: androidx.car.app.CarContext) : Screen(ctx) {
    init {
        // La sesion de medios compartida (la misma de la radio y la pantalla del auto) es la que el host usa para los controles.
        runCatching {
            carContext.getCarService(MediaPlaybackManager::class.java).registerMediaPlaybackToken(mediaSession(ctx).sessionToken.let {
                android.support.v4.media.session.MediaSessionCompat.Token.fromToken(it)
            })
        }.onFailure { android.util.Log.d(MEDIA_TAG, "MediaCarAppService registerMediaPlaybackToken fallo: $it") }
    }

    override fun onGetTemplate(): Template =
        MediaPlaybackTemplate.Builder().setHeader(Header.Builder().setTitle("AA Video on Demand").build()).build()
}
