package com.olesya.intervalrun.domain.gym.stepper

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Пороги пульса степпера: блок «удачный» при среднем пульсе не выше [success], «тяжёлый» — выше [fail].
 * От возраста: максимум 220 − возраст, «удачно» — не выше 76 %, «тяжело» — выше 79 % (целые удары, округление
 * до ближайшего). Без даты рождения — прежние 150 и 155 ([LEGACY]).
 *
 * Пороги каждого блока замораживаются в записи прогрессии ([StepperEntry]) в момент записи блока: смена возраста
 * или ручная правка порогов уже записанные блоки заново не оценивает.
 */
data class PulseLimits(val success: Int, val fail: Int) {
    companion object {
        /** Прежние 150 / 155: без даты рождения и у всех блоков, записанных до порогов по возрасту. */
        val LEGACY = PulseLimits(SUCCESS_PULSE, FAIL_PULSE)

        const val SUCCESS_PERCENT = 76
        const val FAIL_PERCENT = 79
        const val MIN_AGE = 10
        const val MAX_AGE = 90

        /** Допустимые значения при ручной правке (пульс блока вносится в [StepperText.PULSE_MIN]..[StepperText.PULSE_MAX]). */
        const val MIN_LIMIT = 100
        const val MAX_LIMIT = 200

        /** Расчёт по возрасту в годах; null — возраст неизвестен. */
        fun forAge(age: Int?): PulseLimits {
            if (age == null) return LEGACY
            val max = 220 - age.coerceIn(MIN_AGE, MAX_AGE)
            return PulseLimits(percent(max, SUCCESS_PERCENT), percent(max, FAIL_PERCENT))
        }

        /** Расчёт по дате рождения на день [today]; без даты — [LEGACY]. */
        fun forBirth(birth: LocalDate?, today: LocalDate): PulseLimits =
            forAge(birth?.let { ChronoUnit.YEARS.between(it, today).toInt().coerceAtLeast(0) })

        private fun percent(max: Int, p: Int) = (max * p + 50) / 100

        /** Ручные пороги в границах: «удачно» не выше «тяжело». */
        fun clamped(success: Int, fail: Int): PulseLimits {
            val s = success.coerceIn(MIN_LIMIT, MAX_LIMIT - 1)
            return PulseLimits(s, fail.coerceIn(s, MAX_LIMIT))
        }

        /**
         * Пороги, по которым сейчас записываются новые блоки (приложение выставляет их при запуске и при правке
         * в «Программе степпера»). В тестах и до выставления — [LEGACY].
         */
        @Volatile
        var current: PulseLimits = LEGACY
    }
}
