package com.olesya.intervalrun.domain.result

import com.olesya.intervalrun.domain.model.BlockKind
import com.olesya.intervalrun.domain.run.SegmentResult
import kotlin.math.roundToInt

/**
 * Строки таблицы итога интервалов (как в её старом приложении): всего, бег, ускорение 80 %, ускорение 100 %,
 * ходьба (с разминкой/заминкой старых планов), после плана.
 */
enum class TableKind { TOTAL, EASY, FAST, SPRINT, WARMUP_WALK, AFTER_PLAN }

/** Строка: метры, секунды и средний темп (null — дистанции нет). */
data class IntervalRow(val kind: TableKind, val meters: Double, val seconds: Int, val paceSecPerKm: Int?)

/**
 * Таблица как в её старом приложении: «Всего / Бег / Ускорение 80% / Ускорение 100% / Ходьба» × км · время · темп.
 * Пустые виды (ни метров, ни секунд) не показываются; без отрезков — пустой список.
 * [totalMeters]/[totalSeconds] — вся тренировка: то, что пробежала после конца плана (запись идёт до «Стоп»,
 * правки 5), — отдельная строка «После плана» (не в «Бег»: темп сверх плана не смешивается с бегом между ускорениями).
 */
fun intervalTable(
    results: List<SegmentResult>,
    totalMeters: Double = results.sumOf { it.meters },
    totalSeconds: Int = results.sumOf { it.seconds },
): List<IntervalRow> {
    if (results.isEmpty()) return emptyList()
    fun row(kind: TableKind, rs: List<SegmentResult>): IntervalRow? {
        val m = rs.sumOf { it.meters }
        val s = rs.sumOf { it.seconds }
        if (m <= 0 && s <= 0) return null
        return IntervalRow(kind, m, s, if (m > 0) (s * 1000.0 / m).roundToInt() else null)
    }
    fun raw(kind: TableKind, m: Double, sec: Int): IntervalRow? =
        if (m < 1.0 && sec < 1) null else IntervalRow(kind, m, sec, if (m > 0) (sec * 1000.0 / m).roundToInt() else null)
    val afterM = (totalMeters - results.sumOf { it.meters }).coerceAtLeast(0.0)
    val afterS = (totalSeconds - results.sumOf { it.seconds }).coerceAtLeast(0)
    return listOfNotNull(
        raw(TableKind.TOTAL, maxOf(totalMeters, results.sumOf { it.meters }), maxOf(totalSeconds, results.sumOf { it.seconds })),
        row(TableKind.EASY, results.filter { it.segment.kind == BlockKind.EASY }),
        row(TableKind.FAST, results.filter { it.segment.kind == BlockKind.FAST }),
        row(TableKind.SPRINT, results.filter { it.segment.kind == BlockKind.SPRINT }),
        row(TableKind.WARMUP_WALK, results.filter { it.segment.kind in setOf(BlockKind.WARMUP, BlockKind.COOLDOWN, BlockKind.WALK) }),
        raw(TableKind.AFTER_PLAN, afterM, afterS),
    )
}
