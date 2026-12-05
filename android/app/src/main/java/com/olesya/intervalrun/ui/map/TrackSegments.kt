package com.olesya.intervalrun.ui.map

import androidx.compose.ui.graphics.Color
import com.olesya.intervalrun.domain.gps.Fix
import com.olesya.intervalrun.domain.gps.haversineM
import com.olesya.intervalrun.domain.model.BlockKind
import com.olesya.intervalrun.domain.run.SegmentResult
import com.olesya.intervalrun.ui.run.segmentColor
import com.olesya.intervalrun.ui.theme.IntervalColors

/**
 * Диапазоны индексов точек трека (оба конца включены) для каждого отрезка тренировки.
 *
 * Идём по накопленной haversine-дистанции трека и сопоставляем её с накопленными метрами отрезков.
 * Метры отрезков считались по сглаженным точкам и слегка короче/длиннее сырого трека, поэтому границы
 * масштабируются так, чтобы последний отрезок заканчивался в конце трека. Соседние диапазоны делят
 * граничную точку (линия не рвётся). Отрезки без метров (только время) диапазона не получают.
 * Без результатов отрезков (свободный бег) — одна линия цвета [free].
 */
fun segmentFixRanges(
    track: List<Fix>,
    results: List<SegmentResult>,
    colorOf: (BlockKind) -> Color = ::segmentColor,
    free: Color = IntervalColors.Easy,
): List<Pair<IntRange, Color>> {
    if (track.size < 2) return emptyList()
    val last = track.lastIndex
    val withMeters = results.filter { it.meters > 0 }
    if (withMeters.isEmpty()) return listOf(0..last to free)

    val cum = DoubleArray(track.size)
    for (i in 1..last) cum[i] = cum[i - 1] + haversineM(track[i - 1].lat, track[i - 1].lon, track[i].lat, track[i].lon)
    val trackTotal = cum[last]
    val segTotal = withMeters.sumOf { it.meters }
    val scale = if (trackTotal > 0 && segTotal > 0) trackTotal / segTotal else 1.0

    val out = mutableListOf<Pair<IntRange, Color>>()
    var start = 0
    var covered = 0.0
    for ((n, r) in withMeters.withIndex()) {
        covered += r.meters
        val end = if (n == withMeters.lastIndex) {
            last
        } else {
            val target = covered * scale
            var i = start
            while (i < last && cum[i] < target) i++
            i
        }
        if (end > start) {
            out += start..end to colorOf(r.segment.kind)
            start = end
        }
    }
    return out
}
