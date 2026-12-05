package com.olesya.intervalrun.ui.home

import kotlin.math.abs
import kotlin.math.roundToLong

/** Тренировка зала для сводки: статус как в базе, [liftedKg] — вес × повторы за тренировку. */
data class WeekSession(
    val id: Long,
    val startedAtMs: Long,
    val endedAtMs: Long?,
    val finished: Boolean,
    val saved: Boolean,
    val deleted: Boolean,
    val liftedKg: Double,
)

/** Блок степпера для сводки; [sessionId] не null — блок, записанный до правок 7 внутри тренировки зала (считается отдельно). */
data class WeekStepper(
    val startedAtMs: Long,
    val seconds: Int,
    val sessionId: Long?,
    val skipped: Boolean,
    val deleted: Boolean,
)

/** Одно окно в 7 дней: время в зале (только тренировки зала), поднято, время и число блоков степпера (отдельная активность). */
data class GymWindow(val gymSec: Int, val liftedKg: Double, val stepperSec: Int, val stepperBlocks: Int = 0)

data class GymWeekStats(val current: GymWindow, val previous: GymWindow)

/**
 * Сводка зала за 7 дней и предыдущие 7 (окна как у бега: старт в (now − 7 дн, now] и (now − 14 дн, now − 7 дн]).
 * Зал: только сохранённые и не удалённые тренировки; черновики, идущая и удалённые — нет. Степпер — своя
 * активность (правки 7): в «в зале» его время не входит, в «степпер» — все сделанные блоки (не пропуски,
 * не удалённые), в том числе старые блоки из тренировок зала.
 */
fun gymWeekStats(sessions: List<WeekSession>, stepper: List<WeekStepper>, nowMs: Long): GymWeekStats {
    val counted = sessions.filter { it.finished && it.saved && !it.deleted }
    val blocks = stepper.filter { !it.skipped && !it.deleted }
    fun window(from: Long, to: Long): GymWindow {
        fun inside(ms: Long) = ms > from && ms <= to
        val s = counted.filter { inside(it.startedAtMs) }
        val b = blocks.filter { inside(it.startedAtMs) }
        val sessionSec = s.sumOf { (((it.endedAtMs ?: it.startedAtMs) - it.startedAtMs).coerceAtLeast(0) / 1000).toInt() }
        return GymWindow(sessionSec, s.sumOf { it.liftedKg }, b.sumOf { it.seconds.coerceAtLeast(0) }, b.size)
    }
    return GymWeekStats(window(nowMs - WEEK_MS, nowMs), window(nowMs - 2 * WEEK_MS, nowMs - WEEK_MS))
}

/** Плитка шапки зала: значение, подпись и сравнение с прошлыми 7 днями («▲ 40 мин» / «=»). */
data class GymTile(val value: String, val label: String, val delta: String, val trend: Trend)

/** Две плитки «в зале · поднято» (без степпера). Больше — лучше; сравниваются показанные (округлённые) значения. */
fun gymWeekTiles(s: GymWeekStats): List<GymTile> {
    val gymNow = s.current.gymSec / 60
    val gymPrev = s.previous.gymSec / 60
    val kgNow = s.current.liftedKg.coerceAtLeast(0.0).roundToLong()
    val kgPrev = s.previous.liftedKg.coerceAtLeast(0.0).roundToLong()
    return listOf(
        tile(minutesText(gymNow), "в зале", (gymNow - gymPrev).toLong(), ::deltaMinutes),
        tile("${grouped(kgNow)}$NBSP" + "кг", "поднято", kgNow - kgPrev) { "${grouped(it)}${NBSP}кг" },
    )
}

/** Две плитки шапки вкладки «Степпер»: минуты на степпере и число блоков за 7 дней (степпер — отдельная активность). */
fun stepperWeekTiles(sessions: List<WeekSession>, stepper: List<WeekStepper>, nowMs: Long): List<GymTile> {
    val s = gymWeekStats(sessions, stepper, nowMs)
    val stNow = s.current.stepperSec / 60
    val stPrev = s.previous.stepperSec / 60
    val nNow = s.current.stepperBlocks.toLong()
    val nPrev = s.previous.stepperBlocks.toLong()
    return listOf(
        tile(minutesText(stNow), "степпер", (stNow - stPrev).toLong(), ::deltaMinutes),
        tile(nNow.toString(), "блоков", nNow - nPrev) { it.toString() },
    )
}

private fun tile(value: String, label: String, d: Long, format: (Long) -> String): GymTile = when {
    d > 0 -> GymTile(value, label, "▲ ${format(d)}", Trend.BETTER)
    d < 0 -> GymTile(value, label, "▼ ${format(-d)}", Trend.WORSE)
    else -> GymTile(value, label, "=", Trend.SAME)
}

/** «52 мин», «3 ч 05». */
internal fun minutesText(m: Int): String = if (m < 60) "$m мин" else "${m / 60} ч %02d".format(m % 60)

private fun deltaMinutes(m: Long): String = minutesText(abs(m).toInt())

private fun grouped(n: Long): String = n.toString().reversed().chunked(3).joinToString(NBSP).reversed()

private const val NBSP = " "
