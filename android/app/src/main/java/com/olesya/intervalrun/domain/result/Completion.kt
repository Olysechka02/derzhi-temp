package com.olesya.intervalrun.domain.result

import com.olesya.intervalrun.domain.model.Amount
import com.olesya.intervalrun.domain.model.BlockKind
import com.olesya.intervalrun.domain.model.WorkoutPlan
import com.olesya.intervalrun.domain.model.WorkoutType
import com.olesya.intervalrun.domain.model.isSpeed
import com.olesya.intervalrun.domain.model.segments
import com.olesya.intervalrun.domain.run.SegmentResult
import kotlin.math.roundToInt

/** Запись истории в доменном виде. */
data class DoneWorkout(
    val id: Long,
    val startedAtMs: Long,
    val plan: WorkoutPlan?,
    val type: WorkoutType,
    val meters: Double,
    val seconds: Int,
    val results: List<SegmentResult>,
    val counted: Boolean,
    val knee: Int?,
    val kneeFromKm: Int?,
    val pulseAvg: Int?,
    val pulseMax: Int?,
    val photoUri: String? = null,
)

/** 80% без ошибки округления double: x * 8 / 10 вместо x * 0.8. */
private fun share80(x: Double) = x * 8 / 10

/** Свободный бег («Без плана», отладочный тест) засчитывается от этой дистанции. */
const val FREE_COUNTED_METERS = 500.0

/** Засчитана ли тренировка: по плану — [isCounted], без плана — от [FREE_COUNTED_METERS]. */
fun isRunCounted(plan: WorkoutPlan?, results: List<SegmentResult>, meters: Double): Boolean =
    if (plan == null) meters >= FREE_COUNTED_METERS else isCounted(plan, results, meters)

/** Засчитана ли тренировка по плану (≥80%); FREE — от [FREE_COUNTED_METERS]. */
fun isCounted(plan: WorkoutPlan, results: List<SegmentResult>, meters: Double): Boolean =
    if (plan.runWalkSession != null) runWalkDone(plan, results) else countedByType(plan, results, meters)

/** Доля времени бега, с которой занятие «бег с ходьбой» засчитано (правки 7, решение Олеси: 50 %, не 80 %). */
const val RUN_WALK_COUNTED_SHARE = 0.5

/** Бег с ходьбой выполнен: пройдено не меньше 50 % времени бега (ходьба в счёт не идёт). */
private fun runWalkDone(plan: WorkoutPlan, results: List<SegmentResult>): Boolean {
    val planned = plan.segments().filter { it.kind == BlockKind.EASY }.sumOf { (it.amount as? Amount.Seconds)?.s ?: 0 }
    val ran = results.filter { it.segment.kind == BlockKind.EASY }.sumOf { it.seconds }
    return planned > 0 && ran >= planned * RUN_WALK_COUNTED_SHARE
}

private fun countedByType(plan: WorkoutPlan, results: List<SegmentResult>, meters: Double): Boolean = when (plan.type) {
    WorkoutType.EASY -> meters >= share80((plan.easyTargetKm ?: 0.0) * 1000.0)
    WorkoutType.INTERVAL -> {
        // Ускорения 80 % и 100 % (план интервалов правок 5) считаются одинаково.
        val reps = plan.intervalReps ?: plan.segments().count { it.kind.isSpeed }
        val done = results.count { r ->
            r.segment.kind.isSpeed && when (val a = r.segment.amount) {
                is Amount.Meters -> r.meters >= share80(a.m.toDouble())
                is Amount.Seconds -> r.seconds >= share80(a.s.toDouble())
            }
        }
        done >= share80(reps.toDouble())
    }
    WorkoutType.LIGHT -> {
        val planned = plan.segments().sumOf { (it.amount as? Amount.Seconds)?.s ?: 0 }
        results.sumOf { it.seconds } >= share80(planned.toDouble())
    }
    WorkoutType.FREE -> meters >= FREE_COUNTED_METERS
}

data class FastStats(val avgPaceSecPerKm: Int, val slowestPaceSecPerKm: Int, val slowestIndex: Int)

/** Статистика по FAST-отрезкам с ненулевой дистанцией; индекс — среди таких отрезков, с нуля. */
fun fastStats(results: List<SegmentResult>): FastStats? {
    val fast = results.filter { it.segment.kind == BlockKind.FAST && it.meters > 0 }
    if (fast.isEmpty()) return null
    val avg = (fast.sumOf { it.seconds } * 1000.0 / fast.sumOf { it.meters }).roundToInt()
    val paces = fast.map { it.seconds * 1000.0 / it.meters }
    val slowest = paces.withIndex().maxByOrNull { it.value }!!
    return FastStats(avg, slowest.value.roundToInt(), slowest.index)
}
