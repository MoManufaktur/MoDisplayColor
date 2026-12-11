package de.momanufaktur.modisplaycolor

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process

/** Vordergrund-App im Overlay-Modus über den Nutzungszugriff (ohne Bedienungshilfe). */
object ForegroundDetector {

    private var last: String? = null

    @Suppress("DEPRECATION")
    fun hasAccess(c: Context): Boolean {
        val ops = c.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = if (Build.VERSION.SDK_INT >= 29) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName)
        } else {
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName)
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    @Suppress("DEPRECATION")
    fun current(c: Context): String? {
        if (!hasAccess(c)) return null
        val usm = c.getSystemService(UsageStatsManager::class.java) ?: return last
        val now = System.currentTimeMillis()
        return try {
            val events = usm.queryEvents(now - 10_000, now)
            val e = UsageEvents.Event()
            var pkg: String? = null
            while (events.hasNextEvent()) {
                events.getNextEvent(e)
                // MOVE_TO_FOREGROUND == ACTIVITY_RESUMED (1)
                if (e.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) pkg = e.packageName
            }
            if (pkg != null) last = pkg
            last
        } catch (_: Exception) {
            last
        }
    }
}
