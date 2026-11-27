package com.kusm.pomo

import android.content.Context
import android.content.Intent
import android.util.Log
import com.kusm.pomo.alarm.AlarmPlayer
import com.kusm.pomo.alarm.AlarmScheduler
import com.kusm.pomo.alarm.AlarmService
import com.kusm.pomo.alarm.Notifications
import com.kusm.pomo.alarm.TimerService
import com.kusm.pomo.core.Challenge
import com.kusm.pomo.core.ChallengePicker
import com.kusm.pomo.core.DEFAULT_CHALLENGES
import com.kusm.pomo.core.DEFAULT_GROUPS
import com.kusm.pomo.core.Event
import com.kusm.pomo.core.History
import com.kusm.pomo.core.SessionType
import com.kusm.pomo.core.Settings
import com.kusm.pomo.core.Tag
import com.kusm.pomo.core.TimerMachine
import com.kusm.pomo.data.AppData
import com.kusm.pomo.data.Store
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate
import java.util.Locale
import java.util.UUID

/**
 * The single owner of app state. Every change — a button, a notification action, the alarm
 * firing — goes through [mutate], which persists the new state and then makes the outside world
 * match it (the pending alarm, the timer notification). The UI only observes [data].
 *
 * Nothing here needs the UI to be alive: the alarm can start the process cold, advance the
 * session and schedule the next one.
 */
class Engine(private val ctx: Context) {
    data class Fired(val ended: SessionType, val insistent: Boolean)

    val store = Store(ctx)
    private val _data = MutableStateFlow(store.load())
    val data: StateFlow<AppData> = _data.asStateFlow()
    val ringing: StateFlow<Boolean> get() = AlarmPlayer.ringing

    /** True while MainActivity is started; decides how an alarm presents itself. */
    @Volatile var uiVisible = false

    private fun now() = System.currentTimeMillis()
    private fun today() = LocalDate.now().toString()
    fun localizedContext(): Context = Locales.wrap(ctx, _data.value.settings.language)

    fun onProcessStart() {
        val d = _data.value
        Notifications.ensureChannels(localizedContext())
        // Re-arm after a process death; harmless if the same alarm is still pending. A past
        // endAt is left alone — that alarm is either in flight or catchUp() will deal with it.
        d.timer.endAt?.let {
            if (it > now()) { AlarmScheduler.schedule(ctx, it); TimerService.sync(ctx, true, null) }
        }
        Notifications.updateTimer(localizedContext(), d, now())
    }

    @Synchronized
    private fun mutate(f: (AppData, Long) -> AppData) {
        val now = now()
        val old = _data.value
        val new = f(old, now)
        if (new == old) return
        _data.value = new
        store.save(old, new)

        if (new.timer.endAt != old.timer.endAt) {
            if (new.timer.endAt != null) AlarmScheduler.schedule(ctx, new.timer.endAt)
            else AlarmScheduler.cancel(ctx)
        }
        if (new.settings.language != old.settings.language) Notifications.ensureChannels(localizedContext())
        if (new.timer != old.timer || new.settings != old.settings) {
            val lc = localizedContext()
            val card = Notifications.timer(lc, new, now)
            TimerService.sync(ctx, new.timer.running, card)
            if (card != null) Notifications.post(lc, Notifications.TIMER_ID, card)
            else ctx.getSystemService(android.app.NotificationManager::class.java).cancel(Notifications.TIMER_ID)
        }
    }

    // ── Timer ────────────────────────────────────────────────────────────────────────────────

    /** A user action. Touching any control also acknowledges a ringing alarm. */
    fun dispatch(e: Event) {
        silenceAlarm()
        mutate { d, now -> apply(d, e, now) }
    }

    private fun apply(d: AppData, e: Event, now: Long): AppData {
        val timer = TimerMachine.reduce(d.timer, e, d.settings, now)
        val out = d.copy(timer = timer)
        val startedBreak = (e is Event.Skip || e is Event.Expire) && timer.session.isBreak
        return if (startedBreak) offerChallenge(out, d.history.lastGroup) else out
    }

    private fun offerChallenge(d: AppData, lastGroup: String?): AppData {
        val today = today()
        val pick = ChallengePicker.pick(
            d.challenges, d.timer.session, d.history, today, d.settings.diverseGroups, lastGroup,
        ) ?: return d
        return d.copy(
            history = ChallengePicker.record(d.history, pick, today),
            timer = d.timer.copy(
                challengeId = pick.id,
                challengePrompt = d.timer.challengePrompt || !d.settings.inlineChallenge,
            ),
        )
    }

    /** "Try a different one". */
    fun nextChallenge() {
        silenceAlarm()
        mutate { d, _ ->
            if (!d.timer.session.isBreak) d
            else offerChallenge(d, d.currentChallenge?.group ?: d.history.lastGroup)
        }
    }

    /**
     * Called by AlarmService when the alarm for [endAt] goes off. Advances the session (and, with
     * auto-start, schedules the next alarm) and reports what just ended. Returns null if that
     * alarm no longer matches the state — paused, skipped or already handled — so a late or
     * duplicate delivery is a no-op.
     */
    @Synchronized
    fun onAlarmFired(endAt: Long): Fired? {
        val d = _data.value
        if (d.timer.endAt == null || d.timer.endAt != endAt) return null
        val fired = Fired(d.timer.session, d.settings.insistentAlarm)
        mutate { cur, now -> apply(cur, Event.Expire(), now) }
        return fired
    }

    /**
     * Safety net for an alarm that never arrived. Slightly overdue with the app on screen: ring
     * now. Long overdue (reboot, force-stop): just move on quietly, without auto-starting.
     */
    fun catchUp() {
        val endAt = _data.value.timer.endAt ?: return
        val overdue = now() - endAt
        when {
            overdue > STALE_AFTER_MS -> {
                Log.w(TAG, "Session ended ${overdue / 1000}s ago with no alarm; advancing quietly")
                mutate { d, now -> if (d.timer.endAt == endAt) apply(d, Event.Expire(stale = true), now) else d }
            }
            overdue > LATE_AFTER_MS && uiVisible -> {
                Log.w(TAG, "Alarm is ${overdue}ms late; firing it from the app")
                try { ctx.startForegroundService(AlarmService.intent(ctx, endAt)) } catch (e: Exception) {
                    Log.w(TAG, "Could not start AlarmService", e)
                }
            }
        }
    }

    fun silenceAlarm() {
        AlarmPlayer.stop()
        ctx.stopService(Intent(ctx, AlarmService::class.java))
        Notifications.cancelAlarm(ctx)
    }

    // ── Settings ─────────────────────────────────────────────────────────────────────────────

    fun updateSettings(f: (Settings) -> Settings) = mutate { d, _ -> d.copy(settings = f(d.settings)) }

    fun clearHistory() = mutate { d, _ -> d.copy(history = History()) }

    fun factoryReset() = mutate { d, _ ->
        d.copy(
            settings = Settings(language = if (Locale.getDefault().language == "pl") "pl" else "en"),
            challenges = DEFAULT_CHALLENGES, groups = DEFAULT_GROUPS, history = History(),
        )
    }

    // ── Challenges ───────────────────────────────────────────────────────────────────────────

    fun addGroup(name: String) = mutate { d, _ ->
        if (name.isBlank() || name in d.groups) d else d.copy(groups = d.groups + name.trim())
    }

    fun deleteGroup(name: String) = mutate { d, _ ->
        d.copy(groups = d.groups - name, challenges = d.challenges.filter { it.group != name })
    }

    fun addChallenge(group: String, text: String) = mutate { d, _ ->
        if (text.isBlank()) d
        else d.copy(challenges = d.challenges + Challenge(UUID.randomUUID().toString(), text.trim(), group))
    }

    fun updateChallenge(id: String, text: String, tags: List<Tag>) = mutate { d, _ ->
        d.copy(challenges = d.challenges.map { if (it.id == id) it.copy(text = text.trim(), tags = tags) else it })
    }

    fun deleteChallenge(id: String) = mutate { d, _ -> d.copy(challenges = d.challenges.filter { it.id != id }) }

    private companion object {
        const val TAG = "Pomo"
        const val LATE_AFTER_MS = 3_000L
        const val STALE_AFTER_MS = 60_000L
    }
}
