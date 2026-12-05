package com.olesya.intervalrun.domain.voice

import com.olesya.intervalrun.domain.exercise.Exercise
import com.olesya.intervalrun.domain.gym.RestEvent
import com.olesya.intervalrun.domain.gym.stepper.SegmentKind
import com.olesya.intervalrun.domain.gym.stepper.StepperEvent
import com.olesya.intervalrun.domain.gym.stepper.StepperPlan
import com.olesya.intervalrun.domain.gym.stepper.StepperTrial
import com.olesya.intervalrun.domain.model.Amount
import com.olesya.intervalrun.domain.model.BlockKind
import com.olesya.intervalrun.domain.result.Comparison
import com.olesya.intervalrun.domain.run.RunEvent
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * Собирает фразы из id заранее сгенерированных клипов (тексты — voicegen/clips.py → manifest.json).
 */
object Phrases {
    private const val ENCOURAGE_COUNT = 25
    private var lastEncourage = -1

    fun forEvent(e: RunEvent, rnd: Random): List<String> = when (e) {
        is RunEvent.SegmentStarted -> segmentStarted(e)
        is RunEvent.SegmentEndingSoon -> listOf(endingSoon(e)) + if (e.nextIsFirstFast && e.segment.kind != BlockKind.FAST) listOf("fast_note") else emptyList()
        is RunEvent.FastFinished -> listOf("fast_done")
        is RunEvent.KmPassed -> distance(e.km * 1000) + pace(e.avgPaceSecPerKm)
        RunEvent.Encourage -> listOf(encourage(rnd))
        RunEvent.EasyReminder -> listOf("easy_reminder")
        RunEvent.Finished -> listOf("finished")
        RunEvent.PlanDone -> listOf("plan_done")
    }

    /** Сводка после тренировки. Дробные километры — «N километров M метров» (M до 10 м). */
    fun summary(c: Comparison, weekKm: Double, easyCapReached: Boolean): List<String> {
        val out = mutableListOf<String>()
        when (c) {
            is Comparison.Easy -> {
                out += "sum_today"
                out += distance(kmToMeters(c.km))
                out += pace(c.paceSecPerKm)
                c.deltaMeters?.let { d ->
                    val r = round10(abs(d))
                    out += when {
                        r == 0 -> listOf("sum_same")
                        d > 0 -> listOf("sum_further") + distance(r)
                        else -> listOf("sum_shorter") + distance(r)
                    }
                }
            }
            is Comparison.Interval -> {
                if (c.fast.avgPaceSecPerKm > 0) {
                    out += "sum_fast_pace"
                    out += duration(c.fast.avgPaceSecPerKm)
                }
                c.deltaPaceSec?.let { d ->
                    out += when {
                        d == 0 -> listOf("sum_same")
                        d < 0 -> listOf("sum_faster") + duration(-d, accusative = true)
                        else -> listOf("sum_slower") + duration(d, accusative = true)
                    }
                }
            }
            is Comparison.Other -> {
                out += "sum_today"
                out += distance(kmToMeters(c.km))
                out += pace(c.paceSecPerKm)
            }
        }
        out += "sum_week"
        out += distance(kmToMeters(weekKm))
        if (easyCapReached) out += "sum_cap_goal"
        return out
    }

    /** Таймер упражнений: 10 → «Осталось десять секунд», 3..1 → «три», «два», «один». */
    fun countdown(seconds: Int): List<String> = when {
        seconds == 10 -> listOf("left_10s")
        seconds in 1..3 -> listOf("num_$seconds")
        else -> {
            val s = seconds.coerceAtLeast(0)
            val lead = if (s >= 60) s / 60 else s
            listOf(if (s > 0 && plural(lead) == 0) "left_f" else "left") + duration(s)
        }
    }

    /** Название упражнения + повторы («пятнадцать раз») или время + «на каждую сторону». */
    fun exercise(name: Exercise, reps: Int?): List<String> {
        // У упражнений из библиотеки зала клипа с названием нет — говорим только количество (правки 6, пункт 20).
        val out = if (name.voiced) mutableListOf("ex_${name.id}") else mutableListOf()
        if (reps != null) {
            if (name.baseReps != null) {
                val n = reps.coerceIn(0, 999)
                out += numberClips(n, Gender.M)
                out += "w_times_${plural(n)}"
            } else {
                out += duration(reps)
            }
            if (name.perSide) out += "per_side"
        }
        return out
    }

    /** Отдых между кругами упражнений после бега: «Отдых минута». */
    fun circuitRest(): List<String> = listOf("circuit_rest")

    /** За 10 с до конца отдыха между кругами: «Через десять секунд следующий круг». */
    fun circuitRestTen(): List<String> = listOf("circuit_rest_10s")

    fun resumeRun(): List<String> = listOf("resume_run")

    /** Итог занятия 9 плана интервалов (один раз): «Основа пройдена!». */
    const val BASE_DONE = "plan_base_done"

    fun searchingGps(): List<String> = listOf("searching_gps")

    fun gpsOff(): List<String> = listOf("gps_off")

    /** Принятых точек нет дольше 30 с (правки 6): один раз на потерю. */
    fun gpsLost(): List<String> = listOf("gps_lost")

    /** После потери снова принята точка: один раз. */
    fun gpsBack(): List<String> = listOf("gps_back")

    fun pauseOn(): List<String> = listOf("pause_on")

    /**
     * Таймер отдыха в зале: «Через десять секунд следующий подход» / «Отдых закончился, погнали».
     * [beeps] («Звуковые сигналы») — перед концом отдыха тот же сигнал, что в конце отрезка степпера.
     */
    fun rest(e: RestEvent, beeps: Boolean = false): List<String> = when (e) {
        RestEvent.TEN_LEFT -> listOf("gym_rest_10s")
        RestEvent.DONE -> (if (beeps) listOf(TONE_END) else emptyList()) + "gym_rest_done"
    }

    /** Упражнение на время досчитало до нуля: «Время! Отдыхай» (с [beeps] — сначала два коротких сигнала). */
    fun timedDone(beeps: Boolean = false): List<String> = (if (beeps) listOf(TONE_END) else emptyList()) + "gym_time_done"

    fun pauseOff(): List<String> = listOf("pause_off")

    /** Поддерживающие фразы, подходящие и не для бега (номера enc_NN). */
    private val GYM_ENCOURAGE = listOf(1, 2, 3, 6, 11, 12, 14, 15, 20, 21, 22)
    private var lastGymEncourage = -1

    /**
     * Степпер: «Разминка. Уровень четыре, четыре минуты!», «Уровень восемь, одна минута!»,
     * «Через десять секунд уровень шесть», «Осталось десять секунд…», «Степпер готов!».
     */
    fun stepper(e: StepperEvent, plan: StepperPlan, rnd: Random, beeps: Boolean = false): List<String> {
        val voice = stepperVoice(e, plan, rnd)
        if (!beeps) return voice
        return when (e) {
            is StepperEvent.SegmentStarted -> (if (e.previousEnded) listOf(TONE_END) else emptyList()) + TONE_START + voice
            StepperEvent.Finished -> listOf(TONE_END) + voice
            else -> voice
        }
    }

    /** Сигнал начала отрезка (один высокий) — assets/tones. */
    const val TONE_START = "tone_seg_start"

    /** Сигнал конца отрезка (два коротких) — assets/tones. */
    const val TONE_END = "tone_seg_end"
    val TONES = listOf(TONE_START, TONE_END)

    private fun stepperVoice(e: StepperEvent, plan: StepperPlan, rnd: Random): List<String> = when (e) {
        is StepperEvent.SegmentStarted -> {
            val seg = plan.segments[e.index]
            val lead = when (seg.kind) {
                SegmentKind.WARMUP -> listOf("gym_step_warmup")
                SegmentKind.COOLDOWN -> listOf("gym_step_cooldown")
                else -> emptyList()
            }
            // Пробный блок «Не знаю»: на каждом новом уровне сначала «Прибавь уровень».
            val trial = if (StepperTrial.isTrial(plan) && e.index > 0) listOf("trial_raise") else emptyList()
            lead + trial + "gym_level" + numberClips(seg.level.coerceIn(1, 99), Gender.M) + duration(seg.seconds)
        }
        is StepperEvent.ChangeSoon -> listOf("gym_level_in_10") + numberClips(plan.segments[e.nextIndex].level.coerceIn(1, 99), Gender.M)
        StepperEvent.EndSoon -> listOf("left_10s")
        StepperEvent.Encourage -> {
            var i = rnd.nextInt(GYM_ENCOURAGE.size)
            if (i == lastGymEncourage) i = (i + 1) % GYM_ENCOURAGE.size
            lastGymEncourage = i
            listOf("enc_%02d".format(GYM_ENCOURAGE[i]))
        }
        StepperEvent.Finished -> listOf("gym_stepper_done")
    }

    private fun segmentStarted(e: RunEvent.SegmentStarted): List<String> {
        val seg = e.segment
        val out = mutableListOf<String>()
        when (seg.kind) {
            // Названия отрезков как в её старом приложении (правки 5): «Ускорение, восемьдесят процентов»,
            // «Ускорение, в полную силу», «Бег, спокойно», «Ходьба» + длительность.
            BlockKind.FAST -> {
                // Подсказка про 80% — в конце разминки (SegmentEndingSoon); здесь только если перед ускорением ничего нет.
                if (e.isFirstFast && seg.index == 0) out += "fast_note"
                out += "seg_fast80"
                out += amount(seg.amount)
            }
            BlockKind.SPRINT -> {
                out += "seg_fast100"
                out += amount(seg.amount)
            }
            BlockKind.EASY -> {
                out += if (e.runWalk) "rw_run" else if (seg.repIndex != null) "seg_run" else "easy_go"
                out += amount(seg.amount)
            }
            BlockKind.WALK -> {
                out += if (e.runWalk) "rw_walk" else "seg_walk"
                out += amount(seg.amount)
            }
            BlockKind.WARMUP -> {
                out += "warmup"
                out += amount(seg.amount)
                out += "calm"
            }
            BlockKind.COOLDOWN -> {
                out += "cooldown"
                out += amount(seg.amount)
                out += "calm"
            }
        }
        return out
    }

    /**
     * «Осталось 100 м / 10 с»: на ускорении и в остальных случаях — «дожимай» / «ещё немного»; на восстановлении
     * перед ускорением — «Ещё сто метров спокойно, скоро ускорение»; перед заминкой — «… дальше заминка».
     */
    private fun endingSoon(e: RunEvent.SegmentEndingSoon): String {
        val meters = e.remainingMeters != null
        val recovery = e.segment.kind == BlockKind.EASY && e.segment.repIndex != null
        val speed = e.segment.kind == BlockKind.FAST || e.segment.kind == BlockKind.SPRINT
        val nextSpeed = e.nextKind == BlockKind.FAST || e.nextKind == BlockKind.SPRINT
        return when {
            // Бег с ходьбой: после бега идёт обычная ходьба, а не заминка.
            e.runWalk && e.segment.kind == BlockKind.EASY -> if (meters) "left_100m" else "left_10s"
            // Восстановление или разминка перед ускорением (80 % или 100 %): «скоро ускорение» / «Через десять секунд ускорение».
            !speed && nextSpeed -> if (meters) "left_100m_easy" else "left_10s_easy"
            // Перед заминкой (в плане интервалов — ходьба в конце): «… дальше заминка».
            recovery && (e.nextKind == BlockKind.COOLDOWN || e.nextKind == BlockKind.WALK) ->
                if (meters) "left_100m_calm" else "left_10s_calm"
            // Ходьба-разминка перед бегом: «Через десять секунд бег».
            e.segment.kind == BlockKind.WALK && e.nextKind == BlockKind.EASY && !meters -> "left_10s_run"
            else -> if (meters) "left_100m" else "left_10s"
        }
    }

    private fun encourage(rnd: Random): String {
        var i = rnd.nextInt(ENCOURAGE_COUNT)
        if (i == lastEncourage) i = (i + 1 + rnd.nextInt(ENCOURAGE_COUNT - 1)) % ENCOURAGE_COUNT
        lastEncourage = i
        return "enc_%02d".format(i + 1)
    }

    private fun amount(a: Amount): List<String> = when (a) {
        is Amount.Meters -> distance(a.m)
        is Amount.Seconds -> duration(a.s)
    }

    private fun kmToMeters(km: Double): Int = round10((km * 1000).roundToInt())

    private fun round10(m: Int): Int = (m / 10.0).roundToInt() * 10

    /** Метры → «N километров M метров» (части с нулём опускаются; 0 → «ноль метров»). */
    private fun distance(meters: Int): List<String> {
        val m = meters.coerceIn(0, 999_999)
        if (m == 0) return listOf("num_0", "w_m_2")
        val km = m / 1000
        val rest = m % 1000
        val out = mutableListOf<String>()
        if (km > 0) out += numberClips(km, Gender.M) + "w_km_${plural(km)}"
        if (rest > 0) out += numberClips(rest, Gender.M) + "w_m_${plural(rest)}"
        return out
    }

    /** Секунды → «N минут M секунд» (минуты и секунды женского рода). */
    private fun duration(seconds: Int, accusative: Boolean = false): List<String> {
        val s = seconds.coerceIn(0, 999 * 60 + 59)
        if (s == 0) return listOf("num_0", "w_sec_2")
        val min = s / 60
        val sec = s % 60
        val out = mutableListOf<String>()
        if (min > 0) out += numberClips(min, Gender.F, accusative) + unitWord("min", min, accusative)
        if (sec > 0) out += numberClips(sec, Gender.F, accusative) + unitWord("sec", sec, accusative)
        return out
    }

    private fun unitWord(stem: String, n: Int, accusative: Boolean): String {
        val form = plural(n)
        return if (accusative && form == 0) "w_${stem}_0a" else "w_${stem}_$form"
    }

    /** Темп: «Средний темп» + время на километр; пустой, если темп неизвестен. */
    private fun pace(secPerKm: Int): List<String> {
        if (secPerKm <= 0) return emptyList()
        return listOf("avg_pace") + duration(secPerKm)
    }
}
