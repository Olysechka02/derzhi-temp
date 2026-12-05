package com.olesya.intervalrun.domain.voice

import com.olesya.intervalrun.domain.exercise.ExerciseProgress
import com.olesya.intervalrun.domain.exercise.Exercises
import com.olesya.intervalrun.domain.gym.RestEvent
import com.olesya.intervalrun.domain.gym.stepper.StepperEvent
import com.olesya.intervalrun.domain.gym.stepper.StepperPlan
import com.olesya.intervalrun.domain.gym.stepper.StepperTrial
import com.olesya.intervalrun.domain.gym.stepper.StepperProgress
import com.olesya.intervalrun.domain.gym.stepper.planFor
import com.olesya.intervalrun.domain.model.Amount
import com.olesya.intervalrun.domain.model.BlockKind
import com.olesya.intervalrun.domain.model.ExerciseSet
import com.olesya.intervalrun.domain.model.Segment
import com.olesya.intervalrun.domain.result.Comparison
import com.olesya.intervalrun.domain.result.FastStats
import com.olesya.intervalrun.domain.run.RunEvent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

class PhrasesTest {
    private fun seg(kind: BlockKind, amount: Amount, rep: Int? = null) =
        Segment(0, kind, amount, rep, rep?.let { 5 })

    @Test
    fun pluralRules() {
        val expected = mapOf(1 to 0, 2 to 1, 4 to 1, 5 to 2, 11 to 2, 12 to 2, 21 to 0, 22 to 1, 25 to 2, 111 to 2)
        expected.forEach { (n, form) -> assertEquals("plural($n)", form, plural(n)) }
    }

    @Test
    fun numberClipsGender() {
        assertEquals(listOf("num_1_f"), numberClips(1, Gender.F))
        assertEquals(listOf("num_20", "num_1"), numberClips(21, Gender.M))
        assertEquals(listOf("num_2_f"), numberClips(2, Gender.F))
        assertEquals(listOf("num_400"), numberClips(400, Gender.M))
        assertEquals(listOf("num_0"), numberClips(0, Gender.M))
        assertEquals(listOf("num_200", "num_40", "num_1_f"), numberClips(241, Gender.F))
        assertEquals(listOf("num_100", "num_12"), numberClips(112, Gender.M))
    }

    @Test
    fun kmPhrase() {
        assertEquals(
            listOf("num_5", "w_km_2", "avg_pace", "num_7", "w_min_2", "num_20", "w_sec_2"),
            Phrases.forEvent(RunEvent.KmPassed(5, 440), Random(1)),
        )
        assertEquals(
            listOf("num_1", "w_km_0", "avg_pace", "num_7", "w_min_2", "num_1_f", "w_sec_0"),
            Phrases.forEvent(RunEvent.KmPassed(1, 421), Random(1)),
        )
    }

    @Test
    fun firstFastHasNote() {
        val first = Phrases.forEvent(RunEvent.SegmentStarted(seg(BlockKind.FAST, Amount.Meters(400), 1), true), Random(1))
        assertEquals(listOf("fast_note", "seg_fast80", "num_400", "w_m_2"), first)
        val other = Phrases.forEvent(RunEvent.SegmentStarted(seg(BlockKind.FAST, Amount.Meters(400), 2), false), Random(1))
        assertEquals(listOf("seg_fast80", "num_400", "w_m_2"), other)
        // После разминки подсказка звучит в её последние 10 с, а не перед «Ускоряйся!».
        val afterWarmup = Segment(1, BlockKind.FAST, Amount.Seconds(30), 1, 6)
        assertEquals(listOf("seg_fast80", "num_30", "w_sec_2"), Phrases.forEvent(RunEvent.SegmentStarted(afterWarmup, true), Random(1)))
        val warm = seg(BlockKind.WARMUP, Amount.Seconds(600))
        assertEquals(
            listOf("left_10s_easy", "fast_note"),
            Phrases.forEvent(RunEvent.SegmentEndingSoon(warm, null, 10, BlockKind.FAST, nextIsFirstFast = true), Random(1)),
        )
        // Разминка перед ускорением — «Через десять секунд ускорение»; перед заминкой/концом — как было.
        assertEquals(listOf("left_10s"), Phrases.forEvent(RunEvent.SegmentEndingSoon(warm, null, 10, BlockKind.EASY), Random(1)))
        assertEquals(listOf("circuit_rest_10s"), Phrases.circuitRestTen())
    }

    @Test
    fun segmentTemplates() {
        val r = Random(1)
        assertEquals(
            listOf("seg_run", "num_200", "w_m_2"),
            Phrases.forEvent(RunEvent.SegmentStarted(seg(BlockKind.EASY, Amount.Meters(200), 1), false), r),
        )
        assertEquals(
            listOf("warmup", "num_10", "w_min_2", "calm"),
            Phrases.forEvent(RunEvent.SegmentStarted(seg(BlockKind.WARMUP, Amount.Seconds(600)), false), r),
        )
        assertEquals(
            listOf("cooldown", "num_5", "w_min_2", "calm"),
            Phrases.forEvent(RunEvent.SegmentStarted(seg(BlockKind.COOLDOWN, Amount.Seconds(300)), false), r),
        )
        assertEquals(
            listOf("easy_go", "num_6", "w_km_2"),
            Phrases.forEvent(RunEvent.SegmentStarted(seg(BlockKind.EASY, Amount.Meters(6000)), false), r),
        )
        assertEquals(
            listOf("left_100m"),
            Phrases.forEvent(RunEvent.SegmentEndingSoon(seg(BlockKind.FAST, Amount.Meters(400)), 100, null), r),
        )
        assertEquals(
            listOf("left_10s"),
            Phrases.forEvent(RunEvent.SegmentEndingSoon(seg(BlockKind.WARMUP, Amount.Seconds(600)), null, 10), r),
        )
        assertEquals(listOf("fast_done"), Phrases.forEvent(RunEvent.FastFinished(seg(BlockKind.FAST, Amount.Meters(400))), r))
        assertEquals(listOf("easy_reminder"), Phrases.forEvent(RunEvent.EasyReminder, r))
    }

    @Test
    fun runWalkSegmentNames() {
        // Бег с ходьбой: «Побежали» / «Идём шагом» + длительность; перед концом бега — обычное «осталось десять секунд».
        val r = Random(1)
        assertEquals(
            listOf("rw_run", "num_1_f", "w_min_0"),
            Phrases.forEvent(RunEvent.SegmentStarted(seg(BlockKind.EASY, Amount.Seconds(60), 1), false, runWalk = true), r),
        )
        assertEquals(
            listOf("rw_walk", "num_2_f", "w_min_1"),
            Phrases.forEvent(RunEvent.SegmentStarted(seg(BlockKind.WALK, Amount.Seconds(120), 1), false, runWalk = true), r),
        )
        assertEquals(
            listOf("left_10s"),
            Phrases.forEvent(RunEvent.SegmentEndingSoon(seg(BlockKind.EASY, Amount.Seconds(60), 1), null, 10, BlockKind.WALK, runWalk = true), r),
        )
        assertEquals(
            listOf("left_10s_run"),
            Phrases.forEvent(RunEvent.SegmentEndingSoon(seg(BlockKind.WALK, Amount.Seconds(120), 1), null, 10, BlockKind.EASY, runWalk = true), r),
        )
        // Без флага — как раньше.
        assertEquals(listOf("seg_walk", "num_2_f", "w_min_1"), Phrases.forEvent(RunEvent.SegmentStarted(seg(BlockKind.WALK, Amount.Seconds(120), 1), false), r))
    }

    @Test
    fun intervalPlanSegmentNames() {
        // Как в её старом приложении: «Ходьба», «Бег, спокойно», «Ускорение, восемьдесят процентов», «… в полную силу».
        val r = Random(1)
        assertEquals(listOf("seg_walk", "num_5", "w_min_2"), Phrases.forEvent(RunEvent.SegmentStarted(seg(BlockKind.WALK, Amount.Seconds(300)), false), r))
        assertEquals(
            listOf("seg_run", "num_2_f", "w_min_1", "num_30", "w_sec_2"),
            Phrases.forEvent(RunEvent.SegmentStarted(seg(BlockKind.EASY, Amount.Seconds(150), 1), false), r),
        )
        assertEquals(listOf("seg_fast80", "num_30", "w_sec_2"), Phrases.forEvent(RunEvent.SegmentStarted(seg(BlockKind.FAST, Amount.Seconds(30), 1), false), r))
        assertEquals(
            listOf("seg_fast100", "num_1_f", "w_min_0", "num_15", "w_sec_2"),
            Phrases.forEvent(RunEvent.SegmentStarted(seg(BlockKind.SPRINT, Amount.Seconds(75), 1), false), r),
        )
        assertEquals(listOf("fast_done"), Phrases.forEvent(RunEvent.FastFinished(seg(BlockKind.SPRINT, Amount.Seconds(30), 1)), r))
        // За 10 с: бег → 100 % — «Через десять секунд ускорение»; ходьба → бег — «Через десять секунд бег»;
        // последний бег → ходьба в конце — «Через десять секунд заминка»; 100 % → ходьба — «Осталось десять секунд…».
        val run = seg(BlockKind.EASY, Amount.Seconds(150), 1)
        assertEquals(listOf("left_10s_easy"), Phrases.forEvent(RunEvent.SegmentEndingSoon(run, null, 10, BlockKind.SPRINT), r))
        assertEquals(listOf("left_10s_run"), Phrases.forEvent(RunEvent.SegmentEndingSoon(seg(BlockKind.WALK, Amount.Seconds(300)), null, 10, BlockKind.EASY), r))
        assertEquals(listOf("left_10s_calm"), Phrases.forEvent(RunEvent.SegmentEndingSoon(run, null, 10, BlockKind.WALK), r))
        assertEquals(listOf("left_10s"), Phrases.forEvent(RunEvent.SegmentEndingSoon(seg(BlockKind.SPRINT, Amount.Seconds(30), 1), null, 10, BlockKind.WALK), r))
    }

    @Test
    fun summaryTemplates() {
        assertEquals(
            listOf(
                "sum_today", "num_6", "w_km_2", "num_300", "w_m_2",
                "avg_pace", "num_7", "w_min_2", "num_10", "w_sec_2",
                "sum_further", "num_500", "w_m_2",
                "sum_week", "num_12", "w_km_2", "num_300", "w_m_2",
                "sum_cap_goal",
            ),
            Phrases.summary(Comparison.Easy(6.3, 430, 500), 12.3, easyCapReached = true),
        )
        assertEquals(
            listOf(
                "sum_fast_pace", "num_5", "w_min_2", "num_20", "w_sec_2",
                "sum_faster", "num_20", "num_1_fa", "w_sec_0a",
                "sum_week", "num_5", "w_km_2",
            ),
            Phrases.summary(Comparison.Interval(FastStats(320, 330, 2), -21), 5.0, easyCapReached = false),
        )
        // 4.996 km rounds to 5 km exactly; 2 m difference rounds to "same"
        assertEquals(
            listOf("sum_today", "num_5", "w_km_2", "avg_pace", "num_7", "w_min_2", "sum_same", "sum_week", "num_5", "w_km_2"),
            Phrases.summary(Comparison.Easy(4.996, 420, -2), 4.996, easyCapReached = false),
        )
    }

    @Test
    fun exerciseAndCountdown() {
        val ex = Exercises.session(Exercises.initial(ExerciseSet.KNEE)).circuit
        val lunge = ex.first { it.first.id == "reverse_lunge" }.first
        assertEquals(listOf("ex_reverse_lunge", "num_10", "w_times_2", "per_side"), Phrases.exercise(lunge, 10))
        val bridge = ex.first { it.first.id == "bench_glute_bridge" }.first
        assertEquals(listOf("ex_bench_glute_bridge", "num_20", "num_2", "w_times_1"), Phrases.exercise(bridge, 22))
        assertEquals(listOf("ex_bench_glute_bridge"), Phrases.exercise(bridge, null))
        val plank = Exercises.session(Exercises.initial(ExerciseSet.STRENGTH)).finishers.first().first
        assertEquals(listOf("ex_plank", "num_1_f", "w_min_0", "num_10", "w_sec_2"), Phrases.exercise(plank, 70))
        assertEquals(listOf("left_10s"), Phrases.countdown(10))
        assertEquals(listOf("num_3"), Phrases.countdown(3))
        assertEquals(listOf("num_1"), Phrases.countdown(1))
        assertEquals(listOf("left", "num_30", "w_sec_2"), Phrases.countdown(30))
        assertEquals(listOf("left_f", "num_20", "num_1_f", "w_sec_0"), Phrases.countdown(21))
    }

    @Test
    fun encourageNoRepeat() {
        val r = Random(42)
        val clips = List(50) { Phrases.forEvent(RunEvent.Encourage, r) }
        clips.forEach { assertEquals(1, it.size); assertTrue(it[0].matches(Regex("enc_(0[1-9]|1\\d|2[0-5])"))) }
        clips.zipWithNext().forEach { (a, b) -> assertNotEquals(a, b) }
    }

    @Test
    fun allClipsExist() {
        val manifest = File("src/main/assets/voice/manifest.json")
        assertTrue("manifest missing: ${manifest.absolutePath}", manifest.exists())
        val ids = Json.parseToJsonElement(manifest.readText()).jsonObject["clips"]!!.jsonArray
            .map { it.jsonObject["id"]!!.jsonPrimitive.content }.toSet()

        val used = mutableSetOf<String>()
        val r = Random(7)
        val amounts = (0..999).flatMap { listOf(Amount.Meters(it), Amount.Seconds(it)) } +
            listOf(Amount.Meters(1000), Amount.Meters(5500), Amount.Meters(10000), Amount.Seconds(3600), Amount.Seconds(5999))
        for (kind in BlockKind.entries) for (a in amounts) for (rep in listOf(null, 1)) for (first in listOf(true, false)) {
            used += Phrases.forEvent(RunEvent.SegmentStarted(seg(kind, a, rep), first), r)
            used += Phrases.forEvent(RunEvent.SegmentStarted(seg(kind, a, rep), first, runWalk = true), r)
        }
        used += Phrases.forEvent(RunEvent.SegmentEndingSoon(seg(BlockKind.FAST, Amount.Meters(400)), 100, null), r)
        used += Phrases.forEvent(RunEvent.SegmentEndingSoon(seg(BlockKind.WARMUP, Amount.Seconds(600)), null, 10), r)
        for (next in BlockKind.entries + listOf(null)) for (rep in listOf(null, 1)) {
            used += Phrases.forEvent(RunEvent.SegmentEndingSoon(seg(BlockKind.EASY, Amount.Meters(400), rep), 100, null, next), r)
            used += Phrases.forEvent(RunEvent.SegmentEndingSoon(seg(BlockKind.EASY, Amount.Seconds(90), rep), null, 10, next), r)
        }
        for (kind in BlockKind.entries) for (next in BlockKind.entries + listOf(null)) {
            used += Phrases.forEvent(RunEvent.SegmentEndingSoon(seg(kind, Amount.Seconds(300), 1), null, 10, next), r)
            used += Phrases.forEvent(RunEvent.SegmentEndingSoon(seg(kind, Amount.Meters(400), 1), 100, null, next), r)
        }
        used += Phrases.BASE_DONE
        used += Phrases.circuitRest()
        used += Phrases.circuitRestTen()
        for (first in listOf(true, false)) used += Phrases.forEvent(
            RunEvent.SegmentEndingSoon(seg(BlockKind.WARMUP, Amount.Seconds(600)), null, 10, BlockKind.FAST, first), r,
        )
        used += Phrases.forEvent(RunEvent.FastFinished(seg(BlockKind.FAST, Amount.Meters(400))), r)
        for (km in 0..999) used += Phrases.forEvent(RunEvent.KmPassed(km, km * 7), r)
        for (pace in 0..999) used += Phrases.forEvent(RunEvent.KmPassed(1, pace), r)
        repeat(500) { used += Phrases.forEvent(RunEvent.Encourage, r) }
        used += Phrases.forEvent(RunEvent.EasyReminder, r)
        used += Phrases.forEvent(RunEvent.Finished, r)
        for (n in 0..999) {
            used += Phrases.countdown(n)
            val km = n / 37.0
            val d = n * 3 - 1500
            used += Phrases.summary(Comparison.Easy(km, n, d), km, n % 2 == 0)
            used += Phrases.summary(Comparison.Easy(km, n, null), km, false)
            used += Phrases.summary(Comparison.Interval(FastStats(n, n, 0), n - 500), km, false)
            used += Phrases.summary(Comparison.Interval(FastStats(n, n, 0), null), km, false)
            used += Phrases.summary(Comparison.Other(km, n), km, false)
        }
        for (set in ExerciseSet.entries) {
            val s = Exercises.session(ExerciseProgress(set, 0, 0, 2, 99))
            for ((ex, _) in s.circuit + s.finishers + s.stretch) {
                used += Phrases.exercise(ex, null)
                for (n in 0..999) used += Phrases.exercise(ex, n)
            }
        }
        used += Phrases.resumeRun()
        used += Phrases.searchingGps()
        used += Phrases.gpsOff()
        used += Phrases.gpsLost()
        used += Phrases.gpsBack()
        used += Phrases.pauseOn()
        used += Phrases.pauseOff()
        for (e in RestEvent.entries) used += Phrases.rest(e)
        used += Phrases.timedDone()
        val stepperPlans = (0 until StepperPlan.WEEKS).map { StepperPlan.forWeek(it) } +
            (7..10).flatMap { st -> (9..12).map { pk -> StepperPlan.postCycle(st, pk, 10) } } + StepperTrial.plan
        for (p in stepperPlans) {
            p.segments.indices.forEach { i ->
                used += Phrases.stepper(StepperEvent.SegmentStarted(i), p, r)
                used += Phrases.stepper(StepperEvent.ChangeSoon(i), p, r)
            }
            used += Phrases.stepper(StepperEvent.EndSoon, p, r)
            used += Phrases.stepper(StepperEvent.Finished, p, r)
        }
        repeat(200) { used += Phrases.stepper(StepperEvent.Encourage, planFor(StepperProgress()), r) }

        val missing = used - ids
        assertTrue("clips missing in manifest: ${missing.sorted()}", missing.isEmpty())
    }

    @Test
    fun trialBlockAsksToRaiseTheLevelEveryTwoMinutes() {
        val p = StepperTrial.plan
        val r = Random(1)
        assertEquals(listOf("gym_level", "num_1", "num_2_f", "w_min_1"), Phrases.stepper(StepperEvent.SegmentStarted(0), p, r))
        assertEquals(listOf("trial_raise", "gym_level", "num_3", "num_2_f", "w_min_1"), Phrases.stepper(StepperEvent.SegmentStarted(2), p, r))
        assertEquals(listOf("gym_level_in_10", "num_2"), Phrases.stepper(StepperEvent.ChangeSoon(1), p, r))
        // Обычный блок «прибавь» не говорит.
        assertEquals(listOf("gym_level", "num_8", "num_1_f", "w_min_0"), Phrases.stepper(StepperEvent.SegmentStarted(2), StepperPlan.forWeek(1), r))
    }

    @Test
    fun stepperClips() {
        val p = StepperPlan.forWeek(1)
        val r = Random(1)
        assertEquals(
            listOf("gym_step_warmup", "gym_level", "num_4", "num_4", "w_min_1"),
            Phrases.stepper(StepperEvent.SegmentStarted(0), p, r),
        )
        assertEquals(listOf("gym_level", "num_8", "num_1_f", "w_min_0"), Phrases.stepper(StepperEvent.SegmentStarted(2), p, r))
        assertEquals(listOf("gym_level_in_10", "num_6"), Phrases.stepper(StepperEvent.ChangeSoon(3), p, r))
        assertEquals(listOf("gym_step_cooldown", "gym_level", "num_4", "num_3", "w_min_1"), Phrases.stepper(StepperEvent.SegmentStarted(12), p, r))
        assertEquals(listOf("gym_stepper_done"), Phrases.stepper(StepperEvent.Finished, p, r))
        val w3 = StepperPlan.forWeek(2)
        assertEquals(listOf("gym_level", "num_6", "num_1_f", "w_min_0", "num_30", "w_sec_2"), Phrases.stepper(StepperEvent.SegmentStarted(3), w3, r))
    }

    @Test
    fun stepperBeepsFrameSegments() {
        val p = StepperPlan.forWeek(1)
        val r = Random(1)
        // Первый отрезок: один высокий сигнал, потом голос.
        assertEquals(
            listOf("tone_seg_start", "gym_step_warmup", "gym_level", "num_4", "num_4", "w_min_1"),
            Phrases.stepper(StepperEvent.SegmentStarted(0), p, r, beeps = true),
        )
        // Смена отрезка: два коротких (конец), один высокий (начало), голос.
        assertEquals(
            listOf("tone_seg_end", "tone_seg_start", "gym_level", "num_8", "num_1_f", "w_min_0"),
            Phrases.stepper(StepperEvent.SegmentStarted(2, previousEnded = true), p, r, beeps = true),
        )
        // Конец плана: два коротких и «Степпер готов!».
        assertEquals(listOf("tone_seg_end", "gym_stepper_done"), Phrases.stepper(StepperEvent.Finished, p, r, beeps = true))
        // Предупреждения и поддержка — без сигналов; выключено — только голос.
        assertEquals(listOf("gym_level_in_10", "num_6"), Phrases.stepper(StepperEvent.ChangeSoon(3), p, r, beeps = true))
        assertEquals(
            listOf("gym_level", "num_8", "num_1_f", "w_min_0"),
            Phrases.stepper(StepperEvent.SegmentStarted(2, previousEnded = true), p, r, beeps = false),
        )
    }

    @Test
    fun toneFilesExist() {
        for (id in Phrases.TONES) assertTrue(id, File("src/main/assets/tones/$id.ogg").exists())
    }

    @Test
    fun recoveryEndingSoonHasOwnPhrase() {
        val r = Random(3)
        val rec = Segment(4, BlockKind.EASY, Amount.Meters(400), 2, 6)
        val recT = Segment(4, BlockKind.EASY, Amount.Seconds(90), 2, 6)
        // Ускорение — как было.
        assertEquals(listOf("left_100m"), Phrases.forEvent(RunEvent.SegmentEndingSoon(seg(BlockKind.FAST, Amount.Meters(400)), 100, null, BlockKind.EASY), r))
        // Восстановление перед ускорением: «Ещё сто метров спокойно, скоро ускорение» / «Через десять секунд ускорение».
        assertEquals(listOf("left_100m_easy"), Phrases.forEvent(RunEvent.SegmentEndingSoon(rec, 100, null, BlockKind.FAST), r))
        assertEquals(listOf("left_10s_easy"), Phrases.forEvent(RunEvent.SegmentEndingSoon(recT, null, 10, BlockKind.FAST), r))
        // Последнее восстановление перед заминкой.
        assertEquals(listOf("left_100m_calm"), Phrases.forEvent(RunEvent.SegmentEndingSoon(rec, 100, null, BlockKind.COOLDOWN), r))
        assertEquals(listOf("left_10s_calm"), Phrases.forEvent(RunEvent.SegmentEndingSoon(recT, null, 10, BlockKind.COOLDOWN), r))
        // Спокойный бег целиком — без «скоро ускорение».
        assertEquals(listOf("left_100m"), Phrases.forEvent(RunEvent.SegmentEndingSoon(seg(BlockKind.EASY, Amount.Meters(5000)), 100, null), r))
        assertEquals(listOf("circuit_rest"), Phrases.circuitRest())
    }

    @Test
    fun clipTextsAvoidRiskyWords() {
        // «чуть-чуть» Silero читает как «чуд-чуть»; слова через дефис — тоже риск.
        val texts = Json.parseToJsonElement(File("src/main/assets/voice/manifest.json").readText()).jsonObject["clips"]!!.jsonArray
            .map { it.jsonObject["text"]!!.jsonPrimitive.content }
        assertTrue(texts.none { "чуть" in it })
        assertTrue(texts.filter { Regex("\\p{L}-\\p{L}").containsMatchIn(it) }.toString(), texts.none { Regex("\\p{L}-\\p{L}").containsMatchIn(it) })
    }

    @Test
    fun restClips() {
        assertEquals(listOf("gym_rest_10s"), Phrases.rest(RestEvent.TEN_LEFT))
        assertEquals(listOf("gym_rest_done"), Phrases.rest(RestEvent.DONE))
        assertEquals(listOf("gym_time_done"), Phrases.timedDone())
        // «Звуковые сигналы»: конец отдыха и конец планки — два коротких, как в конце отрезка степпера, потом голос.
        assertEquals(listOf(Phrases.TONE_END, "gym_rest_done"), Phrases.rest(RestEvent.DONE, beeps = true))
        assertEquals(listOf("gym_rest_10s"), Phrases.rest(RestEvent.TEN_LEFT, beeps = true))
        assertEquals(listOf(Phrases.TONE_END, "gym_time_done"), Phrases.timedDone(beeps = true))
    }
}
