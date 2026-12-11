package de.momanufaktur.modisplaycolor

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings

/** Entscheidet, welcher Modus den Filter zeichnet. Bedienungshilfe hat Vorrang. */
object FilterManager {

    fun isA11yEnabled(ctx: Context): Boolean {
        val list = Settings.Secure.getString(
            ctx.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false
        val me = ComponentName(ctx, FilterAccessibilityService::class.java)
        return list.split(':').any { ComponentName.unflattenFromString(it) == me }
    }

    /** @return false, wenn der Filter an sein soll, aber nicht gestartet werden konnte. */
    fun apply(ctx: Context): Boolean {
        val c = ctx.applicationContext
        val st = Prefs.state(c)

        if (FilterAccessibilityService.running) {
            OverlayService.stop(c)
            FilterAccessibilityService.instance?.refresh()
            return true
        }
        if (!st.enabled) {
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
