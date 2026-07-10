package com.ftracker.mobile.core.notifications

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class FtrackerNotificationListener : NotificationListenerService() {
    override fun onNotificationPosted(statusBarNotification: StatusBarNotification): Unit {
        if (statusBarNotification.packageName == packageName) {
            return
        }
        val extras = statusBarNotification.notification.extras
        val title: String = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text: String = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val capturedNotification = CapturedNotification(
            key = statusBarNotification.key,
            packageName = statusBarNotification.packageName,
            title = title,
            text = text,
            postedAtEpochMs = statusBarNotification.postTime
        )
        NotificationEventBus.publish(capturedNotification)
    }
}
