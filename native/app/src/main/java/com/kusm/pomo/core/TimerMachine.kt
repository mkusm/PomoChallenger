package com.kusm.pomo.core

sealed interface Event {
    data object Start : Event
    data object Pause : Event
    data object Reset : Event
    data object Skip : Event
    data object Back : Event
    data object ChallengeDone : Event
    data class Seek(val remainingMs: Long) : Event

    /**
     * The session ran out. [stale] means we only noticed long afterwards (reboot, lost alarm):
     * the transition still happens, but the next session is never auto-started.
     */
    data class Expire(val stale: Boolean = false) : Event
}

/**
 * The whole timer as a pure function: (state, event, settings, now) → state.
 * No Android, no clocks, no side effects — the Engine performs those from the result.
 */
object TimerMachine {
    const val LONG_BREAK_EVERY = 4
    private const val MIN_REMAINING_MS = 1_000L

    fun remainingMs(s: TimerState, settings: Settings, now: Long): Long {
        val total = settings.durationMs(s.session)
        return if (s.endAt != null) (s.endAt - now).coerceAtLeast(0)
        else (s.pausedRemainingMs ?: total).coerceAtMost(total)
    }

    fun reduce(s: TimerState, e: Event, settings: Settings, now: Long): TimerState = when (e) {
        Event.Start ->
            if (s.running) s
            else s.copy(endAt = now + remainingMs(s, settings, now), pausedRemainingMs = null)

        Event.Pause -> {
            val left = s.endAt?.minus(now)
            // At or past the end the alarm is already on its way; let it do the transition.
            if (left == null || left <= 0) s else s.copy(endAt = null, pausedRemainingMs = left)
        }

        Event.Reset -> s.copy(endAt = null, pausedRemainingMs = null)

        is Event.Seek -> {
            val total = settings.durationMs(s.session)
            val left = e.remainingMs.coerceIn(MIN_REMAINING_MS, total)
            if (s.running) s.copy(endAt = now + left)
            else s.copy(pausedRemainingMs = left.takeIf { it < total })
        }

        Event.Skip -> advance(s, settings, now, autoStart = settings.autoStart)
        is Event.Expire -> advance(s, settings, now, autoStart = settings.autoStart && !e.stale)

        Event.Back -> s.previous?.let { p ->
            TimerState(
                session = p.session,
                completed = p.completed,
                challengeId = p.challengeId,
                // Landing back on a break re-surfaces the challenge that was missed.
                challengePrompt = p.session.isBreak && p.challengeId != null && !settings.inlineChallenge,
            )
        } ?: s

        Event.ChallengeDone -> s.copy(challengePrompt = false)
    }

    private fun advance(s: TimerState, settings: Settings, now: Long, autoStart: Boolean): TimerState {
        val completed = if (s.session == SessionType.WORK) s.completed + 1 else s.completed
        val next = when {
            s.session != SessionType.WORK -> SessionType.WORK
            completed % LONG_BREAK_EVERY == 0 -> SessionType.LONG_BREAK
            else -> SessionType.SHORT_BREAK
        }
        return TimerState(
            session = next,
            completed = completed,
            endAt = if (autoStart) now + settings.durationMs(next) else null,
            previous = Snapshot(s.session, s.completed, s.challengeId),
            // A new break gets its challenge from the Engine, which owns the picker's history.
        )
    }
}
