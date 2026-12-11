package de.momanufaktur.modisplaycolor

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.SharedPreferences
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent

/**
 * Modus „Bedienungshilfe" (empfohlen): Das Overlay deckt auch Statusleiste,
 * Navigationsleiste und Sperrbildschirm ab, Berührungen gehen bei jeder Stärke durch,
 * und Android beendet den Dienst praktisch nie.
 * Ausgewertet wird nur, WELCHE App im Vordergrund ist (für die Auto-Pause) –
 * keine Bildschirminhalte, keine Eingaben.
 */
class FilterAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var running = false

        @Volatile
        var instance: FilterAccessibilityService? = null
    }

    private var controller: OverlayController? = null
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> refresh() }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        running = true
        controller = OverlayController(
            this, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, 0.97f
        )
        Prefs.get(this).registerOnSharedPreferenceChangeListener(listener)
        OverlayService.stop(this)
        refresh()
    }

    fun refresh() {
        val st = Prefs.state(this)
        val pkg = Foreground.pkg
        val pause = st.enabled && AppRules.shouldPause(this, pkg)
        controller?.apply(if (pause) st.copy(enabled = false) else st)
        PauseNotifier.update(this, if (pause) pkg else null)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        // Eigene Fenster (z. B. das Overlay selbst) nur zählen, wenn es die App-Oberfläche ist
        if (pkg == packageName && event.className?.toString() != MainActivity::class.java.name) return
        if (AppRules.isIgnoredWindow(this, pkg)) return
        if (pkg == Foreground.pkg) return
        Foreground.pkg = pkg
        refresh()
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        cleanup()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    private fun cleanup() {
        if (!running) return
        Prefs.get(this).unregisterOnSharedPreferenceChangeListener(listener)
        controller?.hide()
        controller = null
        PauseNotifier.update(this, null)
        running = false
        instance = null
    }
}
