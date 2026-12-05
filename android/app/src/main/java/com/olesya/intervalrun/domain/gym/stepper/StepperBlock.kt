package com.olesya.intervalrun.domain.gym.stepper

/**
 * Записанный блок степпера. [sessionId] null — «Только степпер» (своя запись в истории).
 * [plan] — снимок плана на старте, [actual] — фактические секунды по отрезкам.
 * [answered] false — ушла, не ответив: пульс и ощущения пустые, план степпера не сдвигался.
 * [pulseUnknown] — ответила «Не знаю». [skipped] — «Пропустить» в тренировке: блока не было.
 */
data class StepperBlock(
    val id: Long,
    val sessionId: Long?,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val plan: StepperPlan,
    val actual: List<Int>,
    val feel: Feel?,
    val avgPulse: Int?,
    val pulseUnknown: Boolean,
    val skipped: Boolean,
    val answered: Boolean,
    /** Максимальный пульс (необязательный, вносится вместе со средним). */
    val maxPulse: Int? = null,
) {
    /** Сделанный блок без пульса и без явного «Без пульса»: ждёт «Внести пульс». */
    val pulseMissing: Boolean get() = !skipped && !answered && avgPulse == null

    val actualSeconds: Int get() = actual.sum()
}
