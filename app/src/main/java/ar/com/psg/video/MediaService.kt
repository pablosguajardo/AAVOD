package ar.com.psg.video

import android.media.MediaDescription
import android.media.browse.MediaBrowser
import android.os.Bundle
import android.service.media.MediaBrowserService

internal const val MEDIA_ROOT_ID = "root"

// Sitios que ofrece la home (solo los publicos, sin los "dev"). El mediaId de cada item es su URL: al tocarlo en el navegador de medios
// de Android Auto se abre en la pantalla del auto (onPlayFromMediaId), igual que hace la home de la app.
internal val MEDIA_SITES = listOf(
    "YouTube" to "https://www.youtube.com/",
    "Netflix" to "https://www.netflix.com/",
    "Disney+" to "https://www.disneyplus.com/",
    "Prime Video" to "https://www.primevideo.com/",
    "HBO Max" to "https://www.hbomax.com/",
    "Paramount+" to "https://www.paramountplus.com/",
    "DTV GO" to "https://www.directvgo.com/",
    "TikTok" to "https://www.tiktok.com/",
    "Instagram" to "https://www.instagram.com/reels/",
    "Facebook" to "https://www.facebook.com/watch/",
    "Pluto TV" to "https://pluto.tv/watch/live-tv/",
    "Twitch" to "https://www.twitch.tv/",
    "Apple TV+" to "https://tv.apple.com/",
    "Flow" to "https://web.flow.com.ar/",
    "Red Bull TV" to "https://www.redbull.tv/epg",
    "Globe Radio" to "https://gradio.clothpath.com/",
    "Plex" to "https://app.plex.tv/",
    "Stremio" to "https://web.stremio.com/",
)

// Solo se abren ids que son una URL https de la lista: el id llega de otra app (Android Auto).
internal fun mediaSiteUrl(mediaId: String?) = mediaId?.takeIf { id -> MEDIA_SITES.any { it.second == id } }

// Fuente de medios para Android Auto: lista de sitios reproducibles, como el arbol de yt-auto. La reproduccion vive en la pantalla
// de navegacion del auto, asi que elegir un sitio necesita esa pantalla abierta (si no, queda pendiente, ver waitForCar).
class MediaService : MediaBrowserService() {
    override fun onCreate() {
        super.onCreate()
        sessionToken = mediaSession(this).sessionToken
        android.util.Log.d(MEDIA_TAG, "MediaService onCreate pid=${android.os.Process.myPid()}")
    }

    override fun onBind(intent: android.content.Intent?): android.os.IBinder? {
        android.util.Log.d(MEDIA_TAG, "MediaService onBind action=${intent?.action} carLink=${carLink != null}")
        return super.onBind(intent)
    }

    override fun onGetRoot(clientPackageName: String, clientUid: Int, rootHints: Bundle?): BrowserRoot {
        val hints = rootHints?.keySet()?.joinToString { "$it=${rootHints.get(it)}" } ?: "null"
        android.util.Log.d(MEDIA_TAG, "MediaService onGetRoot client=$clientPackageName uid=$clientUid hints=[$hints] sessionActive=${sharedSession?.isActive} carLink=${carLink != null}")
        if (notifyInstall(clientPackageName, installWarningNow())) notifyWrongInstall()
        return BrowserRoot(MEDIA_ROOT_ID, null)
    }

    override fun onLoadChildren(parentId: String, result: Result<MutableList<MediaBrowser.MediaItem>>) {
        android.util.Log.d(MEDIA_TAG, "MediaService onLoadChildren parent=$parentId")
        if (parentId != MEDIA_ROOT_ID) return result.sendResult(mutableListOf())
        val items = MEDIA_SITES.map { (title, url) ->
            MediaBrowser.MediaItem(
                MediaDescription.Builder().setMediaId(url).setTitle(title).build(),
                MediaBrowser.MediaItem.FLAG_PLAYABLE,
            )
        }
        result.sendResult(items.toMutableList())
    }

    override fun onDestroy() {
        android.util.Log.d(MEDIA_TAG, "MediaService onDestroy")
        super.onDestroy()
    }
}
