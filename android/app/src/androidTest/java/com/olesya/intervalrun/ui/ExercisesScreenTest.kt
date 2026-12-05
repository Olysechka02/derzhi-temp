package com.olesya.intervalrun.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.olesya.intervalrun.domain.exercise.Exercises
import com.olesya.intervalrun.domain.model.ExerciseSet
import com.olesya.intervalrun.ui.exercises.EX_CONFIRM_FINISH_TAG
import com.olesya.intervalrun.ui.exercises.EX_DONE_TAG
import com.olesya.intervalrun.ui.exercises.EX_FINISH_TAG
import com.olesya.intervalrun.ui.exercises.EX_RESULT_TAG
import com.olesya.intervalrun.ui.exercises.EX_SKIP_TAG
import com.olesya.intervalrun.ui.exercises.ExercisesScreen
import com.olesya.intervalrun.ui.exercises.buildSteps
import com.olesya.intervalrun.ui.theme.IntervalTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ExercisesScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val session = Exercises.session(Exercises.initial(ExerciseSet.STRENGTH))
    private val done = mutableListOf<ExerciseSet>()
    private val spoken = mutableListOf<List<String>>()

    private fun show() = rule.setContent {
        IntervalTheme {
            ExercisesScreen(
                session = session,
                say = { spoken += it },
                onBlockDone = { done += ExerciseSet.STRENGTH },
                onHome = {},
                tick = {}, // секунда таймера проходит мгновенно
            )
        }
    }

    private fun resultShown() = rule.onAllNodes(hasTestTag(EX_RESULT_TAG)).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun flowCompletes() {
        show()
        var guard = 0
        while (!resultShown() && guard++ < 200) {
            rule.waitForIdle()
            if (resultShown()) break
            rule.onNodeWithTag(EX_DONE_TAG).performClick()
        }
        rule.onNodeWithTag(EX_RESULT_TAG).assertIsDisplayed()
        assertEquals(listOf(ExerciseSet.STRENGTH), done)
        assertTrue(spoken.isNotEmpty())
    }

    @Test
    fun earlyFinishWithoutAllRoundsIsNotCounted() {
        show()
        rule.onNodeWithTag(EX_DONE_TAG).performClick()
        rule.onNodeWithTag(EX_FINISH_TAG).performClick()
        rule.onNodeWithTag(EX_CONFIRM_FINISH_TAG).performClick()
        rule.waitForIdle()
        rule.onNodeWithTag(EX_RESULT_TAG).assertIsDisplayed()
        assertEquals(emptyList<ExerciseSet>(), done)
    }

    @Test
    fun skippingCircuitItemMeansNotCounted() {
        show()
        val total = buildSteps(session).size
        var n = 0
        rule.onNodeWithTag(EX_SKIP_TAG).performClick()
        while (!resultShown() && n++ < total) {
            rule.waitForIdle()
            if (resultShown()) break
            rule.onNodeWithTag(EX_DONE_TAG).performClick()
        }
        rule.waitForIdle()
        assertEquals(emptyList<ExerciseSet>(), done)
    }
}
