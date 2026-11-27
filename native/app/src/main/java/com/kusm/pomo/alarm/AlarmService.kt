package com.kusm.pomo.alarm

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.util.Log
import com.kusm.pomo.engine

/**
 * Runs when the session-end alarm fires. In order: advance the session in the Engine (which also
 * schedules the next alarm when auto-start is on), then play the sound, then show whatever UI
 * fits. Sound never depends on the UI step succeeding.
 */
class AlarmService : Service() {
    private var cpuLock: PowerManager.WakeLock? = null
    private var screenLock: PowerManager.WakeLock? = null
    private var shown: Notification? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val endAt = intent?.getLongExtra(EXTRA_END_AT, -1) ?: -1
        val fired = engine.onAlarmFired(endAt)

        if (fired == null) {
            // Late or duplicate delivery. A service started this way must still go foreground
            // once; then carry on with whatever a real alarm is doing, or leave.
            Log.i(TAG, "Ignoring alarm for $endAt: state has moved on")
            foreground(shown ?: Notifications.placeholder(this))
            if (!AlarmPlayer.ringing.value) finish(remove = true)
            return START_NOT_STICKY
        }

        val power = getSystemService(PowerManager::class.java)
        // App on screen: the app itself is the UI, so just make the sound. Otherwise post the
        // alarm notification; its full-screen intent opens AlarmActivity on a locked phone.
        val inApp = engine.uiVisible && power.isInteractive
        Log.i(TAG, "Alarm: ${fired.ended} ended, insistent=${fired.insistent}, inApp=$inApp, interactive=${power.isInteractive}")

        val ctx = engine.localizedContext()
        foreground(if (inApp) Notifications.placeholder(ctx) else Notifications.alarm(ctx, engine.data.value, fired))

        releaseLocks()
        cpuLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "pomo:alarm").apply {
            acquire(AlarmPlayer.TIMEOUT_MS + 10_000)
        }
        if (!power.isInteractive) {
            // Light the screen even when the full-screen intent is not permitted.
            @Suppress("DEPRECATION")
            screenLock = power.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "pomo:alarmscreen",
            ).apply { acquire(5_000) }
        }

        AlarmPlayer.start(this, breakEnded = fired.ended.isBreak, insistent = fired.insistent) {
            finish(remove = inApp)
        }
        return START_NOT_STICKY
    }

    private fun foreground(n: Notification) {
        shown = n
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                startForeground(Notifications.ALARM_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(Notifications.ALARM_ID, n)
            }
        } catch (e: Exception) {
            // Sound must not depend on this. Post the notification the plain way and carry on.
            Log.w(TAG, "startForeground refused", e)
            Notifications.post(this, Notifications.ALARM_ID, n)
        }
    }

    /** The alarm ended by itself. Keep the notification as a record unless the app was showing. */
    private fun finish(remove: Boolean) {
        stopForeground(if (remove) STOP_FOREGROUND_REMOVE else STOP_FOREGROUND_DETACH)
        stopSelf()
    }

    private fun releaseLocks() {
        listOf(cpuLock, screenLock).forEach { lock -> try { if (lock?.isHeld == true) lock.release() } catch (_: Exception) {} }
        cpuLock = null
        screenLock = null
    }

    override fun onDestroy() {
        // Reached via finish() (already silent) or Engine.silenceAlarm() (user dismissed).
        AlarmPlayer.stop()
        releaseLocks()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "Pomo"
        private const val EXTRA_END_AT = "endAt"

        fun intent(ctx: Context, endAt: Long?): Intent =
            Intent(ctx, AlarmService::class.java).apply { if (endAt != null) putExtra(EXTRA_END_AT, endAt) }
    }
}
