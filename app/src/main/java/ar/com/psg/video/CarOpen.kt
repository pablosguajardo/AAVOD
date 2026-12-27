package ar.com.psg.video

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.car.app.notification.CarAppExtender
import androidx.car.app.notification.CarPendingIntent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

// EXPERIMENTO: sin pantalla del auto, un play/anterior/siguiente (que no sea radio) publica una notificacion para el auto. Al tocarla,
// Android Auto abre esta app (CarPendingIntent -> VideoCarAppService). Mismo patron que AAAI-Priv (AutoUpdateNotifier), que si llega al
// auto: canal IMPORTANCE_HIGH + CATEGORY_REMINDER + CarAppExtender con titulo, texto, icono, intent y channelId.
internal const val OPEN_TAG = "AAVODopen"
private const val OPEN_CHANNEL = "open_car"
private const val OPEN_ID = 8

// True si el usuario puede recibir notificaciones de la app (permiso concedido y no bloqueadas).
internal fun notificationsOn(ctx: Context) =
    NotificationManagerCompat.from(ctx).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

internal fun notifyOpenCar(ctx: Context) {
    runCatching {
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            android.util.Log.d(OPEN_TAG, "sin permiso POST_NOTIFICATIONS")
            return
        }
        val title = ctx.getString(R.string.notif_open_title)
        val body = ctx.getString(R.string.notif_open_text)
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(OPEN_CHANNEL, title, NotificationManager.IMPORTANCE_HIGH))
        val carTap = CarPendingIntent.getCarApp(
            ctx,
            OPEN_ID,
            Intent(Intent.ACTION_VIEW).setComponent(ComponentName(ctx, VideoCarAppService::class.java)),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val n = NotificationCompat.Builder(ctx, OPEN_CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .extend(
                CarAppExtender.Builder()
                    .setContentTitle(title)
                    .setContentText(body)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentIntent(carTap)
                    .setImportance(NotificationManagerCompat.IMPORTANCE_HIGH)
                    .setChannelId(OPEN_CHANNEL)
                    .build(),
            )
            .build()
        // Un ID fijo: cada pulsacion reemplaza la anterior en vez de acumular avisos.
        NotificationManagerCompat.from(ctx).notify(OPEN_ID, n)
        android.util.Log.d(OPEN_TAG, "notificacion publicada")
    }.onFailure { android.util.Log.d(OPEN_TAG, "no se pudo publicar: $it") }
}

internal fun cancelOpenCar(ctx: Context) {
    runCatching { ctx.getSystemService(NotificationManager::class.java).cancel(OPEN_ID) }
}
