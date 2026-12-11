package de.momanufaktur.modisplaycolor

import android.content.Context
import android.content.Intent
import android.view.inputmethod.InputMethodManager

/** Aktuelle Vordergrund-App (vom Bedienungshilfe-Dienst oder per Nutzungszugriff ermittelt). */
object Foreground {
    @Volatile
    var pkg: String? = null
}

/**
 * Regeln, in welchen Apps der Filter automatisch pausiert.
 * Reihenfolge: manuell pausiert > manuell erlaubt > automatische Banking-Erkennung.
 */
object AppRules {
    const val EXCLUDED = "excluded_apps"
    const val ALLOWED = "allowed_apps"
    const val AUTO_BANKING = "auto_banking"
    const val NOTIFY_PAUSE = "notify_pause"

    // Teile von Paketnamen typischer Banking-, TAN-, Bezahl- und Krypto-Apps
    private val KEYWORDS = listOf(
        "bank", "sparkasse", "starfinanz", "fiduciagad", "pushtan", "phototan", "securego",
        "tan2go", "paypal", "comdirect", "consors", "ingdiba", "number26", "dkb", "revolut",
        "postbank", "commerzbank", "traderepublic", "scalable", "bitpanda", "coinbase",
        "binance", "kraken", "klarna", "finanzguru", "elster",
    )

    // Fenster, die die Vordergrund-App nicht wechseln (Benachrichtigungsleiste, Systemdialoge)
    private val IGNORED = setOf("com.android.systemui", "android")

    private var imeCache: Set<String> = emptySet()
    private var imeCacheTime = 0L

    fun looksLikeBanking(pkg: String): Boolean {
        val p = pkg.lowercase()
        return KEYWORDS.any { p.contains(it) }
    }

    fun excluded(c: Context): Set<String> =
        Prefs.get(c).getStringSet(EXCLUDED, emptySet())?.toSet() ?: emptySet()

    fun allowed(c: Context): Set<String> =
        Prefs.get(c).getStringSet(ALLOWED, emptySet())?.toSet() ?: emptySet()

    fun autoBanking(c: Context) = Prefs.get(c).getBoolean(AUTO_BANKING, true)

    fun notifyOnPause(c: Context) = Prefs.get(c).getBoolean(NOTIFY_PAUSE, true)

    fun shouldPause(c: Context, pkg: String?): Boolean {
        if (pkg == null || pkg == c.packageName) return false
        if (pkg in excluded(c)) return true
        if (pkg in allowed(c)) return false
        return autoBanking(c) && looksLikeBanking(pkg)
    }

    /** Setzt für eine App fest: pausieren (true) oder trotzdem filtern (false). */
    fun setPaused(c: Context, pkg: String, pause: Boolean) {
        val ex = excluded(c).toMutableSet()
        val al = allowed(c).toMutableSet()
        if (pause) {
            ex += pkg
            al -= pkg
        } else {
            ex -= pkg
            if (looksLikeBanking(pkg)) al += pkg
        }
        Prefs.get(c).edit().putStringSet(EXCLUDED, ex).putStringSet(ALLOWED, al).apply()
    }

    /** Tastatur, Benachrichtigungsleiste usw. sollen die Pause nicht aufheben. */
    fun isIgnoredWindow(c: Context, pkg: String): Boolean {
        if (pkg in IGNORED) return true
        val now = System.currentTimeMillis()
        if (now - imeCacheTime > 60_000) {
            imeCache = try {
                c.getSystemService(InputMethodManager::class.java)
                    ?.inputMethodList?.map { it.packageName }?.toSet() ?: emptySet()
            } catch (_: Exception) {
                emptySet()
            }
            imeCacheTime = now
        }
        return pkg in imeCache
    }

    fun isLauncher(c: Context, pkg: String): Boolean {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return c.packageManager.resolveActivity(home, 0)?.activityInfo?.packageName == pkg
    }

    fun label(c: Context, pkg: String): String = try {
        val pm = c.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Exception) {
        pkg
    }

    /** Alle Apps mit Startsymbol (ohne diese App), sortiert nach Name. */
    @Suppress("DEPRECATION")
    fun launcherApps(c: Context): List<Pair<String, String>> {
        val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return c.packageManager.queryIntentActivities(i, 0)
            .map { it.activityInfo.packageName }
            .distinct()
            .filter { it != c.packageName }
            .map { it to label(c, it) }
            .sortedBy { it.second.lowercase() }
    }
}
