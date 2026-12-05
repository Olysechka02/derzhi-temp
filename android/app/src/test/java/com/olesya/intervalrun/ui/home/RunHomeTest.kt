package com.olesya.intervalrun.ui.home

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.assert
import com.olesya.intervalrun.domain.model.easyPlan
import com.olesya.intervalrun.domain.model.lightPlan
import com.olesya.intervalrun.domain.plan.IntervalPlan
import com.olesya.intervalrun.domain.plan.QueueItem
import com.olesya.intervalrun.ui.theme.IntervalTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Главная «Бег» как у зала (правки 4, пп. 17, 21, 26): «Начать» в карточке, тап по карточке, плитки за 7 дней. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h900dp-xhdpi")
class RunHomeTest {
    @get:Rule
    val rule = createComposeRule()

    private val items = listOf(
        QueueItem(11, IntervalPlan.session(1), manual = false, doneWorkoutId = null),
        QueueItem(22, easyPlan(7.0), manual = false, doneWorkoutId = null),
        QueueItem(33, lightPlan(), manual = false, doneWorkoutId = null),
    )

    private fun show(onStart: (Long) -> Unit = {}, active: Boolean = false, onReturn: () -> Unit = {}, tiles: List<GymTile>? = null) {
        rule.setContent {
            IntervalTheme {
                HomeScreen(
                    items = items, exerciseRounds = { 2 }, onStart = onStart, onSkipLight = {}, onFreeRun = {},
                    onHistory = {}, onPlan = {}, onSettings = {}, activeRun = active, onReturnToRun = onReturn,
                    runTiles = tiles,
                )
            }
        }
    }

    @Test
    fun startButtonInsideCardAndCardTapStarts() {
        val started = mutableListOf<Long>()
        show(onStart = { started += it })
        val card = rule.onNodeWithTag(runCardTag(11)).getUnclippedBoundsInRoot()
        val button = rule.onNodeWithTag(RUN_START_TAG, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("button inside card", button.top >= card.top && button.bottom <= card.bottom)
        rule.onNodeWithTag(RUN_START_TAG, useUnmergedTree = true).performClick()
        rule.onNodeWithTag(runCardTag(11)).performClick()
        rule.onNodeWithText("Неделя 1 · День 1").assertIsDisplayed()
        rule.onNodeWithText("Основа").assertIsDisplayed()
        // Соседняя карточка видна краем: тап по ней только листает к ней, старт — уже с видимой.
        rule.onNodeWithTag(runCardTag(22)).performTouchInput { click(androidx.compose.ui.geometry.Offset(20f, 40f)) }
        rule.waitForIdle()
        assertEquals(listOf(11L, 11L), started)
        rule.onNodeWithTag(RUN_START_TAG, useUnmergedTree = true).performClick()
        assertEquals(listOf(11L, 11L, 22L), started)
        // TalkBack: у карточки одно действие «Начать» (кнопка внутри не отдельный элемент).
        rule.onNodeWithTag(runCardTag(22)).assert(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsActions.OnClick))
        assertEquals(0, rule.onAllNodes(androidx.compose.ui.test.hasClickAction() and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.hasTestTag(runCardTag(22)))).fetchSemanticsNodes().size)
    }

    @Test
    fun activeRunReturnsFromCard() {
        var returned = 0
        show(active = true, onReturn = { returned++ })
        rule.onNodeWithText("Начать").assertDoesNotExist()
        rule.onNodeWithTag(RUN_START_TAG, useUnmergedTree = true).performClick()
        assertEquals(1, returned)
    }

    @Test
    fun runTilesInHeader() {
        show(tiles = listOf(
            GymTile("12,3 км", "бег", "▲ 2,3 км", Trend.BETTER),
            GymTile("1 ч 15", "время бега", "▲ 15 мин", Trend.BETTER),
            GymTile("24 подх.", "упражнения", "▼ 6", Trend.WORSE),
        ))
        rule.onNodeWithText("12,3 км").assertIsDisplayed()
        rule.onNodeWithText("время бега").assertIsDisplayed()
        rule.onNodeWithText("24 подх.").assertIsDisplayed()
        // Разницы на одной линии (тот же компонент, что у зала).
        val tops = (0..2).map { rule.onNodeWithTag(gymTileDeltaTag(it), useUnmergedTree = true).getUnclippedBoundsInRoot().top }
        assertEquals(1, tops.toSet().size)
    }
}
