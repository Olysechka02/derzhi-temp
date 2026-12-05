package com.olesya.intervalrun.domain.gym

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GymChartTest {
    private val shrug = GymSeed.exercise("db_shrug")!!
    private val pushup = GymSeed.exercise("knee_pushup")!!
    private val plank = GymSeed.exercise("plank")!!

    private fun set(ex: String, i: Int, w: Double?, r: Int?, s: Int? = null) = GymSet(ex, i, w, r, s, 0L)

    @Test
    fun weightedGivesMaxWeightAndVolumeByDateOldestFirst() {
        val sessions = listOf(
            ChartSession(2_000, listOf(set("db_shrug", 0, 16.5, 12), set("db_shrug", 1, 20.0, 10), set("plank", 0, null, null, 40))),
            ChartSession(1_000, listOf(set("db_shrug", 0, 15.0, 12), set("db_shrug", 1, 15.0, 12))),
        )
        val (max, volume) = GymChart.series(shrug, sessions)
        assertEquals(listOf(ChartPoint(1_000, 15.0), ChartPoint(2_000, 20.0)), max.points)
        assertEquals(listOf(ChartPoint(1_000, 360.0), ChartPoint(2_000, 398.0)), volume.points)
        assertEquals("кг", max.unit)
    }

    @Test
    fun sessionsWithoutTheExerciseGiveNoPoints() {
        val sessions = listOf(
            ChartSession(1_000, listOf(set("plank", 0, null, null, 40))),
            ChartSession(2_000, emptyList()),
        )
        GymChart.series(shrug, sessions).forEach { assertTrue(it.points.isEmpty()) }
    }

    @Test
    fun bodyweightGivesMaxAndTotalReps() {
        val s = listOf(ChartSession(5, listOf(set("knee_pushup", 0, null, 15), set("knee_pushup", 1, null, 12))))
        val (max, total) = GymChart.series(pushup, s)
        assertEquals(15.0, max.points.single().value, 0.0)
        assertEquals(27.0, total.points.single().value, 0.0)
        assertEquals("повт.", max.unit)
    }

    @Test
    fun timedGivesSeconds() {
        val s = listOf(ChartSession(5, listOf(set("plank", 0, null, null, 40), set("plank", 1, null, null, 45))))
        val (max, total) = GymChart.series(plank, s)
        assertEquals(45.0, max.points.single().value, 0.0)
        assertEquals(85.0, total.points.single().value, 0.0)
        assertEquals("с", total.unit)
    }

    @Test
    fun valueText() {
        assertEquals("22,5 кг", GymChart.valueText(22.5, "кг"))
        assertEquals("1 240 кг", GymChart.valueText(1240.0, "кг"))
        assertEquals("15 повт.", GymChart.valueText(15.0, "повт."))
    }
}
