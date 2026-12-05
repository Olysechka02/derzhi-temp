package com.olesya.intervalrun.ui.summary

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.olesya.intervalrun.domain.model.WorkoutType
import com.olesya.intervalrun.domain.model.easyPlan
import com.olesya.intervalrun.domain.result.Comparison
import com.olesya.intervalrun.domain.result.DoneWorkout
import com.olesya.intervalrun.ui.theme.IntervalTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Итог незасчитанной тренировки (черновика): заметка, вопрос при «Назад», сохранение. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SummaryDraftTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val w = DoneWorkout(
        id = 1, startedAtMs = 1_700_000_000_000, plan = easyPlan(6.0), type = WorkoutType.EASY, meters = 1000.0,
        seconds = 400, results = emptyList(), counted = false, knee = null, kneeFromKm = null, pulseAvg = null,
        pulseMax = null,
    )

    private var saves = 0
    private var backs = 0

    private fun show(provisional: Boolean) = rule.setContent {
        IntervalTheme {
            SummaryScreen(
                ui = SummaryUi(w, Comparison.Easy(1.0, 400, null), 0.0, emptyList(), false, provisional),
                onSave = { saves++ },
                onHome = {},
                onExercises = {},
                onBack = { backs++ },
            )
        }
    }

    private fun pressBack() {
        rule.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    @Test
    fun draftShowsUncountedNote() {
        show(provisional = true)
        rule.onNodeWithTag(SUMMARY_LIST_TAG).performScrollToNode(hasTestTag(UNCOUNTED_NOTE_TAG))
        rule.onNodeWithTag(UNCOUNTED_NOTE_TAG).assertExists()
    }

    @Test
    fun savedRunHasNoNote() {
        show(provisional = false)
        rule.onNodeWithTag(UNCOUNTED_NOTE_TAG).assertDoesNotExist()
    }

    @Test
    fun backOnDraftAsksEvenWithoutChangesAndDiscardLeaves() {
        show(provisional = true)
        pressBack()
        assertEquals(0, backs)
        rule.onNodeWithTag(BACK_DISCARD_TAG).performClick()
        rule.waitForIdle()
        assertEquals(1, backs)
        assertEquals(0, saves)
    }

    @Test
    fun backOnDraftThenSaveKeepsIt() {
        show(provisional = true)
        pressBack()
        rule.onNodeWithTag(BACK_SAVE_TAG).performClick()
        rule.waitForIdle()
        assertEquals(1, saves)
    }

    @Test
    fun backOnUnchangedSavedRunLeavesWithoutAsking() {
        show(provisional = false)
        pressBack()
        assertEquals(1, backs)
    }

    @Test
    fun uncountedNoteNamesTheRuleThatApplied() {
        assertEquals(UNCOUNTED_NOTE, uncountedNote(null))
        val runWalk = com.olesya.intervalrun.domain.start.runStart(com.olesya.intervalrun.domain.start.Level.BEGINNER).first()
        assertEquals(1, runWalk.runWalkSession)
        val note = uncountedNote(runWalk)
        assertEquals(UNCOUNTED_NOTE_RUN_WALK, note)
        org.junit.Assert.assertTrue(note.startsWith("Бега меньше половины плана"))
        org.junit.Assert.assertFalse(note.contains("80"))
    }
}
