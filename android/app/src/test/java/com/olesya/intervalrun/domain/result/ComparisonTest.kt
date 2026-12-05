package com.olesya.intervalrun.domain.result

import com.olesya.intervalrun.domain.model.BlockKind
import com.olesya.intervalrun.domain.model.WorkoutPlan
import com.olesya.intervalrun.domain.model.WorkoutType
import com.olesya.intervalrun.domain.model.easyPlan
import com.olesya.intervalrun.domain.model.intervalPlan
import com.olesya.intervalrun.domain.model.segments
import com.olesya.intervalrun.domain.run.SegmentResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ComparisonTest {
    private val day = 24 * 3600 * 1000L

    /** FAST results of a 400 m interval plan; each pace in sec/km, [n] first segments. */
    private fun fastResults(plan: WorkoutPlan, paces: List<Int>): List<SegmentResult> {
        val fast = plan.segments().filter { it.kind == BlockKind.FAST }
        return paces.mapIndexed { i, p -> SegmentResult(fast[i], 400.0, (p * 0.4).toInt()) }
    }

    private fun done(
        id: Long, at: Long, type: WorkoutType, meters: Double, seconds: Int = 1000,
        results: List<SegmentResult> = emptyList(), counted: Boolean = true,
    ) = DoneWorkout(id, at, null, type, meters, seconds, results, counted, null, null, null, null)

    @Test
    fun countedThresholds() {
        val easy = easyPlan(6.0)
        assertTrue(isCounted(easy, emptyList(), 4800.0))
        assertFalse(isCounted(easy, emptyList(), 4700.0))

        val plan = intervalPlan(5, 400, 200)
        val paces = List(5) { 320 }
        assertTrue(isCounted(plan, fastResults(plan, paces.take(4)), 3000.0))
        assertFalse(isCounted(plan, fastResults(plan, paces.take(3)), 3000.0))
    }

    @Test
    fun intervalCompare() {
        val plan = intervalPlan(5, 400, 200)
        val prev = done(1, 0, WorkoutType.INTERVAL, 5000.0, results = fastResults(plan, List(5) { 318 }))
        val cur = done(
            2, day, WorkoutType.INTERVAL, 5000.0,
            results = fastResults(plan, listOf(305, 305, 305, 305, 330)),
        )
        val c = compare(cur, listOf(prev)) as Comparison.Interval
        assertEquals(310, c.fast.avgPaceSecPerKm)
        assertEquals(-8, c.deltaPaceSec)
        assertEquals(330, c.fast.slowestPaceSecPerKm)
        assertEquals(4, c.fast.slowestIndex)
    }

    @Test
    fun easyCompare() {
        val prev = done(1, 0, WorkoutType.EASY, 6800.0)
        val other = done(2, day / 2, WorkoutType.INTERVAL, 5000.0)
        val uncounted = done(3, day / 2, WorkoutType.EASY, 1000.0, counted = false)
        val cur = done(4, day, WorkoutType.EASY, 7200.0, seconds = 3600)
        val c = compare(cur, listOf(prev, other, uncounted)) as Comparison.Easy
        assertEquals(400, c.deltaMeters)
        assertEquals(7.2, c.km, 1e-9)
        assertEquals(500, c.paceSecPerKm)
    }

    @Test
    fun noPrevious() {
        val easy = compare(done(1, day, WorkoutType.EASY, 5000.0), emptyList()) as Comparison.Easy
        assertNull(easy.deltaMeters)
        val plan = intervalPlan(5, 400, 200)
        val cur = done(2, day, WorkoutType.INTERVAL, 5000.0, results = fastResults(plan, List(5) { 320 }))
        val c = compare(cur, listOf(cur)) as Comparison.Interval
        assertNull(c.deltaPaceSec)
    }

    @Test
    fun weekKmWindow() {
        val now = 100 * day
        val history = listOf(
            done(1, now - 8 * day, WorkoutType.EASY, 5000.0),
            done(2, now - 6 * day, WorkoutType.EASY, 4000.0),
            done(3, now - day, WorkoutType.INTERVAL, 3000.0),
        )
        assertEquals(7.0, weekKm(history, now), 1e-9)
    }

    @Test
    fun freeRunCountedFromHalfKm() {
        assertTrue(isRunCounted(null, emptyList(), 500.0))
        assertFalse(isRunCounted(null, emptyList(), 499.9))
        val free = com.olesya.intervalrun.ui.setup.FieldTestPlan.plan
        assertTrue(isRunCounted(free, emptyList(), 500.0))
        assertFalse(isRunCounted(free, emptyList(), 40.0))
    }
}
