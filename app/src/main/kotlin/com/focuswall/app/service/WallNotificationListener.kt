package com.focuswall.app.service

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.focuswall.app.core.Blocker
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/** Removes new notifications of blocked apps. Reads only which app posted them and their category. */
@AndroidEntryPoint
class WallNotificationListener : NotificationListenerService() {
    @Inject lateinit var blocker: Blocker

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (!sbn.isClearable || sbn.notification.category in NEVER_HIDDEN) return
        if (blocker.shouldHideNotification(sbn.packageName)) cancelNotification(sbn.key)
    }

    private companion object {
        val NEVER_HIDDEN = setOf(Notification.CATEGORY_CALL, Notification.CATEGORY_ALARM, Notification.CATEGORY_MISSED_CALL)
    }
}
