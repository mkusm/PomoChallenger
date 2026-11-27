package com.kusm.pomo.alarm

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import com.kusm.pomo.engine

/**
 * Keeps the countdown notification's progress bar and clock moving while a session runs.
 * Display only: the alarm is scheduled with AlarmManager and does not need this service alive.
 */
class TimerService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            val d = engine.data.value
            if (!d.timer.running) return stop(Notifications.timer(engine.localizedContext(), d, System.currentTimeMillis()))
            val now = System.currentTimeMillis()
            Notifications.updateTimer(engine.localizedContext(), d, now)
            // Wake just after the remaining time crosses the next whole second.
            handler.postDelayed(this, (d.timer.endAt!! - now).mod(1000L) + 20)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        instance = this
        val ctx = engine.localizedContext()
        val n = Notifications.timer(ctx, engine.data.value, System.currentTimeMillis()) ?: Notifications.placeholder(ctx)
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(Notifications.TIMER_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(Notifications.TIMER_ID, n)
            }
        } catch (e: Exception) {
            Log.w("Pomo", "Countdown service could not go foreground; the bar will not animate", e)
            stopSelf()
            return START_NOT_STICKY
        }
        handler.removeCallbacks(tick)
        tick.run()
        // If the system kills us mid-session, come back and keep the bar moving.
        return START_STICKY
    }

    /**
     * Stop, leaving [final] as the notification (or removing it when null).
     *
     * When a foreground service lets go of its notification, Android re-posts its own copy of it
     * asynchronously — and that can land after a fresh notify() from us. So hand the service the
     * final card first: whatever Android re-posts is then the paused/idle card, not a stale
     * running one with its chronometer still ticking.
     */
    fun stop(final: Notification?) {
        handler.removeCallbacks(tick)
        instance = null
        if (final != null) {
            try { startForeground(Notifications.TIMER_ID, final) } catch (e: Exception) {
                Log.w("Pomo", "Could not hand over final countdown card", e)
            }
        }
        stopForeground(if (final != null) STOP_FOREGROUND_DETACH else STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        if (instance === this) instance = null
        super.onDestroy()
    }

    companion object {
        private var instance: TimerService? = null

        /**
         * Run exactly while a session is running. [current] is the timer notification for the
         * new state; a stopping service leaves it in place.
         */
        fun sync(ctx: Context, running: Boolean, current: Notification?) {
            if (!running) { instance?.stop(current); return }
            if (instance != null) return
            try { ctx.startForegroundService(Intent(ctx, TimerService::class.java)) } catch (e: Exception) {
                // Not allowed from the background right now; the notification still shows, static.
                Log.w("Pomo", "Could not start countdown service", e)
            }
        }
    }
}
