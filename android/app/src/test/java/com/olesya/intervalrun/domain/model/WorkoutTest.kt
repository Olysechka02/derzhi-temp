package com.olesya.intervalrun.domain.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test

class WorkoutTest {
    @Test
    fun intervalSegmentsExpand() {
        val plan = intervalPlan(4, 400, 400)
        val s = plan.segments()
        assertEquals(10, s.size)
        assertEquals(BlockKind.WARMUP, s[0].kind)
        assertEquals(Amount.Seconds(600), s[0].amount)
        assertEquals(BlockKind.FAST, s[1].kind)
        assertEquals(Amount.Meters(400), s[1].amount)
        assertEquals(1, s[1].repIndex)
        assertEquals(4, s[1].repTotal)
        assertEquals(BlockKind.EASY, s[2].kind)
        assertEquals(Amount.Meters(400), s[2].amount)
        assertEquals(BlockKind.COOLDOWN, s[9].kind)
        assertEquals(Amount.Seconds(300), s[9].amount)
        assertEquals((0..9).toList(), s.map { it.index })
        assertEquals(ExerciseSet.STRENGTH, plan.exercises)
    }

    @Test
    fun easyPlanSingleSegment() {
        val plan = easyPlan(6.0)
        val s = plan.segments()
        assertEquals(1, s.size)
        assertEquals(BlockKind.EASY, s[0].kind)
        assertEquals(Amount.Meters(6000), s[0].amount)
        assertEquals(ExerciseSet.KNEE, plan.exercises)
        assertEquals(6.0, plan.easyTargetKm!!, 0.0)
    }

    @Test
    fun lightPlanSingleSegment() {
        val plan = lightPlan()
        val s = plan.segments()
        assertEquals(1, s.size)
        assertEquals(BlockKind.EASY, s[0].kind)
        assertEquals(Amount.Seconds(1800), s[0].amount)
        assertEquals(null, plan.exercises)
    }

    @Test
    fun starterOrder() {
        assertEquals(
            listOf(WorkoutType.INTERVAL, WorkoutType.EASY, WorkoutType.LIGHT),
            StarterQueue.initial().map { it.type },
        )
    }

    @Test
    fun shortLabels() {
        assertEquals("4 × 400/400", intervalPlan(4, 400, 400).shortLabel())
        assertEquals("6 км", easyPlan(6.0).shortLabel())
        assertEquals("6,4 км", easyPlan(6.4).shortLabel())
        assertEquals("30 мин", lightPlan().shortLabel())
    }

    @Test
    fun estimatedMinutes() {
        // 10 + 5 min fixed; 4*400 m fast @330 = 528 s; 4*400 m easy @450 = 720 s; total 2148 s = 35.8 -> 36
        assertEquals(36, intervalPlan(4, 400, 400).estimatedMinutes())
        assertEquals(30, lightPlan().estimatedMinutes())
        assertEquals(45, easyPlan(6.0).estimatedMinutes())
    }

    @Test
    fun planJsonRoundTrip() {
        val plan = intervalPlan(4, 400, 400)
        val json = Json.encodeToString(plan)
        assertEquals(plan, Json.decodeFromString<WorkoutPlan>(json))
    }
}
