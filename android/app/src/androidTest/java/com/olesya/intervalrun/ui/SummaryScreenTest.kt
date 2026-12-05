package com.olesya.intervalrun.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.olesya.intervalrun.domain.model.ExerciseSet
import com.olesya.intervalrun.domain.model.WorkoutPlan
import com.olesya.intervalrun.domain.model.WorkoutType
import com.olesya.intervalrun.domain.model.easyPlan
import com.olesya.intervalrun.domain.model.lightPlan
import com.olesya.intervalrun.domain.result.Comparison
import com.olesya.intervalrun.domain.result.DoneWorkout
import com.olesya.intervalrun.ui.summary.AfterRun
import com.olesya.intervalrun.ui.summary.GO_EXERCISES_TAG
import com.olesya.intervalrun.ui.summary.GO_HOME_TAG
import com.olesya.intervalrun.ui.summary.KM_MINUS_TAG
import com.olesya.intervalrun.ui.summary.KM_VALUE_TAG
import com.olesya.intervalrun.ui.summary.KNEE_STEPPER_TAG
import com.olesya.intervalrun.ui.summary.PULSE_AVG_TAG
import com.olesya.intervalrun.ui.summary.PULSE_MAX_TAG
import com.olesya.intervalrun.ui.summary.SAVE_TAG
import com.olesya.intervalrun.ui.summary.SUMMARY_LIST_TAG
import com.olesya.intervalrun.ui.summary.SummaryScreen
import com.olesya.intervalrun.ui.summary.SummaryUi
import com.olesya.intervalrun.ui.summary.UNCOUNTED_NOTE_TAG
import com.olesya.intervalrun.ui.summary.kneeTag
import com.olesya.intervalrun.ui.theme.IntervalTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SummaryScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private fun workout(type: WorkoutType = WorkoutType.EASY, plan: WorkoutPlan? = easyPlan(6.0)) =
        DoneWorkout(
            id = 1, startedAtMs = 1_700_000_000_000, plan = plan, type = type, meters = 6100.0, seconds = 2850,
            results = emptyList(), counted = true, knee = null, kneeFromKm = null, pulseAvg = null, pulseMax = null,
        )

    private fun ui(w: DoneWorkout = workout(), fromHistory: Boolean = false) =
        SummaryUi(w, Comparison.Easy(6.1, 467, 120), 12.4, emptyList(), fromHistory)

    private val saved = mutableListOf<AfterRun>()
    private val exercises = mutableListOf<ExerciseSet>()
    private var home = 0

    private fun show(ui: SummaryUi = ui(), narrow: Boolean = false) = rule.setContent {
        IntervalTheme {
            val content: @Composable () -> Unit = {
                SummaryScreen(
                    ui = ui,
                    onSave = { saved += it },
                    onHome = { home++ },
                    onExercises = { exercises += it },
                    onBack = {},
                )
            }
            if (narrow) Box(Modifier.width(320.dp)) { content() } else content()
        }
    }

    private fun scrollTo(tag: String) {
        rule.onNodeWithTag(SUMMARY_LIST_TAG).performScrollToNode(hasTestTag(tag))
    }

    @Test
    fun kneeStepperOnlyWhenNonZero() {
        show()
        scrollTo(kneeTag(0))
        rule.onNodeWithTag(kneeTag(0)).performClick()
        rule.onNodeWithTag(KNEE_STEPPER_TAG).assertDoesNotExist()
        rule.onNodeWithTag(kneeTag(3)).performClick()
        rule.onNodeWithTag(KNEE_STEPPER_TAG).assertIsDisplayed()
        rule.onNodeWithTag(KM_VALUE_TAG).assertTextEquals("6")
    }

    @Test
    fun saveWritesValues() {
        show()
        scrollTo(PULSE_AVG_TAG)
        rule.onNodeWithTag(PULSE_AVG_TAG).performTextInput("159")
        rule.onNodeWithTag(PULSE_MAX_TAG).performTextInput("179")
        scrollTo(kneeTag(3))
        rule.onNodeWithTag(kneeTag(3)).performClick()
        rule.onNodeWithTag(KM_MINUS_TAG).performClick()
        scrollTo(SAVE_TAG)
        rule.onNodeWithTag(SAVE_TAG).performClick()
        rule.waitForIdle()
        assertEquals(listOf(AfterRun(3, 5, 159, 179, null)), saved)
        // Правки 5: комплекс спокойного бега идёт ДО итога (бег → упражнения → растяжка → итог), с итога — на главную.
        assertEquals(emptyList<ExerciseSet>(), exercises)
        assertEquals(1, home)
    }

    @Test
    fun invalidPulseDisablesSave() {
        show()
        scrollTo(PULSE_AVG_TAG)
        rule.onNodeWithTag(PULSE_AVG_TAG).performTextInput("300")
        rule.onNodeWithText("40–230").assertExists()
        scrollTo(SAVE_TAG)
        rule.onNodeWithTag(SAVE_TAG).assertIsNotEnabled()
    }

    @Test
    fun lightRunOffersExercisesButtonAfterSave() {
        show(ui(workout(WorkoutType.LIGHT, lightPlan())))
        scrollTo(SAVE_TAG)
        rule.onNodeWithTag(SAVE_TAG).performClick()
        rule.waitForIdle()
        assertEquals(1, saved.size)
        assertEquals(emptyList<ExerciseSet>(), exercises)
        scrollTo(GO_EXERCISES_TAG)
        rule.onNodeWithTag(GO_HOME_TAG).assertIsDisplayed()
        rule.onNodeWithTag(GO_EXERCISES_TAG).performClick()
        assertEquals(listOf(ExerciseSet.KNEE), exercises)
    }

    @Test
    fun narrowScreenNoOverlap() {
        show(narrow = true)
        scrollTo(SAVE_TAG)
        rule.onNodeWithTag(SAVE_TAG).assertIsDisplayed().assertIsEnabled()
        rule.onNodeWithTag(SAVE_TAG).performClick()
        rule.waitForIdle()
        assertEquals(1, saved.size)
    }

    @Test
    fun uncountedDraftShowsNoteCountedDoesNot() {
        show(ui().copy(workout = workout().copy(counted = false), provisional = true))
        scrollTo(UNCOUNTED_NOTE_TAG)
        rule.onNodeWithTag(UNCOUNTED_NOTE_TAG).assertIsDisplayed()
    }

    @Test
    fun countedRunHasNoUncountedNote() {
        show()
        rule.onNodeWithTag(UNCOUNTED_NOTE_TAG).assertDoesNotExist()
    }
}
