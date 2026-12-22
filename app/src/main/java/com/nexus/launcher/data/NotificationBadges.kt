package com.nexus.launcher.data

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.core.app.NotificationManagerCompat

/** Apps that have a notification right now. Filled by NexusNotificationListener, read by the UI. */
object NotificationBadges {
    val packages = mutableStateOf<Set<String>>(emptySet())
}

/** True when the user allowed NEXUS in Android's "Notification access" list. */
fun hasNotificationAccess(context: Context): Boolean =
    NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
