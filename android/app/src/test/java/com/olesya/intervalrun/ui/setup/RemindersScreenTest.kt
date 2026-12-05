package com.olesya.intervalrun.ui.setup

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.olesya.intervalrun.domain.reminder.DayPlan
import com.olesya.intervalrun.domain.reminder.ReminderSettings
import com.olesya.intervalrun.ui.theme.IntervalTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.ZonedDateTime

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h900dp-xhdpi")
class RemindersScreenTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun switchDaysTimeAndPermission() {
        var s by mutableStateOf(ReminderSettings())
        var asked = 0
        var timeTaps = 0
        rule.setContent {
            IntervalTheme {
                RemindersScreen(
                    settings = s, canPost = false, nextText = nextText(s, null),
                    onChange = { s = it }, onAskPermission = { asked++ }, onPickTime = { timeTaps++ }, onBack = {},
                )
            }
        }
        // По умолчанию включено; неделя — её расписание, время 16:30.
        rule.onNodeWithTag(REMINDERS_SWITCH_TAG).assertIsOn().performClick()
        assertEquals(false, s.enabled)
        rule.onNodeWithTag(REMINDERS_NEXT_TAG).assertTextEquals("Напоминания выключены")
        rule.onNodeWithTag(REMINDERS_TIME_TAG).assertTextEquals("16:30").performClick()
        assertEquals(1, timeTaps)
        rule.onNodeWithTag(reminderDayTag(DayOfWeek.THURSDAY, DayPlan.RUN_OR_STEPPER)).assertIsSelected()
        rule.onNodeWithTag(reminderDayTag(DayOfWeek.SATURDAY, DayPlan.REST)).assertIsSelected()

        rule.onNodeWithTag(REMINDERS_SWITCH_TAG).performClick()
        assertEquals(true, s.enabled)
        // Уведомления запрещены — кнопка разрешить.
        rule.onNodeWithTag(REMINDERS_PERMISSION_TAG).assertIsDisplayed().performClick()
        assertEquals(1, asked)

        rule.onNodeWithTag(reminderDayTag(DayOfWeek.THURSDAY, DayPlan.REST)).performScrollTo().performClick()
        assertEquals(DayPlan.REST, s.plan(DayOfWeek.THURSDAY))
        assertEquals(DayPlan.GYM, s.plan(DayOfWeek.FRIDAY))
    }

    @Test
    fun nextTextNamesDayAndTime() {
        val z = ZoneId.of("Europe/Moscow")
        assertEquals(
            "Следующее: пт, 23 октября в 16:30",
            nextText(ReminderSettings(enabled = true), ZonedDateTime.of(2026, 10, 23, 16, 30, 0, 0, z)),
        )
        assertEquals("Вся неделя — отдых: напоминать не о чем", nextText(ReminderSettings(enabled = true), null))
    }
}
