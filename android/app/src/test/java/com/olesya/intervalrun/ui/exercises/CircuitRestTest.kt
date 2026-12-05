package com.olesya.intervalrun.ui.exercises

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.olesya.intervalrun.domain.exercise.Exercises
import com.olesya.intervalrun.domain.model.ExerciseSet
import com.olesya.intervalrun.domain.voice.Phrases
import com.olesya.intervalrun.ui.home.ExerciseLog
import com.olesya.intervalrun.ui.theme.IntervalTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Отдых минута между кругами после бега (правки 4, п. 13) и подходы для плитки на главной. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h900dp-xhdpi")
class CircuitRestTest {
    @get:Rule
    val rule = createComposeRule()

    private val session = Exercises.session(Exercises.initial(ExerciseSet.STRENGTH))

    @Test
    fun restBetweenRoundsWithSkipAndVoice() {
        val spoken = mutableListOf<List<String>>()
        val sets = mutableListOf<Int>()
        // Секунда отдыха не проходит, пока тест не разрешит.
        val gate = CompletableDeferred<Unit>()
        rule.setContent {
            IntervalTheme {
                ExercisesScreen(
                    session = session, say = { spoken += it }, onBlockDone = {}, onHome = {},
                    tick = { gate.await() }, onSetsDone = { sets += it },
                )
            }
        }
        repeat(session.circuit.size) { rule.onNodeWithTag(EX_DONE_TAG).performClick() }
        rule.onNodeWithTag(EX_REST_TAG).assertIsDisplayed()
        rule.onNodeWithText("1:00").assertIsDisplayed()
        rule.onNodeWithText("дальше круг 2 из ${session.rounds}").assertIsDisplayed()
        rule.onNodeWithTag(EX_DONE_TAG).assertDoesNotExist()
        assertTrue(spoken.contains(Phrases.circuitRest()))
        rule.onNodeWithTag(EX_REST_SKIP_TAG).performClick()
        rule.onNodeWithTag(EX_REST_TAG).assertDoesNotExist()
        rule.onNodeWithTag(EX_DONE_TAG).assertIsDisplayed()
        // Досрочно закончить: 4 подхода первого круга в журнал.
        rule.onNodeWithTag(EX_FINISH_TAG).performClick()
        rule.onNodeWithTag(EX_CONFIRM_FINISH_TAG).performClick()
        rule.waitForIdle()
        assertEquals(listOf(session.circuit.size), sets)
    }

    @Test
    fun restEndsWithToneThenNextRound() {
        val spoken = mutableListOf<List<String>>()
        rule.setContent {
            IntervalTheme {
                ExercisesScreen(session = session, say = { spoken += it }, onBlockDone = {}, onHome = {}, tick = {})
            }
        }
        repeat(session.circuit.size) { rule.onNodeWithTag(EX_DONE_TAG).performClick() }
        rule.waitForIdle()
        rule.onNodeWithTag(EX_REST_TAG).assertDoesNotExist()
        val i = spoken.indexOf(Phrases.circuitRest())
        assertTrue(i >= 0)
        assertEquals(listOf(Phrases.TONE_END), spoken[i + 2])
        assertEquals("ex_${session.circuit.first().first.id}", spoken[i + 3].first())
    }

    @Test
    fun logKeepsThirtyDays() {
        val day = 24L * 3600 * 1000
        var text = ExerciseLog.append(null, 10 * day, 8)
        text = ExerciseLog.append(text, 20 * day, 0)
        text = ExerciseLog.append(text, 41 * day, 4)
        assertEquals(listOf(ExerciseLog.Entry(41 * day, 4)), ExerciseLog.parse(text))
        assertEquals(listOf(ExerciseLog.Entry(1, 2)), ExerciseLog.parse("1:2;bad;3:x"))
    }
}
