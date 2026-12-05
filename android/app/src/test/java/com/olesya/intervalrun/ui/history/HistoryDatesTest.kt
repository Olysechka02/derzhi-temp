package com.olesya.intervalrun.ui.history

import com.olesya.intervalrun.domain.model.WorkoutType
import com.olesya.intervalrun.domain.result.DoneWorkout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime

class HistoryDatesTest {
    private val spb = ZoneId.of("Europe/Moscow")

    private fun run(id: Long, at: ZonedDateTime, meters: Double = 5000.0, seconds: Int = 1500) = DoneWorkout(
        id, at.toInstant().toEpochMilli(), null, WorkoutType.FREE, meters, seconds, emptyList(), true, null, null, null, null,
    )

    @Test fun gridIsMondayFirstAndWholeWeeks() {
        // Октябрь 2026 начинается в четверг: три пустые ячейки, 31 день, хвост до воскресенья.
        val grid = HistoryDates.monthGrid(YearMonth.of(2026, 10))
        assertEquals(0, grid.size % 7)
        assertEquals(listOf(null, null, null), grid.take(3))
        assertEquals(LocalDate.of(2026, 10, 1), grid[3])
        assertEquals(LocalDate.of(2026, 10, 31), grid.last { it != null })
        assertEquals(35, grid.size)
    }

    @Test fun mondayStartHasNoLeadingBlanks() {
        // Июнь 2026 начинается в понедельник.
        val grid = HistoryDates.monthGrid(YearMonth.of(2026, 6))
        assertEquals(LocalDate.of(2026, 6, 1), grid.first())
        assertEquals(35, grid.size)
    }

    @Test fun sundayStartAndFebruary() {
        // Февраль 2026 начинается в воскресенье, 28 дней: 6 пустых + 28 + 1 хвост = 35.
        val grid = HistoryDates.monthGrid(YearMonth.of(2026, 2))
        assertEquals(6, grid.takeWhile { it == null }.size)
        assertEquals(LocalDate.of(2026, 2, 28), grid.last { it != null })
        assertEquals(35, grid.size)
    }

    @Test fun sixWeekMonth() {
        // Август 2026 начинается в субботу, 31 день: 5 пустых + 31 = 36, добивается до 42.
        assertEquals(42, HistoryDates.monthGrid(YearMonth.of(2026, 8)).size)
    }

    @Test fun groupsByLocalDateAcrossMidnight() {
        val late = ZonedDateTime.of(2026, 10, 20, 23, 50, 0, 0, spb)
        val early = ZonedDateTime.of(2026, 10, 21, 0, 10, 0, 0, spb)
        val morning = ZonedDateTime.of(2026, 10, 21, 8, 0, 0, 0, spb)
        val g = HistoryDates.byDay(listOf(morning, late, early).mapIndexed { i, t -> run(i + 1L, t) }, spb)
        assertEquals(listOf(2L), g[LocalDate.of(2026, 10, 20)]!!.map { it.id })
        assertEquals(listOf(3L, 1L), g[LocalDate.of(2026, 10, 21)]!!.map { it.id })
    }

    @Test fun sameInstantDifferentZoneDifferentDay() {
        val r = run(1, ZonedDateTime.of(2026, 10, 20, 22, 30, 0, 0, ZoneId.of("UTC")))
        assertEquals(LocalDate.of(2026, 10, 20), HistoryDates.byDay(listOf(r), ZoneId.of("UTC")).keys.single())
        assertEquals(LocalDate.of(2026, 10, 21), HistoryDates.byDay(listOf(r), spb).keys.single())
    }

    @Test fun monthBoundaryBelongsToLocalMonth() {
        val last = ZonedDateTime.of(2026, 10, 31, 23, 59, 0, 0, spb)
        val first = ZonedDateTime.of(2026, 11, 1, 0, 1, 0, 0, spb)
        val g = HistoryDates.byDay(listOf(run(1, last), run(2, first)), spb)
        assertEquals(setOf(LocalDate.of(2026, 10, 31), LocalDate.of(2026, 11, 1)), g.keys)
    }

    @Test fun titlesAndDates() {
        assertEquals("Октябрь 2026", HistoryDates.monthTitle(YearMonth.of(2026, 10)))
        assertEquals("Май 2027", HistoryDates.monthTitle(YearMonth.of(2027, 5)))
        assertEquals("21 окт", HistoryDates.shortDate(LocalDate.of(2026, 10, 21)))
        assertEquals("3 мая", HistoryDates.shortDate(LocalDate.of(2026, 5, 3)))
        assertEquals("21 октября", HistoryDates.longDate(LocalDate.of(2026, 10, 21)))
    }

    @Test fun pace() {
        val z = ZonedDateTime.of(2026, 10, 21, 8, 0, 0, 0, spb)
        assertEquals(300, HistoryDates.avgPaceSecPerKm(run(1, z, 5000.0, 1500)))
        assertNull(HistoryDates.avgPaceSecPerKm(run(1, z, 0.0, 100)))
    }
}
