package de.momanufaktur.modisplaycolor

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Knöpfe in den Pause-Benachrichtigungen. */
class ActionReceiver : BroadcastReceiver() {
    companion object {
        const val ALLOW = "de.momanufaktur.modisplaycolor.ALLOW_APP"
        const val EXCLUDE = "de.momanufaktur.modisplaycolor.EXCLUDE_APP"
        const val EXTRA_PKG = "pkg"
    }

    override fun onReceive(context: Context, intent: Intent) {
        val pkg = intent.getStringExtra(EXTRA_PKG) ?: return
        when (intent.action) {
            ALLOW -> {
                AppRules.setPaused(context, pkg, false)
                PauseNotifier.cancelPause(context)
            }
            EXCLUDE -> {
                AppRules.setPaused(context, pkg, true)
                Prefs.setEnabled(context, true)
                PauseNotifier.cancel(context, PauseNotifier.ID_SUGGEST)
                FilterManager.apply(context)
            }
        }
    }
}
