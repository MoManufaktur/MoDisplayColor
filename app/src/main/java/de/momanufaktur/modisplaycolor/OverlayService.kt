package de.momanufaktur.modisplaycolor

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowManager

/** Vordergrunddienst, der das Farbfilter-Overlay hält. */
class OverlayService : Service() {

    companion object {
        @Volatile
        var running = false
        const val ACTION_OFF = "de.momanufaktur.modisplaycolor.OFF"
        private const val CHANNEL = "filter"
        private const val NOTIF_ID = 1
        private const val POLL_MS = 1000L

        // Android 12+: Berührungen gehen nur durch Overlays mit Alpha ≤ 0,8 hindurch.
        const val MAX_ALPHA = 0.8f

        fun stop(c: Context) {
            c.stopService(Intent(c, OverlayService::class.java))
        }
    }

    private lateinit var controller: OverlayController
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> update() }
    private val handler = Handler(Looper.getMainLooper())
    private var lastLocked = false

    private lateinit var tracker: Stats.Tracker
    private var lastFilterOn = false

    // Jede Sekunde: Vordergrund-App erkennen, Statistik fortschreiben, Overlay prüfen
    private val poll = object : Runnable {
        override fun run() {
            val ctx = this@OverlayService
            if (ForegroundDetector.hasAccess(ctx)) {
                ForegroundDetector.current(ctx)?.let { Foreground.pkg = it }
            }
            // Display aus → keine App im Vordergrund (Sitzung endet)
            val interactive = getSystemService(PowerManager::class.java)?.isInteractive ?: true
            val current = if (interactive && ForegroundDetector.hasAccess(ctx)) Foreground.pkg else null
            tracker.tick(current, interactive)
            // Selbstheilung + Zufallsvergleich: Overlay passend setzen
            update()
            handler.postDelayed(this, POLL_MS)
        }
    }

    /** Dienst wird gebraucht für den Filter und/oder die Statistik. */
    private fun needed(st: FilterState): Boolean = !Prefs.isExited(this) && (
        (st.enabled && Settings.canDrawOverlays(this)) ||
            (Stats.trackingEnabled(this) && ForegroundDetector.hasAccess(this)))

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        startAsForeground()
        controller = OverlayController(this, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, MAX_ALPHA)
        tracker = Stats.Tracker(this)
        Stats.inc(this, "dienst_start")
        Prefs.get(this).registerOnSharedPreferenceChangeListener(listener)
        handler.post(poll)
        update()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Elternsperre: „Aus" in der Benachrichtigung wirkt nur ohne Sperre
        if (intent?.action == ACTION_OFF && !ParentLock.isEnabled(this)) Prefs.setEnabled(this, false)
        update()
        return START_STICKY
    }

    private fun update() {
        if (!::controller.isInitialized || !::tracker.isInitialized) return
        val st = Prefs.state(this)
        if (!needed(st)) {
            tracker.finish()
            controller.hide()
            stopSelf()
            return
        }
        val locked = ParentLock.isEnabled(this)
        val filterOn = st.enabled
        if (locked != lastLocked || filterOn != lastFilterOn) {
            lastLocked = locked
            lastFilterOn = filterOn
            getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification())
        }
        val visible = st.enabled && Settings.canDrawOverlays(this) &&
            AppRules.isActive(this, Foreground.pkg) && tracker.filterAllowed()
        controller.apply(if (visible) st else st.copy(enabled = false))
        tracker.visible = visible
    }

    /** App aus der Übersicht weggewischt → Dienst kurz danach neu starten, solange der Filter an ist. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        scheduleRestart()
        super.onTaskRemoved(rootIntent)
    }

    private fun scheduleRestart() {
        if (!needed(Prefs.state(this))) return
        try {
            val pi = PendingIntent.getForegroundService(
                this, 7, Intent(this, OverlayService::class.java), PendingIntent.FLAG_IMMUTABLE
            )
            getSystemService(AlarmManager::class.java)
                ?.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 1500, pi)
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        handler.removeCallbacks(poll)
        if (::tracker.isInitialized) tracker.finish()
        Prefs.get(this).unregisterOnSharedPreferenceChangeListener(listener)
        if (::controller.isInitialized) controller.hide()
        running = false
        super.onDestroy()
    }

    private fun startAsForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Farbfilter aktiv", NotificationManager.IMPORTANCE_MIN)
        )
        lastLocked = ParentLock.isEnabled(this)
        lastFilterOn = Prefs.state(this).enabled
        val n = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val b = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_filter)
            .setContentTitle("MoDisplayColor aktiv")
            .setContentText(
                when {
                    !Prefs.state(this).enabled -> "Filter aus · Statistik läuft"
                    ParentLock.isEnabled(this) -> "Farbfilter aktiv · Elternsperre an"
                    else -> "Farbfilter liegt über dem Display"
                }
            )
            .setContentIntent(open)
            .setOngoing(true)
        if (!ParentLock.isEnabled(this) && Prefs.state(this).enabled) {
            val off = PendingIntent.getService(
                this, 1, Intent(this, OverlayService::class.java).setAction(ACTION_OFF),
                PendingIntent.FLAG_IMMUTABLE
            )
            b.addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, R.drawable.ic_filter), "Aus", off
                ).build()
            )
        }
        // EXIT: komplett beenden (mit Passwort, falls Elternsperre aktiv)
        val exit = PendingIntent.getActivity(
            this, 2,
            Intent(this, ExitActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE
        )
        b.addAction(
            Notification.Action.Builder(
                Icon.createWithResource(this, R.drawable.ic_filter), "EXIT", exit
            ).build()
        )
        return b.build()
    }
}
