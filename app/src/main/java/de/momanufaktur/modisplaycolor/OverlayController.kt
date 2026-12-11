package de.momanufaktur.modisplaycolor

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import kotlin.math.max

/**
 * Legt ein einfarbiges, nicht berührbares Fenster über das ganze Display.
 * Das Fenster ist quadratisch und größer als die längste Bildschirmseite,
 * damit es auch nach dem Drehen und unter Notch/Navigationsleiste alles abdeckt.
 */
class OverlayController(
    private val ctx: Context,
    private val windowType: Int,
    private val maxAlpha: Float,
) {
    private val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var view: View? = null
    private var params: WindowManager.LayoutParams? = null
    private var lastColor: Int? = null
    private var createdAt = 0L

    fun apply(state: FilterState) {
        val alpha = state.windowAlpha().coerceAtMost(maxAlpha)
        if (!state.enabled || alpha <= 0.005f) {
            hide()
            return
        }
        // Vom System entferntes Overlay erkennen (nach kurzer Anlaufzeit) und neu anlegen
        view?.let {
            if (!it.isAttachedToWindow && System.currentTimeMillis() - createdAt > 2000) hide()
        }
        val v = view ?: create() ?: return
        val color = state.drawColor()
        if (color != lastColor) {
            v.setBackgroundColor(color)
            lastColor = color
        }
        val p = params ?: return
        if (p.alpha != alpha) {
            p.alpha = alpha
            try {
                wm.updateViewLayout(v, p)
            } catch (_: Exception) {
            }
        }
    }

    fun hide() {
        view?.let {
            try {
                wm.removeView(it)
            } catch (_: Exception) {
            }
        }
        view = null
        params = null
        lastColor = null
    }

    @Suppress("DEPRECATION")
    private fun screenSide(): Int {
        val (w, h) = if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.maximumWindowMetrics.bounds
            b.width() to b.height()
        } else {
            val m = DisplayMetrics()
            wm.defaultDisplay.getRealMetrics(m)
            m.widthPixels to m.heightPixels
        }
        return max(w, h) + 400
    }

    private fun create(): View? {
        val side = screenSide()
        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED

        val p = WindowManager.LayoutParams(side, side, windowType, flags, PixelFormat.TRANSLUCENT)
        p.gravity = Gravity.TOP or Gravity.START
        p.x = 0
        p.y = 0
        p.alpha = 0f
        p.title = "MoDisplayColor"
        if (Build.VERSION.SDK_INT >= 30) {
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else if (Build.VERSION.SDK_INT >= 28) {
            p.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }

        val v = View(ctx)
        return try {
            wm.addView(v, p)
            view = v
            params = p
            createdAt = System.currentTimeMillis()
            v
        } catch (_: Exception) {
            null
        }
    }
}
