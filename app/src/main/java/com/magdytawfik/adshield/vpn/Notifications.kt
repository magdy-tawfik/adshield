package com.magdytawfik.adshield.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.magdytawfik.adshield.MainActivity
import com.magdytawfik.adshield.R

/** Notification channel plus the two notifications the service shows: ongoing and stopped. */
object Notifications {

    const val CHANNEL_STATUS = "adshield_status"
    const val ID_ONGOING = 1001
    const val ID_STOPPED = 1002
    const val ID_BOOT = 1003

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_STATUS) != null) return
        val channel = NotificationChannel(
            CHANNEL_STATUS,
            context.getString(R.string.notif_channel_status),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.notif_channel_status_desc)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    fun ongoing(context: Context, blockedToday: Int): Notification {
        val openApp = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            context,
            1,
            Intent(context, AdShieldVpnService::class.java).setAction(AdShieldVpnService.ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_stat_shield)
            .setContentTitle(context.getString(R.string.notif_running_title))
            .setContentText(context.getString(R.string.notif_running_text, blockedToday))
            .setContentIntent(openApp)
            .addAction(0, context.getString(R.string.action_stop), stop)
            .setOngoing(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    fun stopped(context: Context, revoked: Boolean) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val openApp = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_STATUS)
            .setSmallIcon(R.drawable.ic_stat_shield)
            .setContentTitle(
                context.getString(if (revoked) R.string.notif_revoked_title else R.string.notif_stopped_title)
            )
            .setContentText(
                context.getString(if (revoked) R.string.notif_revoked_text else R.string.notif_stopped_text)
            )
            .setContentIntent(openApp)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        manager.notify(ID_STOPPED, notification)
    }
}
