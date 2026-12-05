package com.olesya.intervalrun.domain.gym.stepper

import kotlinx.serialization.Serializable

enum class Feel { EASY, NORMAL, HARD }

/**
 * weekIndex 0..3 = week templates; >= 4 = post-cycle (plan from steady/peak/intervals).
 * postCycleStep = which option the next post-cycle advance tries first (0 steady, 1 peak, 2 interval).
 */
@Serializable
data class StepperProgress(
    val weekIndex: Int = 0,
    val successStreak: Int = 0,
    val failStreak: Int = 0,
    val postCycleStep: Int = 0,
    val steadyLevel: Int = 7,
    val peakLevel: Int = 9,
    val intervals: Int = 8,
    /** Своя программа (правки 6): пока не null — план строится по ней, недели и уровни выше ждут «Сбросить к авто». */
    val manual: ManualStepper? = null,
    /** Какой шаг своей программы следующий (0 ровный уровень, 1 уровень пика, 2 число пиков). */
    val manualStep: Int = 0,
    /**
     * Уровень сопротивления тренажёра, на котором можно идти 10 минут и разговаривать (у Олеси 6). Планы недель
     * заданы для 6 и сдвигаются на разницу ([StepperPlan.shifted]); уровни не ниже 1.
     */
    val baseLevel: Int = DEFAULT_BASE_LEVEL,
)

/** Базовый уровень по умолчанию — тот, для которого заданы шаблоны недель (у Олеси). */
const val DEFAULT_BASE_LEVEL = 6
const val MAX_BASE_LEVEL = 20

const val MAX_STEADY = 10
const val MAX_PEAK = 12
const val MAX_INTERVALS = 10
private const val BASE_STEADY = 7
private const val BASE_PEAK = 9
private const val BASE_INTERVALS = 8
const val SUCCESS_PULSE = 150
const val FAIL_PULSE = 155

fun planFor(state: StepperProgress): StepperPlan = state.manual?.plan() ?: (
    if (state.weekIndex < StepperPlan.WEEKS) StepperPlan.forWeek(state.weekIndex)
    else StepperPlan.postCycle(state.steadyLevel, state.peakLevel, state.intervals)
    ).shifted(state.baseLevel - DEFAULT_BASE_LEVEL)

/** Как засчитывается блок для прогрессии. */
enum class Outcome { SUCCESS, NEUTRAL, FAIL }

/** Блок короче этой доли плана не засчитывается (в процент не идёт, ответ нейтральный). */
const val COMPLETE_SHARE = 0.8

/** Блок пройден не меньше чем на 80% плана по времени. */
fun isComplete(plan: StepperPlan, actualSeconds: Int): Boolean =
    plan.totalSeconds > 0 && actualSeconds >= plan.totalSeconds * COMPLETE_SHARE - 1e-9

/**
 * Единственная классификация блока (её используют и [next], и подписи на экране):
 * без пульса — всегда нейтрально (блок без пульса неудачей не бывает); «Тяжело» или пульс > 155 — неудача;
 * пульс ≤ 150 и не «Тяжело» — удача; 151–155 — нейтрально. Неполный блок ([complete] false) — всегда нейтрально.
 */
fun classify(feedback: Feel, avgPulse: Int?, complete: Boolean = true, limits: PulseLimits = PulseLimits.LEGACY): Outcome = when {
    !complete || avgPulse == null -> Outcome.NEUTRAL
    feedback == Feel.HARD || avgPulse > limits.fail -> Outcome.FAIL
    avgPulse <= limits.success -> Outcome.SUCCESS
    else -> Outcome.NEUTRAL
}

/** Call only when the stepper was actually done; a skipped stepper keeps the state as is. */
fun next(state: StepperProgress, feedback: Feel, avgPulse: Int?, complete: Boolean = true, limits: PulseLimits = PulseLimits.LEGACY): StepperProgress {
    val outcome = classify(feedback, avgPulse, complete, limits)
    return when (outcome) {
        Outcome.SUCCESS -> {
            val s = state.successStreak + 1
            val upd = state.copy(successStreak = s, failStreak = 0)
            if (s >= 2) advanced(upd.copy(successStreak = 0)) else upd
        }
        Outcome.FAIL -> {
            val f = state.failStreak + 1
            val upd = state.copy(successStreak = 0, failStreak = f)
            if (f >= 2) steppedBack(upd.copy(failStreak = 0)) else upd
        }
        // Нет пульса или блок короче 80% — блока для серий как будто не было (правки 6: раньше он обнулял серию
        // удачных, и «два подряд» не набирались). Измеренные 151..155 — ни то ни сё: серии прерываются.
        Outcome.NEUTRAL ->
            if (avgPulse == null || !complete) state else state.copy(successStreak = 0, failStreak = 0)
    }
}

/**
 * One step back. Weeks: previous week (floor at week 1). Post-cycle: undo the most recent increment
 * (walking the rotation backwards; the undone option is tried first on the next advance);
 * nothing above the week-4 levels left → back to the week-4 template.
 */
private fun stepBack(s: StepperProgress): StepperProgress {
    if (s.weekIndex < StepperPlan.WEEKS) return s.copy(weekIndex = maxOf(0, s.weekIndex - 1))
    for (i in 1..3) {
        val opt = (s.postCycleStep - i + 3) % 3
        val r = when (opt) {
            0 -> if (s.steadyLevel > BASE_STEADY) s.copy(steadyLevel = s.steadyLevel - 1, postCycleStep = opt) else null
            1 -> if (s.peakLevel > BASE_PEAK) s.copy(peakLevel = s.peakLevel - 1, postCycleStep = opt) else null
            else -> if (s.intervals > BASE_INTERVALS) s.copy(intervals = s.intervals - 1, postCycleStep = opt) else null
        } ?: continue
        // Откатили последнюю прибавку — это ровно неделя 4 (правки 6: раньше оставалось «после плана» с тем же планом).
        return if (weekNumber(r) <= StepperPlan.WEEKS) r.copy(weekIndex = StepperPlan.WEEKS - 1, postCycleStep = 0) else r
    }
    return s.copy(
        weekIndex = StepperPlan.WEEKS - 1, postCycleStep = 0,
        steadyLevel = BASE_STEADY, peakLevel = BASE_PEAK, intervals = BASE_INTERVALS,
    )
}

private fun advance(s: StepperProgress): StepperProgress {
    if (s.weekIndex < StepperPlan.WEEKS - 1) return s.copy(weekIndex = s.weekIndex + 1)
    val base = if (s.weekIndex == StepperPlan.WEEKS - 1) {
        s.copy(weekIndex = StepperPlan.WEEKS, postCycleStep = 0, steadyLevel = BASE_STEADY, peakLevel = BASE_PEAK, intervals = BASE_INTERVALS)
    } else {
        s
    }
    for (i in 0 until 3) {
        val opt = (base.postCycleStep + i) % 3
        val ptr = (opt + 1) % 3
        when (opt) {
            0 -> if (base.steadyLevel < MAX_STEADY) {
                return base.copy(steadyLevel = base.steadyLevel + 1, postCycleStep = ptr)
            }
            1 -> if (base.peakLevel < MAX_PEAK) {
                return base.copy(peakLevel = base.peakLevel + 1, postCycleStep = ptr)
            }
            else -> if (base.intervals < MAX_INTERVALS &&
                StepperPlan.postCycle(base.steadyLevel, base.peakLevel, base.intervals + 1).totalSeconds <=
                StepperPlan.MAX_SECONDS
            ) {
                return base.copy(intervals = base.intervals + 1, postCycleStep = ptr)
            }
        }
    }
    return base
}

/** Шаг вперёд (после двух удачных подряд): авто-план или своя программа. Некуда — то же состояние. */
fun advanced(s: StepperProgress): StepperProgress {
    val m = s.manual ?: return advance(s)
    for (i in 0 until 3) {
        val opt = (s.manualStep + i) % 3
        val cand = when (opt) {
            0 -> if (m.steadyLevel < ManualStepper.MAX_LEVEL - 1) {
                m.copy(steadyLevel = m.steadyLevel + 1, peakLevel = maxOf(m.peakLevel, m.steadyLevel + 2))
            } else {
                null
            }
            1 -> if (m.peaks > 0 && m.peakLevel < ManualStepper.MAX_LEVEL) m.copy(peakLevel = m.peakLevel + 1) else null
            else -> m.copy(peaks = m.peaks + 1, totalSec = m.totalSec + m.peakSec + m.easySec).coerced()
                .takeIf { it.peaks == m.peaks + 1 }
        } ?: continue
        return s.copy(manual = cand, manualStep = (opt + 1) % 3)
    }
    return s
}

/** Шаг назад (после двух тяжёлых подряд): авто-план или своя программа. Некуда — то же состояние. */
fun steppedBack(s: StepperProgress): StepperProgress {
    val m = s.manual ?: return stepBack(s)
    for (i in 1..3) {
        val opt = (s.manualStep - i + 3) % 3
        val cand = when (opt) {
            0 -> if (m.steadyLevel > ManualStepper.MIN_LEVEL) m.copy(steadyLevel = m.steadyLevel - 1) else null
            1 -> if (m.peaks > 0 && m.peakLevel > m.steadyLevel + 1) m.copy(peakLevel = m.peakLevel - 1) else null
            else -> if (m.peaks > 0) m.copy(peaks = m.peaks - 1, totalSec = m.totalSec - m.peakSec - m.easySec).coerced() else null
        } ?: continue
        return s.copy(manual = cand, manualStep = opt)
    }
    return s
}

/** Последняя неделя авто-плана: 4 недели цикла + все прибавки после него (ровный 7→10, пик 9→12, пиков 8→10). */
const val MAX_WEEK = StepperPlan.WEEKS + (MAX_STEADY - BASE_STEADY) + (MAX_PEAK - BASE_PEAK) + (MAX_INTERVALS - BASE_INTERVALS)

/**
 * Номер недели авто-плана (1..[MAX_WEEK]): после цикла каждая прибавка — следующая неделя
 * (неделя 5 = ровный уровень 8). Своя программа номер не меняет — он ждёт «Сбросить к авто».
 */
fun weekNumber(s: StepperProgress): Int =
    if (s.weekIndex < StepperPlan.WEEKS) s.weekIndex + 1
    else StepperPlan.WEEKS + (s.steadyLevel - BASE_STEADY) + (s.peakLevel - BASE_PEAK) + (s.intervals - BASE_INTERVALS)

/**
 * Неделя плана степпера выставлена вручную (1..[MAX_WEEK], за пределами — ближайшая): серии успехов и неудач
 * сбрасываются, своя программа снимается, дальше прогрессия идёт от этой недели. Недели после 4-й — те же
 * шаги, что делает сама прогрессия (правки 6: раньше вручную ставились только 1–4, и на 5-ю было не вернуться).
 */
fun setWeek(week: Int, baseLevel: Int = DEFAULT_BASE_LEVEL): StepperProgress {
    val w = week.coerceIn(1, MAX_WEEK)
    var s = StepperProgress(weekIndex = minOf(w, StepperPlan.WEEKS) - 1, baseLevel = baseLevel.coerceIn(1, MAX_BASE_LEVEL))
    repeat(w - StepperPlan.WEEKS) { s = advance(s) }
    return s
}

/** Своя программа [m]: план — по ней, серии с нуля; неделя и уровни авто-плана сохраняются до «Сбросить к авто». */
fun withManual(state: StepperProgress, m: ManualStepper): StepperProgress =
    state.copy(manual = m.coerced(), manualStep = 0, successStreak = 0, failStreak = 0)

/** «Сбросить к авто»: своя программа снята, план — снова по неделе, серии с нуля. */
fun resetToAuto(state: StepperProgress): StepperProgress =
    state.copy(manual = null, manualStep = 0, successStreak = 0, failStreak = 0)

/**
 * Своя программа степпера: разминка 4 мин и заминка 3 мин — как в плане; между ними ровная часть на
 * [steadyLevel], потом [peaks] пиков по [peakSec] на [peakLevel] с лёгкими отрезками по [easySec] (уровень ниже
 * ровного). [totalSec] — весь блок: что остаётся сверх пиков — ровная часть (от 1 мин; от 6 мин — последние
 * 3 мин после пиков, как на неделе 4).
 */
@Serializable
data class ManualStepper(
    val steadyLevel: Int,
    val peakLevel: Int,
    val peaks: Int,
    val peakSec: Int,
    val easySec: Int,
    val totalSec: Int,
) {
    /** Меньше блок не бывает: разминка, заминка, пики и минута ровной части. */
    val minTotalSec: Int get() = FIXED_SEC + peaks * (peakSec + easySec) + MIN_LEAD_SEC

    /** Значения в допустимых границах; длительность — не меньше [minTotalSec] и не больше 35 минут (лишние пики убираются). */
    fun coerced(): ManualStepper {
        val steady = steadyLevel.coerceIn(MIN_LEVEL, MAX_LEVEL - 1)
        var m = copy(
            steadyLevel = steady,
            peakLevel = peakLevel.coerceIn(steady + 1, MAX_LEVEL),
            peaks = peaks.coerceIn(0, MAX_PEAKS),
            peakSec = peakSec.coerceIn(MIN_PART_SEC, MAX_PEAK_SEC),
            easySec = easySec.coerceIn(MIN_PART_SEC, MAX_EASY_SEC),
        )
        while (m.peaks > 0 && m.minTotalSec > StepperPlan.MAX_SECONDS) m = m.copy(peaks = m.peaks - 1)
        return m.copy(totalSec = totalSec.coerceIn(m.minTotalSec, StepperPlan.MAX_SECONDS))
    }

    fun plan(): StepperPlan {
        val m = coerced()
        val rest = m.totalSec - FIXED_SEC - m.peaks * (m.peakSec + m.easySec)
        val tail = if (m.peaks > 0 && rest >= TAIL_FROM_SEC) TAIL_SEC else 0
        val easyLevel = (m.steadyLevel - 1).coerceAtLeast(1)
        val segs = mutableListOf(
            StepperSegment(if (m.steadyLevel >= 7) 5 else minOf(4, easyLevel), WARMUP_SEC, SegmentKind.WARMUP),
            StepperSegment(m.steadyLevel, rest - tail, SegmentKind.STEADY),
        )
        repeat(m.peaks) {
            segs += StepperSegment(m.peakLevel, m.peakSec, SegmentKind.PEAK)
            segs += StepperSegment(easyLevel, m.easySec, SegmentKind.STEADY)
        }
        if (tail > 0) segs += StepperSegment(m.steadyLevel, tail, SegmentKind.STEADY)
        segs += StepperSegment(minOf(4, easyLevel), COOLDOWN_SEC, SegmentKind.COOLDOWN)
        return StepperPlan(segs)
    }

    companion object {
        const val MIN_LEVEL = 2
        const val MAX_LEVEL = 20
        const val MAX_PEAKS = 15
        const val MIN_PART_SEC = 15
        const val MAX_PEAK_SEC = 300
        const val MAX_EASY_SEC = 360
        const val PART_STEP_SEC = 15
        const val TOTAL_STEP_SEC = 60
        private const val WARMUP_SEC = 240
        private const val COOLDOWN_SEC = 180
        private const val FIXED_SEC = WARMUP_SEC + COOLDOWN_SEC
        private const val MIN_LEAD_SEC = 60
        private const val TAIL_SEC = 180
        private const val TAIL_FROM_SEC = 360

        /** Значения из готового плана (с них начинается редактор): уровни, пики и длительность — как в нём. */
        fun from(plan: StepperPlan): ManualStepper {
            val segs = plan.segments
            val steady = segs.firstOrNull { it.kind == SegmentKind.STEADY }?.level ?: 6
            val firstPeak = segs.indexOfFirst { it.kind == SegmentKind.PEAK }
            val peak = segs.filter { it.kind == SegmentKind.PEAK }.maxOfOrNull { it.level } ?: (steady + 2)
            return ManualStepper(
                steadyLevel = steady,
                peakLevel = peak,
                peaks = segs.count { it.kind == SegmentKind.PEAK },
                peakSec = segs.getOrNull(firstPeak)?.seconds ?: 60,
                easySec = segs.getOrNull(firstPeak + 1)?.takeIf { firstPeak >= 0 && it.kind == SegmentKind.STEADY }?.seconds ?: 60,
                totalSec = plan.totalSeconds,
            ).coerced()
        }
    }
}

/** Запись блока для прогрессии: ощущения (null — не отвечала, считается «нормально»), пульс, пройден ли на 80%. */
@Serializable
data class StepperEntry(
    val blockId: Long,
    val feel: Feel? = null,
    val pulse: Int? = null,
    val complete: Boolean = true,
    /**
     * Пороги пульса, по которым блок был оценён при записи; null — прежние 150 / 155 (все записи до порогов по
     * возрасту). Замороженные пороги — причина, по которой пересчёт записей даёт ту же неделю, что и раньше.
     */
    val successPulse: Int? = null,
    val failPulse: Int? = null,
) {
    fun limits(): PulseLimits =
        if (successPulse != null && failPulse != null) PulseLimits(successPulse, failPulse) else PulseLimits.LEGACY
}

/**
 * Откуда считается прогрессия: [base] — состояние после блока [afterBlockId] (или после ручной смены плана),
 * [entries] — блоки после него по порядку. Состояние — всегда пересчёт [base] по записям, так что пульс,
 * внесённый позже через историю, даёт ровно то же, что внесённый вовремя. Блоки до [afterBlockId] не участвуют.
 */
@Serializable
data class StepperLedger(
    val base: StepperProgress = StepperProgress(),
    val afterBlockId: Long = 0,
    val entries: List<StepperEntry> = emptyList(),
) {
    fun state(): StepperProgress =
        entries.fold(base) { s, e -> next(s, e.feel ?: Feel.NORMAL, e.pulse, e.complete, e.limits()) }

    fun has(blockId: Long): Boolean = entries.any { it.blockId == blockId }

    /** Записать (или переписать) блок; блок не позже базы — без изменений. Старые записи сворачиваются в базу. */
    fun put(e: StepperEntry): StepperLedger {
        if (e.blockId <= afterBlockId) return this
        val list = (entries.filter { it.blockId != e.blockId } + e).sortedBy { it.blockId }
        return copy(entries = list).compacted()
    }

    /** Новая база (ручная смена плана): прошлые блоки больше не пересчитываются. */
    fun rebased(state: StepperProgress, afterBlockId: Long): StepperLedger = StepperLedger(state, afterBlockId, emptyList())

    private fun compacted(): StepperLedger {
        if (entries.size <= MAX_ENTRIES) return this
        val fold = entries.take(entries.size - KEEP_ENTRIES)
        return StepperLedger(copy(entries = fold).state(), fold.last().blockId, entries.drop(fold.size))
    }
}

private const val MAX_ENTRIES = 300
private const val KEEP_ENTRIES = 200

/** Неделя авто-плана (1..[MAX_WEEK]), чей план равен [plan]; null — план свой. */
fun weekOfPlan(plan: StepperPlan): Int? =
    (1..MAX_WEEK).firstOrNull { planFor(setWeek(it)) == plan }
        ?: (1..MAX_WEEK).firstOrNull { w -> (1..MAX_BASE_LEVEL).any { planFor(setWeek(w, it)) == plan } }

/**
 * Старт степпера выбранного уровня: начальный — неделя 1, средний — неделя 2, продвинутый — неделя 4; план строится
 * от [baseLevel] (уровень, на котором можно идти 10 минут и разговаривать; не меньше 1).
 */
fun stepperStart(level: com.olesya.intervalrun.domain.start.Level, baseLevel: Int): StepperProgress = setWeek(
    when (level) {
        com.olesya.intervalrun.domain.start.Level.BEGINNER -> 1
        com.olesya.intervalrun.domain.start.Level.INTERMEDIATE -> 2
        com.olesya.intervalrun.domain.start.Level.ADVANCED -> 4
    },
    baseLevel,
)
