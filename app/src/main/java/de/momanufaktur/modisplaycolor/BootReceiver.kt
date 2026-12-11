package de.momanufaktur.modisplaycolor

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Nach Neustart/Update den Filter wieder einschalten (wenn gewünscht). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!Prefs.autostart(context)) {
            Prefs.setEnabled(context, false)
            FilterManager.apply(context) // Statistik läuft ggf. trotzdem weiter
            return
        }
        if (intent.action == Intent.ACTION_BOOT_COMPLETED && Prefs.state(context).enabled) {
            Stats.inc(context, "neustart_geraet")
        }
        FilterManager.apply(context)
    }
}
