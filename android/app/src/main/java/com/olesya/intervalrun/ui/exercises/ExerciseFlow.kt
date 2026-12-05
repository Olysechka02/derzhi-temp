package com.olesya.intervalrun.ui.exercises

import com.olesya.intervalrun.domain.exercise.Exercise
import com.olesya.intervalrun.domain.exercise.ExerciseSession

enum class Phase { CIRCUIT, FINISHER, STRETCH }

/** Шаг комплекса: [amount] — повторы или секунды (по [Exercise]); [round] — номер круга (1..), только для CIRCUIT. */
data class Step(val index: Int, val phase: Phase, val round: Int?, val exercise: Exercise, val amount: Int) {
    val timed: Boolean get() = exercise.baseReps == null
}

fun buildSteps(s: ExerciseSession): List<Step> {
    val out = mutableListOf<Step>()
    fun add(phase: Phase, round: Int?, items: List<Pair<Exercise, Int>>) =
        items.forEach { (e, a) -> out += Step(out.size, phase, round, e, a) }
    for (r in 1..s.rounds) add(Phase.CIRCUIT, r, s.circuit)
    add(Phase.FINISHER, null, s.finishers)
    add(Phase.STRETCH, null, s.stretch)
    return out
}

/** Все упражнения всех кругов пройдены (индекс < [reached]) и не пропущены — тогда блок засчитывается. */
fun roundsCompleted(steps: List<Step>, reached: Int, skipped: Set<Int>): Boolean =
    steps.filter { it.phase == Phase.CIRCUIT }.all { it.index < reached && it.index !in skipped }

/** Отдых между кругами, секунды. */
const val CIRCUIT_REST_SEC = 60

/** Перед шагом [index] — отдых: это первое упражнение очередного (не первого) круга. */
fun restBefore(steps: List<Step>, index: Int, restSec: Int = CIRCUIT_REST_SEC): Boolean {
    if (restSec <= 0) return false
    val s = steps.getOrNull(index) ?: return false
    val prev = steps.getOrNull(index - 1) ?: return false
    return s.phase == Phase.CIRCUIT && prev.phase == Phase.CIRCUIT && s.round != prev.round
}

/**
 * Сделанные (индекс < [reached]) и не пропущенные подходы упражнений — кругов и «после кругов» — для плитки
 * «упражнения» на главной. «После кругов» тоже считается (ревью правок 6, пункт 5): свой набор может состоять
 * только из них, и плитка показывала 0. Растяжка — не подходы.
 */
fun circuitSetsDone(steps: List<Step>, reached: Int, skipped: Set<Int>): Int =
    steps.count { it.phase != Phase.STRETCH && it.index < reached && it.index !in skipped }

/**
 * Оценка длительности комплекса, минуты: повтор ≈ 3 с, упражнения на время — их время, «на каждую сторону» — вдвое,
 * 10 с на переход между упражнениями и минута отдыха между кругами.
 */
fun estimateMinutes(s: ExerciseSession): Int {
    val steps = buildSteps(s)
    val work = steps.sumOf { st ->
        val one = if (st.timed) st.amount else st.amount * SEC_PER_REP
        (if (st.exercise.perSide) 2 * one else one) + TRANSITION_SEC
    }
    val rest = s.restSec * (s.rounds - 1).coerceAtLeast(0)
    return Math.round((work + rest) / 60.0).toInt()
}

private const val SEC_PER_REP = 3
private const val TRANSITION_SEC = 10
