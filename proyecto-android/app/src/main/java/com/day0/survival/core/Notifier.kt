package com.day0.survival.core

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.day0.survival.MainActivity
import com.day0.survival.R

object Notifier {
    const val CH_SERVICE = "day0_service"
    const val CH_ALERT = "day0_alerts"
    const val CH_SOS = "day0_sos"
    const val ID_SERVICE = 1001
    const val ID_SOS = 1002
    private var alertId = 2000

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CH_SERVICE, "Vigilancia Day0", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Notificación permanente mientras Day0 vigila sensores y malla"
            setShowBadge(false)
        })
        nm.createNotificationChannel(NotificationChannel(CH_ALERT, "Alertas", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Alertas de situación, suministros y meteorología"
        })
        nm.createNotificationChannel(NotificationChannel(CH_SOS, "SOS y emergencias", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "SOS propios y recibidos por la malla"
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 600, 300, 600, 300, 600)
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
            )
        })
    }

    fun openApp(ctx: Context, extra: String? = null): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            if (extra != null) putExtra("open", extra)
        }
        return PendingIntent.getActivity(ctx, extra.hashCode(), i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    fun serviceNotification(ctx: Context, text: String, sosActive: Boolean, actionSos: PendingIntent, actionStop: PendingIntent): Notification =
        NotificationCompat.Builder(ctx, CH_SERVICE)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(if (sosActive) "🆘 SOS ACTIVO" else "Day0 vigilando")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openApp(ctx))
            .addAction(0, "SOS", actionSos)
            .addAction(0, "Detener", actionStop)
            .build()

    fun post(ctx: Context, channel: String, id: Int?, title: String, text: String, open: String? = null) {
        if (!Perms.notifications(ctx)) return
        val n = NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(if (channel == CH_SOS) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .setContentIntent(openApp(ctx, open))
            .build()
        try { NotificationManagerCompat.from(ctx).notify(id ?: alertId++, n) } catch (_: SecurityException) { }
    }
}
