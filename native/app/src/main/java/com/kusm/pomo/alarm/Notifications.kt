package com.kusm.pomo.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.annotation.RequiresApi
import android.widget.RemoteViews
import androidx.core.app.NotificationCompat
import com.kusm.pomo.Engine
import com.kusm.pomo.R
import com.kusm.pomo.core.SessionType
import com.kusm.pomo.core.TimerMachine
import com.kusm.pomo.data.AppData
import com.kusm.pomo.ui.MainActivity

/**
 * Both channels are silent. Notifications here are purely visual; AlarmPlayer makes the sound.
 * That is why the channel ids never need a version bump when a sound changes.
 *
 * Every function takes a context already wrapped in the app language (Engine.localizedContext).
 */
object Notifications {
    const val TIMER_ID = 1
    const val ALARM_ID = 2
    // Default importance (still silent): Android hides low-importance "silent" notifications
    // from the lock screen on many setups. Importance is frozen per channel id, hence the new id.
    private const val CH_TIMER = "countdown"
    private const val CH_TIMER_OLD = "timer"
    private const val CH_ALARM = "alarm"
    const val EXTRA_BREAK_ENDED = "breakEnded"
    const val EXTRA_INSISTENT = "insistent"
    const val EXTRA_DISMISS_ALARM = "dismissAlarm"

    // What androidx's setRequestPromotedOngoing(true) writes; the platform SDK has no constant for it.
    private const val EXTRA_REQUEST_PROMOTED_ONGOING = "android.requestPromotedOngoing"

    private const val IMMUTABLE = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

    fun ensureChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        // Re-creating an existing channel only updates its name, which is what a language change needs.
        nm.deleteNotificationChannel(CH_TIMER_OLD)
        nm.createNotificationChannel(
            NotificationChannel(CH_TIMER, ctx.getString(R.string.channel_timer), NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(null, null)
                enableVibration(false)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
        )
        nm.createNotificationChannel(
            // High importance is what makes it a heads-up and lets the full-screen intent fire.
            NotificationChannel(CH_ALARM, ctx.getString(R.string.channel_alarm), NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
        )
    }

    fun post(ctx: Context, id: Int, n: Notification) {
        try { ctx.getSystemService(NotificationManager::class.java).notify(id, n) } catch (e: Exception) {
            Log.w("Pomo", "notify failed", e)
        }
    }

    fun cancelAlarm(ctx: Context) = ctx.getSystemService(NotificationManager::class.java).cancel(ALARM_ID)

    fun sessionLabel(ctx: Context, type: SessionType): String = ctx.getString(
        when (type) {
            SessionType.WORK -> R.string.session_focus
            SessionType.SHORT_BREAK -> R.string.session_short_break
            SessionType.LONG_BREAK -> R.string.session_long_break
        },
    )

    fun sessionColor(type: SessionType): Int = when (type) {
        SessionType.WORK -> 0xFFE53935.toInt()
        SessionType.SHORT_BREAK -> 0xFF43A047.toInt()
        SessionType.LONG_BREAK -> 0xFF1E88E5.toInt()
    }

    private fun openApp(ctx: Context, request: Int, dismissAlarm: Boolean = false) = PendingIntent.getActivity(
        ctx, request,
        Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(EXTRA_DISMISS_ALARM, dismissAlarm),
        IMMUTABLE,
    )

    private fun action(ctx: Context, action: String, request: Int) = PendingIntent.getBroadcast(
        ctx, request, Intent(ctx, ActionReceiver::class.java).setAction(action), IMMUTABLE,
    )

    // ── Timer: the ongoing countdown / paused / ready notification ───────────────────────────

    /** Makes the timer notification match the state: posts it, or removes it when none is due. */
    fun updateTimer(ctx: Context, d: AppData, now: Long) {
        val n = timer(ctx, d, now)
        if (n == null) ctx.getSystemService(NotificationManager::class.java).cancel(TIMER_ID) else post(ctx, TIMER_ID, n)
    }

    /**
     * Play/pause button plus a bar that drains as the session runs, with the time on top.
     * TimerService re-posts this every second while running. Null when nothing should show.
     */
    fun timer(ctx: Context, d: AppData, now: Long): Notification? {
        val t = d.timer
        if (!t.running && t.pausedRemainingMs == null && !d.settings.persistentNotification) return null

        val total = d.settings.durationMs(t.session)
        val left = TimerMachine.remainingMs(t, d.settings, now)
        if (d.settings.liveUpdate && Build.VERSION.SDK_INT >= 36) return liveTimer(ctx, d, total, left)
        val views = RemoteViews(
            ctx.packageName,
            when (t.session) {
                SessionType.WORK -> R.layout.notification_timer_work
                SessionType.SHORT_BREAK -> R.layout.notification_timer_short_break
                SessionType.LONG_BREAK -> R.layout.notification_timer_long_break
            },
        ).apply {
            setProgressBar(R.id.timer_progress, 1000, if (total > 0) (left * 1000 / total).toInt() else 0, false)
            // Mirrored, so the bar empties toward the button as time runs out.
            setFloat(R.id.timer_progress, "setScaleX", -1f)
            setTextViewText(R.id.timer_text, formatClock(left))
            setImageViewResource(R.id.timer_button, if (t.running) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play)
            setOnClickPendingIntent(
                R.id.timer_button,
                if (t.running) action(ctx, ActionReceiver.PAUSE, 11) else action(ctx, ActionReceiver.START, 12),
            )
        }
        return NotificationCompat.Builder(ctx, CH_TIMER)
            .setSmallIcon(R.drawable.ic_timer)
            .setContentTitle(sessionLabel(ctx, t.session))
            .setColor(sessionColor(t.session))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setStyle(NotificationCompat.DecoratedCustomViewStyle())
            .setCustomContentView(views)
            .setCustomBigContentView(views)
            .setContentIntent(openApp(ctx, 10))
            .build()
    }

    /**
     * The same countdown as an Android 16 Live Update: the system's own progress style, which it
     * may pin to the lock screen and show as a status-bar chip. Promotion only works with a
     * standard style, so this cannot reuse the custom layout.
     */
    @RequiresApi(36)
    private fun liveTimer(ctx: Context, d: AppData, total: Long, left: Long): Notification {
        val t = d.timer
        val color = sessionColor(t.session)
        val b = Notification.Builder(ctx, CH_TIMER)
            .setSmallIcon(R.drawable.ic_timer)
            .setContentTitle(sessionLabel(ctx, t.session))
            .setContentText(formatClock(left))
            .setColor(color)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openApp(ctx, 10))
            .setStyle(
                Notification.ProgressStyle()
                    .setStyledByProgress(true)
                    .setProgressSegments(listOf(Notification.ProgressStyle.Segment(1000).setColor(color)))
                    .setProgress(if (total > 0) ((total - left) * 1000 / total).toInt() else 0),
            )
            .addExtras(Bundle().apply { putBoolean(EXTRA_REQUEST_PROMOTED_ONGOING, true) })
        if (t.endAt != null) {
            // The status-bar chip counts down from this by itself.
            b.setWhen(t.endAt).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
            b.addAction(Notification.Action.Builder(null, ctx.getString(R.string.pause), action(ctx, ActionReceiver.PAUSE, 11)).build())
        } else {
            b.setShowWhen(false).setShortCriticalText(formatClock(left))
            b.addAction(Notification.Action.Builder(null, ctx.getString(R.string.start), action(ctx, ActionReceiver.START, 12)).build())
        }
        return b.build()
    }

    fun canPostLiveUpdates(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 36 || ctx.getSystemService(NotificationManager::class.java).canPostPromotedNotifications()

    // ── Alarm ────────────────────────────────────────────────────────────────────────────────

    /** The session-end alert, for when the app is not on screen. [d] is the state after the transition. */
    fun alarm(ctx: Context, d: AppData, fired: Engine.Fired): Notification {
        val breakEnded = fired.ended.isBreak
        val fullScreen = PendingIntent.getActivity(
            ctx, 20,
            Intent(ctx, AlarmActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION)
                .putExtra(EXTRA_BREAK_ENDED, breakEnded)
                .putExtra(EXTRA_INSISTENT, fired.insistent),
            IMMUTABLE,
        )
        val dismiss = action(ctx, ActionReceiver.DISMISS, 21)
        // A break is starting: lead with what to do in it.
        val challenge = d.currentChallenge?.takeIf { d.timer.session.isBreak }
        val b = NotificationCompat.Builder(ctx, CH_ALARM)
            .setSmallIcon(R.drawable.ic_timer)
            .setContentTitle(ctx.getString(if (breakEnded) R.string.alarm_headline_break else R.string.alarm_headline_work))
            .setContentText(challenge?.text ?: ctx.getString(if (breakEnded) R.string.break_over else R.string.work_complete))
            .setColor(sessionColor(fired.ended))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setAutoCancel(true)
            .setContentIntent(openApp(ctx, 22, dismissAlarm = true))
            .setDeleteIntent(dismiss)
            .setFullScreenIntent(fullScreen, true)
        if (fired.insistent) b.addAction(0, ctx.getString(R.string.dismiss), dismiss)
        return b.build()
    }

    /**
     * What the alarm service runs under while the app itself is on screen. Android holds back a
     * low-priority service notification for ~10 s, so for a single ding this is never seen.
     */
    fun placeholder(ctx: Context): Notification = NotificationCompat.Builder(ctx, CH_TIMER)
        .setSmallIcon(R.drawable.ic_timer)
        .setContentTitle(ctx.getString(R.string.app_name))
        .setSilent(true)
        .setContentIntent(openApp(ctx, 23, dismissAlarm = true))
        .addAction(0, ctx.getString(R.string.dismiss), action(ctx, ActionReceiver.DISMISS, 21))
        .build()

    fun formatClock(ms: Long): String {
        val s = (ms + 999) / 1000
        return "%02d:%02d".format(s / 60, s % 60)
    }
}
