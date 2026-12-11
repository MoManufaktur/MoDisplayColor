package de.momanufaktur.modisplaycolor

import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Elternsperre für die Einstellungen.
 *
 * Passwort: nur als PBKDF2-Hash mit Zufalls-Salt gespeichert.
 * Fingerabdruck/Gesicht: Android lässt Apps keine eigenen Fingerabdrücke anlegen. Stattdessen
 * erzeugt die App einen Schlüssel im Android-Keystore, der nur mit Biometrie nutzbar ist und
 * UNGÜLTIG wird, sobald jemand in den Systemeinstellungen einen neuen Fingerabdruck / ein neues
 * Gesicht hinzufügt. Dann klappt das Entsperren nur noch mit dem Passwort.
 */
object ParentLock {
    private const val HASH = "lock_hash"
    private const val SALT = "lock_salt"
    private const val BIO = "lock_bio"
    private const val FAILS = "lock_fails"
    private const val LOCKED_UNTIL = "lock_until"
    const val BIO_INVALIDATED = "lock_bio_invalidated"
    private const val KEY_ALIAS = "modisplaycolor_parent_bio"
    private const val ITERATIONS = 20_000

    fun isEnabled(c: Context) = Prefs.get(c).getString(HASH, null) != null

    // ---------- Passwort ----------

    private fun hash(pw: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pw.toCharArray(), salt, ITERATIONS, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    fun setPassword(c: Context, pw: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        Prefs.get(c).edit()
            .putString(SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
            .putString(HASH, Base64.encodeToString(hash(pw, salt), Base64.NO_WRAP))
            .putInt(FAILS, 0)
            .apply()
    }

    fun removeLock(c: Context) {
        disableBiometric(c)
        Prefs.get(c).edit().remove(HASH).remove(SALT).remove(FAILS).remove(LOCKED_UNTIL).apply()
    }

    /** Sekunden, die nach zu vielen Fehlversuchen noch gewartet werden muss (0 = sofort). */
    fun waitSeconds(c: Context): Long {
        val until = Prefs.get(c).getLong(LOCKED_UNTIL, 0)
        return ((until - System.currentTimeMillis()) / 1000).coerceAtLeast(0)
    }

    fun check(c: Context, pw: String): Boolean {
        if (waitSeconds(c) > 0) return false
        val p = Prefs.get(c)
        val salt = Base64.decode(p.getString(SALT, "") ?: "", Base64.NO_WRAP)
        val stored = Base64.decode(p.getString(HASH, "") ?: "", Base64.NO_WRAP)
        val ok = stored.isNotEmpty() && MessageDigest.isEqual(hash(pw, salt), stored)
        if (ok) {
            p.edit().putInt(FAILS, 0).apply()
        } else {
            // Nach 5 Fehlversuchen 30 s Sperre, danach jedes Mal doppelt so lang (max. 1 h)
            val fails = p.getInt(FAILS, 0) + 1
            val e = p.edit().putInt(FAILS, fails)
            if (fails >= 5) {
                val secs = (30L shl (fails - 5).coerceAtMost(7)).coerceAtMost(3600)
                e.putLong(LOCKED_UNTIL, System.currentTimeMillis() + secs * 1000)
            }
            e.apply()
        }
        return ok
    }

    // ---------- Biometrie ----------

    fun biometricAvailable(c: Context): Boolean {
        if (Build.VERSION.SDK_INT < 29) return false
        return try {
            val bm = c.getSystemService(BiometricManager::class.java) ?: return false
            val r = if (Build.VERSION.SDK_INT >= 30) {
                bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            } else {
                @Suppress("DEPRECATION")
                bm.canAuthenticate()
            }
            r == BiometricManager.BIOMETRIC_SUCCESS
        } catch (_: Exception) {
            // z. B. fehlende Berechtigung oder Hersteller-Eigenheit: dann eben nur Passwort
            false
        }
    }

    fun biometricEnabled(c: Context) = Prefs.get(c).getBoolean(BIO, false)

    /** Neuen Schlüssel anlegen (erst nach erfolgreicher Bestätigung per Fingerabdruck aktiv). */
    fun createKey() {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (ks.containsAlias(KEY_ALIAS)) ks.deleteEntry(KEY_ALIAS)
        val b = KeyGenParameterSpec.Builder(
            KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
        if (Build.VERSION.SDK_INT >= 30) {
            b.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        } else {
            @Suppress("DEPRECATION")
            b.setUserAuthenticationValidityDurationSeconds(-1)
        }
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(b.build())
            generateKey()
        }
    }

    /**
     * Cipher für einen Biometrie-Vorgang. null = Schlüssel fehlt oder wurde durch einen
     * neu hinzugefügten Fingerabdruck / ein neues Gesicht ungültig.
     */
    fun cipher(c: Context): Cipher? = try {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val key = ks.getKey(KEY_ALIAS, null) as? SecretKey ?: return null
        Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key) }
    } catch (_: KeyPermanentlyInvalidatedException) {
        markInvalidated(c)
        null
    } catch (_: Exception) {
        null
    }

    /** Beweist, dass der Schlüssel wirklich per Biometrie freigegeben wurde. */
    fun verify(cipher: Cipher?): Boolean = try {
        cipher != null && cipher.doFinal(byteArrayOf(1)).isNotEmpty()
    } catch (_: Exception) {
        false
    }

    fun setBiometricEnabled(c: Context, on: Boolean) {
        Prefs.get(c).edit().putBoolean(BIO, on).putBoolean(BIO_INVALIDATED, false).apply()
    }

    fun disableBiometric(c: Context) {
        try {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (ks.containsAlias(KEY_ALIAS)) ks.deleteEntry(KEY_ALIAS)
        } catch (_: Exception) {
        }
        Prefs.get(c).edit().putBoolean(BIO, false).apply()
    }

    private fun markInvalidated(c: Context) {
        disableBiometric(c)
        Prefs.get(c).edit().putBoolean(BIO_INVALIDATED, true).apply()
    }
}
