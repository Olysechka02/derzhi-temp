package com.olesya.intervalrun.ui.achievements

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import com.olesya.intervalrun.domain.achievements.Achievements
import com.olesya.intervalrun.ui.theme.IntervalTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Instant
import java.time.ZoneId

/** Правки 6: новые ачивки помечены «Новое», экран сам прокручивается к первой из них (или к ачивке с итога). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h700dp-xhdpi")
class AchievementsScreenNewTest {
    @get:Rule
    val rule = createComposeRule()

    private val states = Achievements.catalog.values.map {
        if (it.id in setOf("pulse_20", "post_run_10", "first_step")) it.copy(earned = true, earnedAt = Instant.parse("2026-12-01T10:00:00Z")) else it
    }

    @Test
    fun scrollsToTheNewOneAndMarksItNew() {
        // «Первый шаг» — первая карточка, «Пульс — привычка» — далеко внизу («Степпер и тело»).
        rule.setContent { IntervalTheme { AchievementsScreen(states, ZoneId.of("UTC"), onBack = {}, newIds = setOf("pulse_20")) } }
        rule.waitForIdle()
        // Список прокручен вниз: карточка есть, верхняя («Первый шаг») уже за экраном.
        rule.onNodeWithTag("achievement_pulse_20").assertExists()
        assertEquals(0, rule.onAllNodesWithTag("achievement_first_step").fetchSemanticsNodes().size)
        rule.onNodeWithTag(ACHIEVEMENT_NEW_TAG, useUnmergedTree = true).assertExists()
        assertEquals(1, rule.onAllNodesWithTag(ACHIEVEMENT_NEW_TAG, useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Test
    fun firstNewInScreenOrderWins() {
        rule.setContent { IntervalTheme { AchievementsScreen(states, ZoneId.of("UTC"), onBack = {}, newIds = setOf("pulse_20", "first_step")) } }
        rule.waitForIdle()
        // «Первый шаг» выше на экране: список остаётся наверху.
        rule.onNodeWithTag("achievement_first_step").assertIsDisplayed()
    }

    @Test
    fun focusFromSummaryScrollsToThatCard() {
        rule.setContent { IntervalTheme { AchievementsScreen(states, ZoneId.of("UTC"), onBack = {}, focus = "post_run_10") } }
        rule.waitForIdle()
        rule.onNodeWithTag("achievement_post_run_10").assertIsDisplayed()
        // Ничего «нового» не помечено, если новых нет.
        assertEquals(0, rule.onAllNodesWithTag(ACHIEVEMENT_NEW_TAG, useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Test
    fun nothingNewNothingMoves() {
        rule.setContent { IntervalTheme { AchievementsScreen(states, ZoneId.of("UTC"), onBack = {}) } }
        rule.waitForIdle()
        rule.onNodeWithTag("achievement_first_step").assertIsDisplayed()
        rule.onNodeWithTag(ACHIEVEMENTS_GRID_TAG).assertIsDisplayed()
        assertEquals(0, rule.onAllNodesWithTag(ACHIEVEMENT_NEW_TAG, useUnmergedTree = true).fetchSemanticsNodes().size)
    }
}
