package com.olesya.intervalrun.domain.achievements

import com.olesya.intervalrun.domain.gym.CatalogExercise
import com.olesya.intervalrun.domain.gym.ExerciseKind
import com.olesya.intervalrun.domain.gym.GymRules
import com.olesya.intervalrun.domain.gym.GymSet
import com.olesya.intervalrun.domain.gym.MuscleGroup
import com.olesya.intervalrun.domain.gym.SessionPlan
import com.olesya.intervalrun.domain.gym.stepper.StepperBlock
import com.olesya.intervalrun.domain.gym.stepper.StepperPlan
import com.olesya.intervalrun.domain.gym.stepper.StepperProgress
import com.olesya.intervalrun.domain.model.WorkoutType
import com.olesya.intervalrun.domain.model.easyPlan
import com.olesya.intervalrun.domain.model.intervalPlan
import com.olesya.intervalrun.domain.model.segments
import com.olesya.intervalrun.domain.result.DoneWorkout
import com.olesya.intervalrun.domain.run.SegmentResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import com.olesya.intervalrun.domain.gym.PlanItem as GymItem

class AchievementSupportTest {
    private val zone = ZoneId.of("Europe/Moscow")

    // ---------- Бег → RunFact ----------

    private fun done(
        type: WorkoutType, plan: com.olesya.intervalrun.domain.model.WorkoutPlan?, meters: Double,
        results: List<SegmentResult> = emptyList(), counted: Boolean = true, pulse: Int? = null, knee: Int? = null,
        photo: String? = null,
    ) = DoneWorkout(1, 1_000L, plan, type, meters, 1800, results, counted, knee, null, pulse, null, photo)

    @Test fun easyRunFact() {
        val f = AchievementFacts.run(done(WorkoutType.EASY, easyPlan(10.0), 10_050.0, pulse = 148, knee = 1, photo = "content://x"))
        assertEquals(RunKind.EASY, f.kind)
        assertEquals(10.05, f.km, 1e-9)
        assertEquals(148, f.avgPulse)
        assertEquals(1, f.knee)
        assertTrue(f.hasPhoto)
        assertNull(f.fastAvgPaceSecPerKm)
        assertEquals(Instant.ofEpochMilli(1_000L), f.start)
    }

    @Test fun savedButUncountedRunStillCounts() {
        // В истории — значит, тренировка была: незасчитанная (<80%), но сохранённая.
        assertTrue(AchievementFacts.run(done(WorkoutType.EASY, easyPlan(6.0), 3_000.0, counted = false)).counted)
    }

    @Test fun lightAndFreeAreOther() {
        assertEquals(RunKind.OTHER, AchievementFacts.run(done(WorkoutType.FREE, null, 2_000.0)).kind)
        assertEquals(RunKind.OTHER, AchievementFacts.run(done(WorkoutType.LIGHT, null, 2_000.0)).kind)
    }

    private fun intervalResults(plan: com.olesya.intervalrun.domain.model.WorkoutPlan, fastMeters: (Int) -> Double): List<SegmentResult> {
        var fastIdx = 0
        return plan.segments().map { seg ->
            if (seg.kind == com.olesya.intervalrun.domain.model.BlockKind.FAST) {
                SegmentResult(seg, fastMeters(fastIdx++), 90)
            } else {
                SegmentResult(seg, 400.0, 150)
            }
        }
    }

    @Test fun intervalFullyDone() {
        val plan = intervalPlan(8, 400, 400)
        val f = AchievementFacts.run(done(WorkoutType.INTERVAL, plan, 8_000.0, intervalResults(plan) { 400.0 }))
        assertEquals(RunKind.INTERVAL, f.kind)
        assertTrue(f.completed)
        assertEquals(8, f.intervalReps)
        assertEquals(400, f.fastRepMeters)
        assertEquals(400, f.recoverMeters)
        assertEquals(225, f.fastAvgPaceSecPerKm) // 90 с на 400 м
    }

    @Test fun intervalPlanCompletedNeedsBothSpeeds() {
        // План интервалов (правки 5): «пройдено полностью» — все ускорения, и 80 %, и 100 %.
        val plan = com.olesya.intervalrun.domain.plan.IntervalPlan.session(1)
        val full = plan.segments().map { SegmentResult(it, 200.0, (it.amount as com.olesya.intervalrun.domain.model.Amount.Seconds).s) }
        assertTrue(AchievementFacts.run(done(WorkoutType.INTERVAL, plan, 7_000.0, full)).completed)
        val noSprints = full.filter { it.segment.kind != com.olesya.intervalrun.domain.model.BlockKind.SPRINT }
        assertFalse(AchievementFacts.run(done(WorkoutType.INTERVAL, plan, 7_000.0, noSprints)).completed)
        val shortSprint = full.map {
            if (it.segment.kind == com.olesya.intervalrun.domain.model.BlockKind.SPRINT && it.segment.index == 4) it.copy(seconds = 20) else it
        }
        assertFalse(AchievementFacts.run(done(WorkoutType.INTERVAL, plan, 7_000.0, shortSprint)).completed)
    }

    @Test fun intervalWithShortRepIsNotComplete() {
        val plan = intervalPlan(8, 400, 400)
        val f = AchievementFacts.run(done(WorkoutType.INTERVAL, plan, 8_000.0, intervalResults(plan) { if (it == 7) 300.0 else 400.0 }))
        assertFalse(f.completed)
    }

    @Test fun intervalStoppedEarlyIsNotComplete() {
        val plan = intervalPlan(8, 400, 400)
        val results = intervalResults(plan) { 400.0 }.take(6)
        assertFalse(AchievementFacts.run(done(WorkoutType.INTERVAL, plan, 3_000.0, results)).completed)
    }

    // ---------- Зал → GymFact ----------

    private val catalog = mapOf(
        "press" to CatalogExercise("press", "Жим", ExerciseKind.WEIGHTED, 2.5, MuscleGroup.LEGS),
        "curl" to CatalogExercise("curl", "Сгибания", ExerciseKind.WEIGHTED, 1.0, MuscleGroup.ARMS),
        "plank" to CatalogExercise("plank", "Планка", ExerciseKind.TIMED, 0.0, MuscleGroup.CORE),
    )
    private val plan = SessionPlan("p", "П", listOf(GymItem("press", 2, reps = 10, weight = 40.0), GymItem("curl", 1, reps = 10, weight = 7.0)), emptyList(), emptyList())
    private fun set(ex: String, i: Int, w: Double?, reps: Int = 10) = GymSet(ex, i, w, reps, null, 0L)

    @Test fun gymFactsRecordsTonnageCompletion() {
        val s1 = AchievementFacts.GymSessionData(1_000, plan, listOf(set("press", 0, 40.0), set("press", 1, 40.0), set("curl", 0, 7.0)), stretchDone = true, hasPhoto = false)
        val s2 = AchievementFacts.GymSessionData(2_000, plan, listOf(set("press", 0, 42.5), set("curl", 0, 7.0)), stretchDone = false, hasPhoto = true)
        val s3 = AchievementFacts.GymSessionData(3_000, plan, listOf(set("press", 0, 45.0), set("curl", 0, 8.0)), stretchDone = false, hasPhoto = false)
        val f = AchievementFacts.gym(listOf(s3, s1, s2)) { catalog[it] }
        assertEquals(listOf(1_000L, 2_000L, 3_000L), f.map { it.start.toEpochMilli() })
        assertEquals(listOf(0, 1, 2), f.map { it.recordsCount }) // первый раз — не рекорд
        assertEquals(870.0, f[0].tonnageKg, 1e-9)
        assertEquals(100, f[0].completionPercent)
        assertEquals(67, f[1].completionPercent)
        assertTrue(f[0].stretchDone)
        assertTrue(f[1].hasPhoto)
        // Совпадает с правилом рекордов итога.
        val before = s1.sets + s2.sets
        assertEquals(GymRules.records(s3.sets, before) { catalog[it] }.size, f[2].recordsCount)
    }

    @Test fun equalWeightIsNotRecord() {
        val a = AchievementFacts.GymSessionData(1_000, plan, listOf(set("press", 0, 40.0)), false, false)
        val b = AchievementFacts.GymSessionData(2_000, plan, listOf(set("press", 0, 40.0)), false, false)
        assertEquals(0, AchievementFacts.gym(listOf(a, b)) { catalog[it] }[1].recordsCount)
    }

    // ---------- Степпер → StepperFact ----------

    private fun block(id: Long, t: Long, plan: StepperPlan, session: Long? = null, skipped: Boolean = false, secs: Int = 1500) =
        StepperBlock(id, session, t, t + secs * 1000L, plan, listOf(secs), null, null, false, skipped, answered = true)

    @Test fun stepperMinutesStandaloneAndSkipped() {
        val f = AchievementFacts.steppers(
            listOf(block(1, 1_000, StepperPlan.forWeek(0)), block(2, 2_000, StepperPlan.forWeek(0), session = 5), block(3, 3_000, StepperPlan.forWeek(0), skipped = true)),
            StepperProgress(),
        )
        assertEquals(2, f.size)
        assertEquals(25.0, f[0].minutes, 1e-9)
        assertTrue(f[0].standalone)
        assertTrue(f[1].standalone) // блок из старой тренировки зала — тоже отдельная тренировка степпера
        assertTrue(f.none { it.planFinished })
    }

    @Test fun planFinishedAtBlockBeforeFirstPostPlanBlock() {
        val f = AchievementFacts.steppers(
            listOf(
                block(1, 1_000, StepperPlan.forWeek(2)),
                block(2, 2_000, StepperPlan.forWeek(3)),
                block(3, 3_000, StepperPlan.forWeek(3)),
                block(4, 4_000, StepperPlan.postCycle(8, 9, 8)),
            ),
            StepperProgress(weekIndex = 4, steadyLevel = 8),
        )
        assertEquals(listOf(false, false, true, false), f.map { it.planFinished })
    }

    @Test fun planJustFinishedMarksLastBlock() {
        val f = AchievementFacts.steppers(
            listOf(block(1, 1_000, StepperPlan.forWeek(3)), block(2, 2_000, StepperPlan.forWeek(3))),
            StepperProgress(weekIndex = 4),
        )
        assertEquals(listOf(false, true), f.map { it.planFinished })
    }

    @Test fun planNotFinishedInWeeks() {
        val f = AchievementFacts.steppers(listOf(block(1, 1_000, StepperPlan.forWeek(3))), StepperProgress(weekIndex = 3))
        assertFalse(f.single().planFinished)
    }

    @Test fun firstBlockAlreadyAfterPlanIsNotFinisher() {
        // История начинается уже «после плана» (данные до неё стёрты) — кто прошёл план, не видно: не выдаём.
        val f = AchievementFacts.steppers(
            listOf(block(1, 1_000, StepperPlan.postCycle(8, 9, 8)), block(2, 2_000, StepperPlan.postCycle(9, 9, 8))),
            StepperProgress(weekIndex = 4),
        )
        assertTrue(f.none { it.planFinished })
    }

    @Test fun manualWeekAfterPostPlanStillFinished() {
        // Вышла в «после плана», потом вручную поставила неделю 2 — план всё равно был пройден.
        val f = AchievementFacts.steppers(
            listOf(block(1, 1_000, StepperPlan.forWeek(3)), block(2, 2_000, StepperPlan.postCycle(8, 9, 8)), block(3, 3_000, StepperPlan.forWeek(1))),
            StepperProgress(weekIndex = 1),
        )
        assertEquals(listOf(true, false, false), f.map { it.planFinished })
    }

    // ---------- Сохранение заработанного ----------

    private fun state(id: String, at: Long?) =
        AchievementState(id, "T$id", "D$id", AchSection.REGULARITY, at != null, at?.let { Instant.ofEpochMilli(it) })

    @Test fun firstPassIsSilentSummary() {
        val plan = AchievementSync.plan(emptyList(), listOf(state("a", 100), state("b", 200), state("c", null)), initialized = false, nowMs = 999)
        assertEquals(listOf("a", "b"), plan.insert.map { it.id })
        assertEquals(listOf(100L, 200L), plan.insert.map { it.earnedAtMs })
        assertTrue(plan.insert.all { it.celebrated && !it.seen })
        assertEquals(AchievementNotice.AlreadyHave(2), plan.notice)
    }

    @Test fun firstPassWithNothingEarnedSaysNothing() {
        val plan = AchievementSync.plan(emptyList(), listOf(state("a", null)), initialized = false, nowMs = 1)
        assertTrue(plan.insert.isEmpty())
        assertNull(plan.notice)
    }

    @Test fun laterPassNotifiesOnlyNew() {
        val stored = listOf(StoredAchievement("a", 100, seen = true, celebrated = true))
        val plan = AchievementSync.plan(stored, listOf(state("a", 50), state("b", 300)), initialized = true, nowMs = 999)
        assertEquals(listOf(StoredAchievement("b", 300, seen = false, celebrated = false)), plan.insert)
        assertEquals(AchievementNotice.Earned(listOf(state("b", 300))), plan.notice)
    }

    @Test fun idempotentWhenNothingNew() {
        val stored = listOf(StoredAchievement("a", 100, seen = true, celebrated = true))
        val plan = AchievementSync.plan(stored, listOf(state("a", 100)), initialized = true, nowMs = 999)
        assertTrue(plan.insert.isEmpty())
        assertNull(plan.notice)
    }

    @Test fun earnedStaysAfterDataDeleted() {
        val stored = listOf(StoredAchievement("a", 100, seen = true, celebrated = true))
        val merged = AchievementSync.merge(listOf(state("a", null).copy(current = 3.0, target = 10.0)), stored)
        assertTrue(merged.single().earned)
        assertEquals(Instant.ofEpochMilli(100), merged.single().earnedAt)
        assertEquals(10.0, merged.single().current!!, 0.0)
    }

    @Test fun storedDateWinsOverRecomputed() {
        val stored = listOf(StoredAchievement("a", 100, seen = true, celebrated = true))
        assertEquals(Instant.ofEpochMilli(100), AchievementSync.merge(listOf(state("a", 50)), stored).single().earnedAt)
    }

    // ---------- Тексты ----------

    @Test fun noticeTexts() {
        assertEquals("Новое достижение" to "«Первый шаг» — Первая сохранённая тренировка",
            AchievementText.notice(AchievementNotice.Earned(listOf(state("x", 1).copy(title = "Первый шаг", description = "Первая сохранённая тренировка")))))
        assertEquals("Новые достижения" to "«A», «B»",
            AchievementText.notice(AchievementNotice.Earned(listOf(state("x", 1).copy(title = "A"), state("y", 1).copy(title = "B")))))
        assertEquals("Достижения" to "У тебя уже 1 достижение", AchievementText.notice(AchievementNotice.AlreadyHave(1)))
        assertEquals("Достижения" to "У тебя уже 3 достижения", AchievementText.notice(AchievementNotice.AlreadyHave(3)))
        assertEquals("Достижения" to "У тебя уже 11 достижений", AchievementText.notice(AchievementNotice.AlreadyHave(11)))
        assertEquals("Достижения" to "У тебя уже 22 достижения", AchievementText.notice(AchievementNotice.AlreadyHave(22)))
    }

    @Test fun snackbarText() {
        assertEquals("🏆 Новое достижение: «Первый шаг»", AchievementText.snackbar(listOf("Первый шаг")))
        assertEquals("🏆 Новые достижения: «A», «B»", AchievementText.snackbar(listOf("A", "B")))
    }

    @Test fun progressTexts() {
        assertEquals("7 из 10", AchievementText.progress("photo_report", 7.0, 10.0))
        assertEquals("32,4 из 50 км", AchievementText.progress("km_month", 32.44, 50.0))
        assertEquals("12 из 21,1 км", AchievementText.progress("half_marathon", 12.0, 21.1))
        assertEquals("45,2 из 100 т", AchievementText.progress("hundred_tons", 45_210.0, 100_000.0))
        assertEquals("4 ч 10 мин из 10 ч", AchievementText.progress("stepper_10h", 250.0, 600.0))
        assertEquals("40 мин из 10 ч", AchievementText.progress("stepper_10h", 40.4, 600.0))
        assertEquals("12 из 30 дней", AchievementText.progress("no_pain", 12.0, 30.0))
        assertEquals("2 из 3 дней", AchievementText.progress("week_perfect", 2.0, 3.0))
        assertEquals("3 из 4 недель", AchievementText.progress("month_rhythm", 3.0, 4.0))
    }

    @Test fun earnedDate() {
        val t = LocalDate.of(2026, 10, 12).atTime(10, 0).atZone(zone).toInstant()
        assertEquals("12 октября 2026", AchievementText.date(t, zone))
    }

    @Test fun everyAchievementHasTier() {
        val all = Achievements.evaluate(AchievementInput(emptyList(), emptyList(), emptyList(), emptyMap(), zone, Instant.EPOCH))
        assertEquals(29, all.map { AchievementText.tier(it.id) }.size)
        assertEquals(Tier.GOLD, AchievementText.tier("fifty_workouts"))
        assertEquals(Tier.BRONZE, AchievementText.tier("first_step"))
    }

    /** Ревью правок 6: своя программа — не «после плана»: блок по ней достижение «план пройден» не даёт. */
    @Test fun ownProgramDoesNotFinishThePlan() {
        val own = com.olesya.intervalrun.domain.gym.stepper.ManualStepper(6, 8, peaks = 4, peakSec = 60, easySec = 90, totalSec = 24 * 60)
        val f = AchievementFacts.steppers(
            listOf(block(1, 1_000, StepperPlan.forWeek(1)), block(2, 2_000, own.plan()), block(3, 3_000, own.plan())),
            com.olesya.intervalrun.domain.gym.stepper.withManual(StepperProgress(weekIndex = 1), own),
        )
        assertTrue(f.none { it.planFinished })
        // Своя программа поверх недели после плана, а блока недели 4 перед ней не было — тоже нет.
        val g = AchievementFacts.steppers(
            listOf(block(1, 1_000, StepperPlan.forWeek(1)), block(2, 2_000, own.plan())),
            com.olesya.intervalrun.domain.gym.stepper.withManual(com.olesya.intervalrun.domain.gym.stepper.setWeek(5), own),
        )
        assertTrue(g.none { it.planFinished })
    }

    /** Ревью правок 6: неделя 5 поставлена вручную на второй неделе — план не пройден. */
    @Test fun handSetWeekAfterPlanDoesNotFinishThePlan() {
        val f = AchievementFacts.steppers(
            listOf(block(1, 1_000, StepperPlan.forWeek(1)), block(2, 2_000, StepperPlan.postCycle(8, 9, 8))),
            com.olesya.intervalrun.domain.gym.stepper.setWeek(5),
        )
        assertTrue(f.none { it.planFinished })
        // Только что поставила неделю 6 руками, последний блок — неделя 2.
        val g = AchievementFacts.steppers(listOf(block(1, 1_000, StepperPlan.forWeek(1))), com.olesya.intervalrun.domain.gym.stepper.setWeek(6))
        assertTrue(g.none { it.planFinished })
        // Свой блок между неделей 4 и первым блоком после плана не мешает: план пройден блоком недели 4.
        val own = com.olesya.intervalrun.domain.gym.stepper.ManualStepper(6, 8, peaks = 4, peakSec = 60, easySec = 90, totalSec = 24 * 60)
        val h = AchievementFacts.steppers(
            listOf(block(1, 1_000, StepperPlan.forWeek(3)), block(2, 2_000, own.plan()), block(3, 3_000, StepperPlan.postCycle(8, 9, 8))),
            com.olesya.intervalrun.domain.gym.stepper.setWeek(5),
        )
        assertEquals(listOf(true, false, false), h.map { it.planFinished })
    }
}
