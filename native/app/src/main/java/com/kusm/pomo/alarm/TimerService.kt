package com.kusm.pomo.alarm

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
            if (!d.timer.running) return stop()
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

    /** Leave the notification in place (the Engine re-posts it as paused/idle, or removes it). */
    fun stop() {
        handler.removeCallbacks(tick)
        instance = null
        stopForeground(STOP_FOREGROUND_DETACH)
        stopSelf()
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        if (instance === this) instance = null
        super.onDestroy()
    }

    companion object {
        private var instance: TimerService? = null

        /** Run exactly while a session is running. Call before posting the timer notification. */
        fun sync(ctx: Context, running: Boolean) {
            if (!running) { instance?.stop(); return }
            if (instance != null) return
            try { ctx.startForegroundService(Intent(ctx, TimerService::class.java)) } catch (e: Exception) {
                // Not allowed from the background right now; the notification still shows, static.
                Log.w("Pomo", "Could not start countdown service", e)
            }
        }
    }
}
