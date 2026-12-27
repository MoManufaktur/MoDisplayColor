package de.momanufaktur.modisplaycolor

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** Statistik: Nutzung mit/ohne Filter, nach Färbung, Zeiträume, Zähler, Zufallsvergleich. */
class StatsActivity : Activity() {

    private val bg = Color.parseColor("#111418")
    private val card = Color.parseColor("#1B1F24")
    private val fg = Color.parseColor("#ECEFF1")
    private val muted = Color.parseColor("#9AA4AE")
    private val accent = Color.parseColor("#FF8C00")
    private val good = Color.parseColor("#81C784")
    private val bad = Color.parseColor("#E57373")

    private lateinit var content: LinearLayout
    private var months = 3 // 0 = alles
    private var onlyRandom = false
    private var launchedExternal = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(20), dp(16), dp(32))
        }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(bg)
            addView(content)
        })
    }

    override fun onResume() {
        super.onResume()
        launchedExternal = false
        // Elternsperre: nur aus der entsperrten Hauptseite erreichbar
        if (ParentLock.isEnabled(this) && !MainActivity.unlocked) {
            finish()
            return
        }
        render()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !isFinishing && !launchedExternal) MainActivity.unlocked = false
    }

    // ---------- Hilfen ----------

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun since(m: Int): Long {
        if (m == 0) return 0L
        return Calendar.getInstance().apply { add(Calendar.MONTH, -m) }.timeInMillis
    }

    private fun section(title: String): LinearLayout {
        val s = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(14))
            background = GradientDrawable().apply { cornerRadius = dp(16).toFloat(); setColor(card) }
        }
        s.addView(text(title, fg, 16f, bold = true))
        content.addView(s, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { bottomMargin = dp(12) })
        return s
    }

    private fun text(t: String, color: Int = fg, size: Float = 14f, bold: Boolean = false) =
        TextView(this).apply {
            text = t
            setTextColor(color)
            textSize = size
            if (bold) setTypeface(typeface, Typeface.BOLD)
            setPadding(0, dp(3), 0, dp(3))
        }

    private fun button(t: String, onClick: () -> Unit) = Button(this).apply {
        text = t
        isAllCaps = false
        setOnClickListener { onClick() }
    }

    /** Waagerechter Balken mit Anteil 0..1. */
    private fun bar(fraction: Float, color: Int): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val f = fraction.coerceIn(0.02f, 1f)
        row.addView(View(this).apply {
            background = GradientDrawable().apply { cornerRadius = dp(4).toFloat(); setColor(color) }
        }, LinearLayout.LayoutParams(0, dp(10), f))
        row.addView(View(this), LinearLayout.LayoutParams(0, dp(10), 1f - f + 0.0001f))
        return row.apply { setPadding(0, dp(2), 0, dp(4)) }
    }

    // ---------- Aufbau ----------

    private fun render() {
        content.removeAllViews()
        content.addView(text("📊 Statistik", fg, 26f, bold = true))
        val first = Stats.firstSession(this)
        val fmtDate = SimpleDateFormat("dd.MM.yyyy", Locale.GERMANY)
        content.addView(text(
            if (first == null) "Noch keine Daten aufgezeichnet." else "Daten seit ${fmtDate.format(Date(first))}",
            muted, 13f
        ))
        content.addView(View(this), LinearLayout.LayoutParams(1, dp(8)))

        renderSetup()
        renderPeriodPicker()
        renderRandom()
        renderCompare()
        renderByColor()
        renderUsageTable()
        renderCounters()
        renderActions()
    }

    private fun renderSetup() {
        val access = ForegroundDetector.hasAccess(this)
        if (access && Stats.trackingEnabled(this)) return
        val s = section("Aufzeichnung")
        s.addView(Switch(this).apply {
            text = "Statistik aufzeichnen"
            setTextColor(fg)
            isChecked = Stats.trackingEnabled(this@StatsActivity)
            setOnCheckedChangeListener { _, on ->
                Prefs.get(this@StatsActivity).edit().putBoolean(Stats.TRACKING, on).apply()
                FilterManager.apply(this@StatsActivity)
                render()
            }
        })
        if (!access) {
            s.addView(text("Für die Statistik muss MoDisplayColor erkennen, welche App offen ist.", muted, 13f))
            s.addView(button("Nutzungszugriff erteilen") {
                launchedExternal = true
                startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            })
        }
    }

    private fun renderPeriodPicker() {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(3 to "3 M", 6 to "6 M", 9 to "9 M", 12 to "12 M", 0 to "Alles").forEach { (m, label) ->
            row.addView(TextView(this).apply {
                text = label
                gravity = Gravity.CENTER
                setTextColor(if (m == months) Color.BLACK else fg)
                background = GradientDrawable().apply {
                    cornerRadius = dp(18).toFloat()
                    setColor(if (m == months) accent else card)
                }
                setOnClickListener { months = m; render() }
            }, LinearLayout.LayoutParams(0, dp(36), 1f).apply { setMargins(dp(3), 0, dp(3), dp(12)) })
        }
        content.addView(row)
    }

    private fun renderRandom() {
        val s = section("🎲 Zufallsvergleich")
        val on = Stats.randomMode(this)
        val c = Stats.allCounters(this)
        s.addView(text(
            "In Apps, in denen sonst gefärbt würde, entscheidet der Zufall (50 : 50), ob der Filter an ist. " +
                "So lassen sich „mit“ und „ohne“ fair vergleichen – unabhängig von Tageszeit, Laune oder Film.",
            muted, 13f
        ))
        s.addView(text("Wann wird neu gelost?", fg, 14f, bold = true).apply { setPadding(0, dp(8), 0, 0) })
        val group = RadioGroup(this)
        val current = Stats.randomVariant(this)
        Stats.VARIANTS.forEach { (key, title) ->
            group.addView(RadioButton(this).apply {
                id = View.generateViewId()
                text = title
                setTextColor(fg)
                textSize = 13f
                tag = key
                isChecked = key == current
                minHeight = dp(44)
            })
        }
        group.setOnCheckedChangeListener { g, id ->
            val key = g.findViewById<RadioButton>(id)?.tag as? String ?: return@setOnCheckedChangeListener
            Prefs.get(this).edit().putString(Stats.RANDOM_VARIANT, key).apply()
            Stats.inc(this, "zufall_variante_" + Stats.variantShort(key))
            render()
        }
        s.addView(group)
        if (current == Stats.V_DAY && on) {
            val today = Stats.Tracker(this).todayArm()
            s.addView(text(
                when (today) {
                    Stats.ARM_ON -> "Heute: mit Filter"
                    Stats.ARM_OFF -> "Heute: ohne Filter"
                    else -> "Heute wird beim ersten Öffnen einer Film-App gelost."
                }, accent, 13f, bold = true
            ))
        }
        s.addView(text(
            if (on) "Läuft · bisher ${c["zufall_mit"] ?: 0}× mit, ${c["zufall_ohne"] ?: 0}× ohne Filter"
            else "Aus", if (on) good else fg, 14f, bold = true
        ))
        s.addView(button(if (on) "Zufallsvergleich beenden" else "🎲 Zufallsvergleich starten") {
            Prefs.get(this).edit().putBoolean(Stats.RANDOM_MODE, !on).apply()
            if (!on) Stats.inc(this, "zufall_start")
            render()
        })
        if (!Prefs.state(this).enabled) {
            s.addView(text("Hinweis: Der Filter ist gerade ausgeschaltet – der Zufallsvergleich wirkt nur bei eingeschaltetem Filter.", bad, 12f))
        }
    }

    private fun renderCompare() {
        val s = section("Mit vs. ohne Filter – Ø Nutzungsdauer pro Sitzung")
        s.addView(Switch(this).apply {
            text = "Nur Sitzungen aus dem Zufallsvergleich"
            setTextColor(fg)
            isChecked = onlyRandom
            setOnCheckedChangeListener { _, v -> onlyRandom = v; render() }
        })
        val list = Stats.compare(this, since(months), onlyRandom).take(15)
        if (list.isEmpty()) {
            s.addView(text("Noch keine Sitzungen in diesem Zeitraum.", muted, 13f))
            return
        }
        val filterColor = Prefs.state(this).color.let { if (it == Color.BLACK) accent else it }
        list.forEach { r ->
            s.addView(text(AppRules.label(this, r.pkg), fg, 15f, bold = true).apply { setPadding(0, dp(10), 0, 0) })
            val max = maxOf(r.avgWith, r.avgWithout, 1L).toFloat()
            s.addView(text("Mit Filter: ${r.nWith}× · Ø ${Stats.fmt(r.avgWith)} · gesamt ${Stats.fmt(r.tWith)}", fg, 13f))
            s.addView(bar(r.avgWith / max, filterColor))
            s.addView(text("Ohne Filter: ${r.nWithout}× · Ø ${Stats.fmt(r.avgWithout)} · gesamt ${Stats.fmt(r.tWithout)}", fg, 13f))
            s.addView(bar(r.avgWithout / max, Color.parseColor("#78909C")))
            if (r.nWith >= 3 && r.nWithout >= 3 && r.avgWithout > 0) {
                val diff = ((r.avgWith - r.avgWithout) * 100 / r.avgWithout).toInt()
                val t = when {
                    abs(diff) < 5 -> "≈ kein Unterschied in der Dauer"
                    diff > 0 -> "Mit Filter im Schnitt $diff % länger"
                    else -> "Mit Filter im Schnitt ${-diff} % kürzer"
                }
                s.addView(text(t, if (diff > 0) good else if (diff < 0) bad else muted, 13f, bold = true))
            } else {
                s.addView(text("Für einen Vergleich je mindestens 3 Sitzungen mit und ohne Filter nötig.", muted, 12f))
            }
        }
    }

    private fun renderByColor() {
        val s = section("Nach Färbung – Sitzungen mit Filter")
        val list = Stats.byColor(this, since(months)).take(12)
        if (list.isEmpty()) {
            s.addView(text("Noch keine gefilterten Sitzungen in diesem Zeitraum.", muted, 13f))
            return
        }
        list.forEach { r ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(6), 0, dp(6))
            }
            row.addView(View(this).apply {
                background = GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    setColor(r.color or 0xFF000000.toInt())
                    setStroke(dp(1), Color.parseColor("#44FFFFFF"))
                }
            }, LinearLayout.LayoutParams(dp(24), dp(24)).apply { rightMargin = dp(10) })
            row.addView(text(
                "${r.preset} · Stärke ${r.intensity} % · Abdunkeln ${r.dim} %\n" +
                    "${r.n}× · Ø ${Stats.fmt(r.avg)} · gesamt ${Stats.fmt(r.total)}",
                fg, 13f
            ), LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            s.addView(row)
        }
    }

    private fun renderUsageTable() {
        val s = section("App-Nutzung: Anzahl und Gesamtzeit")
        val periods = listOf(3, 6, 9, 12)
        val data = periods.associateWith { Stats.usage(this, since(it)) }
        val apps = data[12]!!.keys.take(20)
        if (apps.isEmpty()) {
            s.addView(text("Noch keine Daten.", muted, 13f))
            return
        }
        fun row(cells: List<String>, header: Boolean) = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(4), 0, dp(4))
            cells.forEachIndexed { i, t ->
                addView(TextView(this@StatsActivity).apply {
                    text = t
                    textSize = if (header) 12f else 12f
                    setTextColor(if (header) muted else fg)
                    if (header || i == 0) setTypeface(typeface, Typeface.BOLD)
                    gravity = if (i == 0) Gravity.START else Gravity.END
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, if (i == 0) 2.2f else 1f))
            }
        }
        s.addView(row(listOf("App", "3 M", "6 M", "9 M", "12 M"), true))
        apps.forEach { pkg ->
            s.addView(row(listOf(AppRules.label(this, pkg)) + periods.map { m ->
                val u = data[m]!![pkg]
                if (u == null) "–" else "${u.n}×\n${short(u.total)}"
            }, false))
        }
        s.addView(text(
            "Gezählt wird ab der Installation von MoDisplayColor. Zeiträume, die weiter zurückreichen, " +
                "füllen sich mit der Zeit.", muted, 12f
        ))
    }

    private fun short(ms: Long): String {
        val min = ms / 60000
        return if (min >= 60) "%d:%02d h".format(min / 60, min % 60) else "$min min"
    }

    private fun renderCounters() {
        val s = section("Zähler (seit Beginn)")
        val all = Stats.allCounters(this)
        if (all.isEmpty()) {
            s.addView(text("Noch nichts gezählt.", muted, 13f))
            return
        }
        val ordered = Stats.LABELS.keys.filter { it in all } +
            all.keys.filter { it.startsWith("farbwahl_") }.sorted() +
            all.keys.filter { it !in Stats.LABELS && !it.startsWith("farbwahl_") }.sorted()
        ordered.forEach { k ->
            val v = all[k] ?: 0
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(text(Stats.counterLabel(k), fg, 13f),
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(text(if (Stats.isTimeCounter(k)) Stats.fmt(v) else v.toString(), accent, 13f, bold = true))
            s.addView(row)
        }
        // App-Öffnungen pro App (alle Zeit)
        val opens = Stats.usage(this, 0).values.take(10)
        if (opens.isNotEmpty()) {
            s.addView(text("Geöffnet pro App", muted, 13f, bold = true).apply { setPadding(0, dp(10), 0, dp(2)) })
            opens.forEach { u ->
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                row.addView(text(AppRules.label(this, u.pkg), fg, 13f),
                    LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(text("${u.n}×", accent, 13f, bold = true))
                s.addView(row)
            }
        }
    }

    private fun renderActions() {
        val s = section("Daten")
        s.addView(button("Statistik als CSV teilen") {
            launchedExternal = true
            Stats.shareCsv(this, since(months))
        })
        s.addView(button("Statistik zurücksetzen") {
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Statistik zurücksetzen?")
                .setMessage("Alle Sitzungen und Zähler werden gelöscht.")
                .setPositiveButton("Löschen") { _, _ ->
                    Stats.resetAll(this)
                    render()
                }
                .setNegativeButton("Abbrechen", null)
                .show()
        })
        s.addView(text(
            "Die Statistik bleibt nur auf diesem Handy. Längere Nutzung mit Filter ist ein Hinweis, " +
                "aber kein Beweis – am aussagekräftigsten ist der Zufallsvergleich über einige Wochen.",
            muted, 12f
        ))
    }
}
