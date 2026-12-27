package de.momanufaktur.modisplaycolor

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.os.SystemClock
import kotlin.random.Random

/**
 * Statistik: Zähler (SharedPreferences) + Sitzungs-Protokoll (SQLite).
 * Eine Sitzung = eine App ununterbrochen im Vordergrund bei eingeschaltetem Display.
 */
object Stats {
    const val TRACKING = "stats_tracking"
    const val RANDOM_MODE = "random_mode"
    const val RANDOM_VARIANT = "random_variant"

    // Wann neu gelost wird
    const val V_SESSION = "session"   // jedes Öffnen einer App und nach Display aus/an
    const val V_APP = "app"           // nur beim Wechsel in eine andere App
    const val V_SCREEN = "screen"     // einmal pro Display-Einschalten
    const val V_DAY = "day"           // einmal pro Kalendertag

    val VARIANTS = listOf(
        V_SESSION to "Pro Sitzung – bei jedem Öffnen einer App und nach Display aus/an",
        V_APP to "Pro App-Wechsel – Display aus/an behält das Ergebnis",
        V_SCREEN to "Pro Display-Einschalten – gilt für alle Apps bis zum Ausschalten",
        V_DAY to "Pro Tag – ein ganzer Tag mit oder ohne Filter",
    )

    fun randomVariant(c: Context) = Prefs.get(c).getString(RANDOM_VARIANT, V_SESSION) ?: V_SESSION

    fun variantShort(v: String?) = when (v) {
        V_APP -> "App-Wechsel"
        V_SCREEN -> "Display-Einschalten"
        V_DAY -> "Tag"
        V_SESSION -> "Sitzung"
        else -> ""
    }

    // Zufallsgruppe einer Sitzung
    const val ARM_NONE = 0
    const val ARM_ON = 1
    const val ARM_OFF = 2

    fun trackingEnabled(c: Context) = Prefs.get(c).getBoolean(TRACKING, true)
    fun randomMode(c: Context) = Prefs.get(c).getBoolean(RANDOM_MODE, false)

    // ---------- Zähler ----------

    private fun counters(c: Context): SharedPreferences =
        c.applicationContext.getSharedPreferences("counters", Context.MODE_PRIVATE)

    fun inc(c: Context, key: String, by: Long = 1) {
        val p = counters(c)
        p.edit().putLong(key, p.getLong(key, 0) + by).apply()
    }

    fun allCounters(c: Context): Map<String, Long> =
        counters(c).all.mapNotNull { (k, v) -> (v as? Long)?.let { k to it } }.toMap()

    fun resetAll(c: Context) {
        counters(c).edit().clear().apply()
        db(c).writableDatabase.delete("sessions", null, null)
    }

    /** Lesbare Bezeichnung eines Zählers. */
    fun counterLabel(key: String): String = when {
        key.startsWith("farbwahl_") -> "Färbung gewählt: " + key.removePrefix("farbwahl_")
        key.startsWith("zufall_variante_") -> "Zufalls-Variante gewählt: " + key.removePrefix("zufall_variante_")
        else -> LABELS[key] ?: key
    }

    val LABELS = linkedMapOf(
        "sitzungen" to "App-Sitzungen gesamt",
        "sitzungen_mit" to "Sitzungen mit Filter",
        "sitzungen_ohne" to "Sitzungen ohne Filter",
        "zeit_mit" to "Zeit mit Filter",
        "zeit_ohne" to "Zeit ohne Filter",
        "zufall_mit" to "Zufallsvergleich: Sitzungen mit Filter",
        "zufall_ohne" to "Zufallsvergleich: Sitzungen ohne Filter",
        "zufall_start" to "Zufallsvergleich gestartet",
        "filter_an" to "Filter eingeschaltet",
        "filter_aus" to "Filter ausgeschaltet",
        "kachel" to "Kachel angetippt",
        "kachel_gesperrt" to "Kachel: Ausschalten durch Sperre verhindert",
        "farbwechsel" to "Färbung geändert",
        "staerke_geaendert" to "Farbstärke/Abdunkeln geändert",
        "app_geoeffnet" to "MoDisplayColor geöffnet",
        "entsperrt_passwort" to "Entsperrt mit Passwort",
        "entsperrt_finger" to "Entsperrt mit Fingerabdruck",
        "passwort_falsch" to "Falsches Passwort",
        "dienst_start" to "Filter-Dienst gestartet",
        "neustart_geraet" to "Automatischer Start nach Neustart",
        "spenden_popup" to "Spenden-Hinweis angezeigt",
        "spenden_geoeffnet" to "Spenden-Seite geöffnet",
        "exit" to "Mit EXIT komplett beendet",
        "exit_abgelehnt" to "EXIT: Passwort falsch / abgebrochen",
    )

    /** Zeit-Zähler werden in Millisekunden gespeichert. */
    fun isTimeCounter(key: String) = key.startsWith("zeit_")

    // ---------- Datenbank ----------

    private var helper: Db? = null

    fun db(c: Context): Db = helper ?: Db(c.applicationContext).also { helper = it }

    class Db(c: Context) : SQLiteOpenHelper(c, "stats.db", null, 2) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL(
                """CREATE TABLE sessions (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    pkg TEXT NOT NULL,
                    start INTEGER NOT NULL,
                    total_ms INTEGER NOT NULL,
                    filtered_ms INTEGER NOT NULL,
                    preset TEXT,
                    color INTEGER,
                    intensity INTEGER,
                    dim INTEGER,
                    arm INTEGER NOT NULL DEFAULT 0,
                    variant TEXT
                )"""
            )
            db.execSQL("CREATE INDEX idx_start ON sessions(start)")
        }

        override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            if (oldVersion < 2) db.execSQL("ALTER TABLE sessions ADD COLUMN variant TEXT")
        }
    }

    // ---------- Sitzungs-Tracker (läuft im OverlayService, Takt 1 s) ----------

    class Tracker(private val c: Context) {
        private var pkg: String? = null
        private var startWall = 0L
        private var lastTick = 0L
        private var totalMs = 0L
        private var filteredMs = 0L
        private var preset: String? = null
        private var color = 0
        private var intensity = 0
        private var dim = 0

        /** Zufallsgruppe der laufenden Sitzung. */
        var arm = ARM_NONE
            private set

        // Zustand für die Los-Varianten
        private var lastRealPkg: String? = null
        private var appArm = ARM_NONE
        private var screenEpoch = 0
        private var screenArmEpoch = -1
        private var screenArm = ARM_NONE
        private var wasInteractive = true
        private var armVariant: String? = null

        /** Ob der Filter in der letzten Sekunde sichtbar war (setzt der Dienst). */
        var visible = false

        /** Darf der Filter in dieser Sitzung gezeigt werden? (Zufallsvergleich) */
        fun filterAllowed() = arm != ARM_OFF

        fun tick(current: String?, interactive: Boolean = true) {
            val now = SystemClock.elapsedRealtime()
            if (wasInteractive && !interactive) screenEpoch++ // Display ging aus
            wasInteractive = interactive
            if (current != pkg) {
                finish()
                begin(current, now)
                return
            }
            if (pkg == null) return
            // Lücken (z. B. Dienst pausiert) nicht mitzählen
            val dt = (now - lastTick).coerceIn(0, 3000)
            lastTick = now
            totalMs += dt
            if (visible) {
                filteredMs += dt
                val st = Prefs.state(c)
                preset = Prefs.presetName(c)
                color = st.color
                intensity = st.intensity
                dim = st.dim
            }
        }

        private fun begin(p: String?, now: Long) {
            pkg = p
            startWall = System.currentTimeMillis()
            lastTick = now
            totalMs = 0
            filteredMs = 0
            preset = null
            arm = ARM_NONE
            armVariant = null
            if (p == null) return
            val switched = p != lastRealPkg
            lastRealPkg = p
            val st = Prefs.state(c)
            if (randomMode(c) && st.enabled && countable(p) && AppRules.isActive(c, p)) {
                val v = randomVariant(c)
                armVariant = v
                arm = when (v) {
                    V_APP -> {
                        if (switched || appArm == ARM_NONE) appArm = draw()
                        appArm
                    }
                    V_SCREEN -> {
                        if (screenArmEpoch != screenEpoch || screenArm == ARM_NONE) {
                            screenArm = draw()
                            screenArmEpoch = screenEpoch
                        }
                        screenArm
                    }
                    V_DAY -> dayArm()
                    else -> draw()
                }
            }
        }

        private fun draw() = if (Random.nextBoolean()) ARM_ON else ARM_OFF

        /** Eine Entscheidung pro Kalendertag, gespeichert (übersteht Neustarts). */
        private fun dayArm(): Int {
            val p = Prefs.get(c)
            val today = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.GERMANY).format(java.util.Date())
            if (p.getString("random_day", null) != today || p.getInt("random_day_arm", ARM_NONE) == ARM_NONE) {
                p.edit().putString("random_day", today).putInt("random_day_arm", draw()).apply()
            }
            return p.getInt("random_day_arm", ARM_OFF)
        }

        /** Heutige Tages-Entscheidung (für die Anzeige), ARM_NONE wenn noch nicht gelost. */
        fun todayArm(): Int {
            val p = Prefs.get(c)
            val today = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.GERMANY).format(java.util.Date())
            return if (p.getString("random_day", null) == today) p.getInt("random_day_arm", ARM_NONE) else ARM_NONE
        }

        private fun countable(p: String) = p != c.packageName && !AppRules.isLauncher(c, p)

        fun finish() {
            val p = pkg ?: return
            pkg = null
            if (totalMs < 3000 || !countable(p) || !trackingEnabled(c)) return
            val withFilter = filteredMs * 2 >= totalMs
            val v = ContentValues().apply {
                put("pkg", p)
                put("start", startWall)
                put("total_ms", totalMs)
                put("filtered_ms", filteredMs)
                put("preset", preset)
                put("color", color)
                put("intensity", intensity)
                put("dim", dim)
                put("arm", arm)
                put("variant", armVariant)
            }
            try {
                db(c).writableDatabase.insert("sessions", null, v)
            } catch (_: Exception) {
            }
            inc(c, "sitzungen")
            inc(c, if (withFilter) "sitzungen_mit" else "sitzungen_ohne")
            inc(c, "zeit_mit", filteredMs)
            inc(c, "zeit_ohne", totalMs - filteredMs)
            if (arm == ARM_ON) inc(c, "zufall_mit")
            if (arm == ARM_OFF) inc(c, "zufall_ohne")
        }
    }

    // ---------- Auswertung ----------

    data class Compare(
        val pkg: String,
        val nWith: Int, val tWith: Long,
        val nWithout: Int, val tWithout: Long,
    ) {
        val avgWith get() = if (nWith > 0) tWith / nWith else 0L
        val avgWithout get() = if (nWithout > 0) tWithout / nWithout else 0L
    }

    /** Ø Sitzungsdauer pro App mit/ohne Filter seit [since]. onlyRandom = nur Zufallsvergleich. */
    fun compare(c: Context, since: Long, onlyRandom: Boolean): List<Compare> {
        val where = "start >= ?" + if (onlyRandom) " AND arm > 0" else ""
        val q = """SELECT pkg,
            SUM(CASE WHEN filtered_ms*2 >= total_ms THEN 1 ELSE 0 END),
            SUM(CASE WHEN filtered_ms*2 >= total_ms THEN total_ms ELSE 0 END),
            SUM(CASE WHEN filtered_ms*2 < total_ms THEN 1 ELSE 0 END),
            SUM(CASE WHEN filtered_ms*2 < total_ms THEN total_ms ELSE 0 END)
            FROM sessions WHERE $where GROUP BY pkg ORDER BY SUM(total_ms) DESC"""
        val out = mutableListOf<Compare>()
        db(c).readableDatabase.rawQuery(q, arrayOf(since.toString())).use { cur ->
            while (cur.moveToNext()) {
                out += Compare(cur.getString(0), cur.getInt(1), cur.getLong(2), cur.getInt(3), cur.getLong(4))
            }
        }
        return out
    }

    data class ByColor(
        val preset: String, val color: Int, val intensity: Int, val dim: Int,
        val n: Int, val total: Long,
    ) {
        val avg get() = if (n > 0) total / n else 0L
    }

    /** Gefilterte Sitzungen gruppiert nach der gewählten Färbung. */
    fun byColor(c: Context, since: Long): List<ByColor> {
        val q = """SELECT IFNULL(preset,'?'), color, intensity, dim, COUNT(*), SUM(total_ms)
            FROM sessions WHERE start >= ? AND filtered_ms*2 >= total_ms
            GROUP BY preset, color, intensity, dim ORDER BY COUNT(*) DESC"""
        val out = mutableListOf<ByColor>()
        db(c).readableDatabase.rawQuery(q, arrayOf(since.toString())).use { cur ->
            while (cur.moveToNext()) {
                out += ByColor(cur.getString(0), cur.getInt(1), cur.getInt(2), cur.getInt(3), cur.getInt(4), cur.getLong(5))
            }
        }
        return out
    }

    data class Usage(val pkg: String, val n: Int, val total: Long)

    /** Nutzung pro App (Anzahl Sitzungen, Gesamtzeit) seit [since]. */
    fun usage(c: Context, since: Long): Map<String, Usage> {
        val out = linkedMapOf<String, Usage>()
        db(c).readableDatabase.rawQuery(
            "SELECT pkg, COUNT(*), SUM(total_ms) FROM sessions WHERE start >= ? GROUP BY pkg ORDER BY COUNT(*) DESC",
            arrayOf(since.toString())
        ).use { cur ->
            while (cur.moveToNext()) out[cur.getString(0)] = Usage(cur.getString(0), cur.getInt(1), cur.getLong(2))
        }
        return out
    }

    fun firstSession(c: Context): Long? =
        db(c).readableDatabase.rawQuery("SELECT MIN(start) FROM sessions", null).use { cur ->
            if (cur.moveToFirst() && !cur.isNull(0)) cur.getLong(0) else null
        }

    /** Alle Sitzungen seit [since] als CSV (für Export). */
    fun csv(c: Context, since: Long): String {
        val sb = StringBuilder("app;paket;start;dauer_s;mit_filter_s;faerbung;farbe;staerke_prozent;abdunkeln_prozent;zufallsgruppe;zufallsvariante\n")
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.GERMANY)
        db(c).readableDatabase.rawQuery(
            "SELECT pkg,start,total_ms,filtered_ms,preset,color,intensity,dim,arm,variant FROM sessions WHERE start >= ? ORDER BY start",
            arrayOf(since.toString())
        ).use { cur ->
            while (cur.moveToNext()) {
                val arm = when (cur.getInt(8)) { ARM_ON -> "mit"; ARM_OFF -> "ohne"; else -> "" }
                sb.append(AppRules.label(c, cur.getString(0)).replace(";", ",")).append(';')
                    .append(cur.getString(0)).append(';')
                    .append(fmt.format(java.util.Date(cur.getLong(1)))).append(';')
                    .append(cur.getLong(2) / 1000).append(';')
                    .append(cur.getLong(3) / 1000).append(';')
                    .append(cur.getString(4) ?: "").append(';')
                    .append(String.format("#%06X", cur.getInt(5) and 0xFFFFFF)).append(';')
                    .append(cur.getInt(6)).append(';')
                    .append(cur.getInt(7)).append(';')
                    .append(arm).append(';')
                    .append(variantShort(if (cur.isNull(9)) null else cur.getString(9))).append('\n')
            }
        }
        return sb.toString()
    }

    fun shareCsv(c: Context, since: Long) {
        val i = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "MoDisplayColor Statistik")
            putExtra(Intent.EXTRA_TEXT, csv(c, since))
        }
        c.startActivity(Intent.createChooser(i, "Statistik teilen").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Dauer lesbar: „1 h 05 min“, „12 min 30 s“, „45 s“. */
    fun fmt(ms: Long): String {
        val s = ms / 1000
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return when {
            h > 0 -> "%d h %02d min".format(h, m)
            m > 0 -> "%d min %02d s".format(m, sec)
            else -> "$sec s"
        }
    }
}
