package de.momanufaktur.modisplaycolor

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * Eltern-Bestätigung für kritische Aktionen (z. B. EXIT).
 * Ohne Elternsperre: einfache Sicherheitsabfrage. Mit Sperre: Passwort oder Fingerabdruck.
 */
object ParentGate {

    fun confirm(a: Activity, title: String, message: String, onOk: () -> Unit, onCancel: () -> Unit = {}) {
        if (!ParentLock.isEnabled(a)) {
            AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("Ja, beenden") { _, _ -> onOk() }
                .setNegativeButton("Abbrechen") { _, _ -> onCancel() }
                .setOnCancelListener { onCancel() }
                .show()
            return
        }
        val dp = a.resources.displayMetrics.density
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding((20 * dp).toInt(), (8 * dp).toInt(), (20 * dp).toInt(), 0)
        }
        box.addView(TextView(a).apply { text = message; setPadding(0, 0, 0, (8 * dp).toInt()) })
        val pw = EditText(a).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            hint = "Eltern-Passwort"
            isSingleLine = true
        }
        box.addView(pw)
        var done = false
        val b = AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(title)
            .setView(box)
            .setPositiveButton("Beenden") { _, _ ->
                val wait = ParentLock.waitSeconds(a)
                when {
                    wait > 0 -> { toast(a, "Zu viele Fehlversuche – bitte noch $wait s warten."); onCancel() }
                    ParentLock.check(a, pw.text.toString()) -> { done = true; onOk() }
                    else -> { toast(a, "Falsches Passwort"); Stats.inc(a, "passwort_falsch"); onCancel() }
                }
            }
            .setNegativeButton("Abbrechen") { _, _ -> onCancel() }
            .setOnCancelListener { onCancel() }
        if (ParentLock.biometricEnabled(a) && ParentLock.biometricAvailable(a)) {
            b.setNeutralButton("Fingerabdruck") { _, _ ->
                biometric(a, { done = true; onOk() }, onCancel)
            }
        }
        b.show()
    }

    private fun biometric(a: Activity, onOk: () -> Unit, onFail: () -> Unit) {
        if (Build.VERSION.SDK_INT < 29) return onFail()
        val cipher = ParentLock.cipher(a)
        if (cipher == null) {
            toast(a, "Fingerabdruck ungültig (neu hinzugefügt?) – bitte Passwort verwenden.")
            return onFail()
        }
        try {
            val pb = BiometricPrompt.Builder(a)
                .setTitle("MoDisplayColor beenden")
                .setSubtitle("Mit Fingerabdruck bestätigen")
                .setNegativeButton("Abbrechen", a.mainExecutor) { _, _ -> onFail() }
            if (Build.VERSION.SDK_INT >= 30) {
                pb.setAllowedAuthenticators(android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG)
            }
            pb.build().authenticate(
                BiometricPrompt.CryptoObject(cipher), CancellationSignal(), a.mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        if (ParentLock.verify(result?.cryptoObject?.cipher)) onOk() else onFail()
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) = onFail()
                }
            )
        } catch (_: Exception) {
            toast(a, "Fingerabdruck gerade nicht verfügbar – bitte Passwort verwenden.")
            onFail()
        }
    }

    private fun toast(c: Context, t: String) = Toast.makeText(c, t, Toast.LENGTH_LONG).show()

    /** Alles beenden: Filter-Overlay, Dienst, Statistik und Benachrichtigung – bis zum nächsten Öffnen der App. */
    fun exitEverything(c: Context) {
        Stats.inc(c, "exit")
        Prefs.setExited(c, true)
        OverlayService.stop(c)
    }
}
