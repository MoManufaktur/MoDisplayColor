package de.momanufaktur.modisplaycolor

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import kotlin.math.roundToInt

/** Ein Filterzustand. Farbe = RGB, Intensität/Abdunkeln = 0..100 %. */
data class FilterState(
    val enabled: Boolean,
    val color: Int,
    val intensity: Int,
    val dim: Int,
) {
    /**
     * Ergebnis auf dem Display: erst die Farbe mit Deckkraft t darüber, dann mit d abdunkeln.
     *   Pixel' = Pixel·(1−t)(1−d) + Farbe·t·(1−d)
     * Das ist genau EIN Fenster mit Fenster-Alpha A und Farbe C:
     *   A = 1 − (1−t)(1−d),  C = Farbe·t·(1−d)/A
     * (Fenster-Alpha ist wichtig: Android 12+ lässt Berührungen nur durch Overlays mit Alpha ≤ 0,8.)
     */
    fun windowAlpha(): Float {
        val t = intensity / 100f
        val d = dim / 100f
        return 1f - (1f - t) * (1f - d)
    }

    fun drawColor(): Int {
        val a = windowAlpha()
        if (a <= 0f) return Color.BLACK
        val k = (intensity / 100f) * (1f - dim / 100f) / a
        fun ch(v: Int) = (v * k).roundToInt().coerceIn(0, 255)
        return Color.rgb(ch(Color.red(color)), ch(Color.green(color)), ch(Color.blue(color)))
    }
}

object Prefs {
    private const val NAME = "mofilter"
    const val ENABLED = "enabled"
    const val COLOR = "color"
    const val INTENSITY = "intensity"
    const val DIM = "dim"
    const val AUTOSTART = "autostart"

    const val DEFAULT_COLOR = 0xFFFF8C00.toInt() // Bernstein / Nachtlicht

    fun get(c: Context): SharedPreferences =
        c.applicationContext.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    fun state(c: Context): FilterState {
        val p = get(c)
        return FilterState(
            enabled = p.getBoolean(ENABLED, false),
            color = p.getInt(COLOR, DEFAULT_COLOR),
            intensity = p.getInt(INTENSITY, 30),
            dim = p.getInt(DIM, 0),
        )
    }

    fun setEnabled(c: Context, value: Boolean) {
        get(c).edit().putBoolean(ENABLED, value).apply()
    }

    fun autostart(c: Context): Boolean = get(c).getBoolean(AUTOSTART, true)

    const val PRESET = "preset_name"
    const val EXITED = "exited"

    /** Mit EXIT komplett beendet – nichts läuft, bis die App wieder geöffnet (und entsperrt) wird. */
    fun isExited(c: Context) = get(c).getBoolean(EXITED, false)
    fun setExited(c: Context, v: Boolean) { get(c).edit().putBoolean(EXITED, v).apply() }

    /** Name der gewählten Färbung (Vorlage oder „Eigene“). */
    fun presetName(c: Context): String = get(c).getString(PRESET, null) ?: "Nachtlicht"
}
