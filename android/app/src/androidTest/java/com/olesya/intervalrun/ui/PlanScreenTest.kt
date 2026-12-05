package com.olesya.intervalrun.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.olesya.intervalrun.domain.model.ExerciseSet
import com.olesya.intervalrun.domain.model.WorkoutPlan
import com.olesya.intervalrun.domain.model.WorkoutType
import com.olesya.intervalrun.domain.model.easyPlan
import com.olesya.intervalrun.domain.model.intervalPlan
import com.olesya.intervalrun.domain.model.lightPlan
import com.olesya.intervalrun.domain.plan.QueueItem
import com.olesya.intervalrun.ui.plan.EDIT_SAVE_TAG
import com.olesya.intervalrun.ui.plan.EditWorkoutScreen
import com.olesya.intervalrun.ui.plan.PLAN_ADD_TAG
import com.olesya.intervalrun.ui.plan.PlanScreen
import com.olesya.intervalrun.ui.plan.applyEdit
import com.olesya.intervalrun.ui.plan.exercisesTag
import com.olesya.intervalrun.ui.plan.planItemTag
import com.olesya.intervalrun.ui.plan.planPickTag
import com.olesya.intervalrun.ui.plan.stepTag
import com.olesya.intervalrun.ui.plan.stepValueTag
import com.olesya.intervalrun.ui.theme.IntervalTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class PlanScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val items = listOf(
        QueueItem(1, easyPlan(5.0), manual = false, doneWorkoutId = 100),
        QueueItem(2, intervalPlan(4, 400, 400), manual = false, doneWorkoutId = null),
        QueueItem(3, easyPlan(6.4), manual = true, doneWorkoutId = null),
    )

    @Test fun editMarksManual() {
        val original = items[1]
        var saved: WorkoutPlan? = null
        rule.setContent {
            IntervalTheme { EditWorkoutScreen(original.plan, isNew = false, onSave = { saved = it }, onBack = {}) }
        }
        rule.onNodeWithTag(stepTag("reps", true)).performClick()
        rule.onNodeWithTag(stepValueTag("reps")).assertTextEquals("5")
        rule.onNodeWithTag(exercisesTag(ExerciseSet.KNEE)).performClick()
        rule.onNodeWithTag(EDIT_SAVE_TAG).performClick()
        val plan = saved!!
        assertEquals(5, plan.intervalReps)
        assertEquals(ExerciseSet.KNEE, plan.exercises)
        val edited = applyEdit(original, plan)
        assertTrue(edited.manual)
        assertEquals(original.id, edited.id)
    }

    @Test fun noneExercisesSavesNull() {
        var saved: WorkoutPlan? = null
        rule.setContent { IntervalTheme { EditWorkoutScreen(easyPlan(6.0), isNew = true, onSave = { saved = it }, onBack = {}) } }
        rule.onNodeWithTag(exercisesTag(null)).performClick()
        rule.onNodeWithTag(EDIT_SAVE_TAG).performClick()
        assertNull(saved!!.exercises)
    }

    @Test fun planListLabelsAndTaps() {
        val pending = mutableListOf<Long>()
        val done = mutableListOf<Long>()
        rule.setContent {
            IntervalTheme {
                PlanScreen(items, mapOf(100L to 1_700_000_000_000), {}, { pending += it }, { done += it }, {})
            }
        }
        rule.onNodeWithText("предложено").assertIsDisplayed()
        rule.onNodeWithText("изменено").assertIsDisplayed()
        rule.onNodeWithTag(planItemTag(1)).performClick()
        rule.onNodeWithTag(planItemTag(3)).performClick()
        assertEquals(listOf(100L), done)
        assertEquals(listOf(3L), pending)
    }

    private val reorderItems = listOf(
        QueueItem(1, easyPlan(5.0), manual = false, doneWorkoutId = 100),
        QueueItem(2, intervalPlan(4, 400, 400), manual = false, doneWorkoutId = null),
        QueueItem(3, easyPlan(6.4), manual = true, doneWorkoutId = null),
        QueueItem(4, lightPlan(), manual = false, doneWorkoutId = null),
    )

    /** Зажать элемент и протащить вертикально на [rows] высот строки (минус — вверх), отпустить. */
    private fun dragRows(id: Long, rows: Float) {
        val node = rule.onNodeWithTag(planItemTag(id))
        var step = 0f
        node.performTouchInput {
            step = height * rows / 12f
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 200)
        }
        repeat(12) {
            node.performTouchInput { moveBy(Offset(0f, step)) }
            rule.waitForIdle()
        }
        node.performTouchInput { up() }
        rule.waitForIdle()
    }

    @Test fun hintIsShown() {
        rule.setContent { IntervalTheme { PlanScreen(reorderItems, emptyMap(), {}, {}, {}, {}) } }
        rule.onNodeWithText("Зажми тренировку, чтобы переставить").assertIsDisplayed()
    }

    @Test fun dragPendingUpStopsBelowDone() {
        val moves = mutableListOf<Pair<Long, Int>>()
        val opened = mutableListOf<Long>()
        rule.setContent {
            IntervalTheme {
                PlanScreen(reorderItems, emptyMap(), {}, { opened += it }, {}, {}, onMove = { id, to -> moves += id to to })
            }
        }
        // Спокойную тащим вверх через интервальную и выполненную: встаёт первой среди невыполненных.
        dragRows(3, -2.5f)
        assertEquals(listOf(3L to 0), moves)
        assertEquals(emptyList<Long>(), opened)
    }

    @Test fun longPressWithoutMovingDoesNotOpenEditor() {
        val moves = mutableListOf<Pair<Long, Int>>()
        val opened = mutableListOf<Long>()
        rule.setContent {
            IntervalTheme {
                PlanScreen(reorderItems, emptyMap(), {}, { opened += it }, {}, {}, onMove = { id, to -> moves += id to to })
            }
        }
        rule.onNodeWithTag(planItemTag(3)).performTouchInput { longClick() }
        rule.waitForIdle()
        assertEquals(emptyList<Long>(), opened)
        assertEquals(emptyList<Pair<Long, Int>>(), moves)
        // Обычный тап после этого по-прежнему открывает редактор.
        rule.mainClock.advanceTimeBy(1_000)
        Thread.sleep(500)
        rule.onNodeWithTag(planItemTag(3)).performClick()
        assertEquals(listOf(3L), opened)
    }

    @Test fun doneAndRunningItemsDoNotDrag() {
        val moves = mutableListOf<Pair<Long, Int>>()
        rule.setContent {
            IntervalTheme {
                PlanScreen(reorderItems, emptyMap(), {}, {}, {}, {}, activeItemId = 2, onMove = { id, to -> moves += id to to })
            }
        }
        dragRows(1, 2.5f)
        dragRows(2, 2.5f)
        assertEquals(emptyList<Pair<Long, Int>>(), moves)
        // Лёгкую можно поставить выше спокойной, но не выше идущей интервальной.
        dragRows(4, -2.5f)
        assertEquals(listOf(4L to 0), moves)
    }

    @Test fun addPicksTypeFirst() {
        val added = mutableListOf<WorkoutType>()
        rule.setContent { IntervalTheme { PlanScreen(items, emptyMap(), {}, {}, {}, { added += it }) } }
        rule.onNodeWithTag(PLAN_ADD_TAG).performClick()
        rule.onNodeWithTag(planPickTag(WorkoutType.LIGHT)).performClick()
        assertEquals(listOf(WorkoutType.LIGHT), added)
    }
}
