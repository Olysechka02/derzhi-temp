package com.olesya.intervalrun.domain.gym

/** Одна сохранённая тренировка глазами упражнения: когда началась и какие подходы сделаны. */
data class ChartSession(val startedAtMs: Long, val sets: List<GymSet>)

/** Точка графика: дата тренировки и значение. */
data class ChartPoint(val atMs: Long, val value: Double)

/** Линия графика: заголовок («Максимальный вес»), единица («кг») и точки по датам (старые первыми). */
data class ChartSeries(val title: String, val unit: String, val points: List<ChartPoint>)

/** Данные графика упражнения (без android). */
object GymChart {
    /**
     * Две линии по датам. С весом — максимальный вес и объём (кг × повторы); без веса — максимум повторов
     * в подходе и всего повторов; на время — максимум секунд и всего секунд.
     * [sessions] — только сохранённые и не удалённые тренировки (из всех программ: история общая по упражнению);
     * тренировки без подходов этого упражнения не дают точек.
     */
    fun series(exercise: CatalogExercise, sessions: List<ChartSession>): List<ChartSeries> {
        val days = sessions
            .map { s -> s.startedAtMs to s.sets.filter { it.exerciseId == exercise.id } }
            .filter { (_, sets) -> sets.isNotEmpty() }
            .sortedBy { it.first }
        fun line(title: String, unit: String, value: (List<GymSet>) -> Double?) =
            ChartSeries(title, unit, days.mapNotNull { (at, sets) -> value(sets)?.let { ChartPoint(at, it) } })
        return when (exercise.kind) {
            ExerciseKind.WEIGHTED -> listOf(
                line("Максимальный вес", "кг") { sets -> sets.mapNotNull { it.weight }.maxOrNull() },
                line("Объём (кг×повт.)", "кг") { sets ->
                    sets.sumOf { (it.weight ?: 0.0) * (it.reps ?: 0) }.takeIf { v -> sets.any { it.weight != null } && v >= 0 }
                },
            )
            ExerciseKind.BODYWEIGHT -> listOf(
                line("Максимум повторов", "повт.") { sets -> sets.mapNotNull { it.reps }.maxOrNull()?.toDouble() },
                line("Всего повторов", "повт.") { sets -> sets.sumOf { it.reps ?: 0 }.toDouble() },
            )
            ExerciseKind.TIMED -> listOf(
                line("Максимум секунд", "с") { sets -> sets.mapNotNull { it.seconds }.maxOrNull()?.toDouble() },
                line("Всего секунд", "с") { sets -> sets.sumOf { it.seconds ?: 0 }.toDouble() },
            )
        }
    }

    /** Подпись значения: «22,5 кг», «1 240 кг», «15 повт.». */
    fun valueText(value: Double, unit: String): String {
        val n = if (value >= 1000) {
            Math.round(value).toString().reversed().chunked(3).joinToString(" ").reversed()
        } else {
            GymRules.formatWeight(value)
        }
        return "$n $unit"
    }
}
