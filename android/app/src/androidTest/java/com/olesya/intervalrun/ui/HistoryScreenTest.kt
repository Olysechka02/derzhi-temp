package com.olesya.intervalrun.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.olesya.intervalrun.ui.history.runDeleteTag
import com.olesya.intervalrun.domain.model.WorkoutType
import com.olesya.intervalrun.domain.result.DoneWorkout
import com.olesya.intervalrun.ui.history.DAY_SHEET_TAG
import com.olesya.intervalrun.ui.history.HISTORY_LIST_TAB
import com.olesya.intervalrun.ui.history.HistoryScreen
import com.olesya.intervalrun.ui.history.dayTag
import com.olesya.intervalrun.ui.history.runRowTag
import com.olesya.intervalrun.ui.theme.IntervalTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class HistoryScreenTest {
    @get:Rule
    val rule = createComposeRule()

    private val zone = ZoneId.of("Europe/Moscow")
    private val today = LocalDate.of(2026, 10, 21)

    private fun run(id: Long, y: Int, m: Int, d: Int, h: Int, type: WorkoutType = WorkoutType.EASY, knee: Int? = null) = DoneWorkout(
        id, ZonedDateTime.of(y, m, d, h, 0, 0, 0, zone).toInstant().toEpochMilli(), null, type,
        5000.0, 1500, emptyList(), true, knee, null, null, null,
    )

    private val runs = listOf(
        run(1, 2026, 10, 20, 8),
        run(2, 2026, 10, 21, 8, WorkoutType.INTERVAL),
        run(3, 2026, 10, 21, 19, WorkoutType.EASY, knee = 3),
    )

    private val opened = mutableListOf<Long>()

    private fun show() {
        opened.clear()
        rule.setContent {
            IntervalTheme { HistoryScreen(runs, onBack = {}, onOpenRun = { opened += it }, zone = zone, today = today) }
        }
    }

    @Test fun dayWithTwoRunsOpensList() {
        show()
        rule.onNodeWithText("Октябрь 2026").assertIsDisplayed()
        rule.onNodeWithTag(dayTag(LocalDate.of(2026, 10, 21))).performClick()
        rule.onNodeWithTag(DAY_SHEET_TAG).assertIsDisplayed()
        assertEquals(emptyList<Long>(), opened)
        rule.onNodeWithTag(runRowTag(3)).performClick()
        assertEquals(listOf(3L), opened)
    }

    @Test fun dayWithOneRunOpensSummary() {
        show()
        rule.onNodeWithTag(dayTag(LocalDate.of(2026, 10, 20))).performClick()
        assertEquals(listOf(1L), opened)
    }

    @Test fun longPressShowsDeleteTapElsewhereHidesIt() {
        val deleted = mutableListOf<Long>()
        opened.clear()
        rule.setContent {
            IntervalTheme {
                HistoryScreen(runs, onBack = {}, onOpenRun = { opened += it }, zone = zone, today = today, onDelete = { deleted += it })
            }
        }
        rule.onNodeWithTag(HISTORY_LIST_TAB).performClick()
        rule.onNodeWithContentDescription("Удалить").assertDoesNotExist()

        rule.onNodeWithTag(runRowTag(3)).performTouchInput { longClick() }
        rule.onNodeWithTag(runDeleteTag(3)).assertIsDisplayed()
        rule.onNodeWithContentDescription("Удалить").assertIsDisplayed()

        // Тап по другой тренировке только снимает выделение — ничего не открывает и не удаляет.
        rule.onNodeWithTag(runRowTag(1)).performClick()
        rule.onNodeWithContentDescription("Удалить").assertDoesNotExist()
        assertEquals(emptyList<Long>(), opened)

        rule.onNodeWithTag(runRowTag(3)).performTouchInput { longClick() }
        rule.onNodeWithContentDescription("Удалить").performClick()
        assertEquals(listOf(3L), deleted)
        rule.onNodeWithContentDescription("Удалить").assertDoesNotExist()
    }

    @Test fun longPressInDaySheetShowsDelete() {
        val deleted = mutableListOf<Long>()
        rule.setContent {
            IntervalTheme {
                HistoryScreen(runs, onBack = {}, onOpenRun = { opened += it }, zone = zone, today = today, onDelete = { deleted += it })
            }
        }
        rule.onNodeWithTag(dayTag(LocalDate.of(2026, 10, 21))).performClick()
        rule.onNodeWithTag(runRowTag(2)).performTouchInput { longClick() }
        rule.onNodeWithTag(runDeleteTag(2)).performClick()
        assertEquals(listOf(2L), deleted)
    }

    @Test fun listShowsKneeAndDate() {
        show()
        rule.onNodeWithTag(HISTORY_LIST_TAB).performClick()
        rule.onNodeWithText("колено 3", substring = true).assertIsDisplayed()
        rule.onNodeWithTag(runRowTag(3)).assertIsDisplayed()
    }
}
