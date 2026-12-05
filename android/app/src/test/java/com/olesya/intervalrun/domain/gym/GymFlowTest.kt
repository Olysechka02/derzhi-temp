package com.olesya.intervalrun.domain.gym

import com.olesya.intervalrun.domain.gym.stepper.StepperProgress
import com.olesya.intervalrun.domain.gym.stepper.setWeek
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GymFlowTest {
    private val plan = SessionPlan(
        "legs", "Ноги",
        items = listOf(PlanItem("a", 2, reps = 10, weight = 20.0), PlanItem("b", 1, reps = 10, weight = 10.0)),
        abs = listOf(PlanItem("plank", 1, seconds = 60)),
        stretch = listOf(StretchItem("Поза ребёнка", 30)),
    )

    private fun s(ex: String, i: Int) = GymSet(ex, i, null, 10, null, i.toLong())

    @Test
    fun lastPlannedSetIsTheOneThatReachesThePlan() {
        assertFalse(GymFlow.isLastPlannedSet(plan.items[0], setsBefore = 0))
        assertTrue(GymFlow.isLastPlannedSet(plan.items[0], setsBefore = 1))
        // Лишний подход сверх плана — уже не «последний», никуда не уводит.
        assertFalse(GymFlow.isLastPlannedSet(plan.items[0], setsBefore = 2))
    }

    @Test
    fun nextIsFollowingExercise() {
        assertEquals(GymFlow.Next.Exercise(1), GymFlow.afterLastSet(plan, 0, listOf(s("a", 0), s("a", 1))))
    }

    @Test
    fun afterLastExerciseStretchWhenEverythingDoneOtherwiseList() {
        val all = listOf(s("a", 0), s("a", 1), s("b", 0), s("plank", 0))
        assertEquals(GymFlow.Next.Stretch, GymFlow.afterLastSet(plan, 2, all))
        assertEquals(GymFlow.Next.List, GymFlow.afterLastSet(plan, 2, all.drop(1)))
    }

    @Test
    fun everythingLoggedGoesToStretchEvenFromAMiddleExercise() {
        // Пресс записан раньше, последним доделано первое упражнение — дальше растяжка, а не следующее.
        val all = listOf(s("plank", 0), s("b", 0), s("a", 0), s("a", 1))
        assertEquals(GymFlow.Next.Stretch, GymFlow.afterLastSet(plan, 0, all))
    }

    @Test
    fun allLoggedNeedsEveryPlannedSet() {
        val all = listOf(s("a", 0), s("a", 1), s("b", 0), s("plank", 0))
        assertTrue(GymFlow.allLogged(plan, all))
        assertFalse(GymFlow.allLogged(plan, all.dropLast(1)))
    }

    @Test
    fun stepperWeekIsSetAndStreaksReset() {
        assertEquals(StepperProgress(weekIndex = 1), setWeek(2))
        assertEquals(StepperProgress(weekIndex = 3), setWeek(4))
        assertEquals(StepperProgress(weekIndex = 0), setWeek(0))
        // Правки 6: недели после 4-й тоже ставятся вручную (до 12-й).
        assertEquals(9, com.olesya.intervalrun.domain.gym.stepper.weekNumber(setWeek(9)))
        assertEquals(setWeek(12), setWeek(40))
    }
}
