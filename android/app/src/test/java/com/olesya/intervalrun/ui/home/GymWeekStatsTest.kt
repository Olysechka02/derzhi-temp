package com.olesya.intervalrun.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class GymWeekStatsTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 100 * day
    private val min = 60_000L

    private fun session(id: Long, startMs: Long, minutes: Int, kg: Double, saved: Boolean = true, finished: Boolean = true, deleted: Boolean = false) =
        WeekSession(id, startMs, startMs + minutes * min, finished = finished, saved = saved, deleted = deleted, liftedKg = kg)

    private fun stepper(startMs: Long, minutes: Int, sessionId: Long? = null, skipped: Boolean = false, deleted: Boolean = false) =
        WeekStepper(startMs, minutes * 60, sessionId, skipped = skipped, deleted = deleted)

    @Test
    fun windowsAreLastSevenDaysAndTheSevenBefore() {
        val s = gymWeekStats(
            listOf(
                session(1, now - 1 * day, 90, 6000.0),
                session(2, now - 6 * day, 60, 4000.0),
                // Ровно 7 дней назад — уже прошлое окно.
                session(3, now - 7 * day, 80, 5000.0),
                session(4, now - 13 * day, 30, 1000.0),
                // Старше 14 дней — нигде.
                session(5, now - 15 * day, 100, 9000.0),
                // В будущем (часы переведены) — не считается.
                session(6, now + day, 100, 9000.0),
            ),
            emptyList(), now,
        )
        assertEquals(150 * 60, s.current.gymSec)
        assertEquals(10_000.0, s.current.liftedKg, 0.0)
        assertEquals(110 * 60, s.previous.gymSec)
        assertEquals(6000.0, s.previous.liftedKg, 0.0)
    }

    @Test
    fun stepperIsNotGymTimeAndOldSessionBlocksCountInStepperOnly() {
        val s = gymWeekStats(
            listOf(session(1, now - day, 90, 0.0)),
            listOf(
                stepper(now - day + 50 * min, 27, sessionId = 1),
                stepper(now - 2 * day, 25),
            ),
            now,
        )
        // В зале — только тренировка зала; степпер (в том числе старый блок из тренировки) — отдельно.
        assertEquals(90 * 60, s.current.gymSec)
        assertEquals((27 + 25) * 60, s.current.stepperSec)
        assertEquals(2, s.current.stepperBlocks)
    }

    @Test
    fun deletedDraftUnfinishedAndSkippedAreExcluded() {
        val s = gymWeekStats(
            listOf(
                session(1, now - day, 60, 3000.0, saved = false),
                session(2, now - day, 60, 3000.0, deleted = true),
                session(3, now - day, 60, 3000.0, finished = false, saved = false),
                session(4, now - day, 40, 1000.0),
            ),
            listOf(
                stepper(now - day, 20, sessionId = 1),
                stepper(now - day, 20, sessionId = 2),
                stepper(now - day, 20, sessionId = 3),
                stepper(now - day, 20, sessionId = 99),
                stepper(now - day, 20, skipped = true),
                stepper(now - day, 20, deleted = true),
                stepper(now - day, 10, sessionId = 4),
            ),
            now,
        )
        assertEquals(40 * 60, s.current.gymSec)
        assertEquals(1000.0, s.current.liftedKg, 0.0)
        // Пропуск и удалённый блок не считаются; остальные — отдельные тренировки степпера.
        assertEquals((20 * 4 + 10) * 60, s.current.stepperSec)
    }

    @Test
    fun tilesShowValuesAndDeltasAgainstPreviousWeek() {
        val s = GymWeekStats(GymWindow(185 * 60, 14_300.4, 52 * 60), GymWindow(145 * 60, 12_200.0, 25 * 60 + 59))
        val t = gymWeekTiles(s)
        assertEquals(listOf("3 ч 05", "14 300 кг"), t.map { it.value })
        assertEquals(listOf("в зале", "поднято"), t.map { it.label })
        assertEquals(listOf("▲ 40 мин", "▲ 2 100 кг"), t.map { it.delta })
        assertEquals(List(2) { Trend.BETTER }, t.map { it.trend })
    }

    @Test
    fun lessIsWorseAndEqualIsNeutral() {
        val t = gymWeekTiles(GymWeekStats(GymWindow(30 * 60, 1000.0, 0), GymWindow(95 * 60, 1000.0, 0)))
        assertEquals("▼ 1 ч 05", t[0].delta)
        assertEquals(Trend.WORSE, t[0].trend)
        assertEquals("=", t[1].delta)
        assertEquals(Trend.SAME, t[1].trend)
    }
}
