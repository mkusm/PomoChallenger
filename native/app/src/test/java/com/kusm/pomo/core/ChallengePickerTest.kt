package com.kusm.pomo.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChallengePickerTest {
    private val today = "2026-01-15"
    private val a = Challenge("a", "A", "Fitness")
    private val b = Challenge("b", "B", "Fitness")
    private val c = Challenge("c", "C", "Home")

    /** Feeds the picker a fixed sequence of "random" numbers. */
    private fun seq(vararg values: Double): () -> Double {
        var i = 0
        return { values[i++ % values.size] }
    }

    private fun pick(
        list: List<Challenge>, type: SessionType = SessionType.SHORT_BREAK, history: History = History(),
        diverse: Boolean = false, random: () -> Double = seq(0.0),
    ) = ChallengePicker.pick(list, type, history, today, diverse, random = random)

    @Test fun `nothing to pick from gives null`() = assertNull(pick(emptyList()))

    @Test fun `long-break-only challenges are skipped on short breaks`() {
        val long = a.copy(tags = listOf(Tag.LONG_BREAK_ONLY))
        assertNull(pick(listOf(long)))
        assertEquals(long, pick(listOf(long), SessionType.LONG_BREAK))
    }

    @Test fun `short-break-only challenges are skipped on long breaks`() {
        val short = a.copy(tags = listOf(Tag.SHORT_BREAK_ONLY))
        assertNull(pick(listOf(short), SessionType.LONG_BREAK))
        assertEquals(short, pick(listOf(short)))
    }

    @Test fun `once-a-day challenges are not repeated the same day`() {
        val daily = a.copy(tags = listOf(Tag.ONCE_A_DAY))
        assertNull(pick(listOf(daily), history = History(usedOn = mapOf("a" to today))))
        assertEquals(daily, pick(listOf(daily), history = History(usedOn = mapOf("a" to "2026-01-14"))))
    }

    @Test fun `recently shown challenges are avoided`() {
        assertEquals(b, pick(listOf(a, b), history = History(recent = listOf("a"))))
    }

    @Test fun `recent challenges come back when nothing else is left`() {
        assertEquals(a, pick(listOf(a), history = History(recent = listOf("a"))))
    }

    @Test fun `diverse mode usually moves to a different group`() {
        val h = History(lastGroup = "Fitness")
        assertEquals(c, pick(listOf(a, b, c), history = h, diverse = true, random = seq(0.5, 0.0)))
    }

    @Test fun `diverse mode sometimes stays in the same group`() {
        val h = History(lastGroup = "Fitness")
        assertEquals(a, pick(listOf(a, b, c), history = h, diverse = true, random = seq(0.9, 0.0)))
    }

    @Test fun `diverse mode falls back when the last group has nothing eligible`() {
        val h = History(lastGroup = "Gone")
        assertEquals(a, pick(listOf(a, c), history = h, diverse = true, random = seq(0.9, 0.0)))
    }

    @Test fun `a random value of exactly one cannot index past the end`() {
        assertEquals(b, pick(listOf(a, b), random = seq(1.0)))
    }

    @Test fun `record tracks group, recency and today's use`() {
        val h = ChallengePicker.record(History(recent = listOf("x", "y", "z"), usedOn = mapOf("old" to "2026-01-01")), a, today)
        assertEquals("Fitness", h.lastGroup)
        assertEquals(listOf("a", "x", "y"), h.recent)
        assertEquals(mapOf("a" to today), h.usedOn)
        assertTrue(ChallengePicker.record(h, a, today).recent.count { it == "a" } == 1)
    }
}
