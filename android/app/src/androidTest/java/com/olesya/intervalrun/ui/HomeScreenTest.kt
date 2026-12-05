package com.olesya.intervalrun.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import com.olesya.intervalrun.domain.model.easyPlan
import com.olesya.intervalrun.domain.model.intervalPlan
import com.olesya.intervalrun.domain.model.lightPlan
import com.olesya.intervalrun.domain.plan.QueueItem
import com.olesya.intervalrun.ui.home.HomeScreen
import com.olesya.intervalrun.ui.home.PAGER_TAG
import com.olesya.intervalrun.ui.home.RUN_START_TAG
import com.olesya.intervalrun.ui.theme.IntervalTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class HomeScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val items = listOf(
        QueueItem(11, intervalPlan(5, 400, 400), manual = false, doneWorkoutId = null),
        QueueItem(22, easyPlan(7.0), manual = false, doneWorkoutId = null),
        QueueItem(33, lightPlan(), manual = false, doneWorkoutId = null),
    )

    private fun show(onStart: (Long) -> Unit = {}, onSkip: (Long) -> Unit = {}, active: Boolean = false, onReturn: () -> Unit = {}) {
        rule.setContent {
            IntervalTheme {
                HomeScreen(
                    items = items,
                    exerciseRounds = { 2 },
                    onStart = onStart,
                    onSkipLight = onSkip,
                    onFreeRun = {},
                    onHistory = {},
                    onPlan = {},
                    onSettings = {},
                    activeRun = active,
                    onReturnToRun = onReturn,
                )
            }
        }
    }

    @Test
    fun startsSelectedCard() {
        var started: Long? = null
        show(onStart = { started = it })
        rule.onNodeWithTag(PAGER_TAG).performTouchInput { swipeLeft() }
        rule.waitForIdle()
        rule.onNodeWithTag(RUN_START_TAG, useUnmergedTree = true).performClick()
        assertEquals(22L, started)
    }

    @Test
    fun noNumbersShown() {
        show()
        val regex = Regex("№\\d")
        val texts = rule.onAllNodes(SemanticsMatcher("any") { true }, useUnmergedTree = true).fetchSemanticsNodes().flatMap { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
        }
        assertTrue(texts.isNotEmpty())
        assertTrue("found: $texts", texts.none { regex.containsMatchIn(it) })
    }

    @Test
    fun activeRunShowsReturnButton() {
        var returned = false
        show(active = true, onReturn = { returned = true })
        rule.onNodeWithText("Начать").assertDoesNotExist()
        rule.onNodeWithText("Без плана").assertDoesNotExist()
        rule.onNodeWithTag(RUN_START_TAG, useUnmergedTree = true).performClick()
        assertTrue(returned)
    }
}
