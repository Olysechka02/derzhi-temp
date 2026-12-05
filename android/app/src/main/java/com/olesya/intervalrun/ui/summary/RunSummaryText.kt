package com.olesya.intervalrun.ui.summary

import androidx.compose.ui.graphics.Color
import com.olesya.intervalrun.domain.calories.Activity
import com.olesya.intervalrun.domain.calories.Calories
import com.olesya.intervalrun.domain.calories.Profile
import com.olesya.intervalrun.domain.model.WorkoutPlan
import com.olesya.intervalrun.domain.model.WorkoutType
import com.olesya.intervalrun.domain.result.DoneWorkout
import com.olesya.intervalrun.ui.theme.IntervalColors

/** «151 средний · 168 макс»; без среднего — null. */
fun pulseValue(avg: Int?, max: Int?): String? =
    avg?.let { "$it средний" + (max?.let { m -> " · $m макс" } ?: "") }

/** Темп пробежки, сек/км; null — дистанции нет. */
internal fun runPace(w: DoneWorkout): Int? = if (w.meters > 0) Math.round(w.seconds * 1000.0 / w.meters).toInt() else null

/** Калории пробежки: пульс (если внесён) или MET по темпу; null — нет веса. */
fun runKcal(w: DoneWorkout, avgPulse: Int?, profile: Profile): Int? =
    Calories.estimate(profile, Activity.RUN, w.seconds, avgPulse, runPace(w))

/** Цвет плашки типа: сплошной цвет типа и цвет текста на нём. */
fun typeChipColors(type: WorkoutType): Pair<Color, Color> = when (type) {
    WorkoutType.INTERVAL -> IntervalColors.Interval to Color(0xFF0E1729)
    WorkoutType.EASY -> IntervalColors.Easy to Color(0xFF0E1729)
    WorkoutType.LIGHT -> IntervalColors.Light to Color(0xFF0E1729)
    WorkoutType.FREE -> Color(0xFF8FA3C7) to Color(0xFF0E1729)
}

private fun km(v: Double): String = (if (v % 1.0 == 0.0) v.toInt().toString() else "%.1f".format(java.util.Locale.US, v).replace('.', ','))

/** «спокойный бег 6 км», «интервалы», «лёгкая тренировка». */
fun nextPlanText(p: WorkoutPlan): String = when (p.type) {
    WorkoutType.EASY -> "спокойный бег" + (p.easyTargetKm?.let { " ${km(it)} км" } ?: "")
    WorkoutType.INTERVAL -> "интервалы"
    WorkoutType.LIGHT -> "лёгкая тренировка"
    WorkoutType.FREE -> "тренировка без плана"
}

/**
 * Одна строка «что дальше» итога бега: у плана интервалов — вердикт плана ([intervalVerdict]), иначе
 * «План выполнен. Следующая — спокойный бег 6 км.»; нет ни того ни другого — null (строки нет).
 */
fun runNextLine(done: DoneWorkout, intervalVerdict: String?, nextPlan: WorkoutPlan?): String? {
    if (intervalVerdict != null) return intervalVerdict
    val next = nextPlan?.let { "Следующая — ${nextPlanText(it)}." } ?: return null
    return if (done.plan != null && done.counted) "План выполнен. $next" else next
}
