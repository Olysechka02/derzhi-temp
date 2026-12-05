package com.olesya.intervalrun.domain.gym

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RestTimerTest {
    @Test
    fun announcesTenSecondsThenDone() {
        val t = RestTimer()
        t.start(0, 90)
        assertTrue(t.running)
        assertEquals(90, t.remainingSec(0))
        assertEquals(emptyList<RestEvent>(), t.tick(70_000))
        assertEquals(20, t.remainingSec(70_000))
        assertEquals(listOf(RestEvent.TEN_LEFT), t.tick(80_000))
        assertEquals(emptyList<RestEvent>(), t.tick(81_000)) // один раз
        assertEquals(1, t.remainingSec(89_100))
        assertEquals(listOf(RestEvent.DONE), t.tick(90_000))
        assertFalse(t.running)
        assertNull(t.remainingSec(90_000))
        assertEquals(emptyList<RestEvent>(), t.tick(91_000))
    }

    @Test
    fun lateTickSkipsTenAndSaysOnlyDone() {
        val t = RestTimer()
        t.start(0, 90)
        assertEquals(listOf(RestEvent.DONE), t.tick(95_000))
    }

    @Test
    fun shortRestHasNoTenSecondWarning() {
        val t = RestTimer()
        t.start(0, 8)
        assertEquals(emptyList<RestEvent>(), t.tick(1_000))
        assertEquals(listOf(RestEvent.DONE), t.tick(8_000))
    }

    @Test
    fun plusAndMinusFifteen() {
        val t = RestTimer()
        t.start(0, 60)
        t.add(10_000, 15) // осталось 65
        assertEquals(65, t.remainingSec(10_000))
        t.add(10_000, -15)
        t.add(10_000, -15) // 35
        assertEquals(35, t.remainingSec(10_000))
        t.add(10_000, -40) // в минус — отдых окончен молча
        assertFalse(t.running)
        assertEquals(emptyList<RestEvent>(), t.tick(11_000))
    }

    @Test
    fun plusAfterWarningReArmsIt() {
        val t = RestTimer()
        t.start(0, 30)
        assertEquals(listOf(RestEvent.TEN_LEFT), t.tick(20_000))
        t.add(21_000, 15) // осталось 24
        assertEquals(emptyList<RestEvent>(), t.tick(22_000))
        assertEquals(listOf(RestEvent.TEN_LEFT), t.tick(35_000))
    }

    @Test
    fun minusIntoLastTenDoesNotAnnounce() {
        val t = RestTimer()
        t.start(0, 20)
        t.add(0, -15) // 5 с
        assertEquals(emptyList<RestEvent>(), t.tick(1_000))
        assertEquals(listOf(RestEvent.DONE), t.tick(5_000))
    }

    @Test
    fun skipStopsSilently() {
        val t = RestTimer()
        t.start(0, 90)
        t.skip()
        assertFalse(t.running)
        assertEquals(emptyList<RestEvent>(), t.tick(100_000))
    }

    @Test
    fun restartReplacesRunningTimer() {
        val t = RestTimer()
        t.start(0, 90)
        t.start(30_000, 60)
        assertEquals(60, t.remainingSec(30_000))
        assertEquals(90_000L, t.endAtMs)
        assertEquals(60, t.totalSec)
    }

    @Test
    fun timedCountdownCues() {
        assertEquals(TimedCue.TICK, timedCue(3))
        assertEquals(TimedCue.TICK, timedCue(2))
        assertEquals(TimedCue.TICK, timedCue(1))
        assertEquals(TimedCue.DONE, timedCue(0))
        assertNull(timedCue(4))
        assertNull(timedCue(30))
        assertNull(timedCue(-1)) // передержка — молча
    }
}
