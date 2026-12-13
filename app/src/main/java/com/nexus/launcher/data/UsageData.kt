package com.nexus.launcher.data

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Process

data class UsageInfo(val lastUsed: Long, val launches: Int)

/** True when the user granted "Usage access" to NEXUS in Android settings. */
fun hasUsageAccess(context: Context): Boolean = try {
    val ops = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
    ops.unsafeCheckOpNoThrow(
        AppOpsManager.OPSTR_GET_USAGE_STATS,
        Process.myUid(),
        context.packageName,
    ) == AppOpsManager.MODE_ALLOWED
} catch (_: Exception) {
    false
}

/** Real usage numbers from Android: last launch time and number of launches in the last 30 days. */
fun loadUsage(context: Context): Map<String, UsageInfo> {
    val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return emptyMap()
    val now = System.currentTimeMillis()
    val monthAgo = now - 30L * 24L * 60L * 60L * 1000L
    val yearAgo = now - 365L * 24L * 60L * 60L * 1000L
    val last = HashMap<String, Long>()
    val counts = HashMap<String, Int>()
    try {
        val aggregated = usm.queryAndAggregateUsageStats(yearAgo, now)
        for ((pkg, stats) in aggregated) last[pkg] = stats.lastTimeUsed
    } catch (_: Exception) {
    }
    try {
        val events = usm.queryEvents(monthAgo, now)
        val event = UsageEvents.Event()
        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED) {
                val pkg = event.packageName
                counts[pkg] = (counts[pkg] ?: 0) + 1
                if (event.timeStamp > (last[pkg] ?: 0L)) last[pkg] = event.timeStamp
            }
        }
    } catch (_: Exception) {
    }
    val result = HashMap<String, UsageInfo>()
    for (pkg in last.keys + counts.keys) {
        result[pkg] = UsageInfo(last[pkg] ?: 0L, counts[pkg] ?: 0)
    }
    return result
}
