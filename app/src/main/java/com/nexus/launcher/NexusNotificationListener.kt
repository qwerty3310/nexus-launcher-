package com.nexus.launcher

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.nexus.launcher.data.NotificationBadges

/**
 * Tells the launcher which apps have a notification at the moment. Only the names of the apps are used
 * (for the orange mark on their shortcuts); the content of notifications is never read.
 * Ongoing notifications (music players, navigation, ...) do not count.
 */
class NexusNotificationListener : NotificationListenerService() {
    override fun onListenerConnected() {
        refresh()
    }

    override fun onListenerDisconnected() {
        NotificationBadges.packages.value = emptySet()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        refresh()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        refresh()
    }

    private fun refresh() {
        val active = try {
            activeNotifications
        } catch (_: Exception) {
            null
        } ?: return
        NotificationBadges.packages.value = active
            .filter { !it.isOngoing && it.packageName != packageName }
            .mapTo(HashSet()) { it.packageName }
    }
}
