package com.focuswall.app.core

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.focuswall.app.R
import com.focuswall.app.ui.MainActivity

object Notifications {
    private const val STATUS = "status"
    private const val EVENTS = "events"
    const val STATUS_ID = 1
    private const val EVENT_ID = 2

    fun createChannels(context: Context) {
        val c = context.localized()
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(STATUS, c.getString(R.string.channel_status), NotificationManager.IMPORTANCE_MIN)
                .apply { setShowBadge(false) },
        )
        manager.createNotificationChannel(
            NotificationChannel(EVENTS, c.getString(R.string.channel_events), NotificationManager.IMPORTANCE_DEFAULT),
        )
    }

    private fun open(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun status(context: Context): Notification = NotificationCompat.Builder(context, STATUS)
        .setSmallIcon(R.drawable.ic_status)
        .setContentTitle(context.localized().getString(R.string.notify_status_title))
        .setContentText(context.localized().getString(R.string.notify_status_text))
        .setContentIntent(open(context))
        .setOngoing(true)
        .setSilent(true)
        .setPriority(NotificationCompat.PRIORITY_MIN)
        .build()

    @SuppressLint("MissingPermission")
    fun event(context: Context, @StringRes title: Int, @StringRes text: Int) {
        if (!Permissions.postNotifications(context)) return
        val c = context.localized()
        val notification = NotificationCompat.Builder(context, EVENTS)
            .setSmallIcon(R.drawable.ic_status)
            .setContentTitle(c.getString(title))
            .setContentText(c.getString(text))
            .setContentIntent(open(context))
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(EVENT_ID, notification)
    }
}
