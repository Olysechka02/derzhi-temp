package com.olesya.intervalrun.ui.history

import com.olesya.intervalrun.domain.result.DoneWorkout
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.roundToInt

/** Чистая логика календаря и списка истории (без android). Дни считаются по локальной дате старта. */
object HistoryDates {
    private val MONTHS = listOf(
        "Январь", "Февраль", "Март", "Апрель", "Май", "Июнь",
        "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь",
    )
    private val SHORT = listOf("янв", "фев", "мар", "апр", "мая", "июн", "июл", "авг", "сен", "окт", "ноя", "дек")
    private val GENITIVE = listOf(
        "января", "февраля", "марта", "апреля", "мая", "июня",
        "июля", "августа", "сентября", "октября", "ноября", "декабря",
    )
    val WEEKDAYS = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")

    /** Сетка месяца: недели с понедельника, пустые ячейки (null) до первого и после последнего дня; размер кратен 7. */
    fun monthGrid(month: YearMonth): List<LocalDate?> {
        val lead = month.atDay(1).dayOfWeek.value - 1
        val days = (1..month.lengthOfMonth()).map { month.atDay(it) }
        val cells = List<LocalDate?>(lead) { null } + days
        val tail = (7 - cells.size % 7) % 7
        return cells + List<LocalDate?>(tail) { null }
    }

    fun localDate(startedAtMs: Long, zone: ZoneId): LocalDate =
        Instant.ofEpochMilli(startedAtMs).atZone(zone).toLocalDate()

    /** Тренировки по локальным дням; внутри дня — по времени старта. */
    fun byDay(runs: List<DoneWorkout>, zone: ZoneId): Map<LocalDate, List<DoneWorkout>> = byDayOf(runs, zone) { it.startedAtMs }

    /** То же для любых записей (бег и зал вместе): по локальной дате [startedAt], внутри дня — по времени. */
    fun <T> byDayOf(items: List<T>, zone: ZoneId, startedAt: (T) -> Long): Map<LocalDate, List<T>> =
        items.sortedBy(startedAt).groupBy { localDate(startedAt(it), zone) }

    fun monthTitle(month: YearMonth) = "${MONTHS[month.monthValue - 1]} ${month.year}"

    /** «21 окт». */
    fun shortDate(date: LocalDate) = "${date.dayOfMonth} ${SHORT[date.monthValue - 1]}"

    /** «21 октября». */
    fun longDate(date: LocalDate) = "${date.dayOfMonth} ${GENITIVE[date.monthValue - 1]}"

    /** Средний темп, с/км; null — дистанции нет. */
    fun avgPaceSecPerKm(w: DoneWorkout): Int? =
        if (w.meters < 10.0 || w.seconds <= 0) null else (w.seconds / (w.meters / 1000.0)).roundToInt()
}
