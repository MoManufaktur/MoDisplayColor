package de.momanufaktur.modisplaycolor

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Kachel in den Schnelleinstellungen: Filter an/aus. */
class FilterTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        val turnOn = !Prefs.state(this).enabled
        Stats.inc(this, "kachel")
        // Nach EXIT: erst die App öffnen (ggf. mit Passwort), dann läuft alles wieder
        if (Prefs.isExited(this)) {
            openApp()
            return
        }
        // Elternsperre: Ausschalten nur über die App mit Passwort
        if (!turnOn && ParentLock.isEnabled(this)) {
            Stats.inc(this, "kachel_gesperrt")
            openApp()
            return
        }
        if (turnOn && !Settings.canDrawOverlays(this)) {
            openApp()
            return
        }
        Prefs.setEnabled(this, turnOn)
        Stats.inc(this, if (turnOn) "filter_an" else "filter_aus")
        if (!FilterManager.apply(this)) openApp()
        updateTile()
    }

    private fun updateTile() {
        val t = qsTile ?: return
        t.state = if (Prefs.state(this).enabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        t.updateTile()
    }

    @Suppress("DEPRECATION")
    private fun openApp() {
        val i = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(
                PendingIntent.getActivity(this, 0, i, PendingIntent.FLAG_IMMUTABLE)
            )
        } else {
            startActivityAndCollapse(i)
        }
    }
}
