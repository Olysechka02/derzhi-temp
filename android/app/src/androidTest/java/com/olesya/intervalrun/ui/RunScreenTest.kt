package com.olesya.intervalrun.ui

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.olesya.intervalrun.domain.model.intervalPlan
import com.olesya.intervalrun.domain.model.segments
import com.olesya.intervalrun.domain.run.RunState
import com.olesya.intervalrun.ui.run.FINISH_TAG
import com.olesya.intervalrun.ui.run.RunScreen
import com.olesya.intervalrun.ui.theme.IntervalTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class RunScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val plan = intervalPlan(5, 400, 400)

    private fun state(paused: Boolean = false) = RunState(
        currentIndex = 1, segmentProgress = 0.4f, segmentRemainingMeters = 230, segmentRemainingSeconds = null,
        totalMeters = 1500.0, elapsedSeconds = 700, currentPaceSecPerKm = 330, workoutRemainingMeters = 3000,
        workoutRemainingMinutes = 20, paused = paused, finished = false, track = emptyList(), results = emptyList(),
    )

    private fun show(
        state: RunState? = state(),
        error: String? = null,
        onPause: () -> Unit = {},
        onResume: () -> Unit = {},
        onFinish: () -> Unit = {},
        onHome: () -> Unit = {},
    ) = rule.setContent {
        IntervalTheme {
            RunScreen(state, plan.segments(), plan.type, error, onPause, onResume, onFinish, onHome)
        }
    }

    @Test
    fun shortTapDoesNotFinish() {
        var finished = 0
        show(onFinish = { finished++ })
        rule.onNodeWithTag(FINISH_TAG).performClick()
        rule.onNodeWithTag(FINISH_TAG).performTouchInput { down(center); advanceEventTime(400); up() }
        assertEquals(0, finished)
    }

    @Test
    fun shortTapShowsHoldHintWithoutFinishing() {
        var finished = 0
        show(onFinish = { finished++ })
        rule.onNodeWithText("удерживай").assertDoesNotExist()
        rule.onNodeWithTag(FINISH_TAG).performTouchInput { down(center); advanceEventTime(200); up() }
        rule.onNodeWithText("Не отпускай, пока кольцо не заполнится").assertExists()
        assertEquals(0, finished)
    }

    @Test
    fun longHoldFinishes() {
        var finished = 0
        show(onFinish = { finished++ })
        rule.onNodeWithTag(FINISH_TAG).performTouchInput { down(center); advanceEventTime(1600); up() }
        rule.waitForIdle()
        assertEquals(1, finished)
    }

    @Test
    fun showsSegmentRemainingAndRepeat() {
        show()
        rule.onNodeWithText("Ускорение 80%").assertExists()
        rule.onNodeWithText("230 м").assertExists()
        rule.onNodeWithText("1 из 5").assertExists()
    }

    @Test
    fun pauseButtonTogglesCallbacks() {
        var paused = 0
        var resumed = 0
        show(state = state(paused = false), onPause = { paused++ }, onResume = { resumed++ })
        rule.onNodeWithContentDescription("Пауза").performClick()
        assertEquals(1, paused)
        assertEquals(0, resumed)
    }

    @Test
    fun pausedShowsResumeAndLabel() {
        var resumed = 0
        show(state = state(paused = true), onResume = { resumed++ })
        rule.onNodeWithText("Пауза").assertExists()
        rule.onNodeWithContentDescription("Продолжить").performClick()
        assertEquals(1, resumed)
    }

    @Test
    fun searchingShownBeforeFirstState() {
        show(state = null)
        rule.onNodeWithText("Ищу спутники…").assertExists()
    }

    @Test
    fun errorWithoutStateOffersHome() {
        var home = 0
        show(state = null, error = "Нет доступа к геолокации", onHome = { home++ })
        rule.onNodeWithText("Нет доступа к геолокации").assertExists()
        rule.onNodeWithText("На главную").performClick()
        assertEquals(1, home)
    }
}
