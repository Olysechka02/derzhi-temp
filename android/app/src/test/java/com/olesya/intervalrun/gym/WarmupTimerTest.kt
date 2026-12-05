package com.olesya.intervalrun.gym

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Таймер разминки идёт вне экрана: сигнал в конце срабатывает, даже если страницы уже нет. */
@OptIn(ExperimentalCoroutinesApi::class)
class WarmupTimerTest {
    @After
    fun tearDown() = WarmupTimer.reset()

    @Test
    fun endFiresOnceAfterFiveMinutesAndPauseHolds() = runTest {
        var ends = 0
        WarmupTimer.start(backgroundScope, 7L, 1_000L) { ends++ }
        assertTrue(WarmupTimer.of(7L)!!.clock.running)
        advanceTimeBy(100_000L)
        // Пауза на 100-й секунде: сигнал не придёт, пока не продолжит.
        WarmupTimer.stop(7L, 101_000L)
        advanceTimeBy(400_000L)
        runCurrent()
        assertEquals(0, ends)
        assertEquals(100, WarmupTimer.of(7L)!!.clock.elapsedSec(999_999L))
        // Продолжила: осталось 200 с.
        WarmupTimer.start(backgroundScope, 7L, 500_000L) { ends++ }
        advanceTimeBy(199_000L)
        runCurrent()
        assertEquals(0, ends)
        advanceTimeBy(2_000L)
        runCurrent()
        assertEquals(1, ends)
        val s = WarmupTimer.of(7L)!!
        assertTrue(s.ended)
        assertFalse(s.clock.running)
        // Другая тренировка не видит чужую разминку.
        assertEquals(null, WarmupTimer.of(8L))
    }
}
