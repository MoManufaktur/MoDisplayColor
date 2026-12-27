package de.momanufaktur.modisplaycolor

import android.content.Context
import android.content.Intent
import android.provider.Settings

/** Startet/stoppt den Dienst passend zu den Einstellungen (Filter und/oder Statistik). */
object FilterManager {

    /** @return false, wenn der Filter an sein soll, aber nicht gestartet werden konnte. */
    fun apply(ctx: Context): Boolean {
        val c = ctx.applicationContext
        if (Prefs.isExited(c)) {
            OverlayService.stop(c)
            return true
        }
        val st = Prefs.state(c)
        val canDraw = Settings.canDrawOverlays(c)
        val wantFilter = st.enabled && canDraw
        val wantStats = Stats.trackingEnabled(c) && ForegroundDetector.hasAccess(c)
        val ok = !st.enabled || canDraw
        if (!wantFilter && !wantStats) {
            OverlayService.stop(c)
            return ok
        }
        if (OverlayService.running) return ok
        return try {
            c.startForegroundService(Intent(c, OverlayService::class.java))
            ok
        } catch (_: Exception) {
            false
        }
    }
}
