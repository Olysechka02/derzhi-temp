package com.olesya.intervalrun.domain.reminder

import com.olesya.intervalrun.domain.model.WorkoutType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.random.Random

class RemindersTest {
    private val zone = ZoneId.of("Europe/Moscow")
    private val nothingDone = TodayFacts(gymDone = false, runDone = false, stepperDone = false, gymProgram = "Ноги и ягодицы", nextRun = RunHint(WorkoutType.EASY, "6,4 км"))

    @Test
    fun defaultWeekMatchesHerSchedule() {
        val d = ReminderSettings().days
        assertEquals(DayPlan.GYM, d[DayOfWeek.MONDAY])
        assertEquals(DayPlan.RUN, d[DayOfWeek.TUESDAY])
        assertEquals(DayPlan.GYM, d[DayOfWeek.WEDNESDAY])
        assertEquals(DayPlan.RUN_OR_STEPPER, d[DayOfWeek.THURSDAY])
        assertEquals(DayPlan.GYM, d[DayOfWeek.FRIDAY])
        assertEquals(DayPlan.REST, d[DayOfWeek.SATURDAY])
        assertEquals(DayPlan.RUN, d[DayOfWeek.SUNDAY])
        assertEquals(16, ReminderSettings().hour)
        assertEquals(30, ReminderSettings().minute)
        // Включены по умолчанию (её просьба).
        assertTrue(ReminderSettings().enabled)
    }

    @Test
    fun gymDayNamesTodaysProgram() {
        val r = Reminders.today(DayPlan.GYM, DayOfWeek.FRIDAY, nothingDone, lastIndex = null, random = Random(1))!!
        assertEquals(ReminderKind.GYM, r.kind)
        assertTrue(r.text, r.text.contains("«Ноги и ягодицы»"))
    }

    @Test
    fun runDayNamesTheNextRun() {
        val r = Reminders.today(DayPlan.RUN, DayOfWeek.TUESDAY, nothingDone, lastIndex = null, random = Random(2))!!
        assertEquals(ReminderKind.RUN, r.kind)
        assertTrue(r.text, r.text.contains("спокойные 6,4 км"))
        val interval = nothingDone.copy(nextRun = RunHint(WorkoutType.INTERVAL, "6 × 400/200"))
        assertTrue(Reminders.today(DayPlan.RUN, DayOfWeek.TUESDAY, interval, null, Random(2))!!.text.contains("интервалы 6 × 400/200"))
    }

    @Test
    fun thursdayOffersRunOrStepper() {
        val r = Reminders.today(DayPlan.RUN_OR_STEPPER, DayOfWeek.THURSDAY, nothingDone, null, Random(3))!!
        assertEquals(ReminderKind.RUN_OR_STEPPER, r.kind)
        assertTrue(r.text, r.text.contains("степпер"))
    }

    @Test
    fun restDayAndDoneWorkoutGiveNoReminder() {
        assertNull(Reminders.today(DayPlan.REST, DayOfWeek.SATURDAY, nothingDone, null, Random(1)))
        assertNull(Reminders.today(DayPlan.GYM, DayOfWeek.MONDAY, nothingDone.copy(gymDone = true), null, Random(1)))
        assertNull(Reminders.today(DayPlan.RUN, DayOfWeek.SUNDAY, nothingDone.copy(runDone = true), null, Random(1)))
        assertNull(Reminders.today(DayPlan.RUN_OR_STEPPER, DayOfWeek.THURSDAY, nothingDone.copy(stepperDone = true), null, Random(1)))
        assertNull(Reminders.today(DayPlan.RUN_OR_STEPPER, DayOfWeek.THURSDAY, nothingDone.copy(runDone = true), null, Random(1)))
        // Бег в день зала не отменяет зал.
        assertTrue(Reminders.today(DayPlan.GYM, DayOfWeek.MONDAY, nothingDone.copy(runDone = true), null, Random(1)) != null)
    }

    @Test
    fun textNeverRepeatsTwiceInARow() {
        var last: Int? = null
        repeat(200) { seed ->
            val r = Reminders.today(DayPlan.GYM, DayOfWeek.MONDAY, nothingDone, last, Random(seed))!!
            if (last != null) assertNotEquals(last, r.index)
            last = r.index
        }
    }

    @Test
    fun withoutProgramOrRunTheTextStillReads() {
        val bare = TodayFacts(false, false, false, gymProgram = null, nextRun = null)
        val gym = Reminders.today(DayPlan.GYM, DayOfWeek.MONDAY, bare, null, Random(5))!!
        assertTrue(gym.text, !gym.text.contains("«»") && !gym.text.contains("null"))
        val run = Reminders.today(DayPlan.RUN, DayOfWeek.TUESDAY, bare, null, Random(5))!!
        assertTrue(run.text, !run.text.contains("null"))
    }

    @Test
    fun nextTriggerIsTodayIfTimeNotPassedAndSkipsRestDays() {
        val s = ReminderSettings(enabled = true)
        // Пятница 12:00 — сегодня в 16:30.
        val fri = ZonedDateTime.of(2026, 10, 23, 12, 0, 0, 0, zone)
        assertEquals(ZonedDateTime.of(2026, 10, 23, 16, 30, 0, 0, zone), Reminders.nextTrigger(fri, s))
        // Пятница 16:30 ровно — уже прошло: суббота отдых → воскресенье.
        val friLate = ZonedDateTime.of(2026, 10, 23, 16, 30, 0, 0, zone)
        assertEquals(ZonedDateTime.of(2026, 10, 25, 16, 30, 0, 0, zone), Reminders.nextTrigger(friLate, s))
        // Выключено или вся неделя — отдых: не будить.
        assertNull(Reminders.nextTrigger(fri, s.copy(enabled = false)))
        assertNull(Reminders.nextTrigger(fri, s.copy(days = DayOfWeek.entries.associateWith { DayPlan.REST })))
        // Своё время.
        assertEquals(ZonedDateTime.of(2026, 10, 23, 17, 5, 0, 0, zone), Reminders.nextTrigger(fri, s.copy(hour = 17, minute = 5)))
    }

    @Test
    fun stepperDayRemindsUntilBlockDone() {
        val r = Reminders.today(DayPlan.STEPPER, DayOfWeek.MONDAY, nothingDone, null, Random(1))!!
        assertEquals(ReminderKind.STEPPER, r.kind)
        assertEquals("Сегодня степпер", r.title)
        assertTrue(r.text.contains("степпер", ignoreCase = true))
        assertNull(Reminders.today(DayPlan.STEPPER, DayOfWeek.MONDAY, nothingDone.copy(stepperDone = true), null, Random(1)))
        // Зал или бег в этот день степпер не закрывают.
        assertTrue(Reminders.today(DayPlan.STEPPER, DayOfWeek.MONDAY, nothingDone.copy(gymDone = true, runDone = true), null, Random(1)) != null)
        assertEquals(ReminderKind.STEPPER, Reminders.kindOf(DayPlan.STEPPER))
    }

    @Test
    fun weekFollowsChosenWorkouts() {
        fun days(run: Boolean, gym: Boolean, stepper: Boolean) =
            ReminderSettings.daysFor(run, gym, stepper).let { d -> DayOfWeek.entries.map { d.getValue(it) } }
        val (g, r, s, e, x) = listOf(DayPlan.GYM, DayPlan.RUN, DayPlan.STEPPER, DayPlan.RUN_OR_STEPPER, DayPlan.REST)
        // Все три — её неделя, как раньше.
        assertEquals(ReminderSettings.DEFAULT_DAYS, ReminderSettings.daysFor(run = true, gym = true, stepper = true))
        assertEquals(listOf(x, r, x, r, x, x, r), days(run = true, gym = false, stepper = false))
        assertEquals(listOf(g, x, g, x, g, x, x), days(run = false, gym = true, stepper = false))
        assertEquals(listOf(s, x, s, x, s, x, x), days(run = false, gym = false, stepper = true))
        assertEquals(listOf(g, r, g, r, g, x, r), days(run = true, gym = true, stepper = false))
        assertEquals(listOf(s, r, x, e, s, x, r), days(run = true, gym = false, stepper = true))
        assertEquals(listOf(g, s, g, s, g, x, x), days(run = false, gym = true, stepper = true))
        // О невыбранной тренировке не напоминаем никогда.
        assertTrue(days(run = true, gym = false, stepper = false).none { it == g || it == s || it == e })
    }
}
