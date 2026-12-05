package com.olesya.intervalrun.ui.gym

import com.olesya.intervalrun.domain.gym.GymRules
import com.olesya.intervalrun.domain.gym.GymSet
import com.olesya.intervalrun.ui.history.HistoryDates
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId

/** Строка подхода в столбике итога: «1 · 12 × 40 кг» = [no] · [amount] × [load]; без веса [load] null («1 · 15»), на время — «1 · 60 с». */
data class SetRow(val no: Int, val amount: String, val load: String?) {
    val text: String get() = "$no · $amount" + (load?.let { " × $it" } ?: "")
}

/** Как показать подходы упражнения на итоге: нет / одной строкой / столбиком. */
sealed interface SetsLayout {
    data object None : SetsLayout

    /** Все подходы одинаковые: «3 × 12 · 40 кг», «3 × 15», «2 × 60 с». */
    data class Same(val text: String) : SetsLayout

    /** Подходы разные: по строке на каждый. */
    data class Column(val rows: List<SetRow>) : SetsLayout
}

/** Подписи раздела «Зал» (без android). */
object GymFormat {
    private val WEEKDAYS = listOf("понедельник", "вторник", "среда", "четверг", "пятница", "суббота", "воскресенье")

    fun weekday(d: DayOfWeek): String = WEEKDAYS[d.value - 1]

    /**
     * Подходы упражнения для итога (правки 7): одинаковые (повторы, секунды и вес) — одна строка «3 × 12 · 40 кг»;
     * хоть один отличается — столбик «номер · повторы × вес», по строке на подход, в порядке подходов.
     */
    fun setsLayout(sets: List<GymSet>): SetsLayout {
        if (sets.isEmpty()) return SetsLayout.None
        val ordered = sets.sortedBy { it.index }
        fun amount(s: GymSet) = if (s.seconds != null) "${s.seconds} с" else "${s.reps ?: 0}"
        fun load(s: GymSet) = if (s.seconds == null && s.weight != null && s.weight > 0) "${GymRules.formatWeight(s.weight)} кг" else null
        val first = ordered.first()
        val same = ordered.all { it.reps == first.reps && it.seconds == first.seconds && it.weight == first.weight }
        if (!same) return SetsLayout.Column(ordered.mapIndexed { i, s -> SetRow(i + 1, amount(s), load(s)) })
        val n = ordered.size
        return SetsLayout.Same(
            when {
                first.seconds != null -> "$n × ${first.seconds} с"
                load(first) != null -> "$n × ${first.reps ?: 0} · ${load(first)}"
                else -> "$n × ${first.reps ?: 0}"
            },
        )
    }

    private val SHORT = listOf("пн", "вт", "ср", "чт", "пт", "сб", "вс")

    /** «пятница» → «пт» (неизвестное — как есть). */
    fun weekdayShort(name: String): String = WEEKDAYS.indexOf(name.lowercase()).takeIf { it >= 0 }?.let { SHORT[it] } ?: name

    /** «пятница, 24 октября». */
    fun heroDate(ms: Long, zone: ZoneId): String {
        val date = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
        return "${weekday(date.dayOfWeek)}, ${HistoryDates.longDate(date)}"
    }

    /** «Ср, 07.10.2026» — заголовок дня в истории упражнения. */
    fun dayHeader(ms: Long, zone: ZoneId): String {
        val d = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
        return "${HistoryDates.WEEKDAYS[d.dayOfWeek.value - 1]}, %02d.%02d.%d".format(d.dayOfMonth, d.monthValue, d.year)
    }

    /** «18:57». */
    fun time(ms: Long, zone: ZoneId): String {
        val t = Instant.ofEpochMilli(ms).atZone(zone).toLocalTime()
        return "%02d:%02d".format(t.hour, t.minute)
    }

    /** «17,5 кг × 12 повт.», «12 повт.», «45 с». */
    fun setText(s: GymSet): String = when {
        s.seconds != null -> "${s.seconds} с"
        s.weight != null && s.weight > 0 -> "${GymRules.formatWeight(s.weight)} кг × ${s.reps ?: 0} повт."
        else -> "${s.reps ?: 0} повт."
    }

    /** «2 тренировки». */
    fun workouts(n: Int): String {
        val m100 = n % 100
        val m10 = n % 10
        val w = when {
            m100 in 11..14 -> "тренировок"
            m10 == 1 -> "тренировка"
            m10 in 2..4 -> "тренировки"
            else -> "тренировок"
        }
        return "$n $w"
    }

    /** «1:05» для обратного отсчёта; отрицательное — «+0:05» (передержала). */
    fun clock(seconds: Int): String {
        val s = kotlin.math.abs(seconds)
        val text = "%d:%02d".format(s / 60, s % 60)
        return if (seconds < 0) "+$text" else text
    }
}
