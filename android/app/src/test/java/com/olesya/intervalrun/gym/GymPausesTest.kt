package com.olesya.intervalrun.gym

import com.olesya.intervalrun.ui.gym.gymElapsedText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Пауза тренировки зала: степпер посреди тренировки в её время не входит. */
class GymPausesTest {
    private val min = 60_000L

    @Test
    fun pauseTimeIsNotWorkoutTime() {
        var p = GymPauses(7)
        assertFalse(p.paused)
        p = p.pause(10 * min)
        assertTrue(p.paused)
        assertEquals(5 * min, p.currentMs(15 * min))
        // Повторная пауза ничего не меняет.
        assertEquals(p, p.pause(12 * min))
        p = p.resume(30 * min)
        assertFalse(p.paused)
        assertEquals(20 * min, p.beforeMs(40 * min))
        // Тренировка 40 минут, из них 20 — пауза.
        assertEquals("идёт 20 мин", gymElapsedText(0, 40 * min, p))
        assertEquals("пауза · тренировка 20 мин", gymElapsedText(0, 45 * min, p.pause(40 * min)))
        assertEquals("идёт 40 мин", gymElapsedText(0, 40 * min, null))
    }

    @Test
    fun onlyPausesBeforeTheLastSetShortenTheWorkout() {
        // Пауза 10–30 (степпер), последний подход на 35-й минуте, потом пауза с 36-й до завершения.
        val p = GymPauses(7).pause(10 * min).resume(30 * min).pause(36 * min)
        assertEquals(20 * min, p.beforeMs(35 * min))
        // Конец тренировки внутри паузы — считается только часть до него.
        assertEquals(5 * min, GymPauses(7).pause(10 * min).resume(30 * min).beforeMs(15 * min))
        assertEquals(0, p.beforeMs(5 * min))
    }

    @Test
    fun newPauseNeverOverlapsThePreviousOne() {
        val p = GymPauses(7).pause(10 * min).resume(30 * min).pause(20 * min)
        assertEquals(30 * min, p.openSinceMs)
        assertEquals(25 * min, p.beforeMs(35 * min))
    }

    @Test
    fun survivesSaving() {
        val p = GymPauses(7).pause(10 * min).resume(30 * min).pause(40 * min).resume(41 * min)
        assertEquals(p.closed, GymPauses.decodeClosed(p.encode()))
        assertEquals(emptyList<Pair<Long, Long>>(), GymPauses.decodeClosed(null))
        assertEquals(emptyList<Pair<Long, Long>>(), GymPauses.decodeClosed("мусор;1-"))
    }
}
