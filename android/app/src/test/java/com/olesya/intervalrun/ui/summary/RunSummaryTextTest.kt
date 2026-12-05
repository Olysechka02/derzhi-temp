package com.olesya.intervalrun.ui.summary

import com.olesya.intervalrun.domain.calories.Profile
import com.olesya.intervalrun.domain.model.WorkoutPlan
import com.olesya.intervalrun.domain.model.WorkoutType
import com.olesya.intervalrun.domain.result.DoneWorkout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RunSummaryTextTest {
    private val easy6 = WorkoutPlan(WorkoutType.EASY, emptyList(), null, easyTargetKm = 6.0)
    private fun done(plan: WorkoutPlan? = easy6, counted: Boolean = true, meters: Double = 5000.0, seconds: Int = 1800) =
        DoneWorkout(1, 0, plan, WorkoutType.EASY, meters, seconds, emptyList(), counted, null, null, null, null)

    @Test
    fun pulse_value() {
        assertEquals("151 средний · 168 макс", pulseValue(151, 168))
        assertEquals("151 средний", pulseValue(151, null))
        assertNull(pulseValue(null, 168))
    }

    @Test
    fun next_plan_text() {
        assertEquals("спокойный бег 6 км", nextPlanText(easy6))
        assertEquals("спокойный бег 5,5 км", nextPlanText(easy6.copy(easyTargetKm = 5.5)))
        assertEquals("интервалы", nextPlanText(easy6.copy(type = WorkoutType.INTERVAL)))
    }

    @Test
    fun next_line_prefers_interval_verdict() {
        assertEquals("Дальше: Неделя 6", runNextLine(done(), "Дальше: Неделя 6", easy6))
    }

    @Test
    fun next_line_from_queue() {
        assertEquals("План выполнен. Следующая — спокойный бег 6 км.", runNextLine(done(), null, easy6))
        assertEquals("Следующая — спокойный бег 6 км.", runNextLine(done(plan = null), null, easy6))
        assertEquals("Следующая — спокойный бег 6 км.", runNextLine(done(counted = false), null, easy6))
        assertNull(runNextLine(done(), null, null))
    }

    @Test
    fun run_kcal_uses_pace_without_pulse() {
        // 5 км за 30 мин = 6:00/км -> MET 10; 60 кг x 0,5 ч x 10 = 300
        assertEquals(300, runKcal(done(), null, Profile(60.0, null, null)))
        assertNull(runKcal(done(), null, Profile(null, null, null)))
    }
}
