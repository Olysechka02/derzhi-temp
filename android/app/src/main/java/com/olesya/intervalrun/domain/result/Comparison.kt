package com.olesya.intervalrun.domain.result

import com.olesya.intervalrun.domain.model.WorkoutType
import kotlin.math.roundToInt

sealed interface Comparison {
    data class Easy(val km: Double, val paceSecPerKm: Int, val deltaMeters: Int?) : Comparison

    /** deltaPaceSec отрицательное — быстрее, чем в прошлый раз. */
    data class Interval(val fast: FastStats, val deltaPaceSec: Int?) : Comparison

    data class Other(val km: Double, val paceSecPerKm: Int) : Comparison
}

private fun paceOf(w: DoneWorkout): Int =
    if (w.meters > 0) (w.seconds * 1000.0 / w.meters).roundToInt() else 0

/** Сравнение с последней засчитанной тренировкой того же типа, которая была раньше текущей. */
fun compare(current: DoneWorkout, history: List<DoneWorkout>): Comparison {
    val previous = history
        .filter {
            it.type == current.type && it.counted && it.id != current.id &&
                it.startedAtMs < current.startedAtMs
        }
        .maxByOrNull { it.startedAtMs }
    val other = Comparison.Other(current.meters / 1000.0, paceOf(current))
    return when (current.type) {
        WorkoutType.EASY -> Comparison.Easy(
            km = current.meters / 1000.0,
            paceSecPerKm = paceOf(current),
            deltaMeters = previous?.let { (current.meters - it.meters).roundToInt() },
        )
        WorkoutType.INTERVAL -> {
            val cur = fastStats(current.results) ?: return other
            val prev = previous?.let { fastStats(it.results) }
            Comparison.Interval(cur, prev?.let { cur.avgPaceSecPerKm - it.avgPaceSecPerKm })
        }
        else -> other
    }
}

private const val WEEK_MS = 7 * 24 * 3600 * 1000L

fun weekKm(history: List<DoneWorkout>, nowMs: Long): Double =
    history.filter { it.startedAtMs > nowMs - WEEK_MS }.sumOf { it.meters / 1000.0 }
