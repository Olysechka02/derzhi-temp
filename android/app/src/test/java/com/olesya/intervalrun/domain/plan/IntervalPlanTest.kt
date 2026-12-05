package com.olesya.intervalrun.domain.plan

import com.olesya.intervalrun.domain.model.Amount
import com.olesya.intervalrun.domain.model.BlockKind
import com.olesya.intervalrun.domain.model.PlanItem
import com.olesya.intervalrun.domain.model.WorkoutPlan
import com.olesya.intervalrun.domain.model.WorkoutType
import com.olesya.intervalrun.domain.model.segments
import com.olesya.intervalrun.domain.model.shortLabel
import com.olesya.intervalrun.domain.result.DoneWorkout
import com.olesya.intervalrun.domain.result.isCounted
import com.olesya.intervalrun.domain.run.SegmentResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IntervalPlanTest {
    private val day = 24 * 3600 * 1000L

    /** Минуты бега / 80 % / 100 % в основной части (без ходьбы). */
    private fun totals(p: WorkoutPlan): Triple<Double, Double, Double> {
        fun sum(kind: BlockKind) = p.segments().filter { it.kind == kind }.sumOf { (it.amount as Amount.Seconds).s } / 60.0
        return Triple(sum(BlockKind.EASY), sum(BlockKind.FAST), sum(BlockKind.SPRINT))
    }

    @Test
    fun sessionsOneToNineMatchHerTable() {
        val expected = listOf(
            Triple(34.5, 3.0, 3.0), Triple(31.5, 5.0, 4.5), Triple(31.0, 4.5, 4.5),
            Triple(30.5, 6.0, 3.5), Triple(30.0, 6.5, 3.5), Triple(28.5, 6.0, 5.5),
            Triple(24.0, 8.0, 8.0), Triple(22.0, 10.0, 10.0), Triple(20.0, 11.0, 11.0),
        )
        expected.forEachIndexed { i, t -> assertEquals("занятие ${i + 1}", t, totals(IntervalPlan.session(i + 1))) }
    }

    @Test
    fun everySessionWalksFiveMinutesAroundAndIsAboutFiftyMinutes() {
        for (n in 1..60) {
            val p = IntervalPlan.session(n)
            assertEquals(WorkoutType.INTERVAL, p.type)
            assertEquals(n, p.intervalSession)
            val segs = p.segments()
            assertEquals(BlockKind.WALK, segs.first().kind)
            assertEquals(Amount.Seconds(300), segs.first().amount)
            assertEquals(BlockKind.WALK, segs.last().kind)
            assertEquals(Amount.Seconds(300), segs.last().amount)
            assertTrue(segs.drop(1).dropLast(1).none { it.kind == BlockKind.WALK })
            // Основная часть ≤ 44 мин (колено после ~5 км), 100 % — не длиннее 1:30.
            val main = segs.drop(1).dropLast(1).sumOf { (it.amount as? Amount.Seconds)?.s ?: 0 }
            assertTrue("занятие $n: $main с", main <= 44 * 60)
            assertTrue(segs.filter { it.kind == BlockKind.SPRINT }.all { (it.amount as Amount.Seconds).s <= 90 })
        }
    }

    @Test
    fun weekDayAndPhases() {
        assertEquals("Неделя 1 · День 1", IntervalPlan.weekDayLabel(1))
        assertEquals("Неделя 2 · День 2", IntervalPlan.weekDayLabel(5))
        assertEquals("Неделя 3 · День 3", IntervalPlan.weekDayLabel(9))
        assertEquals("Неделя 4 · День 1", IntervalPlan.weekDayLabel(10))
        assertEquals("Неделя 2 · День 2", IntervalPlan.session(5).shortLabel())
        assertEquals("Основа", IntervalPlan.phaseName(1))
        assertEquals("Основа", IntervalPlan.phaseName(9))
        assertEquals("Длиннее 80 %", IntervalPlan.phaseName(10))
        assertEquals("Длиннее 80 %", IntervalPlan.phaseName(18))
        assertEquals("Темп", IntervalPlan.phaseName(19))
        assertEquals("Темп · круг 2", IntervalPlan.phaseName(31))
    }

    @Test
    fun phaseTwoAndThree() {
        // Неделя 9: Д1 7×[r1.5 p2 r1.25 m1], Д2 7×[r1.25 p1.5 r1.25 m1.5], Д3 = №9.
        assertEquals(Triple(7 * 2.75, 14.0, 7.0), totals(IntervalPlan.session(10)))
        assertEquals(Triple(17.5, 10.5, 10.5), totals(IntervalPlan.session(11)))
        assertEquals(IntervalPlan.session(9).items, IntervalPlan.session(12).items)
        assertEquals(Triple(16.5, 15.0, 6.0), totals(IntervalPlan.session(13)))
        assertEquals(Triple(17.5, 14.0, 10.5), totals(IntervalPlan.session(14)))
        assertEquals(Triple(16.5, 18.0, 6.0), totals(IntervalPlan.session(16)))
        assertEquals(Triple(15.0, 15.0, 9.0), totals(IntervalPlan.session(17)))
        // Неделя 12: r4 · 3×[p6 r2] · 4×[r1 m0.5].
        assertEquals(Triple(14.0, 18.0, 2.0), totals(IntervalPlan.session(19)))
        assertEquals(totals(IntervalPlan.session(17)), totals(IntervalPlan.session(20)))
        assertEquals(IntervalPlan.session(9).items, IntervalPlan.session(21).items)
        assertEquals(Triple(14.0, 24.0, 2.0), totals(IntervalPlan.session(22)))
        // Неделя 14: r4 · 2×[p12 r3] · 4×[r1 m0.5].
        assertEquals(Triple(14.0, 24.0, 2.0), totals(IntervalPlan.session(25)))
        // Неделя 15: контрольная 5 км в 80 %, Д2 = №7, Д3 = №9.
        val control = IntervalPlan.session(28)
        assertTrue(IntervalPlan.isControl(control))
        val main = control.segments().drop(1).dropLast(1)
        assertEquals(listOf(BlockKind.FAST), main.map { it.kind })
        assertEquals(Amount.Meters(5000), main.single().amount)
        assertEquals(IntervalPlan.session(7).items, IntervalPlan.session(29).items)
        assertEquals(IntervalPlan.session(9).items, IntervalPlan.session(30).items)
        assertFalse(IntervalPlan.isControl(IntervalPlan.session(29)))
    }

    @Test
    fun tempoGrowsEveryCycleUpToCap() {
        fun tempoBlocks(n: Int) = IntervalPlan.session(n).segments().filter { it.kind == BlockKind.FAST }
            .map { (it.amount as Amount.Seconds).s / 60 }
        assertEquals(listOf(6, 6, 6), tempoBlocks(19))
        assertEquals(listOf(7, 7, 7), tempoBlocks(31)) // неделя 16 = круг 2, неделя 12 +1 мин
        assertEquals(listOf(9, 9, 9), tempoBlocks(34))
        assertEquals(listOf(13, 13), tempoBlocks(37))
        assertTrue(IntervalPlan.isControl(IntervalPlan.session(40)))
        // Потолок: 2×15 (и 3×10) — дальше без роста, разминочный бег сокращён до 2 мин.
        assertEquals(listOf(15, 15), tempoBlocks(25 + 12 * 3))
        assertEquals(listOf(15, 15), tempoBlocks(25 + 12 * 6))
        assertEquals(listOf(10, 10, 10), tempoBlocks(22 + 12 * 6))
        assertEquals(listOf(10, 10, 10), tempoBlocks(19 + 12 * 6))
        val capped = IntervalPlan.session(25 + 12 * 3).items
        assertEquals(Amount.Seconds(120), ((capped[1] as PlanItem.Repeat).items.single()).amount)
    }

    @Test
    fun blockSummaryLikeHerApp() {
        val lines = IntervalPlan.blockLines(IntervalPlan.session(1))
        assertEquals(
            listOf("5:00 ходьба", "3 раза: 2:30 бег · 0:30 80% · 3:00 бег · 0:30 100% · 3:00 бег · 0:30 80% · 3:00 бег · 0:30 100%", "5:00 ходьба"),
            lines,
        )
        assertEquals("1 раз: 5 км 80%", IntervalPlan.blockLines(IntervalPlan.session(28))[1])
    }

    // --- Решение после занятия ---

    private fun results(plan: WorkoutPlan, fastPaces: List<Int>? = null): List<SegmentResult> {
        var i = 0
        return plan.segments().map { s ->
            val sec = (s.amount as? Amount.Seconds)?.s ?: 1500
            val pace = if (s.kind == BlockKind.FAST) fastPaces?.getOrNull(i++) ?: 300 else 420
            SegmentResult(s, sec * 1000.0 / pace, sec)
        }
    }

    private fun done(id: Long, n: Int, at: Long, knee: Int? = 0, counted: Boolean = true, fastPaces: List<Int>? = null): DoneWorkout {
        val p = IntervalPlan.session(n)
        return DoneWorkout(id, at, p, WorkoutType.INTERVAL, 7000.0, 3000, results(p, fastPaces), counted, knee, null, null, null)
    }

    @Test
    fun countedAdvancesUncountedRepeats() {
        val w = done(1, 1, 0)
        assertEquals(IntervalPlan.Verdict.Advance(2), IntervalPlan.decide(w, listOf(w)))
        val miss = done(2, 2, day, counted = false)
        assertEquals(
            IntervalPlan.Verdict.Repeat(2, IntervalPlan.RepeatReason.NOT_COUNTED),
            IntervalPlan.decide(miss, listOf(w, miss)),
        )
    }

    @Test
    fun kneeRepeatsThenStepsBack() {
        val a = done(1, 5, 0)
        val bad1 = done(2, 6, day, knee = 5)
        assertEquals(IntervalPlan.Verdict.Repeat(6, IntervalPlan.RepeatReason.KNEE), IntervalPlan.decide(bad1, listOf(a, bad1)))
        val bad2 = done(3, 6, 2 * day, knee = 6)
        assertEquals(IntervalPlan.Verdict.StepBack(5), IntervalPlan.decide(bad2, listOf(a, bad1, bad2)))
        // После шага назад счёт начинается заново: третье подряд — повтор, четвёртое — снова шаг назад.
        val bad3 = done(4, 5, 3 * day, knee = 5)
        assertEquals(IntervalPlan.Verdict.Repeat(5, IntervalPlan.RepeatReason.KNEE), IntervalPlan.decide(bad3, listOf(a, bad1, bad2, bad3)))
        // Колено, отмеченное после другой тренировки до следующего интервального, тоже считается.
        val ok = done(5, 1, 0)
        val easyKnee = DoneWorkout(6, day, null, WorkoutType.FREE, 3000.0, 1200, emptyList(), true, 7, null, null, null)
        assertEquals(IntervalPlan.Verdict.Repeat(1, IntervalPlan.RepeatReason.KNEE), IntervalPlan.decide(ok, listOf(ok, easyKnee)))
        // Ниже первого занятия не уходит.
        val f1 = done(7, 1, 0, knee = 5)
        val f2 = done(8, 1, day, knee = 5)
        assertEquals(IntervalPlan.Verdict.StepBack(1), IntervalPlan.decide(f2, listOf(f1, f2)))
    }

    @Test
    fun fadeGateFromPhaseTwo() {
        // Занятие 10: 7 ускорений 80 %; последняя треть (2) на 14 % медленнее первой — повтор.
        val faded = done(1, 10, 0, fastPaces = listOf(300, 300, 310, 320, 330, 342, 342))
        val v = IntervalPlan.decide(faded, listOf(faded))
        assertEquals(IntervalPlan.Verdict.Repeat(10, IntervalPlan.RepeatReason.FADE, 14), v)
        assertEquals("Повторим: к концу ускорения просели на 14 %", IntervalPlan.verdictText(v!!))
        // Ровно 10 % — ещё не «сдулась».
        val even = done(2, 10, 0, fastPaces = listOf(300, 300, 310, 320, 330, 330, 330))
        assertEquals(IntervalPlan.Verdict.Advance(11), IntervalPlan.decide(even, listOf(even)))
        // Проверка — по содержанию: только если есть ускорения 80 % от 2 мин. №9 (закрепление в фазах 2–3)
        // и №7 (Д2 недели 15) — нет; №11 (80 % по 1:30) — нет; темп (№19) — да.
        fun fadedRun(n: Int): DoneWorkout {
            val k = IntervalPlan.session(n).segments().count { it.kind == BlockKind.FAST }
            return done(100L + n, n, 0, fastPaces = List(k) { i -> if (i >= k - maxOf(1, k / 3)) 360 else 300 })
        }
        for (n in listOf(12, 29, 11)) {
            val w = fadedRun(n)
            assertEquals("№$n", IntervalPlan.Verdict.Advance(n + 1), IntervalPlan.decide(w, listOf(w)))
        }
        val tempo = fadedRun(19)
        assertEquals(IntervalPlan.Verdict.Repeat(19, IntervalPlan.RepeatReason.FADE, 20), IntervalPlan.decide(tempo, listOf(tempo)))
        // В занятиях 1–9 (30-секундные ускорения, GPS-шум) ровность не проверяется.
        val early = done(3, 4, 0, fastPaces = listOf(300, 300, 360, 380, 400, 420))
        assertEquals(IntervalPlan.Verdict.Advance(5), IntervalPlan.decide(early, listOf(early)))
        assertNull(IntervalPlan.fadePercent(results(IntervalPlan.session(28))))
    }

    @Test
    fun weekEightCelebratedOnce() {
        val w9 = done(1, 9, 0)
        assertTrue(IntervalPlan.baseDone(w9, listOf(w9)))
        val w10 = done(2, 10, day)
        val again = done(3, 9, 2 * day)
        assertFalse(IntervalPlan.baseDone(again, listOf(w9, w10, again)))
        assertFalse(IntervalPlan.baseDone(done(4, 9, 0, counted = false), emptyList()))
        assertFalse(IntervalPlan.baseDone(done(5, 8, 0), emptyList()))
    }

    @Test
    fun controlRunComparesWithPreviousControl() {
        val c1 = done(1, 28, 0, fastPaces = listOf(290))
        val c2 = done(2, 40, 30 * day, fastPaces = listOf(281))
        assertEquals(IntervalPlan.ControlResult(290, null), IntervalPlan.control(c1, listOf(c1)))
        assertEquals(IntervalPlan.ControlResult(281, -9), IntervalPlan.control(c2, listOf(c1, c2)))
        assertNull(IntervalPlan.control(done(3, 27, 0), emptyList()))
    }

    @Test
    fun countedByBothKindsOfSpeed() {
        // 80 % и 100 % считаются вместе: 12 ускорений в занятии 1, засчитано — от 80 % из них.
        val p = IntervalPlan.session(1)
        val full = results(p)
        assertTrue(isCounted(p, full, 7000.0))
        val onlyEighty = full.filter { it.segment.kind != BlockKind.SPRINT }
        assertFalse(isCounted(p, onlyEighty, 7000.0))
    }

    @Test
    fun verdictTexts() {
        assertEquals("Дальше: Неделя 1 · День 2", IntervalPlan.verdictText(IntervalPlan.Verdict.Advance(2)))
        assertEquals(
            "Повторим: пройдено меньше 80 %",
            IntervalPlan.verdictText(IntervalPlan.Verdict.Repeat(2, IntervalPlan.RepeatReason.NOT_COUNTED)),
        )
        assertEquals(
            "Повторим: колено 5 и больше — без усложнения",
            IntervalPlan.verdictText(IntervalPlan.Verdict.Repeat(2, IntervalPlan.RepeatReason.KNEE)),
        )
        assertEquals(
            "Шаг назад: колено 5 и больше два раза подряд → Неделя 1 · День 1",
            IntervalPlan.verdictText(IntervalPlan.Verdict.StepBack(1)),
        )
    }
}
