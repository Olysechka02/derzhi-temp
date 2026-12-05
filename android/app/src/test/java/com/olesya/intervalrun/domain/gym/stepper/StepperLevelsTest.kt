package com.olesya.intervalrun.domain.gym.stepper

import com.olesya.intervalrun.domain.start.Level
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class StepperLevelsTest {
    private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }

    @After
    fun resetCurrent() {
        PulseLimits.current = PulseLimits.LEGACY
    }

    // ---- Шаблоны, как они были до базового уровня (скопированы из прежнего StepperPlan) ----

    private fun seg(level: Int, minutes: Double, kind: SegmentKind) = StepperSegment(level, (minutes * 60).toInt(), kind)

    private fun legacyIntervals(n: Int, peakLevel: Int, peakMin: Double, recLevel: Int, recMin: Double) = List(n) {
        listOf(seg(peakLevel, peakMin, SegmentKind.PEAK), seg(recLevel, recMin, SegmentKind.STEADY))
    }.flatten()

    private fun legacyPostCycle(steady: Int, peak: Int, intervals: Int) = StepperPlan(
        listOf(seg(5, 4.0, SegmentKind.WARMUP), seg(steady, 5.0, SegmentKind.STEADY)) +
            legacyIntervals(intervals, peak, 1.0, steady - 1, 1.0) +
            listOf(seg(steady, 3.0, SegmentKind.STEADY), seg(4, 3.0, SegmentKind.COOLDOWN)),
    )

    private fun legacyWeek(i: Int): StepperPlan {
        val s = SegmentKind.STEADY
        val p = SegmentKind.PEAK
        val cool = seg(4, 3.0, SegmentKind.COOLDOWN)
        return when (i) {
            0 -> StepperPlan(listOf(seg(4, 4.0, SegmentKind.WARMUP), seg(6, 6.0, s), seg(7, 3.0, p), seg(6, 6.0, s), seg(7, 3.0, p), cool))
            1 -> StepperPlan(listOf(seg(4, 4.0, SegmentKind.WARMUP), seg(6, 5.0, s)) + legacyIntervals(5, 8, 1.0, 6, 2.0) + cool)
            2 -> StepperPlan(listOf(seg(4, 4.0, SegmentKind.WARMUP), seg(7, 4.0, s)) + legacyIntervals(6, 8, 1.0, 6, 1.5) + cool)
            else -> legacyPostCycle(7, 9, 8)
        }
    }

    private fun legacyPlanFor(s: StepperProgress): StepperPlan =
        if (s.weekIndex < 4) legacyWeek(s.weekIndex) else legacyPostCycle(s.steadyLevel, s.peakLevel, s.intervals)

    @Test
    fun baseSixGivesTodaysPlanForEveryWeekByteForByte() {
        for (w in 1..MAX_WEEK) {
            val state = setWeek(w)
            assertEquals(6, state.baseLevel)
            val plan = planFor(state)
            assertEquals("неделя $w", legacyPlanFor(state), plan)
            assertEquals("неделя $w (json)", json.encodeToString(StepperPlan.serializer(), legacyPlanFor(state)), json.encodeToString(StepperPlan.serializer(), plan))
        }
        // Шаблоны по неделям и после цикла — теми же вызовами, что и раньше.
        for (i in 0..3) assertEquals(legacyWeek(i), StepperPlan.forWeek(i))
        for (st in 7..10) for (pk in 9..12) for (n in 8..10) assertEquals(legacyPostCycle(st, pk, n), StepperPlan.postCycle(st, pk, n))
    }

    @Test
    fun oldStoredStateWithoutBaseLevelReadsAsSix() {
        val old = """{"weekIndex":2,"successStreak":1,"failStreak":0,"postCycleStep":0,"steadyLevel":7,"peakLevel":9,"intervals":8}"""
        val s = json.decodeFromString(StepperProgress.serializer(), old)
        assertEquals(6, s.baseLevel)
        assertEquals(legacyWeek(2), planFor(s))
    }

    @Test
    fun plansShiftWithBaseLevelAndNeverGoBelowOne() {
        val four = planFor(setWeek(1, 4))
        assertEquals(legacyWeek(0).segments.map { maxOf(1, it.level - 2) }, four.segments.map { it.level })
        assertEquals(legacyWeek(0).segments.map { it.seconds }, four.segments.map { it.seconds })
        val ten = planFor(setWeek(5, 10))
        assertEquals(planFor(setWeek(5)).segments.map { it.level + 4 }, ten.segments.map { it.level })
        for (base in 1..MAX_BASE_LEVEL) for (w in 1..MAX_WEEK) {
            assertTrue("база $base неделя $w", planFor(setWeek(w, base)).segments.all { it.level >= 1 })
        }
        // База 1: всё сжато к единице, форма недели (длительности, число пиков) остаётся.
        assertEquals(1, planFor(setWeek(1, 1)).segments.minOf { it.level })
        assertEquals(planFor(setWeek(2)).segments.map { it.kind to it.seconds }, planFor(setWeek(2, 1)).segments.map { it.kind to it.seconds })
        assertEquals(1, setWeek(1, 0).baseLevel)
        assertEquals(MAX_BASE_LEVEL, setWeek(1, 99).baseLevel)
    }

    @Test
    fun progressionKeepsBaseLevel() {
        var s = setWeek(1, 9)
        repeat(2) { s = next(s, Feel.NORMAL, 140) }
        assertEquals(1, s.weekIndex)
        assertEquals(9, s.baseLevel)
        s = steppedBack(advanced(s))
        assertEquals(9, s.baseLevel)
        assertEquals(9, resetToAuto(withManual(s, ManualStepper.from(planFor(s)))).baseLevel)
    }

    @Test
    fun startByLevel() {
        assertEquals(0, stepperStart(Level.BEGINNER, 6).weekIndex)
        assertEquals(1, stepperStart(Level.INTERMEDIATE, 6).weekIndex)
        assertEquals(3, stepperStart(Level.ADVANCED, 6).weekIndex)
        assertEquals(4, weekNumber(stepperStart(Level.ADVANCED, 5)))
        assertEquals(5, stepperStart(Level.BEGINNER, 5).baseLevel)
        assertEquals(1, stepperStart(Level.BEGINNER, -3).baseLevel)
        // Начальный — ровный темп 20 минут: недели 1.
        assertEquals(planFor(setWeek(1, 8)), planFor(stepperStart(Level.BEGINNER, 8)))
        assertEquals(planFor(setWeek(2, 8)), planFor(stepperStart(Level.INTERMEDIATE, 8)))
        assertEquals(planFor(setWeek(4, 8)), planFor(stepperStart(Level.ADVANCED, 8)))
    }

    @Test
    fun weekOfPlanFindsWeeksOfAnyBase() {
        for (base in listOf(6, 3, 9, 12)) for (w in 1..MAX_WEEK) assertEquals("база $base неделя $w", w, weekOfPlan(planFor(setWeek(w, base))))
        assertNull(weekOfPlan(ManualStepper(4, 6, 3, 60, 60, 1500).plan()))
    }

    // ---- Пульс по возрасту ----

    @Test
    fun limitsFromAge() {
        assertEquals(PulseLimits(150, 156), PulseLimits.forAge(23)) // как в описании: 197 → 149,7 и 155,6
        assertEquals(PulseLimits(149, 155), PulseLimits.forAge(24)) // 196 → 148,96 и 154,84
        assertEquals(PulseLimits(150, 155), PulseLimits.forAge(null))
        assertEquals(PulseLimits.LEGACY, PulseLimits.forAge(null))
        assertEquals(PulseLimits(122, 126), PulseLimits.forAge(60)) // 160 → 121,6 и 126,4
    }

    @Test
    fun limitsFromBirthDate() {
        val today = LocalDate.of(2026, 11, 29)
        assertEquals(PulseLimits(149, 155), PulseLimits.forBirth(LocalDate.of(2002, 3, 15), today)) // ей 24
        assertEquals(PulseLimits(150, 156), PulseLimits.forBirth(LocalDate.of(2003, 9, 7), today)) // 23
        assertEquals(PulseLimits.LEGACY, PulseLimits.forBirth(null, today))
        // Возраст за разумными границами не ломает пороги.
        assertTrue(PulseLimits.forAge(0).let { it.success < it.fail })
        assertTrue(PulseLimits.forAge(120).let { it.success < it.fail })
    }

    @Test
    fun manualLimitsStayInBounds() {
        assertEquals(PulseLimits(100, 100), PulseLimits.clamped(50, 50))
        assertEquals(PulseLimits(199, 200), PulseLimits.clamped(300, 300))
        assertEquals(PulseLimits(140, 140), PulseLimits.clamped(140, 120))
    }

    @Test
    fun classifyUsesGivenLimitsAndLegacyByDefault() {
        // 150: по прежним порогам — удачно, по порогам 149 / 155 — «на грани».
        assertEquals(Outcome.SUCCESS, classify(Feel.NORMAL, 150))
        assertEquals(Outcome.NEUTRAL, classify(Feel.NORMAL, 150, limits = PulseLimits(149, 155)))
        assertEquals(Outcome.FAIL, classify(Feel.NORMAL, 156, limits = PulseLimits(149, 155)))
        assertEquals(Outcome.FAIL, classify(Feel.NORMAL, 156, limits = PulseLimits.LEGACY))
    }

    // ---- Записанные блоки не пересуживаются ----

    @Test
    fun recordedEntriesAreJudgedByTheirOwnFrozenLimits() {
        // Записи до порогов по возрасту: пульс 150 дважды — удачно, шаг вперёд (неделя 2).
        val old = StepperLedger(
            StepperProgress(), 0,
            listOf(StepperEntry(1, Feel.NORMAL, 150), StepperEntry(2, Feel.NORMAL, 150)),
        )
        val before = old.state()
        assertEquals(1, before.weekIndex)
        // Пороги поменялись (возраст, ручная правка): запись без своих порогов считается по прежним.
        PulseLimits.current = PulseLimits(149, 155)
        assertEquals(before, old.state())
        // JSON записи из старой базы (без полей порогов) читается как прежние пороги.
        val stored = """{"base":{"weekIndex":0},"afterBlockId":0,"entries":[{"blockId":1,"feel":"NORMAL","pulse":150},{"blockId":2,"feel":"NORMAL","pulse":150}]}"""
        assertEquals(before, json.decodeFromString(StepperLedger.serializer(), stored).state())
        // Новая запись несёт замороженные пороги: 150 при 149 / 155 — ни удача, ни неудача.
        val fresh = StepperLedger(StepperProgress(), 0).put(StepperEntry(3, Feel.NORMAL, 150, true, 149, 155))
            .put(StepperEntry(4, Feel.NORMAL, 150, true, 149, 155))
        assertEquals(StepperProgress(), fresh.state())
        // И замороженные пороги не зависят от текущих.
        PulseLimits.current = PulseLimits.LEGACY
        assertEquals(StepperProgress(), fresh.state())
        assertFalse(StepperEntry(5).limits() != PulseLimits.LEGACY)
    }

    @Test
    fun compactingKeepsOldVerdicts() {
        // Сворачивание старых записей в базу тоже использует их пороги.
        var l = StepperLedger(StepperProgress(), 0)
        for (i in 1L..320L) l = l.put(StepperEntry(i, Feel.NORMAL, 150, true, if (i % 2 == 0L) 149 else null, if (i % 2 == 0L) 155 else null))
        val expected = (1L..320L).fold(StepperProgress()) { s, i ->
            next(s, Feel.NORMAL, 150, true, if (i % 2 == 0L) PulseLimits(149, 155) else PulseLimits.LEGACY)
        }
        assertEquals(expected, l.state())
    }

    // ---- Пробный блок ----

    @Test
    fun trialIsTenMinutesFromLevelOneEveryTwoMinutes() {
        val p = StepperTrial.plan
        assertEquals(600, p.totalSeconds)
        assertEquals(listOf(1, 2, 3, 4, 5), p.segments.map { it.level })
        assertTrue(p.segments.all { it.seconds == 120 })
        assertTrue(StepperTrial.isTrial(p))
        assertFalse(StepperTrial.isTrial(planFor(StepperProgress())))
    }

    @Test
    fun trialBaseIsLevelBeforeTheLastOne() {
        fun base(vararg sec: Int) = StepperTrial.baseFor(sec.toList() + List(5 - sec.size) { 0 })
        assertEquals(1, base())
        assertEquals(1, base(30)) // «Хватит» на уровне 1 — не ниже 1
        assertEquals(1, base(120, 5)) // на уровне 2 — уровень 1
        assertEquals(2, base(120, 120, 40)) // на уровне 3 — уровень 2
        assertEquals(4, base(120, 120, 120, 120, 70)) // на уровне 5 — уровень 4
        assertEquals(5, base(120, 120, 120, 120, 120)) // дошла до конца — 5
        assertEquals(5, base(120, 120, 120, 120, 119))
    }
}
