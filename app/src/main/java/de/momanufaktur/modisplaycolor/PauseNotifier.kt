package de.momanufaktur.modisplaycolor

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon

/** Benachrichtigungen rund um die automatische Pause. */
object PauseNotifier {
    private const val CHANNEL = "pause"
    private const val ID_PAUSE = 2
    const val ID_SUGGEST = 3

    private var notifiedPkg: String? = null

    private fun nm(c: Context): NotificationManager {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Filter pausiert", NotificationManager.IMPORTANCE_LOW)
        )
        return nm
    }

    private fun action(c: Context, act: String, pkg: String, title: String): Notification.Action {
        val i = Intent(c, ActionReceiver::class.java).setAction(act).putExtra(ActionReceiver.EXTRA_PKG, pkg)
        val pi = PendingIntent.getBroadcast(
            c, (act + pkg).hashCode(), i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return Notification.Action.Builder(Icon.createWithResource(c, R.drawable.ic_filter), title, pi).build()
    }

    /** pausedPkg = App, in der gerade pausiert wird, oder null (Filter läuft normal). */
    fun update(c: Context, pausedPkg: String?) {
        if (pausedPkg == null) {
            if (notifiedPkg != null) {
                nm(c).cancel(ID_PAUSE)
                notifiedPkg = null
            }
            return
        }
        if (pausedPkg == notifiedPkg) return
        notifiedPkg = pausedPkg
        if (!AppRules.notifyOnPause(c)) return

        val name = AppRules.label(c, pausedPkg)
        val n = Notification.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_filter)
            .setContentTitle("Farbfilter pausiert")
            .setContentText("$name – läuft wieder, sobald du die App verlässt")
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .addAction(action(c, ActionReceiver.ALLOW, pausedPkg, "Hier trotzdem filtern"))
            .build()
        nm(c).notify(ID_PAUSE, n)
    }

    /** Nach manuellem Ausschalten in einer App: anbieten, dort künftig automatisch zu pausieren. */
    fun suggest(c: Context, pkg: String) {
        val name = AppRules.label(c, pkg)
        val n = Notification.Builder(c, CHANNEL)
            .setSmallIcon(R.drawable.ic_filter)
            .setContentTitle("Filter in $name automatisch pausieren?")
            .setStyle(
                Notification.BigTextStyle().bigText(
                    "Du hast den Farbfilter in $name ausgeschaltet. Soll er dort künftig automatisch " +
                        "pausieren und überall sonst an bleiben?"
                )
            )
            .setAutoCancel(true)
            .setTimeoutAfter(120_000)
            .addAction(action(c, ActionReceiver.EXCLUDE, pkg, "Ja, dort immer pausieren"))
            .build()
        nm(c).notify(ID_SUGGEST, n)
    }

    fun cancel(c: Context, id: Int) {
        nm(c).cancel(id)
        if (id == ID_PAUSE) notifiedPkg = null
    }

    fun cancelPause(c: Context) = cancel(c, ID_PAUSE)
}
