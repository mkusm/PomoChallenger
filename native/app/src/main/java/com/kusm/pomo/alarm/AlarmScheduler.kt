package com.kusm.pomo.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.util.Log
import com.kusm.pomo.ui.MainActivity
import android.content.Intent

/** The one pending end-of-session alarm. Scheduling replaces it; there is never more than one. */
object AlarmScheduler {
    private const val REQUEST_ALARM = 1001
    private const val REQUEST_SHOW = 1002
    private const val BASE = PendingIntent.FLAG_IMMUTABLE

    fun schedule(ctx: Context, endAt: Long) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        // Straight to a foreground service: an alarm-clock alarm is allowed to start one from
        // the background, and it is exempt from Doze.
        val fire = PendingIntent.getForegroundService(
            ctx, REQUEST_ALARM, AlarmService.intent(ctx, endAt), BASE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val show = PendingIntent.getActivity(
            ctx, REQUEST_SHOW, Intent(ctx, MainActivity::class.java), BASE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        try {
            am.setAlarmClock(AlarmManager.AlarmClockInfo(endAt, show), fire)
        } catch (e: SecurityException) {
            // Exact alarms revoked (Android 12–13 only; 13+ grants USE_EXACT_ALARM at install).
            Log.w("Pomo", "Exact alarm denied, falling back to inexact", e)
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, endAt, fire)
        }
    }

    fun cancel(ctx: Context) {
        // Cancel the alarm, not the PendingIntent: a delivery already in flight must still land
        // (AlarmService ignores it if the state has moved on).
        PendingIntent.getForegroundService(
            ctx, REQUEST_ALARM, AlarmService.intent(ctx, null), BASE or PendingIntent.FLAG_NO_CREATE,
        )?.let { ctx.getSystemService(AlarmManager::class.java).cancel(it) }
    }
}
