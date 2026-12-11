package de.momanufaktur.modisplaycolor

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
import android.provider.Settings
import android.view.WindowManager

/** Modus „Overlay-Berechtigung": Vordergrunddienst mit Benachrichtigung. */
class OverlayService : Service() {

    companion object {
        @Volatile
        var running = false
        const val ACTION_OFF = "de.momanufaktur.modisplaycolor.OFF"
        private const val CHANNEL = "filter"
        private const val NOTIF_ID = 1
        private const val POLL_MS = 1200L

        // Android 12+: Berührungen gehen nur durch Overlays mit Alpha ≤ 0,8 hindurch.
        const val MAX_ALPHA = 0.8f

        fun stop(c: Context) {
            c.stopService(Intent(c, OverlayService::class.java))
        }
    }

    private lateinit var controller: OverlayController
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> update() }
    private val handler = Handler(Looper.getMainLooper())

    // Auto-Pause im Overlay-Modus: Vordergrund-App per Nutzungszugriff abfragen
    private val poll = object : Runnable {
        override fun run() {
            val pkg = ForegroundDetector.current(this@OverlayService)
            if (pkg != null && !AppRules.isIgnoredWindow(this@OverlayService, pkg) && pkg != Foreground.pkg) {
                Foreground.pkg = pkg
                update()
            }
            handler.postDelayed(this, POLL_MS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        startAsForeground()
        controller = OverlayController(this, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, MAX_ALPHA)
        Prefs.get(this).registerOnSharedPreferenceChangeListener(listener)
        handler.post(poll)
        update()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_OFF) Prefs.setEnabled(this, false)
        update()
        return START_STICKY
    }

    private fun update() {
        if (!::controller.isInitialized) return
        val st = Prefs.state(this)
        if (!st.enabled || !Settings.canDrawOverlays(this) || FilterAccessibilityService.running) {
            controller.hide()
            PauseNotifier.update(this, null)
            stopSelf()
            return
        }
        val pkg = Foreground.pkg
        val pause = AppRules.shouldPause(this, pkg)
        controller.apply(if (pause) st.copy(enabled = false) else st)
        PauseNotifier.update(this, if (pause) pkg else null)
    }

    override fun onDestroy() {
        handler.removeCallbacks(poll)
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
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val off = PendingIntent.getService(
            this, 1, Intent(this, OverlayService::class.java).setAction(ACTION_OFF),
            PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_filter)
            .setContentTitle("MoDisplayColor aktiv")
            .setContentText("Farbfilter liegt über dem Display")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, R.drawable.ic_filter), "Aus", off
                ).build()
            )
            .build()

        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }
}
