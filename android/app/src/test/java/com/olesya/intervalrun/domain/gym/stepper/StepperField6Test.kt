package com.olesya.intervalrun.domain.gym.stepper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Правки 6: неделя 5 возвращается, блок без пульса нейтрален, своя программа, пересчёт по записям. */
class StepperField6Test {
    private fun ok(s: StepperProgress) = next(s, Feel.NORMAL, 148)
    private fun bad(s: StepperProgress) = next(s, Feel.HARD, 160)
    private fun noPulse(s: StepperProgress) = next(s, Feel.NORMAL, null)
    private val week5 = setWeek(5)

    @Test fun week5IsTheFirstPostCycleStep() {
        assertEquals(StepperProgress(weekIndex = 4, postCycleStep = 1, steadyLevel = 8), week5)
        assertEquals(5, weekNumber(week5))
        assertEquals("неделя 5", StepperText.stage(week5))
        assertEquals(4, weekNumber(setWeek(4)))
        assertEquals(MAX_WEEK, weekNumber(setWeek(99)))
        assertEquals(StepperPlan.MAX_SECONDS, planFor(setWeek(MAX_WEEK)).totalSeconds)
        for (w in 1..MAX_WEEK) assertEquals(w, weekNumber(setWeek(w)))
    }

    /** Её случай: была неделя 5, шаг назад на 4-ю, два удачных блока — снова неделя 5. */
    @Test fun week5BackTo4ThenTwoSuccessesIsWeek5Again() {
        val back = bad(bad(week5))
        assertEquals(4, weekNumber(back))
        assertEquals("неделя 4", StepperText.stage(back))
        assertEquals(planFor(setWeek(4)), planFor(back))
        assertEquals(week5, ok(ok(back)))
    }

    /** Корень: блок без пульса между двумя удачными обнулял серию — неделя 5 не возвращалась никогда. */
    @Test fun blockWithoutPulseDoesNotBreakTheSuccessStreak() {
        val back = bad(bad(week5))
        assertEquals(week5, ok(noPulse(ok(back))))
        // Незасчитанный (короткий) блок — тоже мимо серии.
        assertEquals(week5, ok(next(ok(back), Feel.NORMAL, 140, complete = false)))
    }

    /** Корень: стрелка «‹» ставила неделю 4, а «›» с 4-й была выключена — вручную на 5-ю не вернуться. */
    @Test fun weekArrowsGoBackAndForthAcrossWeek4() {
        assertEquals(4, StepperText.prevWeek(week5))
        assertEquals(5, StepperText.nextWeek(setWeek(4)))
        assertEquals(6, StepperText.nextWeek(week5))
        assertNull(StepperText.nextWeek(setWeek(MAX_WEEK)))
        assertNull(StepperText.prevWeek(setWeek(1)))
        assertEquals(week5, setWeek(StepperText.nextWeek(setWeek(StepperText.prevWeek(week5)!!))!!))
    }

    @Test fun blockWithoutPulseIsNeverAFail() {
        assertEquals(Outcome.NEUTRAL, classify(Feel.HARD, null))
        assertEquals(Outcome.NEUTRAL, classify(Feel.NORMAL, null))
        val st = week5.copy(failStreak = 1)
        assertEquals(st, next(st, Feel.HARD, null))
    }

    @Test fun reasonOnTheCard() {
        val back = bad(bad(week5))
        assertEquals("Два удачных блока подряд (пульс до 150) — и неделя 5", StepperText.reason(back))
        assertEquals("Удачно 1 из 2 — ещё один, и неделя 5", StepperText.reason(ok(back)))
        assertEquals("Тяжело 1 из 2 — ещё раз, и шаг назад: неделя 4", StepperText.reason(bad(week5)))
        assertEquals("Дальше расти некуда — держим этот план", StepperText.reason(setWeek(MAX_WEEK)))
    }

    // ---- своя программа ----

    @Test fun manualFromAutoPlanRebuildsTheSamePlan() {
        for (w in 4..MAX_WEEK) {
            val plan = planFor(setWeek(w))
            assertEquals("week $w", plan, ManualStepper.from(plan).plan())
        }
    }

    @Test fun manualPlanShapeAndLiveTotal() {
        val m = ManualStepper(steadyLevel = 7, peakLevel = 9, peaks = 6, peakSec = 45, easySec = 75, totalSec = 26 * 60)
        val p = m.plan()
        assertEquals(26 * 60, p.totalSeconds)
        assertEquals(6, StepperText.peakCount(p))
        assertEquals(45, p.segments.first { it.kind == SegmentKind.PEAK }.seconds)
        assertEquals(SegmentKind.WARMUP, p.segments.first().kind)
        assertEquals(SegmentKind.COOLDOWN, p.segments.last().kind)
        // Не влезает — длительность сама растёт до минимума; больше 35 минут не бывает.
        val tight = m.copy(totalSec = 10 * 60).coerced()
        assertEquals(tight.minTotalSec, tight.totalSec)
        assertEquals(tight.totalSec, tight.plan().totalSeconds)
        val huge = ManualStepper(7, 9, peaks = 12, peakSec = 180, easySec = 180, totalSec = 60 * 60).coerced()
        assertTrue(huge.plan().totalSeconds <= StepperPlan.MAX_SECONDS)
        assertEquals(huge.totalSec, huge.plan().totalSeconds)
    }

    @Test fun manualPlanIsMarkedAndResets() {
        val m = ManualStepper.from(planFor(week5)).copy(peaks = 5).coerced()
        val st = withManual(week5.copy(successStreak = 1), m)
        assertEquals(m.plan(), planFor(st))
        assertEquals(0, st.successStreak)
        assertEquals("своя программа", StepperText.stage(st))
        val auto = resetToAuto(st.copy(successStreak = 1))
        assertEquals(week5, auto)
    }

    /** После своего блока: её значения — новая база; два удачных — шаг вперёд от них (ровный уровень, пик, число пиков по кругу). */
    @Test fun manualValuesBecomeTheBaseForProgression() {
        val m = ManualStepper(steadyLevel = 6, peakLevel = 8, peaks = 4, peakSec = 60, easySec = 90, totalSec = 24 * 60)
        var st = withManual(StepperProgress(), m)
        st = ok(ok(st))
        assertEquals(m.copy(steadyLevel = 7), st.manual)
        st = ok(ok(st))
        assertEquals(9, st.manual!!.peakLevel)
        st = ok(ok(st))
        assertEquals(5, st.manual!!.peaks)
        assertEquals(st.manual!!.totalSec, planFor(st).totalSeconds)
        // Два тяжёлых — последний шаг назад.
        st = bad(bad(st))
        assertEquals(4, st.manual!!.peaks)
        assertNotNull(StepperText.reason(st))
    }

    // ---- пересчёт по записям (пульс внесён позже) ----

    private fun entry(id: Long, pulse: Int?, feel: Feel? = Feel.NORMAL, complete: Boolean = true) = StepperEntry(id, feel, pulse, complete)

    @Test fun pulseAddedLaterCountsExactlyAsIfEnteredInTime() {
        val base = setWeek(4)
        val inTime = StepperLedger(base, 0).put(entry(1, 148)).put(entry(2, 148))
        assertEquals(week5, inTime.state())
        // Блок 1 сохранён без пульса (закрылся сам): нейтрально.
        val late = StepperLedger(base, 0).put(entry(1, null, feel = null)).put(entry(2, 148))
        assertEquals(base.copy(successStreak = 1), late.state())
        // Пульс 148 внесён через историю — тот же итог, что и вовремя.
        assertEquals(inTime.state(), late.put(entry(1, 148, feel = null)).state())
    }

    @Test fun ledgerOrdersByBlockAndIgnoresBlocksBeforeItsBase() {
        val l = StepperLedger(setWeek(2), afterBlockId = 10)
        assertEquals(l, l.put(entry(7, 148)))
        val shuffled = l.put(entry(12, 148)).put(entry(11, 160, Feel.HARD))
        assertEquals(listOf(11L, 12L), shuffled.entries.map { it.blockId })
        assertEquals(setWeek(2).copy(successStreak = 1), shuffled.state())
        // Ручная смена плана — новая база, старые записи больше не участвуют.
        val rebased = shuffled.rebased(setWeek(5), afterBlockId = 12)
        assertTrue(rebased.entries.isEmpty())
        assertEquals(week5, rebased.put(entry(11, 148)).state())
    }

    /** Её сохранённое состояние до обновления: «после плана» с уровнями недели 4 (после шага назад) — это неделя 4. */
    @Test fun legacyPostCycleStateAtBaseLevelsReadsAsWeek4AndGrowsToWeek5() {
        val legacy = StepperProgress(weekIndex = 4, postCycleStep = 0, steadyLevel = 7, peakLevel = 9, intervals = 8)
        assertEquals(4, weekNumber(legacy))
        assertEquals("неделя 4", StepperText.stage(legacy))
        assertEquals(planFor(setWeek(4)), planFor(legacy))
        assertEquals(5, StepperText.nextWeek(legacy))
        assertEquals("Два удачных блока подряд (пульс до 150) — и неделя 5", StepperText.reason(legacy))
        assertEquals(week5, ok(ok(legacy)))
    }

    @Test fun planChangeLine() {
        assertEquals("Неделя 5 → 6", StepperText.planChange(week5, setWeek(6)))
        assertEquals("Неделя 5 → 4", StepperText.planChange(week5, setWeek(4)))
        assertEquals("Неделя не изменилась", StepperText.planChange(week5, week5.copy(successStreak = 1)))
        val m = withManual(week5, ManualStepper.from(planFor(week5)).copy(peaks = 5))
        assertEquals("План не изменился", StepperText.planChange(m, m.copy(successStreak = 1)))
        assertEquals("Своя программа: план изменился", StepperText.planChange(m, ok(ok(m))))
    }
}
