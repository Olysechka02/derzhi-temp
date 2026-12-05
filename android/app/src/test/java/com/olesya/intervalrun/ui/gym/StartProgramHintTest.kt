package com.olesya.intervalrun.ui.gym

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.olesya.intervalrun.data.GymSession
import com.olesya.intervalrun.domain.gym.ExerciseAttempt
import com.olesya.intervalrun.domain.gym.GymRules
import com.olesya.intervalrun.domain.gym.GymSeed
import com.olesya.intervalrun.domain.gym.GymSet
import com.olesya.intervalrun.domain.gym.PlanItem
import com.olesya.intervalrun.domain.gym.SessionPlan
import com.olesya.intervalrun.ui.theme.IntervalTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Стартовые программы без весов: подсказка на первой тренировке и рекомендация со второй. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h900dp-xhdpi")
class StartProgramHintTest {
    @get:Rule
    val rule = createComposeRule()

    private val catalog = GymSeed.catalog.associateBy { it.id }
    private val ex = catalog.getValue("lat_pulldown")
    private val empty = PlanItem("lat_pulldown", 3, reps = 12)

    private fun screen(item: PlanItem) {
        val plan = SessionPlan("myprogram_start_x", "Верх", listOf(item), emptyList(), emptyList())
        val session = GymSession(1, plan, 0L, null, finished = false, saved = false)
        rule.setContent {
            IntervalTheme {
                GymExerciseScreen(
                    session, 0, emptyList(), catalog, emptyList(), rest = null, nowMs = 0L,
                    onBack = {}, onPrev = null, onNext = {},
                    onAdd = { _, _ -> }, onUpdate = { _, _, _ -> }, onDelete = {},
                    onRestStart = {}, onRestAdd = {}, onRestSkip = {},
                )
            }
        }
    }

    @Test
    fun firstWorkoutShowsTheHintUnderRecommendation() {
        screen(empty)
        rule.onNodeWithText("Впервые: подбери рабочий вес · 3 × 12").assertIsDisplayed()
        rule.onNodeWithTag(GYM_FIRST_HINT_TAG).assertIsDisplayed()
        rule.onNodeWithText("Возьми вес, с которым сделаешь 12 повторов и останется сил ещё на два").assertIsDisplayed()
    }

    @Test
    fun hintIsGoneOnceThereIsAWeight() {
        screen(empty.copy(weight = 20.0))
        rule.onNodeWithTag(GYM_FIRST_HINT_TAG).assertDoesNotExist()
        rule.onNodeWithText("Рекомендуемый вес: 20 кг · 3 × 12").assertIsDisplayed()
    }

    private fun attempt(weights: List<Double?>, reps: Int = 12) =
        ExerciseAttempt(empty, weights.mapIndexed { i, w -> GymSet("lat_pulldown", i, w, reps, null, i * 1000L) }, "myprogram_start_x")

    @Test
    fun weightStaysEmptyWhileNoWeightWasEverTyped() {
        // Первая тренировка прошла без вписанных весов: «0 кг» не появляется, подсказка остаётся.
        val r = GymRules.explain(empty, ex, listOf(attempt(listOf(null, null, null))), "myprogram_start_x")
        assertNull(r.item.weight)
        assertEquals(empty, r.item)
    }

    @Test
    fun secondWorkoutRecommendationStartsFromTheTypedWeight() {
        // Вписала 20 кг на три подхода по 12 — вес держится (одна удачная из двух), дальше +шаг.
        val first = attempt(listOf(20.0, 20.0, 20.0))
        val second = GymRules.explain(empty, ex, listOf(first), "myprogram_start_x")
        assertEquals(20.0, second.item.weight!!, 0.0)
        val third = GymRules.explain(empty, ex, listOf(attempt(listOf(20.0, 20.0, 20.0)), first), "myprogram_start_x")
        assertEquals(20.0 + ex.weightStep, third.item.weight!!, 0.0)
    }
}
