package com.olesya.intervalrun.ui.home

import com.olesya.intervalrun.domain.model.WorkoutType
import com.olesya.intervalrun.domain.result.DoneWorkout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WeekStatsTest {
    private val now = 1_800_000_000_000L
    private val day = 24L * 60 * 60 * 1000

    private fun run(atMs: Long, meters: Double, seconds: Int, pulse: Int? = null, id: Long = atMs) = DoneWorkout(
        id = id, startedAtMs = atMs, plan = null, type = WorkoutType.FREE, meters = meters, seconds = seconds,
        results = emptyList(), counted = true, knee = null, kneeFromKm = null, pulseAvg = pulse, pulseMax = null,
    )

    @Test
    fun noRunsInLastSevenDaysGivesNull() {
        assertNull(weekStats(emptyList(), now))
        assertNull(weekStats(listOf(run(now - 8 * day, 5000.0, 1800)), now))
    }

    @Test
    fun windowBoundaries() {
        val runs = listOf(
            run(now, 1000.0, 400),                 // ровно сейчас — текущее окно
            run(now - 7 * day + 1, 2000.0, 800),   // на миллисекунду внутри 7 дней — текущее
            run(now - 7 * day, 3000.0, 1200),      // ровно 7 дней назад — уже предыдущее
            run(now - 14 * day + 1, 4000.0, 1600), // предыдущее
            run(now - 14 * day, 9000.0, 3600),     // ровно 14 дней — вне обоих окон
            run(now + 1000, 9000.0, 3600),         // в будущем — не считается
        )
        val s = weekStats(runs, now)!!
        assertEquals(3000.0, s.current.meters, 0.0)
        assertEquals(7000.0, s.previous!!.meters, 0.0)
    }

    @Test
    fun paceIsWeightedByDistance() {
        val s = weekStats(listOf(run(now - day, 5000.0, 1500), run(now - 2 * day, 1000.0, 420)), now)!!
        assertEquals(320, s.current.paceSecPerKm) // 1920 с / 6 км
    }

    @Test
    fun moreKmFasterPaceLowerPulseAreBetter() {
        val runs = listOf(
            run(now - day, 10_000.0, 4400, pulse = 150),
            run(now - 8 * day, 8_000.0, 3600, pulse = 155), // 7:30/км
        )
        val chips = weekChips(weekStats(runs, now)!!)
        assertEquals(3, chips.size)
        val (km, pace, pulse) = chips
        assertEquals(StatChip("10,0 км", "▲", "2,0", Trend.BETTER), km)
        assertEquals(StatChip("7:20/км", "▲", "10 с", Trend.BETTER), pace)
        assertEquals(StatChip("150 уд", "▼", "5", Trend.BETTER), pulse)
    }

    @Test
    fun lessKmSlowerPaceHigherPulseAreWorse() {
        val runs = listOf(
            run(now - day, 5_000.0, 2500, pulse = 160),     // 8:20/км
            run(now - 9 * day, 8_000.0, 3600, pulse = 150), // 7:30/км
        )
        val (km, pace, pulse) = weekChips(weekStats(runs, now)!!)
        assertEquals(StatChip("5,0 км", "▼", "3,0", Trend.WORSE), km)
        assertEquals(StatChip("8:20/км", "▼", "50 с", Trend.WORSE), pace)
        assertEquals(StatChip("160 уд", "▲", "10", Trend.WORSE), pulse)
    }

    @Test
    fun missingPulseHidesChip() {
        val chips = weekChips(weekStats(listOf(run(now - day, 5000.0, 1800), run(now - 8 * day, 5000.0, 1800, pulse = 150)), now)!!)
        assertEquals(listOf("5,0 км", "6:00/км"), chips.map { it.value })
    }

    @Test
    fun pulseWithoutPreviousPulseHasNoComparison() {
        val chips = weekChips(weekStats(listOf(run(now - day, 5000.0, 1800, pulse = 150), run(now - 8 * day, 5000.0, 1800)), now)!!)
        assertEquals(StatChip("150 уд", null, null, null), chips[2])
        assertEquals(Trend.SAME, chips[0].trend)
    }

    @Test
    fun noPreviousRunsMeansNoComparison() {
        val chips = weekChips(weekStats(listOf(run(now - day, 5000.0, 1800, pulse = 150)), now)!!)
        assertEquals(3, chips.size)
        chips.forEach {
            assertNull(it.arrow)
            assertNull(it.trend)
        }
    }

    @Test
    fun pulseWeightedByDuration() {
        val s = weekStats(listOf(run(now - day, 10000.0, 3000, pulse = 140), run(now - 2 * day, 2000.0, 1000, pulse = 160)), now)!!
        assertEquals(145, s.current.pulseAvg)
    }

    @Test
    fun runTilesKmTimeExercises() {
        val runs = listOf(
            run(now - day, 5000.0, 1800),
            run(now - 2 * day, 7300.0, 2700),
            run(now - 8 * day, 10000.0, 3600),
        )
        val ex = listOf(ExerciseLog.Entry(now - day, 8), ExerciseLog.Entry(now - 3 * day, 16), ExerciseLog.Entry(now - 9 * day, 30))
        val t = runWeekTiles(runs, ex, now)
        assertEquals(3, t.size)
        assertEquals(GymTile("12,3 км", "бег", "▲ 2,3 км", Trend.BETTER), t[0])
        assertEquals(GymTile("1 ч 15", "время бега", "▲ 15 мин", Trend.BETTER), t[1])
        assertEquals(GymTile("24 подх.", "упражнения", "▼ 6", Trend.WORSE), t[2])
        val empty = runWeekTiles(emptyList(), emptyList(), now)
        assertEquals(listOf("0,0 км", "0 мин", "0 подх."), empty.map { it.value })
        assertEquals(listOf("=", "=", "="), empty.map { it.delta })
    }
}
