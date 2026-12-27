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
import android.hardware.biometrics.BiometricPrompt
import android.os.Bundle
import android.os.CancellationSignal
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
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

    // Elternsperre
    private lateinit var mainView: View
    private lateinit var lockInfo: TextView
    private lateinit var setPwBtn: Button
    private lateinit var removeLockBtn: Button
    private lateinit var bioSwitch: Switch
    private var lockShown = false
    private var launchedExternal = false
    private var donateChecked = false

    companion object {
        // überlebt Drehen des Displays, nicht aber das Verlassen der App
        var unlocked = false
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs.get(this)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        // Absturz beim letzten Mal? Erst den Bericht zeigen (noch bevor irgendetwas anderes startet)
        if (showLastCrash()) return
        Stats.inc(this, "app_geoeffnet")
        Donate.beforeExternal = { launchedExternal = true }
        donateChecked = savedInstanceState != null
        mainView = buildUi()
        // Bei aktiver Sperre die Einstellungen gar nicht erst kurz anzeigen
        if (!ParentLock.isEnabled(this) || unlocked) setContentView(mainView)

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    override fun onResume() {
        super.onResume()
        if (crashShown) return
        launchedExternal = false
        FilterManager.apply(this)
        if (ParentLock.isEnabled(this) && !unlocked) {
            if (!lockShown) showLock()
            return
        }
        if (lockShown) {
            lockShown = false
            setContentView(mainView)
        }
        resumeFromExit()
        refreshStatus()
        onMainShown()
    }

    /** EXIT: nach Eltern-Bestätigung alles beenden und die App schließen. */
    private fun askExit() {
        ParentGate.confirm(
            this,
            "MoDisplayColor beenden?",
            "Filter, Statistik und Benachrichtigung werden komplett beendet – bis die App wieder geöffnet wird.",
            onOk = {
                ParentGate.exitEverything(this)
                unlocked = false
                toast("MoDisplayColor beendet")
                finishAndRemoveTask()
            },
            onCancel = { Stats.inc(this, "exit_abgelehnt") }
        )
    }

    /** Nach EXIT: Beim nächsten (entsperrten) Öffnen läuft alles wieder wie eingestellt. */
    private fun resumeFromExit() {
        if (!Prefs.isExited(this)) return
        Prefs.setExited(this, false)
        FilterManager.apply(this)
        toast("MoDisplayColor läuft wieder")
    }

    /** Spenden-Popup erst zeigen, wenn die Einstellungen sichtbar (also entsperrt) sind. */
    private fun onMainShown() {
        if (donateChecked) return
        donateChecked = true
        Donate.maybeShow(this)
    }

    override fun onStop() {
        super.onStop()
        // App verlassen → wieder sperren (außer beim Drehen oder wenn wir selbst die Systemeinstellungen öffnen)
        if (!isChangingConfigurations && !launchedExternal) unlocked = false
    }

    private var crashShown = false

    /** Zeigt einen Absturzbericht als eigene Seite. @return true, wenn einer angezeigt wird. */
    private fun showLastCrash(): Boolean {
        val f = App.crashFile(this)
        if (!f.exists()) return false
        val report = try { f.readText() } catch (_: Exception) { "" }
        if (report.isBlank()) { f.delete(); return false }
        crashShown = true
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(40), dp(20), dp(32))
        }
        root.addView(TextView(this).apply {
            text = "MoDisplayColor ist beim letzten Mal abgestürzt"
            textSize = 22f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(fg)
        })
        root.addView(TextView(this).apply {
            text = "Bitte den Fehlerbericht kopieren und an Claude schicken (in den Chat einfügen). " +
                "Danach mit „Weiter“ die App normal öffnen."
            setTextColor(muted)
            setPadding(0, dp(8), 0, dp(12))
        })
        root.addView(button("Kopieren") {
            val cm = getSystemService(android.content.ClipboardManager::class.java)
            cm?.setPrimaryClip(android.content.ClipData.newPlainText("MoDisplayColor Fehler", report))
            toast("Fehlerbericht kopiert")
        })
        root.addView(button("Weiter") {
            f.delete()
            recreate()
        })
        root.addView(TextView(this).apply {
            text = report.take(4000)
            textSize = 11f
            setTextColor(muted)
            setTextIsSelectable(true)
            setPadding(0, dp(16), 0, 0)
        })
        setContentView(ScrollView(this).apply {
            setBackgroundColor(bg)
            addView(root)
        })
        return true
    }

    private fun openExternal(i: Intent) {
        launchedExternal = true
        startActivity(i)
    }

    // ---------- Sperrbildschirm ----------

    private fun showLock() {
        lockShown = true
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(28), dp(64), dp(28), dp(32))
        }
        root.addView(TextView(this).apply {
            text = "🔒 Eltern-Bereich"
            textSize = 26f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(fg)
        })
        root.addView(TextView(this).apply {
            text = "Die Einstellungen von MoDisplayColor sind mit einem Passwort geschützt."
            setTextColor(muted)
            setPadding(0, dp(8), 0, dp(24))
        })
        val pw = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            hint = "Passwort"
            setTextColor(fg)
            setHintTextColor(muted)
            imeOptions = EditorInfo.IME_ACTION_DONE
            isSingleLine = true
        }
        root.addView(pw)
        val msg = TextView(this).apply {
            setTextColor(Color.parseColor("#FFB74D"))
            setPadding(0, dp(10), 0, dp(10))
        }
        val tryPw = {
            val wait = ParentLock.waitSeconds(this)
            if (wait > 0) {
                msg.text = "Zu viele Fehlversuche – bitte noch $wait s warten."
            } else if (ParentLock.check(this, pw.text.toString())) {
                Stats.inc(this, "entsperrt_passwort")
                unlock()
            } else {
                Stats.inc(this, "passwort_falsch")
                pw.setText("")
                val w2 = ParentLock.waitSeconds(this)
                msg.text = if (w2 > 0) "Falsches Passwort. Gesperrt für $w2 s." else "Falsches Passwort."
            }
        }
        pw.setOnEditorActionListener { _, _, _ -> tryPw(); true }
        root.addView(button("Entsperren") { tryPw() })

        val bioOn = ParentLock.biometricEnabled(this) && ParentLock.biometricAvailable(this)
        if (bioOn) {
            root.addView(button("Mit Fingerabdruck entsperren") { startBiometric(msg, { Stats.inc(this, "entsperrt_finger"); unlock() }, {}) })
        }
        root.addView(msg)
        if (prefs.getBoolean(ParentLock.BIO_INVALIDATED, false)) {
            msg.text = invalidatedText()
        }
        root.addView(TextView(this).apply {
            setTextColor(muted)
            textSize = 12f
            setPadding(0, dp(24), 0, 0)
            text = "Passwort vergessen? Systemeinstellungen → Apps → MoDisplayColor → Speicher → " +
                "„Daten löschen“. Dadurch werden alle Einstellungen der App zurückgesetzt."
        })
        setContentView(ScrollView(this).apply {
            setBackgroundColor(bg)
            addView(root)
        })
        if (bioOn) root.post { startBiometric(msg, { Stats.inc(this, "entsperrt_finger"); unlock() }, {}) }
    }

    private fun unlock() {
        unlocked = true
        lockShown = false
        setContentView(mainView)
        resumeFromExit()
        refreshStatus()
        onMainShown()
    }

    private fun invalidatedText() =
        "Im System wurde ein neuer Fingerabdruck bzw. ein neues Gesicht hinzugefügt. Zur Sicherheit " +
            "ist das Entsperren per Biometrie jetzt aus – bitte mit dem Passwort entsperren und die " +
            "Biometrie in der Elternsperre neu aktivieren."

    /** Biometrie-Abfrage, die an den Keystore-Schlüssel gebunden ist. */
    private fun startBiometric(msg: TextView, onSuccess: () -> Unit, onFail: () -> Unit) {
        if (Build.VERSION.SDK_INT < 29) return onFail()
        val cipher = ParentLock.cipher(this)
        if (cipher == null) {
            msg.text = invalidatedText()
            onFail()
            return
        }
        val b = BiometricPrompt.Builder(this)
            .setTitle("MoDisplayColor")
            .setSubtitle("Eltern-Bereich entsperren")
            .setNegativeButton("Passwort verwenden", mainExecutor) { _, _ -> onFail() }
        if (Build.VERSION.SDK_INT >= 30) {
            b.setAllowedAuthenticators(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG)
        }
        try { b.build().authenticate(
            BiometricPrompt.CryptoObject(cipher),
            CancellationSignal(),
            mainExecutor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                    if (ParentLock.verify(result?.cryptoObject?.cipher)) onSuccess()
                    else {
                        msg.text = "Biometrie konnte nicht bestätigt werden."
                        onFail()
                    }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                    onFail()
                }
            }
        ) } catch (_: Exception) {
            msg.text = "Fingerabdruck ist gerade nicht verfügbar – bitte mit Passwort entsperren."
            onFail()
        }
    }

    // ---------- Elternsperre in den Einstellungen ----------

    private fun buildLockSection(root: LinearLayout) {
        val s = section(root)
        s.addView(label("🔒 Elternsperre"))
        lockInfo = TextView(this).apply {
            setTextColor(muted)
            textSize = 13f
        }
        s.addView(lockInfo)
        setPwBtn = button("Passwort festlegen") { passwordDialog() }
        s.addView(setPwBtn)
        bioSwitch = Switch(this).apply {
            text = "Auch mit Fingerabdruck entsperren"
            setTextColor(fg)
            setPadding(0, dp(8), 0, dp(8))
            setOnCheckedChangeListener { _, on ->
                if (syncing) return@setOnCheckedChangeListener
                if (on) enableBiometric() else {
                    ParentLock.disableBiometric(this@MainActivity)
                    refreshLock()
                }
            }
        }
        s.addView(bioSwitch)
        removeLockBtn = button("Elternsperre entfernen") {
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Elternsperre entfernen?")
                .setMessage("Danach kann jeder die Einstellungen ändern und den Filter ausschalten.")
                .setPositiveButton("Entfernen") { _, _ ->
                    ParentLock.removeLock(this)
                    refreshLock()
                }
                .setNegativeButton("Abbrechen", null)
                .show()
        }
        s.addView(removeLockBtn)
    }

    private fun passwordDialog() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
        }
        fun field(h: String) = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            hint = h
            isSingleLine = true
        }
        val p1 = field("Neues Passwort (mind. 4 Zeichen)")
        val p2 = field("Passwort wiederholen")
        box.addView(p1)
        box.addView(p2)
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(if (ParentLock.isEnabled(this)) "Passwort ändern" else "Eltern-Passwort festlegen")
            .setView(box)
            .setPositiveButton("Speichern") { _, _ ->
                val a = p1.text.toString()
                when {
                    a.length < 4 -> toast("Das Passwort braucht mindestens 4 Zeichen.")
                    a != p2.text.toString() -> toast("Die Passwörter stimmen nicht überein.")
                    else -> {
                        ParentLock.setPassword(this, a)
                        unlocked = true
                        toast("Elternsperre aktiv. Beim nächsten Öffnen wird das Passwort abgefragt.")
                        refreshLock()
                    }
                }
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun enableBiometric() {
        try {
            ParentLock.createKey()
        } catch (_: Exception) {
            toast("Biometrie konnte nicht eingerichtet werden. Ist im System ein Fingerabdruck hinterlegt?")
            refreshLock()
            return
        }
        startBiometric(lockInfo, {
            ParentLock.setBiometricEnabled(this, true)
            toast("Fingerabdruck-Entsperrung aktiv")
            refreshLock()
        }, {
            ParentLock.disableBiometric(this)
            refreshLock()
        })
    }

    private fun refreshLock() {
        val on = ParentLock.isEnabled(this)
        val bioAvail = ParentLock.biometricAvailable(this)
        val bioOn = ParentLock.biometricEnabled(this)
        lockInfo.text = if (!on) {
            "Aus. Lege ein Passwort fest, damit nur Eltern die Einstellungen ändern und den Filter " +
                "ausschalten können."
        } else {
            "Aktiv: Die Einstellungen öffnen sich nur mit Passwort. Ausschalten über die Kachel und " +
                "„Aus“ in der Benachrichtigung sind gesperrt." +
                if (bioOn) "\n\nFingerabdruck: Fügt jemand in den Systemeinstellungen einen neuen " +
                    "Fingerabdruck oder ein neues Gesicht hinzu, wird die Biometrie-Entsperrung automatisch " +
                    "ungültig – dann geht es nur noch mit dem Passwort."
                else if (!bioAvail && Build.VERSION.SDK_INT >= 29) "\n\nFür Fingerabdruck-Entsperrung " +
                    "zuerst im System einen Fingerabdruck einrichten."
                else ""
        }
        setPwBtn.text = if (on) "Passwort ändern" else "Passwort festlegen"
        removeLockBtn.visibility = if (on) View.VISIBLE else View.GONE
        bioSwitch.visibility = if (on && bioAvail) View.VISIBLE else View.GONE
        syncing = true
        bioSwitch.isChecked = bioOn
        syncing = false
    }

    private fun toast(t: String) = Toast.makeText(this, t, Toast.LENGTH_LONG).show()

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
            setPadding(0, 0, 0, dp(8))
        })
        root.addView(Button(this).apply {
            text = "⏻  EXIT – alles beenden"
            isAllCaps = false
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(Color.parseColor("#8E1D3B"))
            }
            setOnClickListener { askExit() }
        }, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(48)
        ).apply { bottomMargin = dp(16) })

        // --- Status / Berechtigung ---
        val status = section(root)
        statusText = TextView(this).apply { setTextColor(fg); textSize = 15f }
        status.addView(statusText)
        overlayBtn = button("Berechtigung „Über anderen Apps einblenden“ erteilen") {
            openExternal(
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
            openExternal(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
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
        colors.addView(TextView(this).apply {
            setTextColor(muted)
            textSize = 12f
            setPadding(0, dp(6), 0, 0)
            text = "Abends eher Rot, Nachtlicht oder Sepia – Blau und Violett machen wacher."
        })
        colors.addView(button("ℹ️ Wie wirken Farben? (mit Studien)") {
            openExternal(Intent(this, ColorInfoActivity::class.java))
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

        // --- Statistik ---
        val stats = section(root)
        stats.addView(label("📊 Statistik"))
        stats.addView(TextView(this).apply {
            setTextColor(muted)
            textSize = 13f
            text = "Wie lange welche App genutzt wird – mit und ohne Filter, nach Färbung, über 3–12 Monate, " +
                "plus Zufallsvergleich und Zähler."
        })
        stats.addView(button("Statistik öffnen") { openExternal(Intent(this, StatsActivity::class.java)) })

        // --- Elternsperre ---
        buildLockSection(root)

        // --- Unterstützen ---
        val support = section(root)
        support.addView(label("💛 Unterstützen"))
        support.addView(TextView(this).apply {
            setTextColor(muted)
            textSize = 13f
            text = "MoDisplayColor ist Open Source, kostenlos und werbefrei – das Projekt lebt von Spenden."
        })
        val donateRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(8), 0, 0)
        }
        donateRow.addView(TextView(this).apply {
            text = "💛 Spenden"
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(Color.BLACK)
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(22), dp(20), dp(22), dp(20))
            background = GradientDrawable().apply { cornerRadius = dp(28).toFloat(); setColor(Color.parseColor("#FFC93C")) }
            isClickable = true
            Donate.attachGesture(this@MainActivity, this)
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(8) })
        donateRow.addView(TextView(this).apply {
            text = "GitHub"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(fg)
            setPadding(dp(18), dp(20), dp(18), dp(20))
            background = GradientDrawable().apply {
                cornerRadius = dp(28).toFloat()
                setColor(Color.TRANSPARENT)
                setStroke(dp(1), muted)
            }
            setOnClickListener { Donate.open(this@MainActivity, Donate.GITHUB_URL) }
        })
        support.addView(donateRow)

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
        setOnClickListener { pickPreset(name, c) }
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
                override fun onStopTrackingTouch(s: SeekBar?) {
                    if (name == "Rot" || name == "Grün" || name == "Blau") {
                        Stats.inc(this@MainActivity, "farbwechsel")
                        Stats.inc(this@MainActivity, "farbwahl_Eigene")
                    } else {
                        Stats.inc(this@MainActivity, "staerke_geaendert")
                    }
                }
            })
        }
        parent.addView(tv)
        parent.addView(sb)
        return sb
    }

    // ---------- Logik ----------

    private fun pickPreset(name: String, c: Int) {
        prefs.edit().putInt(Prefs.COLOR, c).putString(Prefs.PRESET, name).apply()
        Stats.inc(this, "farbwechsel")
        Stats.inc(this, "farbwahl_$name")
        syncing = true
        rBar.progress = Color.red(c)
        gBar.progress = Color.green(c)
        bBar.progress = Color.blue(c)
        syncing = false
        if (!enableSwitch.isChecked) enableSwitch.isChecked = true
        updatePreview()
    }

    private fun saveRgb() {
        prefs.edit().putString(Prefs.PRESET, "Eigene").apply()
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
        Stats.inc(this, if (on) "filter_an" else "filter_aus")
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
        refreshLock()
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
