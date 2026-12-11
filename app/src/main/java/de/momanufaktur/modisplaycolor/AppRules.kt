package de.momanufaktur.modisplaycolor

import android.content.Context
import android.content.Intent

/** Zuletzt erkannte Vordergrund-App (per Nutzungszugriff). */
object Foreground {
    @Volatile
    var pkg: String? = null
}

/**
 * Wo der Filter wirkt:
 *  ALWAYS  – überall
 *  ONLY    – nur in den ausgewählten Apps (z. B. Videoplayer, Mediathek)
 *  EXCEPT  – überall außer in den ausgewählten Apps
 */
object AppRules {
    const val MODE = "app_mode"
    const val SELECTED = "selected_apps"

    const val ALWAYS = "always"
    const val ONLY = "only"
    const val EXCEPT = "except"

    fun mode(c: Context): String = Prefs.get(c).getString(MODE, ALWAYS) ?: ALWAYS

    fun selected(c: Context): Set<String> =
        Prefs.get(c).getStringSet(SELECTED, emptySet())?.toSet() ?: emptySet()

    fun setSelected(c: Context, apps: Set<String>) {
        Prefs.get(c).edit().putStringSet(SELECTED, apps).apply()
    }

    fun needsForeground(c: Context) = mode(c) != ALWAYS

    /** Soll der Filter bei dieser Vordergrund-App sichtbar sein? */
    fun isActive(c: Context, pkg: String?): Boolean {
        // In MoDisplayColor selbst immer zeigen, damit man die Wirkung beim Einstellen sieht
        if (pkg == c.packageName) return true
        return when (mode(c)) {
            ONLY -> pkg != null && pkg in selected(c)
            EXCEPT -> pkg == null || pkg !in selected(c)
            else -> true
        }
    }

    private var launcherPkg: String? = null

    /** Startbildschirm (wird in der Statistik nicht als App gezählt). */
    fun isLauncher(c: Context, pkg: String): Boolean {
        val home = launcherPkg ?: try {
            val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            c.packageManager.resolveActivity(i, 0)?.activityInfo?.packageName
        } catch (_: Exception) {
            null
        }?.also { launcherPkg = it }
        return pkg == home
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
