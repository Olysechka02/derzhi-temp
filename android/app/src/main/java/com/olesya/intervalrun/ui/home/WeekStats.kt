package com.olesya.intervalrun.ui.home

import com.olesya.intervalrun.domain.result.DoneWorkout
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private const val DAY_MS = 24L * 60 * 60 * 1000
const val WEEK_MS = 7 * DAY_MS

/** Сводка одного окна в 7 дней. [paceSecPerKm] — null без дистанции; [pulseAvg] — null, если пульс нигде не внесён. */
data class WindowStats(val meters: Double, val paceSecPerKm: Int?, val pulseAvg: Int?)

/** Шапка главной: текущие 7 дней и предыдущие 7 (null — в них не было пробежек, сравнения нет). */
data class WeekStats(val current: WindowStats, val previous: WindowStats?)

/**
 * Окна: текущее — старт тренировки в (now − 7 дней, now], предыдущее — в (now − 14 дней, now − 7 дней].
 * null — за последние 7 дней пробежек не было.
 */
fun weekStats(runs: List<DoneWorkout>, nowMs: Long): WeekStats? {
    val cur = runs.filter { it.startedAtMs > nowMs - WEEK_MS && it.startedAtMs <= nowMs }
    if (cur.isEmpty()) return null
    val prev = runs.filter { it.startedAtMs > nowMs - 2 * WEEK_MS && it.startedAtMs <= nowMs - WEEK_MS }
    return WeekStats(window(cur), if (prev.isEmpty()) null else window(prev))
}

private fun window(runs: List<DoneWorkout>): WindowStats {
    val meters = runs.sumOf { it.meters }
    val withDistance = runs.filter { it.meters > 0 }
    val distM = withDistance.sumOf { it.meters }
    val pace = if (distM > 0) (withDistance.sumOf { it.seconds } * 1000.0 / distM).roundToInt() else null
    // Средний пульс взвешен по времени: часовая пробежка весит больше 20-минутной.
    val withPulse = runs.filter { it.pulseAvg != null }
    val pulse = when {
        withPulse.isEmpty() -> null
        withPulse.sumOf { it.seconds } > 0 ->
            (withPulse.sumOf { it.pulseAvg!!.toDouble() * it.seconds } / withPulse.sumOf { it.seconds }).roundToInt()
        else -> withPulse.map { it.pulseAvg!! }.average().roundToInt()
    }
    return WindowStats(meters, pace, pulse)
}

enum class Trend { BETTER, WORSE, SAME }

/** Чип шапки: значение и (если есть с чем сравнить) стрелка с разницей. */
data class StatChip(val value: String, val arrow: String?, val delta: String?, val trend: Trend?)

private fun oneDecimal(v: Double) = String.format(Locale.US, "%.1f", v).replace('.', ',')

private fun clock(sec: Int) = "%d:%02d".format(sec / 60, sec % 60)

/**
 * Чипы в порядке «км, темп, пульс». Пульса нет в текущем окне — чипа нет.
 * Лучше: км — больше; темп — быстрее (меньше секунд на км); пульс — ниже.
 * Стрелка: км и пульс — куда изменилось значение; темп — куда изменилась скорость (▲ = быстрее).
 */
fun weekChips(s: WeekStats): List<StatChip> {
    val c = s.current
    val p = s.previous
    val out = mutableListOf<StatChip>()

    val kmNow = c.meters / 1000.0
    out += if (p == null) {
        StatChip("${oneDecimal(kmNow)} км", null, null, null)
    } else {
        // Сравниваем округлённые значения — то, что видно на экране.
        val d = (Math.round(kmNow * 10) - Math.round(p.meters / 100.0)) / 10.0
        val trend = when {
            d > 0 -> Trend.BETTER
            d < 0 -> Trend.WORSE
            else -> Trend.SAME
        }
        StatChip("${oneDecimal(kmNow)} км", arrowOf(d.compareTo(0.0)), oneDecimal(abs(d)), trend)
    }

    c.paceSecPerKm?.let { pace ->
        val prevPace = p?.paceSecPerKm
        out += if (prevPace == null) {
            StatChip("${clock(pace)}/км", null, null, null)
        } else {
            val faster = prevPace - pace
            val trend = when {
                faster > 0 -> Trend.BETTER
                faster < 0 -> Trend.WORSE
                else -> Trend.SAME
            }
            StatChip("${clock(pace)}/км", arrowOf(faster.compareTo(0)), "${abs(faster)} с", trend)
        }
    }

    c.pulseAvg?.let { pulse ->
        val prevPulse = p?.pulseAvg
        out += if (prevPulse == null) {
            StatChip("$pulse уд", null, null, null)
        } else {
            val d = pulse - prevPulse
            val trend = when {
                d < 0 -> Trend.BETTER
                d > 0 -> Trend.WORSE
                else -> Trend.SAME
            }
            StatChip("$pulse уд", arrowOf(d.compareTo(0)), "${abs(d)}", trend)
        }
    }
    return out
}

private fun arrowOf(sign: Int) = when {
    sign > 0 -> "▲"
    sign < 0 -> "▼"
    else -> "="
}

/**
 * Плитки «Бег» за 7 дней (как у зала): км, время бега, подходы круговой после бега; сравнение — с прошлыми 7 днями
 * (больше — лучше). Сравниваются показанные (округлённые) значения. Окна — как у [weekStats].
 */
fun runWeekTiles(runs: List<DoneWorkout>, exercises: List<ExerciseLog.Entry>, nowMs: Long): List<GymTile> {
    fun inside(ms: Long, from: Long, to: Long) = ms > from && ms <= to
    val curFrom = nowMs - WEEK_MS
    val prevFrom = nowMs - 2 * WEEK_MS
    val cur = runs.filter { inside(it.startedAtMs, curFrom, nowMs) }
    val prev = runs.filter { inside(it.startedAtMs, prevFrom, curFrom) }
    val tenthsNow = Math.round(cur.sumOf { it.meters } / 100.0)
    val tenthsPrev = Math.round(prev.sumOf { it.meters } / 100.0)
    val minNow = cur.sumOf { it.seconds.coerceAtLeast(0) } / 60
    val minPrev = prev.sumOf { it.seconds.coerceAtLeast(0) } / 60
    val setsNow = exercises.filter { inside(it.atMs, curFrom, nowMs) }.sumOf { it.sets }
    val setsPrev = exercises.filter { inside(it.atMs, prevFrom, curFrom) }.sumOf { it.sets }
    return listOf(
        runTile("${oneDecimal(tenthsNow / 10.0)} км", "бег", tenthsNow - tenthsPrev) { "${oneDecimal(it / 10.0)} км" },
        runTile(minutesText(minNow), "время бега", (minNow - minPrev).toLong()) { minutesText(it.toInt()) },
        runTile("$setsNow подх.", "упражнения", (setsNow - setsPrev).toLong()) { "$it" },
    )
}

private fun runTile(value: String, label: String, d: Long, format: (Long) -> String): GymTile = when {
    d > 0 -> GymTile(value, label, "▲ ${format(d)}", Trend.BETTER)
    d < 0 -> GymTile(value, label, "▼ ${format(-d)}", Trend.WORSE)
    else -> GymTile(value, label, "=", Trend.SAME)
}
