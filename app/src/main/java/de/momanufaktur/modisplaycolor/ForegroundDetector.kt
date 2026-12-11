package de.momanufaktur.modisplaycolor

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.Process
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Erkennt die Vordergrund-App über den Nutzungszugriff (ohne Bedienungshilfe). */
object ForegroundDetector {

    // Großes Zeitfenster: manche Hersteller (z. B. Huawei/EMUI) melden Ereignisse verspätet
    private const val WINDOW_MS = 120_000L

    private var last: String? = null
    private var lastTs = 0L

    /** Verlauf der zuletzt erkannten Apps (für die Fehlersuche in der App). */
    val history = ArrayDeque<String>()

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

    /** Neueste „App in den Vordergrund"-Meldung, sonst die zuletzt bekannte App. */
    @Suppress("DEPRECATION")
    fun current(c: Context): String? {
        if (!hasAccess(c)) return null
        val usm = c.getSystemService(UsageStatsManager::class.java) ?: return last
        val now = System.currentTimeMillis()
        try {
            val events = usm.queryEvents(now - WINDOW_MS, now)
            val e = UsageEvents.Event()
            var pkg: String? = null
            var ts = 0L
            while (events.hasNextEvent()) {
                events.getNextEvent(e)
                // MOVE_TO_FOREGROUND == ACTIVITY_RESUMED (1); nach Zeitstempel, nicht nach Reihenfolge
                if (e.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND && e.timeStamp >= ts) {
                    pkg = e.packageName
                    ts = e.timeStamp
                }
            }
            if (pkg != null && ts >= lastTs && (pkg != last || ts > lastTs)) {
                if (pkg != last) remember(c, pkg)
                last = pkg
                lastTs = ts
            }
        } catch (_: Exception) {
        }
        return last
    }

    private fun remember(c: Context, pkg: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.GERMANY).format(Date())
        history.addFirst("$time  ${AppRules.label(c, pkg)}")
        while (history.size > 6) history.removeLast()
    }
}
