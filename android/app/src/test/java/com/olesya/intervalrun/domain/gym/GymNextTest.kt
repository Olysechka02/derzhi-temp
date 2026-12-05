package com.olesya.intervalrun.domain.gym

import org.junit.Assert.assertEquals
import org.junit.Test

class GymNextTest {
    private fun item(w: Double?, sets: Int = 3, reps: Int = 10) = PlanItem("x", sets, reps = reps, weight = w)

    @Test
    fun weight_up_names_the_exercise() {
        val c = listOf(
            NextChange("Жим", item(20.0), item(20.0)),
            NextChange("Румынская тяга", item(57.5), item(60.0)),
        )
        assertEquals("Румынская тяга: в следующий раз 60 кг.", GymNext.line(c))
    }

    @Test
    fun several_changes_mention_the_rest() {
        val c = listOf(
            NextChange("А", item(10.0), item(11.0)),
            NextChange("Б", item(20.0), item(22.5)),
        )
        assertEquals("А: в следующий раз 11 кг. И ещё 1 в плане.", GymNext.line(c))
    }

    @Test
    fun weight_down_says_easier() {
        val c = listOf(NextChange("Тяга", item(40.0), item(37.5)))
        assertEquals("Тяга: в следующий раз легче, 37,5 кг.", GymNext.line(c))
    }

    @Test
    fun reps_change_without_weight() {
        val c = listOf(NextChange("Скручивания", PlanItem("a", 3, reps = 15), PlanItem("a", 3, reps = 16)))
        assertEquals("Скручивания: в следующий раз 3 × 16.", GymNext.line(c))
    }

    @Test
    fun nothing_changes() {
        assertEquals(GymNext.ALL_SAME, GymNext.line(listOf(NextChange("Жим", item(20.0), item(20.0)))))
        assertEquals(GymNext.ALL_SAME, GymNext.line(emptyList()))
    }
}
