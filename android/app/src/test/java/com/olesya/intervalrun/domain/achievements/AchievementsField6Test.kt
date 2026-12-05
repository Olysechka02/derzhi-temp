package com.olesya.intervalrun.domain.achievements

import com.olesya.intervalrun.domain.reminder.DayPlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** Правки 6: новые достижения (фото, пульс подряд, степпер, два месяца в ритме, комплекс после бега). */
class AchievementsField6Test {
    private val zone = ZoneId.of("UTC")
    private val now = Instant.parse("2027-03-01T12:00:00Z")

    private fun at(date: String, hour: Int = 10): Instant = LocalDate.parse(date).atStartOfDay(zone).plusHours(hour.toLong()).toInstant()

    private fun input(
        runs: List<RunFact> = emptyList(),
        gym: List<GymFact> = emptyList(),
        steppers: List<StepperFact> = emptyList(),
        schedule: Map<DayOfWeek, DayPlan> = emptyMap(),
        postRunBlocks: Int = 0,
    ) = AchievementInput(runs, gym, steppers, schedule, zone, now, postRunBlocks)

    private fun state(i: AchievementInput, id: String) = Achievements.evaluate(i).single { it.id == id }

    @Test
    fun catalogHasSevenNewOnes() {
        val ids = Achievements.catalog.keys
        listOf("first_photo", "pulse_5", "pulse_20", "stepper_weeks", "stepper_10_blocks", "two_months", "post_run_10")
            .forEach { assertTrue("$it в каталоге", it in ids) }
        assertEquals(29, ids.size)
    }

    @Test
    fun firstPhotoIsTheFirstWorkoutWithAPhoto() {
        val runs = listOf(
            RunFact(at("2027-01-04"), RunKind.EASY, 5.0),
            RunFact(at("2027-01-06"), RunKind.EASY, 5.0, hasPhoto = true),
            RunFact(at("2027-01-08"), RunKind.EASY, 5.0, hasPhoto = true),
        )
        assertEquals(at("2027-01-06"), state(input(runs = runs), "first_photo").earnedAt)
        assertFalse(state(input(runs = runs.take(1)), "first_photo").earned)
    }

    @Test
    fun stepperPhotoCountsToo() {
        val st = listOf(StepperFact(at("2027-01-05"), 25.0, hasPhoto = true))
        assertTrue(state(input(steppers = st), "first_photo").earned)
    }

    @Test
    fun pulseStreakBreaksOnAWorkoutWithoutPulse() {
        // Пять с пульсом подряд — достижение; шестая без пульса серию рвёт, но заработанное остаётся.
        val days = listOf("2027-01-04", "2027-01-05", "2027-01-06", "2027-01-07", "2027-01-08")
        val runs = days.map { RunFact(at(it), RunKind.EASY, 5.0, avgPulse = 140) }
        assertEquals(at("2027-01-08"), state(input(runs = runs), "pulse_5").earnedAt)
        // Четыре и пропуск — серия начинается заново.
        val broken = runs.take(4) + RunFact(at("2027-01-09"), RunKind.EASY, 5.0) + runs.take(1).map { it.copy(start = at("2027-01-10")) }
        assertFalse(state(input(runs = broken), "pulse_5").earned)
        assertEquals(4.0, state(input(runs = broken), "pulse_5").current!!, 1e-9)
    }

    @Test
    fun pulseStreakSpansGymAndStepper() {
        val runs = listOf(RunFact(at("2027-01-04"), RunKind.EASY, 5.0, avgPulse = 140), RunFact(at("2027-01-05"), RunKind.EASY, 5.0, avgPulse = 140))
        val gym = listOf(GymFact(at("2027-01-06"), 100, avgPulse = 120), GymFact(at("2027-01-07"), 100, avgPulse = 120))
        val st = listOf(StepperFact(at("2027-01-08"), 25.0, avgPulse = 145))
        assertEquals(at("2027-01-08"), state(input(runs, gym, st), "pulse_5").earnedAt)
        assertFalse(state(input(runs, gym, st), "pulse_20").earned)
    }

    @Test
    fun stepperThreeWeeksInARow() {
        // Недели с пн 4, 11, 18 января 2027: блоки в среду каждой.
        val st = listOf("2027-01-06", "2027-01-13", "2027-01-20").map { StepperFact(at(it), 25.0) }
        assertEquals(at("2027-01-20"), state(input(steppers = st), "stepper_weeks").earnedAt)
        // Пропущена неделя — серия не набралась.
        val gap = listOf("2027-01-06", "2027-01-13", "2027-01-27").map { StepperFact(at(it), 25.0) }
        val s = state(input(steppers = gap), "stepper_weeks")
        assertFalse(s.earned)
        assertEquals(2.0, s.current!!, 1e-9)
    }

    @Test
    fun tenStepperBlocksIncludeBlocksInsideGymSessions() {
        val st = (0 until 10).map { StepperFact(at("2027-01-04").plusSeconds(it * 86_400L), 25.0, standalone = it % 2 == 0) }
        assertEquals(st[9].start, state(input(steppers = st), "stepper_10_blocks").earnedAt)
        assertFalse(state(input(steppers = st.take(9)), "stepper_10_blocks").earned)
    }

    @Test
    fun twoMonthsNeedsEightPerfectWeeksInARow() {
        // Расписание: только понедельник — зал. Восемь недель подряд по тренировке в понедельник.
        val schedule = mapOf(DayOfWeek.MONDAY to DayPlan.GYM)
        fun mondays(n: Int) = (0 until n).map { GymFact(at("2027-01-04").plusSeconds(it * 7 * 86_400L), 100) }
        val eight = mondays(8)
        assertEquals(eight.last().start, state(input(gym = eight, schedule = schedule), "two_months").earnedAt)
        val seven = mondays(7)
        val s7 = state(input(gym = seven, schedule = schedule), "two_months")
        assertFalse(s7.earned)
        assertEquals(7.0, s7.current!!, 1e-9)
    }

    @Test
    fun postRunBlocksAreEarnedAtTenAndDatedNow() {
        assertNull(state(input(postRunBlocks = 9), "post_run_10").earnedAt)
        val s = state(input(postRunBlocks = 10), "post_run_10")
        assertNotNull(s.earnedAt)
        assertEquals(now, s.earnedAt)
        assertEquals(9.0, state(input(postRunBlocks = 9), "post_run_10").current!!, 1e-9)
    }

    @Test
    fun newOnesHaveTiersAndProgressText() {
        assertEquals(Tier.GOLD, AchievementText.tier("pulse_20"))
        assertEquals(Tier.GOLD, AchievementText.tier("two_months"))
        assertEquals("3 из 8 недель", AchievementText.progress("two_months", 3.0, 8.0))
        assertEquals("2 из 3 недель", AchievementText.progress("stepper_weeks", 2.0, 3.0))
    }
}
