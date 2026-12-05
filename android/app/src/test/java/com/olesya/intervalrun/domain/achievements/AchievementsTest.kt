package com.olesya.intervalrun.domain.achievements

import com.olesya.intervalrun.domain.reminder.DayPlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Test

class AchievementsTest {
    private val msk = ZoneId.of("Europe/Moscow")
    private val mon = LocalDate.of(2026, 10, 5) // Monday

    private fun at(d: LocalDate, h: Int = 12, m: Int = 0, zone: ZoneId = msk): Instant =
        LocalDateTime.of(d, java.time.LocalTime.of(h, m)).atZone(zone).toInstant()

    private fun day(n: Long, h: Int = 12) = at(mon.plusDays(n), h)

    private val sched = mapOf(
        DayOfWeek.MONDAY to DayPlan.GYM,
        DayOfWeek.WEDNESDAY to DayPlan.RUN,
        DayOfWeek.FRIDAY to DayPlan.RUN_OR_STEPPER,
    )

    private fun input(
        runs: List<RunFact> = emptyList(),
        gym: List<GymFact> = emptyList(),
        st: List<StepperFact> = emptyList(),
        schedule: Map<DayOfWeek, DayPlan> = sched,
        zone: ZoneId = msk,
        now: Instant = day(60),
    ) = AchievementInput(runs, gym, st, schedule, zone, now)

    private fun ev(i: AchievementInput, id: String) = Achievements.evaluate(i).single { it.id == id }

    private fun r(
        start: Instant, km: Double = 5.0, kind: RunKind = RunKind.EASY, pace: Int? = null,
        pulse: Int? = null, knee: Int? = null, counted: Boolean = true, completed: Boolean = true,
        photo: Boolean = false, reps: Int = 0, meters: Int = 0, recover: Int = 400,
    ) = RunFact(start, kind, km, pace, pulse, knee, counted, completed, photo, reps, meters, recover)

    private fun g(
        start: Instant, pct: Int = 100, rec: Int = 0, ton: Double = 0.0, stretch: Boolean = false,
        photo: Boolean = false, knee: Int? = null, counted: Boolean = true,
    ) = GymFact(start, pct, rec, ton, stretch, photo, knee, counted)

    private fun s(
        start: Instant, min: Double = 20.0, fin: Boolean = false, knee: Int? = null,
        photo: Boolean = false, counted: Boolean = true, standalone: Boolean = true,
    ) = StepperFact(start, min, fin, knee, photo, counted, standalone)

    @Test fun returnsAll29() {
        val res = Achievements.evaluate(input())
        assertEquals(29, res.size)
        assertEquals(29, res.map { it.id }.toSet().size)
        assertTrue(res.none { it.earned })
        assertEquals(setOf(AchSection.REGULARITY, AchSection.RECORDS, AchSection.VOLUME, AchSection.STEPPER_BODY),
            res.map { it.section }.toSet())
    }

    // 1
    @Test fun firstStep() {
        assertFalse(ev(input(), "first_step").earned)
        val e = ev(input(gym = listOf(g(day(3)), g(day(1)))), "first_step")
        assertTrue(e.earned); assertEquals(day(1), e.earnedAt)
    }
    @Test fun firstStepIgnoresUncounted() {
        assertFalse(ev(input(runs = listOf(r(day(0), counted = false))), "first_step").earned)
        assertFalse(ev(input(gym = listOf(g(day(0), counted = false))), "first_step").earned)
        assertFalse(ev(input(st = listOf(s(day(0), counted = false))), "first_step").earned)
    }

    // 2
    private fun perfectWeek(offsetDays: Long): Triple<GymFact, RunFact, StepperFact> =
        Triple(g(day(offsetDays)), r(day(offsetDays + 2)), s(day(offsetDays + 4)))

    @Test fun weekPerfectEarnedAtLastClosingWorkout() {
        val (a, b, c) = perfectWeek(0)
        val res = ev(input(gym = listOf(a), runs = listOf(b), st = listOf(c)), "week_perfect")
        assertTrue(res.earned); assertEquals(day(4), res.earnedAt)
    }
    @Test fun weekPerfectNearMissOneMissing() {
        val (a, b, _) = perfectWeek(0)
        val res = ev(input(gym = listOf(a), runs = listOf(b), now = day(4)), "week_perfect")
        assertFalse(res.earned); assertEquals(2.0, res.current!!, 0.0); assertEquals(3.0, res.target!!, 0.0)
    }
    @Test fun weekPerfectWrongKindDoesNotClose() {
        // Wednesday needs a run: stepper does not close it; Monday needs gym: run does not.
        val res = ev(input(gym = listOf(g(day(0))), st = listOf(s(day(2)), s(day(4)))), "week_perfect")
        assertFalse(res.earned)
        val res2 = ev(input(runs = listOf(r(day(0)), r(day(2)), r(day(4)))), "week_perfect")
        assertFalse(res2.earned)
    }
    @Test fun weekPerfectRunOrStepperAcceptsRunToo() {
        val res = ev(input(gym = listOf(g(day(0))), runs = listOf(r(day(2)), r(day(4)))), "week_perfect")
        assertTrue(res.earned)
    }
    @Test fun weekPerfectNeedsWorkoutOnTheSameDay() {
        // Friday workout done on Saturday does not close Friday.
        val res = ev(input(gym = listOf(g(day(0))), runs = listOf(r(day(2))), st = listOf(s(day(5)))), "week_perfect")
        assertFalse(res.earned)
    }
    @Test fun weekPerfectUsesLocalDayNotUtc() {
        // Friday 01:00 Moscow = Thursday 22:00 UTC; must still count as Friday in MSK.
        val fri = at(mon.plusDays(4), 1)
        val res = ev(input(gym = listOf(g(day(0))), runs = listOf(r(day(2))), st = listOf(s(fri))), "week_perfect")
        assertTrue(res.earned)
        val utc = ev(input(gym = listOf(g(day(0))), runs = listOf(r(day(2))), st = listOf(s(fri)), zone = ZoneId.of("UTC")),
            "week_perfect")
        assertFalse(utc.earned)
    }
    @Test fun weekPerfectWeekBoundarySundayMondaySplit() {
        // Sunday workout belongs to the previous week; next Monday's gym does not help it.
        val prevMon = -7L
        val res = ev(input(gym = listOf(g(prevMon)), runs = listOf(r(day(-5))), st = listOf(s(day(-3)))), "week_perfect")
        assertTrue(res.earned) // sanity: previous week perfect (Mon/Wed/Fri)
        val noFri = ev(input(gym = listOf(g(day(-7))), runs = listOf(r(day(-5))), st = listOf(s(day(0)))), "week_perfect")
        assertFalse(noFri.earned) // Friday stepper actually on next Monday
    }
    private fun g(offset: Long) = g(day(offset))
    private fun r(offset: Long) = r(day(offset))
    private fun s(offset: Long) = s(day(offset))
    @Test fun weekPerfectEmptyScheduleNeverEarns() {
        val res = ev(input(gym = listOf(g(day(0))), schedule = emptyMap()), "week_perfect")
        assertFalse(res.earned)
        val rest = ev(input(gym = listOf(g(day(0))), schedule = mapOf(DayOfWeek.MONDAY to DayPlan.REST)), "week_perfect")
        assertFalse(rest.earned)
    }
    @Test fun weekPerfectEarliestWeekWins() {
        val a = perfectWeek(0); val b = perfectWeek(7)
        val res = ev(input(gym = listOf(b.first, a.first), runs = listOf(a.second, b.second), st = listOf(a.third, b.third)),
            "week_perfect")
        assertEquals(day(4), res.earnedAt)
    }

    // 3
    private fun perfectWeeks(vararg offsets: Long): AchievementInput {
        val ps = offsets.map { perfectWeek(it) }
        return input(gym = ps.map { it.first }, runs = ps.map { it.second }, st = ps.map { it.third })
    }
    @Test fun monthRhythmFourConsecutive() {
        val res = ev(perfectWeeks(0, 7, 14, 21), "month_rhythm")
        assertTrue(res.earned); assertEquals(day(25), res.earnedAt)
    }
    @Test fun monthRhythmGapBreaksStreak() {
        val res = ev(perfectWeeks(0, 7, 14, 28), "month_rhythm")
        assertFalse(res.earned); assertEquals(3.0, res.current!!, 0.0)
    }
    @Test fun monthRhythmThreeIsNear() {
        val res = ev(perfectWeeks(0, 7, 14), "month_rhythm")
        assertFalse(res.earned); assertEquals(3.0, res.current!!, 0.0); assertEquals(4.0, res.target!!, 0.0)
    }
    @Test fun monthRhythmAcrossMonthAndYearBoundary() {
        val m = LocalDate.of(2026, 12, 14) // Monday
        fun w(o: Long): Triple<GymFact, RunFact, StepperFact> = Triple(
            g(at(m.plusDays(o))), r(at(m.plusDays(o + 2))), s(at(m.plusDays(o + 4))))
        val ps = listOf(w(0), w(7), w(14), w(21))
        val res = ev(input(gym = ps.map { it.first }, runs = ps.map { it.second }, st = ps.map { it.third }, now = at(m.plusDays(60))),
            "month_rhythm")
        assertTrue(res.earned); assertEquals(at(m.plusDays(25)), res.earnedAt)
    }

    // 4
    @Test fun fiveOfSeven() {
        val gs = (0L..4L).map { g(day(it, 10 + it.toInt())) }
        val res = ev(input(gym = gs), "five_of_seven")
        assertTrue(res.earned); assertEquals(gs[4].start, res.earnedAt)
    }
    @Test fun fiveOfSevenNearMissSameDayDoesNotCount() {
        val gs = listOf(g(day(0, 8)), g(day(0, 18)), g(day(1)), g(day(2)), g(day(3)), g(day(3, 20)))
        val res = ev(input(gym = gs), "five_of_seven")
        assertFalse(res.earned); assertEquals(4.0, res.current!!, 0.0)
    }
    @Test fun fiveOfSevenAcrossMondayBoundaryDoesNotCount() {
        // Wed..Sun (5 days, same week) -> earned; Fri..Tue crosses weeks -> not.
        val crossing = listOf(4L, 5, 6, 7, 8).map { g(day(it)) }
        assertFalse(ev(input(gym = crossing), "five_of_seven").earned)
        val same = listOf(2L, 3, 4, 5, 6).map { g(day(it)) }
        assertTrue(ev(input(gym = same), "five_of_seven").earned)
    }
    @Test fun fiveOfSevenMixedTypesAndZone() {
        // Sunday 23:30 UTC-day-of-week Sunday, but in MSK it is Monday 02:30 of next week.
        val sunLateUtc = LocalDateTime.of(mon.plusDays(6), java.time.LocalTime.of(23, 30)).atZone(ZoneId.of("UTC")).toInstant()
        val inputs = input(gym = listOf(g(day(0)), g(day(1))), runs = listOf(r(day(2))), st = listOf(s(day(3)), s(sunLateUtc)))
        assertFalse(ev(inputs, "five_of_seven").earned) // in MSK 5th lands next week
        assertTrue(ev(inputs.copy(zone = ZoneId.of("UTC")), "five_of_seven").earned)
    }

    // 5
    @Test fun comeback() {
        val a = g(day(0)); val b = g(day(11)) // ровно 10 полных дней без тренировок между ними
        val res = ev(input(gym = listOf(a, b)), "comeback")
        assertTrue(res.earned); assertEquals(b.start, res.earnedAt)
    }
    @Test fun comebackNearMissNineEmptyDays() {
        assertFalse(ev(input(gym = listOf(g(day(0)), g(day(10)))), "comeback").earned)
    }
    @Test fun comebackCountsAnyTypeAsBreakers() {
        // run in between breaks the pause
        assertFalse(ev(input(gym = listOf(g(day(0)), g(day(12))), runs = listOf(r(day(6)))), "comeback").earned)
    }
    @Test fun comebackFirstWorkoutAloneIsNotComeback() {
        assertFalse(ev(input(gym = listOf(g(day(30)))), "comeback").earned)
    }
    @Test fun comebackUsesLocalDates() {
        // 23:30 UTC day0 and 00:30 UTC day9 + ... in MSK both shift by +3h: dates day0+1 and day10 => 9 days vs UTC 9 days? craft distinct
        val a = LocalDateTime.of(mon, java.time.LocalTime.of(22, 0)).atZone(ZoneId.of("UTC")).toInstant()   // MSK: mon+1 01:00
        val b = LocalDateTime.of(mon.plusDays(11), java.time.LocalTime.of(1, 0)).atZone(ZoneId.of("UTC")).toInstant() // MSK: mon+11 04:00
        assertFalse(ev(input(gym = listOf(g(a), g(b))), "comeback").earned) // в МСК между ними 9 пустых дней
        assertTrue(ev(input(gym = listOf(g(a), g(b)), zone = ZoneId.of("UTC")), "comeback").earned) // в UTC — 10
    }

    // 6
    @Test fun earlyBird() {
        val e = at(mon, 8, 59)
        val res = ev(input(runs = listOf(r(e))), "early_bird")
        assertTrue(res.earned); assertEquals(e, res.earnedAt)
    }
    @Test fun earlyBirdNineSharpIsNotEarly() {
        assertFalse(ev(input(runs = listOf(r(at(mon, 9, 0)))), "early_bird").earned)
    }
    @Test fun earlyBirdZoneAndAnyType() {
        val utc0600 = at(mon, 6, 0, ZoneId.of("UTC")) // 09:00 MSK
        assertFalse(ev(input(st = listOf(s(utc0600))), "early_bird").earned)
        assertTrue(ev(input(st = listOf(s(utc0600)), zone = ZoneId.of("UTC")), "early_bird").earned)
        assertTrue(ev(input(gym = listOf(g(at(mon, 5, 30)))), "early_bird").earned)
    }

    // 7
    @Test fun newWeight() {
        val res = ev(input(gym = listOf(g(day(0), rec = 0), g(day(2), rec = 1), g(day(4), rec = 5))), "new_weight")
        assertTrue(res.earned); assertEquals(day(2), res.earnedAt)
        assertFalse(ev(input(gym = listOf(g(day(0), rec = 0))), "new_weight").earned)
    }

    // 8
    @Test fun hatTrick() {
        val res = ev(input(gym = listOf(g(day(0), rec = 2), g(day(2), rec = 3))), "hat_trick")
        assertTrue(res.earned); assertEquals(day(2), res.earnedAt)
        assertFalse(ev(input(gym = listOf(g(day(0), rec = 2), g(day(2), rec = 2))), "hat_trick").earned) // not cumulative
    }

    // 9
    private fun iv(o: Long, pace: Int?, counted: Boolean = true) = r(day(o), kind = RunKind.INTERVAL, pace = pace, counted = counted)
    @Test fun fasterThreeInARow() {
        val runs = listOf(iv(0, 330), iv(2, 320), iv(4, 310), iv(7, 300))
        val res = ev(input(runs = runs), "faster")
        assertTrue(res.earned); assertEquals(day(7), res.earnedAt)
    }
    @Test fun fasterNearMissEqualBreaks() {
        val runs = listOf(iv(0, 330), iv(2, 320), iv(4, 320), iv(7, 300))
        val res = ev(input(runs = runs), "faster")
        assertFalse(res.earned); assertEquals(1.0, res.current!!, 0.0)
    }
    @Test fun fasterTwoImprovementsIsNear() {
        val res = ev(input(runs = listOf(iv(0, 330), iv(2, 320), iv(4, 310))), "faster")
        assertFalse(res.earned); assertEquals(2.0, res.current!!, 0.0)
    }
    @Test fun fasterSkipsUncountedNullAndNonInterval() {
        val runs = listOf(
            iv(0, 330), iv(1, 200, counted = false), iv(2, 320), r(day(3), kind = RunKind.EASY, pace = 100),
            iv(4, null), iv(5, 310), iv(7, 300),
        )
        val res = ev(input(runs = runs), "faster")
        assertTrue(res.earned); assertEquals(day(7), res.earnedAt)
    }
    @Test fun fasterOrderedByTimeNotInput() {
        val runs = listOf(iv(7, 300), iv(0, 330), iv(4, 310), iv(2, 320))
        assertTrue(ev(input(runs = runs), "faster").earned)
    }

    // 10
    @Test fun tenKm() {
        val a = r(day(0), km = 10.0, pulse = 150)
        val res = ev(input(runs = listOf(r(day(-2), km = 9.9, pulse = 140), a)), "ten_km")
        assertTrue(res.earned); assertEquals(a.start, res.earnedAt)
    }
    @Test fun tenKmNearMisses() {
        assertFalse(ev(input(runs = listOf(r(day(0), km = 10.0, pulse = 151))), "ten_km").earned)
        assertFalse(ev(input(runs = listOf(r(day(0), km = 9.99, pulse = 140))), "ten_km").earned)
        assertFalse(ev(input(runs = listOf(r(day(0), km = 12.0, pulse = null))), "ten_km").earned)
        assertFalse(ev(input(runs = listOf(r(day(0), km = 12.0, pulse = 140, kind = RunKind.INTERVAL))), "ten_km").earned)
        assertFalse(ev(input(runs = listOf(r(day(0), km = 12.0, pulse = 140, counted = false))), "ten_km").earned)
    }

    // 11
    @Test fun intervalGirl() {
        val a = r(day(1), kind = RunKind.INTERVAL, reps = 8, meters = 400)
        val res = ev(input(runs = listOf(r(day(0), kind = RunKind.INTERVAL, reps = 8, meters = 400, completed = false), a)), "interval_girl")
        assertTrue(res.earned); assertEquals(a.start, res.earnedAt)
    }
    @Test fun intervalGirlNearMisses() {
        assertFalse(ev(input(runs = listOf(r(day(0), kind = RunKind.INTERVAL, reps = 7, meters = 400))), "interval_girl").earned)
        assertFalse(ev(input(runs = listOf(r(day(0), kind = RunKind.INTERVAL, reps = 8, meters = 300))), "interval_girl").earned)
        assertFalse(ev(input(runs = listOf(r(day(0), kind = RunKind.EASY, reps = 8, meters = 400))), "interval_girl").earned)
        assertFalse(ev(input(runs = listOf(r(day(0), kind = RunKind.INTERVAL, reps = 8, meters = 400, completed = false))), "interval_girl").earned)
        // 8 × 400/200 — отдых короче, это не «8 × 400/400».
        assertFalse(ev(input(runs = listOf(r(day(0), kind = RunKind.INTERVAL, reps = 8, meters = 400, recover = 200))), "interval_girl").earned)
    }

    // 12
    @Test fun fullWorkoutFive() {
        val gs = listOf(0L, 2, 4, 7, 9).map { g(day(it), pct = 100) }
        val res = ev(input(gym = gs), "full_workout")
        assertTrue(res.earned); assertEquals(day(9), res.earnedAt)
    }
    @Test fun fullWorkoutNearMiss() {
        val gs = listOf(g(day(0)), g(day(1)), g(day(2)), g(day(3), pct = 99), g(day(4)))
        val res = ev(input(gym = gs), "full_workout")
        assertFalse(res.earned); assertEquals(4.0, res.current!!, 0.0)
    }

    // 13
    @Test fun km50Month() {
        val rs = listOf(r(day(0), km = 20.0), r(day(10), km = 20.0), r(day(20), km = 10.0))
        val res = ev(input(runs = rs), "km_month")
        assertTrue(res.earned); assertEquals(day(20), res.earnedAt) // Oct 25
    }
    @Test fun km50MonthCalendarBoundary() {
        // 30 km on Oct 30 + 25 km on Nov 2: not in one calendar month
        val rs = listOf(r(at(LocalDate.of(2026, 10, 30)), km = 30.0), r(at(LocalDate.of(2026, 11, 2)), km = 25.0))
        val res = ev(input(runs = rs), "km_month")
        assertFalse(res.earned); assertEquals(30.0, res.current!!, 0.0)
    }
    @Test fun km50MonthZoneBoundary() {
        // Oct 31 22:00 UTC is Nov 1 01:00 in MSK: second run lands in November there.
        val a = at(LocalDate.of(2026, 10, 20), 12, 0)
        val b = LocalDateTime.of(2026, 10, 31, 22, 0).atZone(ZoneId.of("UTC")).toInstant()
        val rs = listOf(r(a, km = 30.0), r(b, km = 20.0))
        assertFalse(ev(input(runs = rs), "km_month").earned)
        assertTrue(ev(input(runs = rs, zone = ZoneId.of("UTC")), "km_month").earned)
    }
    @Test fun km50MonthExactAndOnlyRuns() {
        assertTrue(ev(input(runs = listOf(r(day(0), km = 50.0))), "km_month").earned)
        assertFalse(ev(input(runs = listOf(r(day(0), km = 49.9))), "km_month").earned)
        assertFalse(ev(input(runs = listOf(r(day(0), km = 60.0, counted = false))), "km_month").earned)
    }

    // 14
    @Test fun halfMarathonWeek() {
        val rs = listOf(r(day(0), km = 8.0), r(day(2), km = 8.0), r(day(6), km = 5.1))
        val res = ev(input(runs = rs), "half_marathon")
        assertTrue(res.earned); assertEquals(day(6), res.earnedAt)
    }
    @Test fun halfMarathonNearMissAndMondayBoundary() {
        assertFalse(ev(input(runs = listOf(r(day(0), km = 21.0))), "half_marathon").earned)
        // 10 km Sunday + 11.1 km next Monday => two different weeks
        assertFalse(ev(input(runs = listOf(r(day(6), km = 10.0), r(day(7), km = 11.1))), "half_marathon").earned)
        assertTrue(ev(input(runs = listOf(r(day(7), km = 10.0), r(day(13), km = 11.1))), "half_marathon").earned)
    }

    // 15
    @Test fun hundredTons() {
        val gs = listOf(g(day(0), ton = 60_000.0), g(day(2), ton = 39_999.0), g(day(4), ton = 1.0), g(day(6), ton = 5.0))
        val res = ev(input(gym = gs), "hundred_tons")
        assertTrue(res.earned); assertEquals(day(4), res.earnedAt)
    }
    @Test fun hundredTonsNearMiss() {
        val res = ev(input(gym = listOf(g(day(0), ton = 99_999.0))), "hundred_tons")
        assertFalse(res.earned); assertEquals(99_999.0, res.current!!, 0.0)
        assertFalse(ev(input(gym = listOf(g(day(0), ton = 150_000.0, counted = false))), "hundred_tons").earned)
    }

    // 16
    @Test fun stepper10h() {
        val ss = (0L until 30L).map { s(day(it), min = 20.0) }
        val res = ev(input(st = ss), "stepper_10h")
        assertTrue(res.earned); assertEquals(day(29), res.earnedAt)
    }
    @Test fun stepper10hNearMiss() {
        val res = ev(input(st = listOf(s(day(0), min = 599.9))), "stepper_10h")
        assertFalse(res.earned); assertEquals(599.9, res.current!!, 1e-9)
    }

    // 17
    @Test fun fiftyWorkoutsAllTypes() {
        val gs = (0L until 20L).map { g(day(it)) }
        val rs = (20L until 40L).map { r(day(it)) }
        val ss = (40L until 50L).map { s(day(it)) }
        val res = ev(input(gym = gs, runs = rs, st = ss), "fifty_workouts")
        assertTrue(res.earned); assertEquals(day(49), res.earnedAt)
    }
    @Test fun fiftyWorkoutsNearMissUncountedIgnored() {
        val gs = (0L until 49L).map { g(day(it)) } + g(day(60), counted = false)
        val res = ev(input(gym = gs), "fifty_workouts")
        assertFalse(res.earned); assertEquals(49.0, res.current!!, 0.0)
    }

    // 18
    @Test fun stepperPlan() {
        val res = ev(input(st = listOf(s(day(0)), s(day(3), fin = true), s(day(5), fin = true))), "stepper_plan")
        assertTrue(res.earned); assertEquals(day(3), res.earnedAt)
        assertFalse(ev(input(st = listOf(s(day(0)))), "stepper_plan").earned)
        assertFalse(ev(input(st = listOf(s(day(0), fin = true, counted = false))), "stepper_plan").earned)
    }

    // 19
    private fun easy(o: Long, pulse: Int?) = r(day(o), kind = RunKind.EASY, pulse = pulse)
    @Test fun evenPulse() {
        val rs = (0L until 5L).map { easy(it, 150) }
        val res = ev(input(runs = rs), "even_pulse")
        assertTrue(res.earned); assertEquals(day(4), res.earnedAt)
    }
    @Test fun evenPulseBrokenByHighOrMissingPulse() {
        val hi = listOf(easy(0, 140), easy(1, 140), easy(2, 151), easy(3, 140), easy(4, 140))
        assertFalse(ev(input(runs = hi), "even_pulse").earned)
        val nul = listOf(easy(0, 140), easy(1, 140), easy(2, null), easy(3, 140), easy(4, 140))
        assertFalse(ev(input(runs = nul), "even_pulse").earned)
        assertEquals(2.0, ev(input(runs = hi), "even_pulse").current!!, 0.0)
    }
    @Test fun evenPulseIgnoresIntervalsAndBreaksOnlyOnEasy() {
        val rs = listOf(easy(0, 140), easy(1, 140), r(day(2), kind = RunKind.INTERVAL, pulse = 180),
            easy(3, 140), easy(4, 140), easy(5, 140))
        val res = ev(input(runs = rs), "even_pulse")
        assertTrue(res.earned); assertEquals(day(5), res.earnedAt)
    }

    // 20
    private fun kneeGym(o: Long, k: Int?) = g(day(o), knee = k)
    @Test fun noPain() {
        val gs = listOf(0L, 5, 10, 15, 20, 29).map { kneeGym(it, 2) }
        val res = ev(input(gym = gs), "no_pain")
        assertTrue(res.earned); assertEquals(day(29), res.earnedAt) // span 30 days inclusive
    }
    @Test fun noPainNearMissSpan29() {
        val gs = listOf(0L, 5, 10, 15, 20, 28).map { kneeGym(it, 0) }
        val res = ev(input(gym = gs), "no_pain")
        assertFalse(res.earned); assertEquals(29.0, res.current!!, 0.0)
    }
    @Test fun noPainNeedsSixWorkouts() {
        val gs = listOf(0L, 10, 20, 29, 40).map { kneeGym(it, 1) }
        assertFalse(ev(input(gym = gs), "no_pain").earned)
        val six = listOf(0L, 10, 20, 29, 40, 41).map { kneeGym(it, 1) }
        assertTrue(ev(input(gym = six), "no_pain").earned)
    }
    @Test fun noPainBadKneeResetsAndThreeIsBad() {
        val gs = listOf(kneeGym(0, 1), kneeGym(5, 1), kneeGym(10, 3), kneeGym(15, 1), kneeGym(20, 1),
            kneeGym(25, 1), kneeGym(30, 1), kneeGym(35, 1), kneeGym(39, 1))
        // after the 3 at day 10 the window starts at day 15; day 39 is the 25th day -> not yet
        assertFalse(ev(input(gym = gs), "no_pain").earned)
        val more = gs + kneeGym(44, 1)
        val res = ev(input(gym = more), "no_pain")
        assertTrue(res.earned); assertEquals(day(44), res.earnedAt)
    }
    @Test fun noPainMixedTypesAndNullKneeNeutral() {
        val rs = listOf(r(day(0), knee = 0), r(day(8), knee = 1))
        val ss = listOf(s(day(12), knee = 2), s(day(16), knee = null))
        val gs = listOf(g(day(20), knee = 1), g(day(25), knee = 0), g(day(29), knee = 2))
        val res = ev(input(runs = rs, st = ss, gym = gs), "no_pain")
        assertTrue(res.earned); assertEquals(day(29), res.earnedAt)
    }

    // 21
    @Test fun stretchMaster() {
        val gs = (0L until 10L).map { g(day(it), stretch = true) }
        val res = ev(input(gym = gs), "stretch_master")
        assertTrue(res.earned); assertEquals(day(9), res.earnedAt)
    }
    @Test fun stretchMasterBrokenStreak() {
        val gs = (0L until 11L).map { g(day(it), stretch = it != 4L) }
        val res = ev(input(gym = gs), "stretch_master")
        assertFalse(res.earned); assertEquals(6.0, res.current!!, 0.0)
    }

    // 22
    @Test fun photoReport() {
        val ws = listOf(g(day(0), photo = true), g(day(1)), r(day(2), photo = true), s(day(3), photo = true)) +
            (4L..10L).map { r(day(it), photo = true) }
        val res = ev(input(gym = ws.filterIsInstance<GymFact>(), runs = ws.filterIsInstance<RunFact>(),
            st = ws.filterIsInstance<StepperFact>()), "photo_report")
        assertTrue(res.earned); assertEquals(day(10), res.earnedAt)
    }
    @Test fun photoReportNearMiss() {
        val rs = (0L until 9L).map { r(day(it), photo = true) } + r(day(9))
        val res = ev(input(runs = rs), "photo_report")
        assertFalse(res.earned); assertEquals(9.0, res.current!!, 0.0)
    }

    // generic
    @Test fun idempotentAndOrderIndependent() {
        val gs = (0L until 12L).map { g(day(it), rec = 3, stretch = true, ton = 9000.0) }
        val a = Achievements.evaluate(input(gym = gs))
        val b = Achievements.evaluate(input(gym = gs.reversed()))
        assertEquals(a, b)
        assertEquals(a, Achievements.evaluate(input(gym = gs)))
    }
    @Test fun earnedAtNeverMovesWhenLaterDataAdded() {
        val gs = (0L until 10L).map { g(day(it), stretch = true) }
        val before = ev(input(gym = gs), "stretch_master").earnedAt
        val after = ev(input(gym = gs + g(day(11), stretch = false) + g(day(12), stretch = true)), "stretch_master").earnedAt
        assertEquals(before, after)
        assertNull(ev(input(), "stretch_master").earnedAt)
    }

    // Степпер внутри тренировки зала: минуты и план считаются, отдельной тренировкой он не является.
    @Test fun embeddedStepperCountsMinutesNotWorkouts() {
        val ss = (0L until 30L).map { s(day(it), min = 20.0, standalone = false) }
        val gs = (0L until 30L).map { g(day(it)) }
        assertTrue(ev(input(gym = gs, st = ss), "stepper_10h").earned)
        assertEquals(30.0, ev(input(gym = gs, st = ss), "fifty_workouts").current!!, 0.0)
        assertFalse(ev(input(st = listOf(s(day(0), standalone = false))), "first_step").earned)
    }
    @Test fun embeddedStepperPlanFinishedCounts() {
        assertTrue(ev(input(gym = listOf(g(day(3))), st = listOf(s(day(3), fin = true, standalone = false))), "stepper_plan").earned)
    }
    @Test fun embeddedStepperClosesRunOrStepperDay() {
        // Пятница «Бег или степпер»: зал со степпером — тоже кардио.
        val res = ev(input(gym = listOf(g(day(0)), g(day(4))), runs = listOf(r(day(2))), st = listOf(s(day(4), standalone = false))),
            "week_perfect")
        assertTrue(res.earned)
        val noStepper = ev(input(gym = listOf(g(day(0)), g(day(4))), runs = listOf(r(day(2)))), "week_perfect")
        assertFalse(noStepper.earned)
    }
    @Test fun usesReminderDefaultSchedule() {
        val d = com.olesya.intervalrun.domain.reminder.ReminderSettings.DEFAULT_DAYS
        // Пн/Ср/Пт зал, Вт и Вс бег, Чт бег или степпер, Сб отдых.
        val week = listOf(g(day(0)), g(day(2)), g(day(4))) to listOf(r(day(1)), r(day(6)))
        val res = ev(input(gym = week.first, runs = week.second, st = listOf(s(day(3))), schedule = d), "week_perfect")
        assertTrue(res.earned); assertEquals(day(6), res.earnedAt)
    }
}
