package de.momanufaktur.modisplaycolor

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.MotionEvent
import android.view.View
import android.widget.Toast
import kotlin.random.Random

/**
 * Spenden – gleiches Prinzip wie in MoCam:
 * - Popup beim allerersten Start, danach zufällig bei jedem 5. bis 10. Start
 * - Spenden-Button öffnet immer PayPal
 * - Versteckt: Button 10 s halten (doppeltes Summen), dann innerhalb von 8 s dreimal kurz tippen
 *   → Spenden-Popup aus (bzw. wieder an)
 */
object Donate {
    const val DONATE_URL = "https://www.paypal.com/donate/?hosted_button_id=PFE8KWFRX3F7S"
    const val GITHUB_URL = "https://github.com/MoManufaktur/MoDisplayColor"

    private fun prefs(c: Context) =
        c.applicationContext.getSharedPreferences("modisplaycolor_donate", Context.MODE_PRIVATE)

    /** Bei jedem App-Start (nach dem Entsperren) aufrufen. */
    fun maybeShow(a: Activity) {
        val p = prefs(a)
        if (p.getBoolean("disabled", false)) return
        if (!p.getBoolean("firstShown", false)) {
            p.edit().putBoolean("firstShown", true).putInt("opens", 0)
                .putInt("target", Random.nextInt(5, 11)).apply()
            a.window.decorView.postDelayed({ if (!a.isFinishing) showDialog(a) }, 1500)
            return
        }
        val opens = p.getInt("opens", 0) + 1
        var target = p.getInt("target", 0)
        if (target == 0) target = Random.nextInt(5, 11)
        if (opens < target) {
            p.edit().putInt("opens", opens).putInt("target", target).apply()
            return
        }
        p.edit().putInt("opens", 0).putInt("target", Random.nextInt(5, 11)).apply()
        a.window.decorView.postDelayed({ if (!a.isFinishing) showDialog(a) }, 1200)
    }

    fun showDialog(a: Activity) {
        Stats.inc(a, "spenden_popup")
        AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("💛 MoDisplayColor ist Open Source")
            .setMessage(
                "MoDisplayColor ist kostenlos, ohne Werbung und ohne Tracking. Der komplette Quellcode " +
                    "liegt offen auf GitHub.\n\nDas Projekt lebt von Spenden – jeder kleine Betrag " +
                    "hilft, neue Funktionen zu entwickeln und die App zu pflegen. Danke!"
            )
            .setPositiveButton("Spenden") { _, _ -> open(a, DONATE_URL) }
            .setNeutralButton("GitHub") { _, _ -> open(a, GITHUB_URL) }
            .setNegativeButton("Später", null)
            .show()
    }

    /** Wird vor dem Öffnen externer Seiten aufgerufen (z. B. damit die Elternsperre nicht neu sperrt). */
    var beforeExternal: (() -> Unit)? = null

    fun open(a: Activity, url: String) {
        if (url == DONATE_URL) Stats.inc(a, "spenden_geoeffnet")
        try {
            beforeExternal?.invoke()
            a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (_: Exception) {
            Toast.makeText(a, "Kein Browser gefunden", Toast.LENGTH_SHORT).show()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun attachGesture(a: Activity, v: View) {
        val h = Handler(Looper.getMainLooper())
        var downAt = 0L
        var armedAt = 0L      // Zeitpunkt, an dem die 10 s erreicht wurden
        var armedNow = false  // in diesem Druck scharf geschaltet
        var taps = 0
        // Nach 10 s Halten – noch während der Finger liegt, damit man spürt, wann man loslassen kann
        val arm = Runnable {
            armedNow = true
            armedAt = SystemClock.uptimeMillis()
            taps = 0
            vibrate(a, longArrayOf(0, 60, 80, 60)) // doppeltes Summen = scharf
        }
        v.setOnClickListener(null)
        v.setOnTouchListener { view, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downAt = e.eventTime
                    armedNow = false
                    view.parent?.requestDisallowInterceptTouchEvent(true) // Scrollen darf das Halten nicht abbrechen
                    view.isPressed = true
                    h.postDelayed(arm, 10_000L)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    h.removeCallbacks(arm)
                    view.isPressed = false
                    val held = e.eventTime - downAt
                    val now = e.eventTime
                    when {
                        armedNow -> Unit
                        e.actionMasked == MotionEvent.ACTION_CANCEL -> Unit
                        armedAt > 0L && now - armedAt <= 8_000L && held < 800L -> {
                            taps++
                            vibrate(a, longArrayOf(0, 35))
                            if (taps >= 3) {
                                armedAt = 0L
                                taps = 0
                                vibrate(a, longArrayOf(0, 200))
                                togglePopup(a)
                            }
                        }
                        else -> {
                            armedAt = 0L
                            taps = 0
                            view.performClick()
                            open(a, DONATE_URL)
                        }
                    }
                }
            }
            true
        }
    }

    private fun togglePopup(a: Activity) {
        val p = prefs(a)
        val disabled = !p.getBoolean("disabled", false)
        p.edit().putBoolean("disabled", disabled).putInt("opens", 0).apply()
        AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(if (disabled) "🔕 Spenden-Popup deaktiviert" else "🔔 Spenden-Popup aktiviert")
            .setMessage(
                if (disabled) "Das Spenden-Popup beim App-Start wurde deaktiviert. Der Spenden-Button funktioniert weiterhin."
                else "Das Spenden-Popup erscheint wieder zufällig bei jedem 5. bis 10. App-Start."
            )
            .setPositiveButton("OK", null)
            .show()
    }

    /** Vibration direkt über den Motor – unabhängig von der Huawei-Einstellung „Vibration bei Berührung“. */
    @Suppress("DEPRECATION")
    private fun vibrate(c: Context, pattern: LongArray) {
        try {
            val vib = if (Build.VERSION.SDK_INT >= 31)
                c.getSystemService(VibratorManager::class.java).defaultVibrator
            else c.getSystemService(Vibrator::class.java)
            vib.vibrate(VibrationEffect.createWaveform(pattern, -1))
        } catch (_: Exception) {
        }
    }
}
