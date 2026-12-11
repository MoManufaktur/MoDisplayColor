package de.momanufaktur.modisplaycolor

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private val bg = Color.parseColor("#111418")
    private val card = Color.parseColor("#1B1F24")
    private val fg = Color.parseColor("#ECEFF1")
    private val muted = Color.parseColor("#9AA4AE")

    private val presets = listOf(
        "Farben dämpfen" to 0xFF808080.toInt(),
        "Nachtlicht" to 0xFFFF8C00.toInt(),
        "Sepia" to 0xFF704214.toInt(),
        "Rot" to 0xFFFF0000.toInt(),
        "Gelb" to 0xFFFFD200.toInt(),
        "Grün" to 0xFF00C853.toInt(),
        "Blau" to 0xFF2962FF.toInt(),
        "Violett" to 0xFF7B1FA2.toInt(),
        "Nur dunkler" to 0xFF000000.toInt(),
    )

    private lateinit var prefs: SharedPreferences
    private lateinit var statusText: TextView
    private lateinit var overlayBtn: Button
    private lateinit var enableSwitch: Switch
    private lateinit var preview: View
    private lateinit var rBar: SeekBar
    private lateinit var gBar: SeekBar
    private lateinit var bBar: SeekBar
    private lateinit var appsText: TextView
    private lateinit var appsBtn: Button
    private lateinit var usageBtn: Button
    private lateinit var historyText: TextView
    private var syncing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs.get(this)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        setContentView(buildUi())

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
        FilterManager.apply(this)
    }

    // ---------- UI ----------

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(24), dp(20), dp(32))
        }

        root.addView(TextView(this).apply {
            text = "MoDisplayColor"
            textSize = 28f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(fg)
        })
        root.addView(TextView(this).apply {
            text = "Farbfilter über dem Display – auch über Filme und Videos"
            setTextColor(muted)
            setPadding(0, 0, 0, dp(16))
        })

        // --- Status / Berechtigung ---
        val status = section(root)
        statusText = TextView(this).apply { setTextColor(fg); textSize = 15f }
        status.addView(statusText)
        overlayBtn = button("Berechtigung „Über anderen Apps einblenden“ erteilen") {
            startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            )
        }
        status.addView(overlayBtn)

        // --- An/Aus + Vorschau ---
        val main = section(root)
        enableSwitch = Switch(this).apply {
            text = "Filter an"
            textSize = 18f
            setTextColor(fg)
            isChecked = prefs.getBoolean(Prefs.ENABLED, false)
            setOnCheckedChangeListener { _, checked -> onToggle(checked) }
        }
        main.addView(enableSwitch)
        preview = View(this)
        main.addView(preview, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(56)).apply {
            topMargin = dp(12)
        })

        // --- Wo färben? ---
        val where = section(root)
        where.addView(label("Wo färben?"))
        val group = RadioGroup(this)
        val modes = listOf(
            AppRules.ALWAYS to "Überall",
            AppRules.ONLY to "Nur in ausgewählten Apps (z. B. Videoplayer, Mediathek)",
            AppRules.EXCEPT to "Überall außer in ausgewählten Apps",
        )
        val current = AppRules.mode(this)
        modes.forEach { (key, title) ->
            group.addView(RadioButton(this).apply {
                id = View.generateViewId()
                text = title
                setTextColor(fg)
                tag = key
                isChecked = key == current
            })
        }
        group.setOnCheckedChangeListener { g, id ->
            val key = g.findViewById<RadioButton>(id)?.tag as? String ?: return@setOnCheckedChangeListener
            prefs.edit().putString(AppRules.MODE, key).apply()
            refreshApps()
        }
        where.addView(group)
        appsText = TextView(this).apply {
            setTextColor(fg)
            textSize = 13f
            setPadding(0, dp(8), 0, dp(4))
        }
        where.addView(appsText)
        appsBtn = button("Apps auswählen …") { showAppPicker() }
        where.addView(appsBtn)
        usageBtn = button("Nutzungszugriff erteilen (nötig, um die offene App zu erkennen)") {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            Toast.makeText(this, "MoDisplayColor auswählen und Zugriff erlauben", Toast.LENGTH_LONG).show()
        }
        where.addView(usageBtn)
        historyText = TextView(this).apply {
            setTextColor(muted)
            textSize = 12f
            setPadding(0, dp(8), 0, 0)
        }
        where.addView(historyText)

        // --- Farben ---
        val colors = section(root)
        colors.addView(label("Farbe"))
        presets.chunked(3).forEach { row ->
            val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.forEach { (name, c) ->
                line.addView(chip(name, c), LinearLayout.LayoutParams(0, dp(44), 1f).apply {
                    setMargins(dp(3), dp(3), dp(3), dp(3))
                })
            }
            colors.addView(line)
        }
        colors.addView(TextView(this).apply {
            setTextColor(muted)
            textSize = 12f
            setPadding(0, dp(6), 0, 0)
            text = "„Farben dämpfen“ legt ein neutrales Grau darüber: knallige Farben werden blasser, " +
                "ohne dass sich der Farbton verschiebt. Mit „Farbstärke“ einstellen, wie stark."
        })
        colors.addView(label("Eigene Farbe"))
        val col = prefs.getInt(Prefs.COLOR, Prefs.DEFAULT_COLOR)
        rBar = slider(colors, "Rot", 255, Color.red(col), "") { saveRgb() }
        gBar = slider(colors, "Grün", 255, Color.green(col), "") { saveRgb() }
        bBar = slider(colors, "Blau", 255, Color.blue(col), "") { saveRgb() }

        // --- Stärke ---
        val strength = section(root)
        slider(strength, "Farbstärke", 100, prefs.getInt(Prefs.INTENSITY, 30), " %") {
            prefs.edit().putInt(Prefs.INTENSITY, it).apply(); updatePreview()
        }
        // max 90 %, damit das Display nie komplett schwarz wird
        slider(strength, "Abdunkeln", 90, prefs.getInt(Prefs.DIM, 0), " %") {
            prefs.edit().putInt(Prefs.DIM, it).apply(); updatePreview()
        }
        strength.addView(TextView(this).apply {
            setTextColor(muted)
            textSize = 12f
            setPadding(0, dp(6), 0, 0)
            text = "Ab Android 12 wirkt der Filter höchstens zu 80 %, damit Berührungen noch durchgehen."
        })

        // --- Optionen ---
        val opts = section(root)
        opts.addView(Switch(this).apply {
            text = "Nach Neustart automatisch wieder an"
            setTextColor(fg)
            isChecked = Prefs.autostart(this@MainActivity)
            setOnCheckedChangeListener { _, c -> prefs.edit().putBoolean(Prefs.AUTOSTART, c).apply() }
        })
        opts.addView(TextView(this).apply {
            setTextColor(muted)
            textSize = 13f
            setPadding(0, dp(10), 0, 0)
            text = "Tipp: Über die Schnelleinstellungen (Kachel „Farbfilter“) schaltest du den Filter " +
                "von überall an und aus.\n\nHuawei/Honor: Unter Einstellungen → Akku → App-Start " +
                "MoDisplayColor auf „Manuell verwalten“ stellen und alle drei Schalter an, sonst beendet " +
                "EMUI den Filter."
        })

        updatePreview()
        return ScrollView(this).apply {
            setBackgroundColor(bg)
            addView(root)
        }
    }

    private fun section(parent: LinearLayout): LinearLayout {
        val s = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply { cornerRadius = dp(16).toFloat(); setColor(card) }
        }
        parent.addView(s, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })
        return s
    }

    private fun label(t: String) = TextView(this).apply {
        text = t
        setTextColor(fg)
        setTypeface(typeface, Typeface.BOLD)
        setPadding(0, dp(8), 0, dp(6))
    }

    private fun button(t: String, onClick: () -> Unit) = Button(this).apply {
        text = t
        isAllCaps = false
        setOnClickListener { onClick() }
    }

    private fun chip(name: String, c: Int) = TextView(this).apply {
        text = name
        gravity = Gravity.CENTER
        textSize = 12f
        val light = Color.red(c) * 0.299 + Color.green(c) * 0.587 + Color.blue(c) * 0.114 > 150
        setTextColor(if (light) Color.BLACK else Color.WHITE)
        background = GradientDrawable().apply {
            cornerRadius = dp(22).toFloat()
            setColor(c)
            setStroke(dp(1), Color.parseColor("#44FFFFFF"))
        }
        setOnClickListener { pickPreset(c) }
    }

    private fun slider(
        parent: LinearLayout, name: String, max: Int, value: Int, unit: String, onChange: (Int) -> Unit,
    ): SeekBar {
        val tv = TextView(this).apply { text = "$name: $value$unit"; setTextColor(muted) }
        val sb = SeekBar(this).apply {
            this.max = max
            progress = value.coerceIn(0, max)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    tv.text = "$name: $p$unit"
                    if (fromUser && !syncing) onChange(p)
                }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }
        parent.addView(tv)
        parent.addView(sb)
        return sb
    }

    // ---------- Logik ----------

    private fun pickPreset(c: Int) {
        prefs.edit().putInt(Prefs.COLOR, c).apply()
        syncing = true
        rBar.progress = Color.red(c)
        gBar.progress = Color.green(c)
        bBar.progress = Color.blue(c)
        syncing = false
        if (!enableSwitch.isChecked) enableSwitch.isChecked = true
        updatePreview()
    }

    private fun saveRgb() {
        prefs.edit().putInt(Prefs.COLOR, Color.rgb(rBar.progress, gBar.progress, bBar.progress)).apply()
        updatePreview()
    }

    private fun onToggle(on: Boolean) {
        if (on && !Settings.canDrawOverlays(this)) {
            enableSwitch.isChecked = false
            Toast.makeText(this, "Bitte zuerst die Berechtigung erteilen", Toast.LENGTH_LONG).show()
            return
        }
        Prefs.setEnabled(this, on)
        FilterManager.apply(this)
        refreshStatus()
    }

    private fun updatePreview() {
        val st = Prefs.state(this)
        val a = (st.windowAlpha().coerceAtMost(OverlayService.MAX_ALPHA) * 255).toInt().coerceIn(0, 255)
        val c = st.drawColor()
        // Vorschau: Filter über einer weißen Fläche
        val r = Color.red(c) * a / 255 + 255 * (255 - a) / 255
        val g = Color.green(c) * a / 255 + 255 * (255 - a) / 255
        val b = Color.blue(c) * a / 255 + 255 * (255 - a) / 255
        preview.background = GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            setColor(Color.rgb(r, g, b))
        }
    }

    private fun refreshStatus() {
        val overlay = Settings.canDrawOverlays(this)
        statusText.text = if (overlay) "✅ Bereit" else "⚠️ Noch keine Berechtigung:"
        overlayBtn.visibility = if (overlay) View.GONE else View.VISIBLE
        val en = prefs.getBoolean(Prefs.ENABLED, false)
        if (enableSwitch.isChecked != en) enableSwitch.isChecked = en
        refreshApps()
    }

    private fun refreshApps() {
        val needsApps = AppRules.needsForeground(this)
        appsBtn.visibility = if (needsApps) View.VISIBLE else View.GONE
        usageBtn.visibility =
            if (needsApps && !ForegroundDetector.hasAccess(this)) View.VISIBLE else View.GONE
        if (!needsApps) {
            appsText.text = ""
            appsText.visibility = View.GONE
            historyText.visibility = View.GONE
            return
        }
        appsText.visibility = View.VISIBLE
        val hist = ForegroundDetector.history.toList()
        historyText.visibility = if (hist.isEmpty()) View.GONE else View.VISIBLE
        historyText.text = "Zuletzt erkannte Apps:\n" + hist.joinToString("\n")
        val names = AppRules.selected(this).map { AppRules.label(this, it) }.sortedBy { it.lowercase() }
        val prefix = if (AppRules.mode(this) == AppRules.ONLY) "Färbt nur in: " else "Färbt nicht in: "
        appsText.text = if (names.isEmpty()) "$prefix– noch keine App ausgewählt"
        else prefix + names.joinToString(", ")
    }

    private fun showAppPicker() {
        val sel = AppRules.selected(this)
        val apps = AppRules.launcherApps(this)
            .sortedWith(compareBy<Pair<String, String>>({ it.first !in sel }, { it.second.lowercase() }))
        val checked = BooleanArray(apps.size) { apps[it].first in sel }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Apps auswählen")
            .setMultiChoiceItems(apps.map { it.second }.toTypedArray(), checked) { _, i, v -> checked[i] = v }
            .setPositiveButton("Speichern") { _, _ ->
                AppRules.setSelected(this, apps.filterIndexed { i, _ -> checked[i] }.map { it.first }.toSet())
                refreshApps()
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }
}
