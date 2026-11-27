package com.kusm.pomo.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimerMachineTest {
    private val settings = Settings(workDuration = 25, shortBreakDuration = 5, longBreakDuration = 15)
    private val auto = settings.copy(autoStart = true)
    private val t0 = 1_000_000L
    private val min = 60_000L

    private fun TimerState.on(e: Event, now: Long = t0, s: Settings = settings) = TimerMachine.reduce(this, e, s, now)
    private fun TimerState.left(now: Long = t0) = TimerMachine.remainingMs(this, settings, now)

    @Test fun `fresh timer shows the full work duration`() {
        assertEquals(25 * min, TimerState().left())
    }

    @Test fun `start sets the end time and counts down against the clock`() {
        val s = TimerState().on(Event.Start)
        assertEquals(t0 + 25 * min, s.endAt)
        assertEquals(15 * min, s.left(t0 + 10 * min))
        assertEquals(0, s.left(t0 + 99 * min))
    }

    @Test fun `start while running changes nothing`() {
        val s = TimerState().on(Event.Start)
        assertEquals(s, s.on(Event.Start, t0 + min))
    }

    @Test fun `pause keeps the remaining time and resume continues from it`() {
        val paused = TimerState().on(Event.Start).on(Event.Pause, t0 + 10 * min)
        assertFalse(paused.running)
        assertEquals(15 * min, paused.left(t0 + 50 * min))
        val resumed = paused.on(Event.Start, t0 + 60 * min)
        assertEquals(t0 + 75 * min, resumed.endAt)
    }

    @Test fun `pause at or after the end is ignored so the alarm can finish the session`() {
        val s = TimerState().on(Event.Start)
        assertEquals(s, s.on(Event.Pause, s.endAt!!))
        assertEquals(s, s.on(Event.Pause, s.endAt!! + 500))
    }

    @Test fun `reset returns to a full paused session of the same type`() {
        val s = TimerState(session = SessionType.SHORT_BREAK, completed = 1).on(Event.Start).on(Event.Reset, t0 + min)
        assertFalse(s.running)
        assertEquals(SessionType.SHORT_BREAK, s.session)
        assertEquals(5 * min, s.left())
    }

    @Test fun `work expiring starts a short break and counts the pomodoro`() {
        val s = TimerState().on(Event.Start).on(Event.Expire(), t0 + 25 * min)
        assertEquals(SessionType.SHORT_BREAK, s.session)
        assertEquals(1, s.completed)
        assertFalse(s.running)
        assertEquals(Snapshot(SessionType.WORK, 0), s.previous)
    }

    @Test fun `every fourth pomodoro earns a long break`() {
        val s = TimerState(completed = 3).on(Event.Expire())
        assertEquals(SessionType.LONG_BREAK, s.session)
        assertEquals(4, s.completed)
        assertEquals(SessionType.SHORT_BREAK, TimerState(completed = 4).on(Event.Expire()).session)
    }

    @Test fun `a break expiring returns to work without counting`() {
        val s = TimerState(session = SessionType.LONG_BREAK, completed = 4).on(Event.Expire())
        assertEquals(SessionType.WORK, s.session)
        assertEquals(4, s.completed)
    }

    @Test fun `auto-start runs the next session from the moment of expiry`() {
        val s = TimerState().on(Event.Expire(), t0, auto)
        assertEquals(t0 + 5 * min, s.endAt)
    }

    @Test fun `a stale expiry never auto-starts`() {
        assertNull(TimerState().on(Event.Expire(stale = true), t0, auto).endAt)
    }

    @Test fun `skip advances like an expiry and honours auto-start`() {
        assertEquals(SessionType.SHORT_BREAK, TimerState().on(Event.Skip).session)
        assertTrue(TimerState().on(Event.Skip, t0, auto).running)
    }

    @Test fun `back undoes a transition including the pomodoro count`() {
        val s = TimerState(completed = 2).on(Event.Expire()).on(Event.Back)
        assertEquals(SessionType.WORK, s.session)
        assertEquals(2, s.completed)
        assertFalse(s.running)
        assertNull(s.previous)
    }

    @Test fun `back with nothing to undo changes nothing`() {
        assertEquals(TimerState(), TimerState().on(Event.Back))
    }

    @Test fun `back onto a missed break shows its challenge again`() {
        val onBreak = TimerState(session = SessionType.SHORT_BREAK, completed = 1, challengeId = "c")
        val backOnBreak = onBreak.on(Event.Expire()).on(Event.Back)
        assertEquals("c", backOnBreak.challengeId)
        assertTrue(backOnBreak.challengePrompt)
        val inline = onBreak.on(Event.Expire()).on(Event.Back, t0, settings.copy(inlineChallenge = true))
        assertFalse(inline.challengePrompt)
    }

    @Test fun `seek while running moves the end time`() {
        val s = TimerState().on(Event.Start).on(Event.Seek(3 * min), t0 + min)
        assertEquals(t0 + 4 * min, s.endAt)
    }

    @Test fun `seek while paused sets the remaining time, clamped to the session`() {
        assertEquals(3 * min, TimerState().on(Event.Seek(3 * min)).left())
        assertEquals(1_000, TimerState().on(Event.Seek(0)).left())
        assertNull(TimerState().on(Event.Seek(999 * min)).pausedRemainingMs)
    }

    @Test fun `shortening a duration caps a paused session's remaining time`() {
        val paused = TimerState(pausedRemainingMs = 20 * min)
        assertEquals(10 * min, TimerMachine.remainingMs(paused, settings.copy(workDuration = 10), t0))
    }

    @Test fun `done closes the challenge prompt`() {
        assertFalse(TimerState(session = SessionType.SHORT_BREAK, challengePrompt = true).on(Event.ChallengeDone).challengePrompt)
    }
}
