package com.olesya.intervalrun.ui.run

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.olesya.intervalrun.domain.exercise.Exercises
import com.olesya.intervalrun.domain.model.BlockKind
import com.olesya.intervalrun.domain.model.ExerciseSet
import com.olesya.intervalrun.domain.model.lightPlan
import com.olesya.intervalrun.domain.model.segments
import com.olesya.intervalrun.domain.plan.IntervalPlan
import com.olesya.intervalrun.domain.run.RunState
import com.olesya.intervalrun.ui.exercises.estimateMinutes
import com.olesya.intervalrun.ui.theme.IntervalTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Предпросмотр и «…» — бег и упражнения одним списком (правки 4, пп. 18, 20). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h900dp-xhdpi")
class RunPreviewTest {
    @get:Rule
    val rule = createComposeRule()

    private val plan = IntervalPlan.session(1)
    private val session = Exercises.session(Exercises.initial(ExerciseSet.STRENGTH))

    @Test
    fun rowsRunThenExercises() {
        val rows = overviewRows(plan, session, "Круговая", currentIndex = null)
        assertEquals(
            listOf("Ходьба", "3 раза", "Бег", "Ускорение 80%", "Бег", "Ускорение 100%", "Бег", "Ускорение 80%", "Бег", "Ускорение 100%", "Ходьба", "Круговая"),
            rows.take(12).map { it.title },
        )
        assertEquals(listOf("5:00", "", "2:30", "0:30", "3:00", "0:30"), rows.take(6).map { it.detail })
        assertEquals("2 круга · ~${estimateMinutes(session)} мин", rows[11].detail)
        assertEquals("Отжимания с колен средним хватом", rows[12].title)
        assertEquals("15 раз", rows[12].detail)
        assertEquals("1:00 · после кругов", rows.first { it.title == "Планка" }.detail)
        assertEquals("Растяжка", rows.last().title)
        assertTrue(rows.all { it.state == OverviewState.UPCOMING })
        // Без комплекса — только бег.
        assertEquals(listOf("Спокойно"), overviewRows(lightPlan(), null, null, null).map { it.title })
    }

    @Test
    fun rowsMarkCurrentRepeat() {
        // Отрезок 12 = 2-й круг, 4-й отрезок (100 %): ходьба пройдена, «сейчас 2 из 3», «Ускорение 100%» — текущий.
        val rows = overviewRows(plan, session, "Круговая", currentIndex = 12)
        assertEquals(OverviewState.DONE, rows[0].state)
        assertEquals(OverviewState.CURRENT, rows[1].state)
        assertEquals("сейчас 2 из 3", rows[1].detail)
        assertEquals(OverviewState.UPCOMING, rows[2].state)
        assertEquals(OverviewState.CURRENT, rows[5].state)
        assertEquals(OverviewState.UPCOMING, rows[6].state)
        assertEquals(BlockKind.SPRINT, rows[5].kind)
    }

    @Test
    fun previewStartsOnlyFromButton() {
        var started = 0
        rule.setContent {
            IntervalTheme { RunPreviewScreen(plan, session, "Круговая", onBack = {}, onStart = { started++ }) }
        }
        rule.onNodeWithText("Неделя 1 · День 1").assertIsDisplayed()
        rule.onNodeWithText("Фаза «Основа»").assertIsDisplayed()
        rule.onNodeWithText("3 раза: 2:30 бег · 0:30 80% · 3:00 бег · 0:30 100% · 3:00 бег · 0:30 80% · 3:00 бег · 0:30 100%")
            .assertExists()
        val run = 51
        val ex = estimateMinutes(session)
        rule.onNodeWithText("~${run + ex} мин · бег ~$run + упражнения ~$ex").assertIsDisplayed()
        rule.onNodeWithText("Круговая").performScrollTo().assertIsDisplayed()
        assertEquals(0, started)
        rule.onNodeWithTag(RUN_PREVIEW_START_TAG).performClick()
        assertEquals(1, started)
    }

    @Test
    fun runScreenMoreShowsWholeWorkout() {
        val state = RunState(
            currentIndex = 1, segmentProgress = 0.3f, segmentRemainingMeters = null, segmentRemainingSeconds = 20,
            totalMeters = 1800.0, elapsedSeconds = 610, currentPaceSecPerKm = 330, workoutRemainingMeters = 0,
            workoutRemainingMinutes = 17, paused = false, finished = false, track = emptyList(), results = emptyList(),
        )
        rule.setContent {
            IntervalTheme {
                RunScreen(
                    state = state, segments = plan.segments(), planType = plan.type, error = null,
                    onPause = {}, onResume = {}, onFinish = {}, onHome = {},
                    plan = plan, exercises = session, setLabel = "Круговая",
                )
            }
        }
        rule.onNodeWithTag(RUN_MORE_TAG).performClick()
        rule.onNodeWithText("Вся тренировка").assertIsDisplayed()
        rule.onNodeWithText("сейчас 1 из 3").assertIsDisplayed()
        rule.onNodeWithText("Круговая").performScrollTo().assertIsDisplayed()
        rule.onNodeWithTag(RUN_OVERVIEW_CLOSE_TAG).performClick()
        rule.onNodeWithText("Вся тренировка").assertDoesNotExist()
    }
}
