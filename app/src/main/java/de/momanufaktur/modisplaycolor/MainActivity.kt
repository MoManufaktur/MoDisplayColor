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
        "Rot" to 0xFFFF0000.toInt(),
        "Nachtlicht" to 0xFFFF8C00.toInt(),
        "Sepia" to 0xFF704214.toInt(),
        "Gelb" to 0xFFFFD200.toInt(),
        "Grün" to 0xFF00C853.toInt(),
        "Blau" to 0xFF2962FF.toInt(),
        "Violett" to 0xFF7B1FA2.toInt(),
        "Nur dunkler" to 0xFF000000.toInt(),
    )

    private lateinit var prefs: SharedPreferences
    private lateinit var statusText: TextView
    private lateinit var a11yBtn: Button
    private lateinit var overlayBtn: Button
    private lateinit var enableSwitch: Switch
    private lateinit var preview: View
    private lateinit var rBar: SeekBar
    private lateinit var gBar: SeekBar
    private lateinit var bBar: SeekBar
    private lateinit var pauseList: TextView
    private lateinit var usageBtn: Button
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
            text = "Farbfilter dauerhaft über dem ganzen Display"
            setTextColor(muted)
            setPadding(0, 0, 0, dp(16))
        })

        // --- Status / Berechtigungen ---
        val status = section(root)
        statusText = TextView(this).apply { setTextColor(fg); textSize = 15f }
        status.addView(statusText)
        a11yBtn = button("Bedienungshilfe aktivieren (empfohlen)") {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            Toast.makeText(this, "„MoDisplayColor – Farbfilter“ einschalten", Toast.LENGTH_LONG).show()
        }
        status.addView(a11yBtn)
        overlayBtn = button("Overlay-Berechtigung erteilen") {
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

        // --- Farben ---
        val colors = section(root)
        colors.addView(label("Farbe"))
        presets.chunked(4).forEach { row ->
            val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.forEach { (name, c) -> line.addView(chip(name, c), LinearLayout.LayoutParams(0, dp(44), 1f).apply {
                setMargins(dp(3), dp(3), dp(3), dp(3))
            }) }
            colors.addView(line)
        }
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

        // --- Auto-Pause ---
        val pause = section(root)
        pause.addView(label("Auto-Pause (Banking & Co.)"))
        pause.addView(TextView(this).apply {
            setTextColor(muted)
            textSize = 13f
            text = "Banking-, TAN- und Bezahl-Apps blockieren oft Eingaben, solange ein Overlay liegt. " +
                "In diesen Apps pausiert der Filter automatisch und läuft danach weiter."
        })
        pause.addView(Switch(this).apply {
            text = "Banking- & Finanz-Apps automatisch erkennen"
            setTextColor(fg)
            isChecked = AppRules.autoBanking(this@MainActivity)
            setOnCheckedChangeListener { _, c ->
                prefs.edit().putBoolean(AppRules.AUTO_BANKING, c).apply()
                refreshPauseList()
            }
        })
        pause.addView(Switch(this).apply {
            text = "Benachrichtigung beim Pausieren"
            setTextColor(fg)
            isChecked = AppRules.notifyOnPause(this@MainActivity)
            setOnCheckedChangeListener { _, c -> prefs.edit().putBoolean(AppRules.NOTIFY_PAUSE, c).apply() }
        })
        pauseList = TextView(this).apply {
            setTextColor(fg)
            textSize = 13f
            setPadding(0, dp(8), 0, dp(4))
        }
        pause.addView(pauseList)
        pause.addView(button("Apps auswählen …") { showAppPicker() })
        usageBtn = button("Nutzungszugriff erteilen (Auto-Pause im Overlay-Modus)") {
            startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            Toast.makeText(this, "MoDisplayColor auswählen und Zugriff erlauben", Toast.LENGTH_LONG).show()
        }
        pause.addView(usageBtn)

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
                "von überall an und aus.\n\nHuawei/Honor: Unter Einstellungen → Akku → App-Start MoDisplayColor " +
                "auf „Manuell verwalten“ stellen und alle drei Schalter an, sonst beendet EMUI den Filter.\n\n" +
                "Stört der Filter in einer App, schalte ihn dort über die Kachel aus – du bekommst dann " +
                "eine Benachrichtigung, um ihn in dieser App künftig automatisch zu pausieren."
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
        if (on && !Settings.canDrawOverlays(this) && !FilterManager.isA11yEnabled(this)) {
            enableSwitch.isChecked = false
            Toast.makeText(this, "Bitte zuerst eine Berechtigung erteilen", Toast.LENGTH_LONG).show()
            return
        }
        Prefs.setEnabled(this, on)
        FilterManager.apply(this)
        refreshStatus()
    }

    private fun updatePreview() {
        val st = Prefs.state(this)
        val a = (st.windowAlpha() * 255).toInt().coerceIn(0, 255)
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
        val a11y = FilterManager.isA11yEnabled(this)
        val overlay = Settings.canDrawOverlays(this)
        statusText.text = when {
            a11y -> "✅ Modus: Bedienungshilfe – deckt das komplette Display ab, auch Status- und Navigationsleiste."
            overlay -> "✅ Modus: Overlay. Für die volle Abdeckung (Statusleiste, Sperrbildschirm) und mehr als 80 % " +
                "Stärke zusätzlich die Bedienungshilfe aktivieren."
            else -> "⚠️ Noch keine Berechtigung. Wähle einen der beiden Wege:"
        }
        a11yBtn.visibility = if (a11y) View.GONE else View.VISIBLE
        overlayBtn.visibility = if (overlay || a11y) View.GONE else View.VISIBLE
        usageBtn.visibility =
            if (a11y || ForegroundDetector.hasAccess(this)) View.GONE else View.VISIBLE
        val en = prefs.getBoolean(Prefs.ENABLED, false)
        if (enableSwitch.isChecked != en) enableSwitch.isChecked = en
        refreshPauseList()
    }

    private fun refreshPauseList() {
        val names = AppRules.launcherApps(this)
            .filter { AppRules.shouldPause(this, it.first) }
            .map { it.second }
        val detection = when {
            FilterManager.isA11yEnabled(this) -> ""
            ForegroundDetector.hasAccess(this) -> ""
            else -> "\n⚠️ Für die Auto-Pause braucht es die Bedienungshilfe oder den Nutzungszugriff."
        }
        pauseList.text = (if (names.isEmpty()) "Pausiert in: – (keine App ausgewählt)"
        else "Pausiert in: " + names.joinToString(", ")) + detection
    }

    private fun showAppPicker() {
        val apps = AppRules.launcherApps(this)
            .sortedWith(compareBy<Pair<String, String>>({ !AppRules.shouldPause(this, it.first) }, { it.second.lowercase() }))
        val initial = BooleanArray(apps.size) { AppRules.shouldPause(this, apps[it].first) }
        val checked = initial.copyOf()
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("In diesen Apps pausieren")
            .setMultiChoiceItems(apps.map { it.second }.toTypedArray(), checked) { _, i, v -> checked[i] = v }
            .setPositiveButton("Speichern") { _, _ ->
                apps.forEachIndexed { i, (pkg, _) ->
                    if (checked[i] != initial[i]) AppRules.setPaused(this, pkg, checked[i])
                }
                refreshPauseList()
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }
}
