package com.olesya.intervalrun.ui.run

import android.content.Context
import com.olesya.intervalrun.domain.model.ExerciseSet

/**
 * Поток после бега (правки 5, пункт 10): бег → комплекс упражнений из плана (круги, после кругов, растяжка) → итог.
 * Раньше комплекс открывался только по «Сохранить» на итоге: у засчитанной тренировки (она сохраняется сама)
 * «Назад» с итога уводил на главную, и упражнения с растяжкой не появлялись вовсе.
 * Тот же путь у любого финиша: «Стоп» на экране бега, восстановление после смерти процесса, открытие приложения
 * после финиша без него (итог ещё не показан — [com.olesya.intervalrun.data.Repository.unseenFinishedId]).
 */
object PostRunFlow {
    enum class Step { EXERCISES, SUMMARY }

    /** Комплекс из плана ещё не пройден — сначала он; иначе (или комплекса нет: лёгкая, без плана) — итог. */
    fun step(planExercises: ExerciseSet?, exercisesDone: Boolean): Step =
        if (planExercises != null && !exercisesDone) Step.EXERCISES else Step.SUMMARY

    /**
     * То же по готовому блоку (правки 6, пункт 20): [block] — что осталось от комплекса после её настроек
     * (свой набор, выключатели); null — показывать нечего, сразу итог.
     */
    fun stepFor(block: com.olesya.intervalrun.domain.exercise.ExerciseSession?, exercisesDone: Boolean): Step =
        if (block != null && !exercisesDone) Step.EXERCISES else Step.SUMMARY

    /** Список тренировок с пройденным после бега комплексом: «id,id,…», последние [KEEP]. */
    internal fun marked(csv: String?, runId: Long): String =
        (parse(csv).filter { it != runId } + runId).takeLast(KEEP).joinToString(",")

    internal fun parse(csv: String?): List<Long> = csv.orEmpty().split(',').mapNotNull { it.trim().toLongOrNull() }

    fun exercisesDone(context: Context, runId: Long): Boolean = runId in parse(prefs(context).getString(KEY, null))

    fun markExercisesDone(context: Context, runId: Long) {
        val p = prefs(context)
        p.edit().putString(KEY, marked(p.getString(KEY, null), runId)).apply()
    }

    private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    private const val FILE = "post_run"
    private const val KEY = "exercises_done"
    private const val KEEP = 20
}
