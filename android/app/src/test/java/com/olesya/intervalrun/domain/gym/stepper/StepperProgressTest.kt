package com.olesya.intervalrun.domain.gym.stepper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StepperProgressTest {
    private val s0 = StepperProgress()
    private fun ok(s: StepperProgress) = next(s, Feel.NORMAL, 140)
    private fun bad(s: StepperProgress) = next(s, Feel.HARD, 160)
    private fun lv(s: StepperProgress) = Triple(s.steadyLevel, s.peakLevel, s.intervals)

    @Test fun weekDurations() {
        assertEquals(25 * 60, StepperPlan.forWeek(0).totalSeconds)
        assertEquals(27 * 60, StepperPlan.forWeek(1).totalSeconds)
        assertEquals(26 * 60, StepperPlan.forWeek(2).totalSeconds)
        assertEquals(31 * 60, StepperPlan.forWeek(3).totalSeconds)
    }

    @Test fun weekShapes() {
        val w2 = StepperPlan.forWeek(1).segments
        assertEquals(StepperSegment(4, 240, SegmentKind.WARMUP), w2.first())
        assertEquals(13, w2.size)
        assertEquals(StepperSegment(8, 60, SegmentKind.PEAK), w2[2])
        assertEquals(StepperSegment(6, 120, SegmentKind.STEADY), w2[3])
        val w3 = StepperPlan.forWeek(2).segments
        assertEquals(StepperSegment(4, 240, SegmentKind.WARMUP), w3[0])
        assertEquals(StepperSegment(8, 60, SegmentKind.PEAK), w3[2])
        assertEquals(StepperSegment(6, 90, SegmentKind.STEADY), w3[3])
        assertEquals(StepperSegment(5, 240, SegmentKind.WARMUP), StepperPlan.forWeek(3).segments[0])
    }

    @Test fun planForMatchesWeeks() {
        assertEquals(StepperPlan.forWeek(0), planFor(s0))
        assertEquals(StepperPlan.forWeek(3), planFor(s0.copy(weekIndex = 3)))
        assertEquals(StepperPlan.forWeek(3), StepperPlan.postCycle(7, 9, 8))
    }

    @Test fun twoSuccessesAdvance() {
        val a = ok(s0)
        assertEquals(s0.copy(successStreak = 1), a)
        assertEquals(s0.copy(weekIndex = 1), ok(a))
    }

    @Test fun successBoundaryPulse150() {
        assertEquals(1, next(s0, Feel.EASY, 150).successStreak)
    }

    /** Правки 6: блок без пульса — мимо серий (раньше обнулял серию удачных). */
    @Test fun unknownPulseIsNotSuccessAndKeepsStreak() {
        val r = next(s0.copy(successStreak = 1), Feel.NORMAL, null)
        assertEquals(1, r.successStreak)
        assertEquals(0, r.weekIndex)
    }

    @Test fun pulse151to155IsNeutral() {
        val st = s0.copy(successStreak = 1, failStreak = 1)
        assertEquals(s0, next(st, Feel.NORMAL, 155))
        assertEquals(s0, next(st, Feel.EASY, 151))
    }

    @Test fun hardWithLowPulseIsFail() {
        assertEquals(s0.copy(failStreak = 1), next(s0, Feel.HARD, 120))
    }

    @Test fun pulseOver155IsFail() {
        assertEquals(s0.copy(failStreak = 1), next(s0, Feel.NORMAL, 156))
    }

    @Test fun successResetsFailStreak() {
        assertEquals(s0.copy(successStreak = 1, failStreak = 0), ok(s0.copy(failStreak = 1)))
    }

    @Test fun failResetsSuccessStreak() {
        assertEquals(s0.copy(successStreak = 0, failStreak = 1), bad(s0.copy(successStreak = 1)))
    }

    @Test fun twoFailsStepBackOneWeek() {
        assertEquals(s0.copy(weekIndex = 1), bad(bad(s0.copy(weekIndex = 2))))
    }

    @Test fun stepBackFloorsAtWeek1() {
        assertEquals(s0, bad(bad(s0)))
    }

    @Test fun neutralBetweenFailsBreaksFailStreak() {
        // «при двух таких подряд» — a neutral block in between means the fails are not consecutive
        val st = s0.copy(weekIndex = 2)
        val neutral = next(bad(st), Feel.NORMAL, 153)
        assertEquals(0, neutral.failStreak)
        assertEquals(st.copy(failStreak = 1), bad(neutral))
    }

    @Test fun unknownPulseKeepsFailStreak() {
        val st = s0.copy(weekIndex = 2, failStreak = 1)
        assertEquals(st, next(st, Feel.NORMAL, null))
    }

    /** Правки 6: блок без пульса неудачей не бывает, даже «Тяжело». */
    @Test fun unknownPulseButHardIsNeutral() {
        assertEquals(s0, next(s0, Feel.HARD, null))
    }

    @Test fun enteringPostCycleBumpsSteadyFirst() {
        val r = ok(s0.copy(weekIndex = 3, successStreak = 1))
        assertEquals(
            StepperProgress(weekIndex = 4, postCycleStep = 1, steadyLevel = 8, peakLevel = 9, intervals = 8),
            r,
        )
    }

    @Test fun postCycleRotation() {
        var st = StepperProgress(weekIndex = 3)
        fun adv() { st = ok(ok(st)) }
        adv(); assertEquals(Triple(8, 9, 8), lv(st))
        adv(); assertEquals(Triple(8, 10, 8), lv(st))
        adv(); assertEquals(Triple(8, 10, 9), lv(st))
        adv(); assertEquals(Triple(9, 10, 9), lv(st))
        assertEquals((15 + 2 * 9) * 60, planFor(st).totalSeconds)
    }

    @Test fun cappedOptionsAreSkipped() {
        val st = StepperProgress(weekIndex = 4, postCycleStep = 0, steadyLevel = 10, peakLevel = 12, intervals = 9)
        val r = ok(ok(st))
        assertEquals(Triple(10, 12, 10), lv(r))
        assertEquals(StepperPlan.MAX_SECONDS, planFor(r).totalSeconds)
    }

    @Test fun everythingCappedStaysPut() {
        val st = StepperProgress(weekIndex = 4, steadyLevel = 10, peakLevel = 12, intervals = 10)
        assertEquals(st, ok(ok(st)))
    }

    @Test fun thirtyFiveMinuteCap() {
        assertEquals(35 * 60, StepperPlan.postCycle(10, 12, 10).totalSeconds)
        assertTrue(StepperPlan.postCycle(7, 9, 11).totalSeconds > StepperPlan.MAX_SECONDS)
    }

    @Test fun postCycleStepBackUndoesLastIncrement() {
        // last advance bumped peak (pointer now at 2 = intervals) → step back lowers peak, next advance retries peak
        val st = StepperProgress(weekIndex = 4, postCycleStep = 2, steadyLevel = 9, peakLevel = 10, intervals = 8)
        val back = bad(bad(st))
        assertEquals(StepperProgress(weekIndex = 4, postCycleStep = 1, steadyLevel = 9, peakLevel = 9, intervals = 8), back)
        assertEquals(Triple(9, 10, 8), lv(ok(ok(back))))
    }

    @Test fun postCycleStepBackSkipsOptionsAtBase() {
        // pointer says «intervals next», so the last bump was peak — but peak is at base: undo steady instead
        val st = StepperProgress(weekIndex = 4, postCycleStep = 2, steadyLevel = 8, peakLevel = 9, intervals = 8)
        // откат последней прибавки = неделя 4 (правки 6)
        assertEquals(StepperProgress(weekIndex = 3), bad(bad(st)))
    }

    @Test fun postCycleAtBaseStepsBackToWeek4() {
        val st = StepperProgress(weekIndex = 4, postCycleStep = 1)
        assertEquals(StepperProgress(weekIndex = 3), bad(bad(st)))
    }

    @Test fun skippedStepperKeepsState() {
        // skip = no next() call; state is an immutable value, so planFor is unchanged
        val st = s0.copy(weekIndex = 2, successStreak = 1)
        assertEquals(StepperPlan.forWeek(2), planFor(st))
    }
}
