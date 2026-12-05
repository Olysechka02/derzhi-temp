package com.olesya.intervalrun.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.olesya.intervalrun.domain.achievements.Achievements
import com.olesya.intervalrun.ui.achievements.AchievementsScreen
import com.olesya.intervalrun.ui.home.ACHIEVEMENTS_BUTTON_TAG
import com.olesya.intervalrun.ui.home.HomeScreen
import com.olesya.intervalrun.ui.theme.IntervalTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class AchievementsScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val zone = ZoneId.of("Europe/Moscow")

    @Test
    fun earnedWithDateAndUnearnedWithProgress() {
        val at = LocalDate.of(2026, 10, 12).atTime(10, 0).atZone(zone).toInstant()
        val states = Achievements.catalog.values.map {
            when (it.id) {
                "first_step" -> it.copy(earned = true, earnedAt = at)
                "photo_report" -> it.copy(current = 7.0, target = 10.0)
                else -> it
            }
        }
        rule.setContent { IntervalTheme { AchievementsScreen(states, zone, onBack = {}) } }
        rule.onNodeWithText("Получено 1 из 29").assertIsDisplayed()
        rule.onNodeWithText("РЕГУЛЯРНОСТЬ").assertIsDisplayed()
        rule.onNodeWithContentDescription("Первый шаг. Первая сохранённая тренировка. Получено 12 октября 2026").assertIsDisplayed()
        rule.onNodeWithTag("achievement_photo_report", useUnmergedTree = false).assertExists()
        rule.onNodeWithContentDescription("Фотоотчёт. 10 тренировок с фото. 7 из 10").assertExists()
    }

    @Test
    fun trophyWithBadgeOpensAchievements() {
        var opened = false
        rule.setContent {
            IntervalTheme {
                HomeScreen(
                    items = emptyList(), exerciseRounds = { null }, onStart = {}, onSkipLight = {}, onFreeRun = {},
                    onHistory = {}, onPlan = {}, onSettings = {},
                    onAchievements = { opened = true }, achievementsBadge = 3,
                )
            }
        }
        rule.onNodeWithContentDescription("Достижения, новых: 3").assertIsDisplayed()
        rule.onNodeWithTag(ACHIEVEMENTS_BUTTON_TAG).performClick()
        assertTrue(opened)
    }
}
