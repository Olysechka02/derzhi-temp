package com.olesya.intervalrun.ui.plan

import com.olesya.intervalrun.domain.model.Amount
import com.olesya.intervalrun.domain.model.BlockKind
import com.olesya.intervalrun.domain.model.ExerciseSet
import com.olesya.intervalrun.domain.model.PlanItem
import com.olesya.intervalrun.domain.model.WorkoutType
import com.olesya.intervalrun.domain.model.easyPlan
import com.olesya.intervalrun.domain.model.intervalPlan
import com.olesya.intervalrun.domain.model.lightPlan
import com.olesya.intervalrun.domain.model.segments
import com.olesya.intervalrun.domain.plan.QueueItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanDraftTest {
    @Test fun roundTripKeepsDefaults() {
        for (p in listOf(intervalPlan(4, 400, 400), easyPlan(6.0), lightPlan())) {
            assertEquals(p, p.toDraft().toPlan())
        }
    }

    @Test fun intervalWarmupCooldownAndConsistency() {
        val plan = intervalPlan(4, 400, 400).toDraft()
            .copy(reps = 2, fastM = 200, recoverM = 200, warmupMin = 0, cooldownMin = 3).toPlan()
        assertEquals(2, plan.intervalReps)
        assertEquals(200, plan.fastMeters)
        assertEquals(200, plan.recoverMeters)
        val segs = plan.segments()
        assertEquals(
            listOf(BlockKind.FAST, BlockKind.EASY, BlockKind.FAST, BlockKind.EASY, BlockKind.COOLDOWN),
            segs.map { it.kind },
        )
        assertEquals(Amount.Seconds(180), segs.last().amount)
        assertEquals(intervalPlan(1, 100, 100).note, plan.note)
    }

    @Test fun easyKmAndExercises() {
        val plan = easyPlan(6.0).toDraft().copy(easyTenths = 73, exercises = null).toPlan()
        assertEquals(7.3, plan.easyTargetKm!!, 1e-9)
        assertEquals(Amount.Meters(7300), (plan.items.single() as PlanItem.Block).amount)
        assertNull(plan.exercises)
    }

    @Test fun lightMinutes() {
        val plan = lightPlan().toDraft().copy(lightMin = 45, exercises = ExerciseSet.KNEE).toPlan()
        assertEquals(WorkoutType.LIGHT, plan.type)
        assertEquals(Amount.Seconds(2700), (plan.items.single() as PlanItem.Block).amount)
        assertEquals(ExerciseSet.KNEE, plan.exercises)
    }

    @Test fun steppingClamps() {
        assertEquals(12, 12.stepped(1, PlanLimits.REPS))
        assertEquals(1, 1.stepped(-1, PlanLimits.REPS))
        assertEquals(500, 400.stepped(100, PlanLimits.FAST_M))
        assertEquals(210, 210.stepped(1, PlanLimits.EASY_TENTHS))
        assertEquals(10, 10.stepped(-5, PlanLimits.LIGHT_MIN))
    }

    @Test fun editMarksManual() {
        val item = QueueItem(5, easyPlan(6.4), manual = false, doneWorkoutId = null)
        val edited = applyEdit(item, easyPlan(7.0))
        assertTrue(edited.manual)
        assertEquals(5L, edited.id)
        assertEquals(7.0, edited.plan.easyTargetKm!!, 1e-9)
    }

    @Test fun newItemGoesAfterLastPending() {
        val items = listOf(
            QueueItem(1, easyPlan(5.0), false, 100),
            QueueItem(2, easyPlan(5.0), false, null),
            QueueItem(3, lightPlan(), false, null),
        )
        assertEquals(3L, insertAfterId(items))
        assertEquals(1L, insertAfterId(items.take(1)))
        assertNull(insertAfterId(emptyList()))
    }
}
