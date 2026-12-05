package com.olesya.intervalrun.domain.gym

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Правки 5, п. 7: замена упражнения в идущей тренировке. */
class ExerciseSwapTest {
    private fun ex(id: String, group: String, equipment: String, kind: ExerciseKind = ExerciseKind.WEIGHTED) =
        CatalogExercise(id, id, kind, 2.5, ExerciseLibrary.muscleOf(group), details = ExerciseDetails(group, emptyList(), equipment, emptyList()))

    private val current = ex("a_cur", "Спина", "Блок")
    private val catalog = listOf(
        current,
        ex("b_dumbbell", "Спина", "Гантели"),
        ex("c_block", "Спина", "Блок"),
        ex("d_hist", "Спина", "Штанга"),
        ex("e_legs", "Ягодицы", "Блок"),
        ex("f_inplan", "Спина", "Блок"),
        ex(GymSeed.PLIE_OLD, "Спина", "Блок"),
    )

    @Test
    fun sameGroupOrderedHistoryThenEquipmentThenOthers() {
        val list = ExerciseSwap.alternatives(current, catalog, withHistory = setOf("d_hist"), exclude = setOf("f_inplan"))
        // Своя история — первой, потом тот же инвентарь, потом остальные; другая группа, уже в тренировке и скрытые — нет.
        assertEquals(listOf("d_hist", "c_block", "b_dumbbell"), list.map { it.id })
    }

    @Test
    fun searchNarrowsAndFallsBackToWholeCatalog() {
        assertEquals(listOf("b_dumbbell"), ExerciseSwap.alternatives(current, catalog, emptySet(), emptySet(), "dumb").map { it.id })
        // В группе не нашлось — ищем по всему каталогу.
        assertEquals(listOf("e_legs"), ExerciseSwap.alternatives(current, catalog, emptySet(), emptySet(), "legs").map { it.id })
    }

    @Test
    fun withoutDetailsGroupIsTheMuscleIcon() {
        val own = CatalogExercise("custom_1", "Своя тяга", ExerciseKind.WEIGHTED, 2.5, MuscleGroup.BACK)
        val list = ExerciseSwap.alternatives(own, catalog + own, emptySet(), emptySet())
        assertTrue(list.none { it.id == "e_legs" })
        assertTrue(list.any { it.id == "c_block" })
    }

    @Test
    fun planItemKeepsSetsAndRepsAndConvertsKind() {
        val old = PlanItem("a_cur", 4, reps = 10, weight = 30.0, restSec = 120)
        assertEquals(PlanItem("c_block", 4, reps = 10, weight = null, restSec = 120), ExerciseSwap.planItem(old, catalog[2]))
        val timed = ex("plank2", "Пресс", "Свой вес", ExerciseKind.TIMED)
        assertEquals(PlanItem("plank2", 4, seconds = ExerciseSwap.DEFAULT_SECONDS, restSec = 120), ExerciseSwap.planItem(old, timed))
        val back = ExerciseSwap.planItem(PlanItem("plank", 3, seconds = 40), current)
        assertEquals(PlanItem("a_cur", 3, reps = ExerciseSwap.DEFAULT_REPS), back)
    }

    @Test
    fun replaceInPlanAndProgram() {
        val plan = SessionPlan(
            "general", "Общая",
            listOf(PlanItem("a_cur", 3, reps = 12, weight = 20.0), PlanItem("x", 3, reps = 12)),
            listOf(PlanItem("plank", 2, seconds = 40)), emptyList(),
            why = mapOf("a_cur" to "старое", "x" to "икс"),
        )
        val item = PlanItem("c_block", 3, reps = 12, weight = 22.5)
        val swapped = ExerciseSwap.replaceInPlan(plan, 0, item, "по её истории")
        assertEquals(listOf("c_block", "x"), swapped.items.map { it.exerciseId })
        assertEquals(mapOf("x" to "икс", "c_block" to "по её истории"), swapped.why)
        // Пресс — по индексу в общем списке.
        assertEquals("c_block", ExerciseSwap.replaceInPlan(plan, 2, item.copy(exerciseId = "c_block"), null).abs.single().exerciseId)
        val program = GymProgram("general", "Общая", plan.items, plan.abs, emptyList())
        val p2 = ExerciseSwap.replaceInProgram(program, "a_cur", catalog[2], weight = 22.5)
        assertEquals(PlanItem("c_block", 3, reps = 12, weight = 22.5), p2.items[0])
        assertEquals(program.abs, p2.abs)
        // Нет в программе — программа та же.
        assertEquals(program, ExerciseSwap.replaceInProgram(program, "nope", catalog[2], null))
    }

    @Test
    fun blockedOnceSetIsLogged() {
        assertFalse(ExerciseSwap.canSwap("a_cur", listOf(GymSet("a_cur", 0, 20.0, 12, null, 0L))))
        assertTrue(ExerciseSwap.canSwap("a_cur", listOf(GymSet("x", 0, 20.0, 12, null, 0L))))
    }
}
