package com.olesya.intervalrun.domain.calories

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

enum class Sex { FEMALE, MALE }

/** Профиль для расчёта калорий: всё необязательное. Без веса калорий нет. */
data class Profile(val weightKg: Double?, val birthDate: LocalDate?, val sex: Sex?)

enum class Activity { RUN, GYM, STEPPER, STEPPER_PEAKS }

/**
 * Калории тренировки («≈ N ккал», округление до 10).
 *
 * С пульсом — формула Keytel (2005), ккал/мин = (a + b·пульс + c·вес + d·возраст) / 4,184:
 *   мужчины: −55,0969 + 0,6309·пульс + 0,1988·вес + 0,2017·возраст;
 *   женщины: −20,4022 + 0,4472·пульс − 0,1263·вес + 0,0740·возраст;
 *   пол не указан — среднее двух; возраст не указан — [AGE_DEFAULT].
 * Без пульса — MET × вес × часы: бег — MET по темпу (≈ скорость в км/ч, 6…16), зал (силовая) — [GYM_MET],
 *   степпер — [STEPPER_MET] ровно / [STEPPER_PEAKS_MET] с пиками.
 */
object Calories {
    const val AGE_DEFAULT = 30

    /** Зал, силовая: по справочнику MET 3,5 (лёгкая) … 5,0 (интенсивная); берём 4,0 — с учётом отдыха между подходами. */
    const val GYM_MET = 4.0

    /** Степпер ровным ходом (справочник даёт 8–9 для степпера). */
    const val STEPPER_MET = 8.0

    /** Степпер с пиковыми отрезками. */
    const val STEPPER_PEAKS_MET = 9.0

    /** Бег без известного темпа. */
    const val RUN_MET_DEFAULT = 9.0
    private const val RUN_MET_MIN = 6.0
    private const val RUN_MET_MAX = 16.0
    const val PULSE_MIN = 60
    const val PULSE_MAX = 220
    const val WEIGHT_MIN = 30.0
    const val WEIGHT_MAX = 250.0
    private const val KJ_PER_KCAL = 4.184

    /** Всего ккал по Keytel за [minutes] минут. Не меньше нуля. */
    fun keytel(sex: Sex?, age: Int, weightKg: Double, avgHr: Int, minutes: Double): Double {
        fun male() = -55.0969 + 0.6309 * avgHr + 0.1988 * weightKg + 0.2017 * age
        fun female() = -20.4022 + 0.4472 * avgHr - 0.1263 * weightKg + 0.0740 * age
        val kj = when (sex) {
            Sex.MALE -> male()
            Sex.FEMALE -> female()
            null -> (male() + female()) / 2
        }
        return (kj / KJ_PER_KCAL * minutes).coerceAtLeast(0.0)
    }

    /** MET × вес × часы. */
    fun met(weightKg: Double, met: Double, seconds: Int): Double = met * weightKg * seconds / 3600.0

    /** MET бега по темпу (сек/км): ≈ скорость в км/ч, в пределах 6…16. */
    fun runMet(paceSecPerKm: Int?): Double {
        if (paceSecPerKm == null || paceSecPerKm <= 0) return RUN_MET_DEFAULT
        return (3600.0 / paceSecPerKm).coerceIn(RUN_MET_MIN, RUN_MET_MAX)
    }

    fun roundTo10(kcal: Double): Int = (kcal / 10.0).roundToInt() * 10

    fun age(birth: LocalDate?, today: LocalDate): Int =
        if (birth == null) AGE_DEFAULT else ChronoUnit.YEARS.between(birth, today).toInt().coerceAtLeast(0)

    /**
     * Оценка в ккал, округлённая до 10; null — не посчитать (нет веса или нулевая длительность).
     * [avgPulse] вне 60–220 считается невнесённым.
     */
    fun estimate(
        profile: Profile,
        activity: Activity,
        durationSec: Int,
        avgPulse: Int?,
        paceSecPerKm: Int?,
        today: LocalDate = LocalDate.now(),
    ): Int? {
        val w = profile.weightKg ?: return null
        if (durationSec <= 0) return null
        val raw = if (avgPulse != null && avgPulse in PULSE_MIN..PULSE_MAX) {
            keytel(profile.sex, age(profile.birthDate, today), w, avgPulse, durationSec / 60.0)
        } else {
            val m = when (activity) {
                Activity.RUN -> runMet(paceSecPerKm)
                Activity.GYM -> GYM_MET
                Activity.STEPPER -> STEPPER_MET
                Activity.STEPPER_PEAKS -> STEPPER_PEAKS_MET
            }
            met(w, m, durationSec)
        }
        return roundTo10(raw)
    }

    const val NEED_WEIGHT = "Укажи вес в настройках"

    fun text(kcal: Int?): String = if (kcal == null) NEED_WEIGHT else "≈ $kcal ккал"

    /** Вес: «65» или «65,5», 30–250 кг. */
    fun parseWeight(text: String): Double? =
        text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in WEIGHT_MIN..WEIGHT_MAX }

    private val BIRTH = DateTimeFormatter.ofPattern("dd.MM.uuuu").withResolverStyle(ResolverStyle.STRICT)

    /** Дата рождения «15.03.2002»; не в будущем и не старше 120 лет. */
    fun parseBirth(text: String, today: LocalDate = LocalDate.now()): LocalDate? =
        runCatching { LocalDate.parse(text.trim(), BIRTH) }.getOrNull()
            ?.takeIf { !it.isAfter(today) && it.isAfter(today.minusYears(120)) }

    fun formatBirth(d: LocalDate): String = BIRTH.format(d)
}
