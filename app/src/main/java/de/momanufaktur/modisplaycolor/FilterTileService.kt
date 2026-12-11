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
        if (turnOn && !Settings.canDrawOverlays(this) && !FilterAccessibilityService.running) {
            openApp()
            return
        }
        if (!turnOn) offerAutoPause()
        Prefs.setEnabled(this, turnOn)
        if (!FilterManager.apply(this)) openApp()
        updateTile()
    }

    /** Filter wurde in einer App ausgeschaltet → vermutlich stört er dort. Auto-Pause anbieten. */
    private fun offerAutoPause() {
        val pkg = Foreground.pkg ?: ForegroundDetector.current(this) ?: return
        if (pkg == packageName || AppRules.isIgnoredWindow(this, pkg)) return
        if (AppRules.shouldPause(this, pkg) || AppRules.isLauncher(this, pkg)) return
        PauseNotifier.suggest(this, pkg)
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
