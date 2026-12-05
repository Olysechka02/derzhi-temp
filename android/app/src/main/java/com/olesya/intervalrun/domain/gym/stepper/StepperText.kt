package com.olesya.intervalrun.domain.gym.stepper

import kotlin.math.roundToInt

/** Подписи степпера (без android). */
object StepperText {
    const val PULSE_MIN = 60
    const val PULSE_MAX = 220

    /** Средний пульс после блока: только цифры, 60–220; иначе null. */
    fun parsePulse(text: String): Int? = text.trim().takeIf { t -> t.isNotEmpty() && t.all { it in '0'..'9' } }
        ?.toIntOrNull()?.takeIf { it in PULSE_MIN..PULSE_MAX }

    /** Минуты блока: 1–29 с → 1 мин, 0 → 0. */
    fun minutes(seconds: Int): Int = if (seconds <= 0) 0 else (seconds / 60.0).roundToInt().coerceAtLeast(1)

    /** Уровень ровной части: первый ровный отрезок (как «основная часть» в таблице). */
    fun steadyLevel(plan: StepperPlan): Int? = plan.segments.firstOrNull { it.kind == SegmentKind.STEADY }?.level

    fun peakLevel(plan: StepperPlan): Int? = plan.segments.filter { it.kind == SegmentKind.PEAK }.maxOfOrNull { it.level }

    fun peakCount(plan: StepperPlan): Int = plan.segments.count { it.kind == SegmentKind.PEAK }

    /** «ровно ур. 6 · пики ур. 8 × 5». */
    fun shape(plan: StepperPlan): String = listOfNotNull(
        steadyLevel(plan)?.let { "ровно ур. $it" },
        peakLevel(plan)?.let { "пики ур. $it × ${peakCount(plan)}" },
    ).joinToString(" · ")

    /** Итог блока: «22 мин · ровно ур. 6 · пики ур. 8 × 5». */
    fun summary(plan: StepperPlan, actualSeconds: Int): String =
        listOf("${minutes(actualSeconds)} мин", shape(plan)).filter { it.isNotEmpty() }.joinToString(" · ")

    /** Строка в итоге тренировки: «22 мин · ур. 6 / пики 8 · пульс 148». */
    fun sessionLine(plan: StepperPlan, actualSeconds: Int, pulse: Int?, pulseUnknown: Boolean): String {
        val levels = listOfNotNull(steadyLevel(plan)?.let { "ур. $it" }, peakLevel(plan)?.let { "пики $it" }).joinToString(" / ")
        return listOfNotNull("${minutes(actualSeconds)} мин", levels.ifEmpty { null }, pulseText(pulse, pulseUnknown)).joinToString(" · ")
    }

    /** «пульс 148», «пульс не знаю», null — не отвечала. */
    fun pulseText(pulse: Int?, pulseUnknown: Boolean): String? = when {
        pulse != null -> "пульс $pulse"
        pulseUnknown -> "пульс не знаю"
        else -> null
    }

    /** Неделя плана на экране старта: «2 из 4»; после цикла — «5 · ур. 8 / пики 9»; своя — «своя программа». */
    fun weekLabel(state: StepperProgress): String = when {
        state.manual != null -> MANUAL
        state.weekIndex < StepperPlan.WEEKS -> "${state.weekIndex + 1} из ${StepperPlan.WEEKS}"
        else -> {
            val d = state.baseLevel - DEFAULT_BASE_LEVEL
            "${weekNumber(state)} · ур. ${(state.steadyLevel + d).coerceAtLeast(1)} / пики ${(state.peakLevel + d).coerceAtLeast(1)}"
        }
    }

    /** Неделя для «‹»; null — раньше некуда. */
    fun prevWeek(state: StepperProgress): Int? = (weekNumber(state) - 1).takeIf { it >= 1 }

    /** Неделя для «›» (до [MAX_WEEK]); null — дальше некуда. */
    fun nextWeek(state: StepperProgress): Int? = (weekNumber(state) + 1).takeIf { it <= MAX_WEEK }

    const val MANUAL = "своя программа"

    /** Название плана: «неделя 2», «неделя 5» (после цикла) или «своя программа». */
    fun stage(state: StepperProgress): String = if (state.manual != null) MANUAL else "неделя ${weekNumber(state)}"

    private fun differs(a: StepperProgress, b: StepperProgress) = planFor(a) != planFor(b) || a.weekIndex != b.weekIndex

    /**
     * Почему план такой и что его сдвинет — строка на карточке степпера:
     * «Удачно 1 из 2 — ещё один, и неделя 5».
     */
    fun reason(state: StepperProgress, limits: PulseLimits = PulseLimits.current): String {
        val clean = state.copy(successStreak = 0, failStreak = 0)
        val fwd = advanced(clean)
        val back = steppedBack(clean)
        val up = if (state.manual != null) "шаг вперёд" else stage(fwd)
        return when {
            state.failStreak > 0 && differs(back, clean) ->
                "Тяжело 1 из 2 — ещё раз, и шаг назад" + if (state.manual == null) ": ${stage(back)}" else ""
            !differs(fwd, clean) -> "Дальше расти некуда — держим этот план"
            state.successStreak > 0 -> "Удачно 1 из 2 — ещё один, и $up"
            else -> "Два удачных блока подряд (пульс до ${limits.success}) — и $up"
        }
    }

    /** Строка степпера в списке тренировки: «неделя 1 · ~25 мин». */
    fun planLine(state: StepperProgress): String = "${stage(state)} · ~${minutes(planFor(state).totalSeconds)} мин"

    /** Полное описание плана: «неделя 2 (ровно ур. 6 · пики ур. 8 × 5, ~27 мин)». */
    fun describe(state: StepperProgress): String {
        val plan = planFor(state)
        return "${stage(state)} (${shape(plan)}, ~${minutes(plan.totalSeconds)} мин)"
    }

    /**
     * Подпись отрезка [index] под уровнем: «3 из 5 · дальше ур. 6» (пики и их восстановление считаются повторами),
     * «дальше ур. 6», на последнем — «последний отрезок».
     */
    fun position(plan: StepperPlan, index: Int): String {
        val segs = plan.segments
        val nextText = segs.getOrNull(index + 1)?.let { "дальше ур. ${it.level}" } ?: "последний отрезок"
        val peaks = segs.count { it.kind == SegmentKind.PEAK }
        val seg = segs.getOrNull(index) ?: return nextText
        val peakIndex = when {
            seg.kind == SegmentKind.PEAK -> index
            seg.kind == SegmentKind.STEADY && segs.getOrNull(index - 1)?.kind == SegmentKind.PEAK &&
                segs.getOrNull(index + 1)?.kind == SegmentKind.PEAK -> index - 1
            else -> -1
        }
        if (peakIndex < 0 || peaks < 2) return nextText
        val n = segs.take(peakIndex + 1).count { it.kind == SegmentKind.PEAK }
        return "$n из $peaks · $nextText"
    }

    /** Что стало с планом после правки пульса: «Неделя 5 → 6», «Неделя не изменилась». */
    fun planChange(before: StepperProgress, after: StepperProgress): String = when {
        before.manual != null || after.manual != null ->
            if (planFor(before) == planFor(after)) "План не изменился" else "Своя программа: план изменился"
        weekNumber(before) != weekNumber(after) -> "Неделя ${weekNumber(before)} → ${weekNumber(after)}"
        else -> "Неделя не изменилась"
    }

    /** Строка в окне пульса: двигает ли этот блок план ([movesPlan] — блок моложе записей прогрессии). */
    fun pulseNote(movesPlan: Boolean): String =
        if (movesPlan) "План степпера пересчитаю, как если бы пульс был внесён сразу."
        else "Запись обновлю. На текущую неделю старые блоки не влияют."

    /** Комментарий к ответу на экране «Степпер готов» — по той же [classify], что и [next]. */
    fun pulseVerdict(pulse: Int?, feel: Feel, complete: Boolean = true, limits: PulseLimits = PulseLimits.current): String {
        if (!complete) return "Блок короче 80% — план степпера повторим."
        return when (classify(feel, pulse, limits = limits)) {
            Outcome.SUCCESS -> "Пульс $pulse — отлично."
            Outcome.FAIL ->
                if (feel == Feel.HARD) "Пульс $pulse, но было тяжело — план повторим."
                else "Пульс $pulse — высоковато, план повторим."
            Outcome.NEUTRAL ->
                if (pulse == null) "Без пульса блок не идёт ни в плюс, ни в минус. Внести пульс можно позже в истории."
                else "Пульс $pulse — на грани, план повторим."
        }
    }

    /** «В следующий раз: …» по состоянию до и после [next]. */
    fun preview(before: StepperProgress, after: StepperProgress): String {
        val same = planFor(before) == planFor(after) && before.weekIndex == after.weekIndex
        return when {
            !same && isForward(before, after) -> "В следующий раз: ${describe(after)}."
            !same -> "В следующий раз шаг назад: ${describe(after)}."
            after.successStreak > 0 -> "В следующий раз: тот же план. Ещё одна такая тренировка — и шаг вперёд."
            after.failStreak > 0 && canStepBack(after) -> "В следующий раз: тот же план. Если снова будет тяжело — шаг назад."
            else -> "В следующий раз: тот же план — ${describe(after)}."
        }
    }

    private fun canStepBack(s: StepperProgress) = differs(steppedBack(s.copy(failStreak = 0)), s)

    /** Часть блока по виду отрезка — для вопроса о переходе. */
    fun segmentName(kind: SegmentKind): String = when (kind) {
        SegmentKind.WARMUP -> "Разминка"
        SegmentKind.STEADY -> "Основная часть"
        SegmentKind.PEAK -> "Пик"
        SegmentKind.COOLDOWN -> "Заминка"
    }

    /** «15 с», «1 мин», «1 мин 30 с». */
    fun span(seconds: Int): String {
        val s = seconds.coerceAtLeast(0)
        return when {
            s < 60 -> "$s с"
            s % 60 == 0 -> "${s / 60} мин"
            else -> "${s / 60} мин ${s % 60} с"
        }
    }

    /**
     * Подсказка по тапу на отрезок полоски: «Уровень 8 · 1 мин · через 6 мин» («сейчас», «пройден»).
     * [positionSec] — позиция во времени плана; null — блок не идёт (без «когда»).
     */
    fun segmentTip(plan: StepperPlan, index: Int, positionSec: Int?): String {
        val seg = plan.segments[index]
        val base = "Уровень ${seg.level} · ${span(seg.seconds)}"
        if (positionSec == null) return base
        val start = plan.segments.take(index).sumOf { it.seconds }
        val end = start + seg.seconds
        val wh = when {
            positionSec >= end -> "пройден"
            positionSec >= start -> "сейчас"
            start - positionSec < 60 -> "через ${start - positionSec} с"
            else -> "через ${(start - positionSec + 59) / 60} мин"
        }
        return "$base · $wh"
    }

    /** «Перейти к «Основная часть, ур. 7»? Пройденное время сохранится.» */
    fun jumpQuestion(plan: StepperPlan, index: Int): String {
        val seg = plan.segments[index]
        return "Перейти к «${segmentName(seg.kind)}, ур. ${seg.level}»? Пройденное время сохранится."
    }

    private fun isForward(before: StepperProgress, after: StepperProgress): Boolean {
        if (after.weekIndex != before.weekIndex) return after.weekIndex > before.weekIndex
        val a = after.manual
        val b = before.manual
        if (a != null && b != null) return a.steadyLevel + a.peakLevel + a.peaks > b.steadyLevel + b.peakLevel + b.peaks
        return after.steadyLevel + after.peakLevel + after.intervals > before.steadyLevel + before.peakLevel + before.intervals
    }
}
