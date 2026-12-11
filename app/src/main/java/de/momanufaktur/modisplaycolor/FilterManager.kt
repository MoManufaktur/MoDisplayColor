package de.momanufaktur.modisplaycolor

import android.content.Context
import android.content.Intent
import android.provider.Settings

/** Startet/stoppt den Overlay-Dienst passend zu den Einstellungen. */
object FilterManager {

    /** @return false, wenn der Filter an sein soll, aber nicht gestartet werden konnte. */
    fun apply(ctx: Context): Boolean {
        val c = ctx.applicationContext
        if (!Prefs.state(c).enabled) {
            OverlayService.stop(c)
            return true
        }
        if (!Settings.canDrawOverlays(c)) return false
        if (OverlayService.running) return true
        return try {
            c.startForegroundService(Intent(c, OverlayService::class.java))
            true
        } catch (_: Exception) {
            false
        }
    }
}
