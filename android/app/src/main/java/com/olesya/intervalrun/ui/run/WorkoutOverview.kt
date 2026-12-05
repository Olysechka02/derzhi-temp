package com.olesya.intervalrun.ui.run

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.olesya.intervalrun.domain.exercise.ExerciseSession
import com.olesya.intervalrun.domain.model.BlockKind
import com.olesya.intervalrun.domain.model.PlanItem
import com.olesya.intervalrun.domain.model.WorkoutPlan
import com.olesya.intervalrun.domain.model.estimatedMinutes
import com.olesya.intervalrun.ui.exercises.estimateMinutes
import com.olesya.intervalrun.ui.home.roundsWord
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.IntervalColors

enum class OverviewState { DONE, CURRENT, UPCOMING }

/**
 * Строка общего списка тренировки «бег + упражнения». [kind] — цвет точки отрезка (null — упражнения),
 * [header] — заголовок группы (повторы, комплекс), [indent] — строка внутри группы.
 */
data class OverviewRow(
    val title: String,
    val detail: String,
    val kind: BlockKind?,
    val state: OverviewState,
    val header: Boolean = false,
    val indent: Boolean = false,
)

/** «3 раза», «1 раз», «8 раз» — как в её старом приложении. */
private fun timesWord(n: Int): String {
    val m100 = n % 100
    val m10 = n % 10
    return if (m100 !in 11..14 && m10 in 2..4) "раза" else "раз"
}

private fun String.cap() = replaceFirstChar { it.uppercase() }

/** Минуты всей тренировки: бег по плану + комплекс после него. */
fun totalMinutes(plan: WorkoutPlan, exercises: ExerciseSession?): Int =
    plan.estimatedMinutes() + (exercises?.let(::estimateMinutes) ?: 0)

/**
 * Один список тренировки: отрезки бега (разминка/ходьба, «3 раза» с бегом и ускорениями, заминка/ходьба), затем
 * упражнения после бега (круговая с кругами, упражнение после кругов, растяжка). [currentIndex] — идущий отрезок
 * (null — предпросмотр, всё впереди).
 */
fun overviewRows(plan: WorkoutPlan, exercises: ExerciseSession?, setLabel: String?, currentIndex: Int?): List<OverviewRow> {
    val out = mutableListOf<OverviewRow>()
    fun stateOf(range: IntRange): OverviewState = when {
        currentIndex == null -> OverviewState.UPCOMING
        currentIndex > range.last -> OverviewState.DONE
        currentIndex in range -> OverviewState.CURRENT
        else -> OverviewState.UPCOMING
    }
    var idx = 0
    for (item in plan.items) {
        when (item) {
            is PlanItem.Block -> {
                out += OverviewRow(segmentName(item.kind, plan.type), amountLabel(item.amount), item.kind, stateOf(idx..idx))
                idx++
            }
            is PlanItem.Repeat -> {
                val n = item.items.size
                val range = idx until idx + item.times * n
                val st = stateOf(range)
                val detail = if (st == OverviewState.CURRENT && currentIndex != null) {
                    "сейчас ${(currentIndex - idx) / n + 1} из ${item.times}"
                } else {
                    ""
                }
                out += OverviewRow("${item.times} ${timesWord(item.times)}", detail, null, st, header = true)
                item.items.forEachIndexed { j, b ->
                    val inner = if (st == OverviewState.CURRENT && currentIndex != null) {
                        if ((currentIndex - idx) % n == j) OverviewState.CURRENT else OverviewState.UPCOMING
                    } else {
                        st
                    }
                    out += OverviewRow(segmentName(b.kind, plan.type), amountLabel(b.amount), b.kind, inner, indent = true)
                }
                idx += item.times * n
            }
        }
    }
    if (exercises != null) {
        val after = OverviewState.UPCOMING
        val r = exercises.rounds
        // Упражнения выключены или её набор пуст — остаётся одна растяжка (правки 6): заголовка комплекса нет.
        val hasExercises = exercises.circuit.isNotEmpty() || exercises.finishers.isNotEmpty()
        if (hasExercises) {
            out += OverviewRow(
                setLabel ?: "Упражнения",
                (if (exercises.circuit.isNotEmpty()) "$r ${roundsWord(r)} · " else "") + "~${estimateMinutes(exercises)} мин",
                null, after, header = true,
            )
        }
        exercises.circuit.forEach { (ex, a) ->
            val amount = if (ex.baseReps != null) "$a раз" else formatClock(a)
            out += OverviewRow(ex.name.cap(), amount + if (ex.perSide) " · на каждую сторону" else "", null, after, indent = true)
        }
        exercises.finishers.forEach { (ex, a) ->
            val amount = if (ex.baseReps != null) "$a раз" else formatClock(a)
            out += OverviewRow(ex.name.cap(), "$amount · после кругов", null, after, indent = true)
        }
        if (exercises.stretch.isNotEmpty()) {
            out += OverviewRow(
                "Растяжка",
                "${exercises.stretch.size} упр. · " + formatClock(exercises.stretch.sumOf { it.second }),
                null, after, header = !hasExercises, indent = hasExercises,
            )
        }
    }
    return out
}

const val OVERVIEW_LIST_TAG = "overview_list"
fun overviewRowTag(i: Int) = "overview_row_$i"

/** Общий список «бег + упражнения» — для предпросмотра и для «…» на экране бега. */
@Composable
fun WorkoutOverviewList(rows: List<OverviewRow>, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().testTag(OVERVIEW_LIST_TAG), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEachIndexed { i, row ->
            val shape = RoundedCornerShape(14.dp)
            val current = row.state == OverviewState.CURRENT
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = if (row.indent) 18.dp else 0.dp)
                    .alpha(if (row.state == OverviewState.DONE) 0.45f else 1f)
                    .clip(shape)
                    .background(if (row.header) Color.Transparent else AppColors.Surface)
                    .then(if (current && !row.header) Modifier.border(1.5.dp, AppColors.Accent, shape) else Modifier)
                    .padding(horizontal = 12.dp, vertical = if (row.header) 4.dp else 9.dp)
                    .testTag(overviewRowTag(i)),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!row.header) {
                    Box(
                        Modifier.size(10.dp).clip(CircleShape)
                            .background(row.kind?.let(::segmentColor) ?: IntervalColors.Exercises),
                    )
                }
                Text(
                    row.title,
                    Modifier.weight(1f),
                    fontSize = if (row.header) 13.sp else 14.sp,
                    fontWeight = if (row.header) FontWeight.ExtraBold else FontWeight.SemiBold,
                    color = if (row.header) AppColors.Muted else AppColors.Text,
                )
                if (row.detail.isNotEmpty()) {
                    Text(
                        row.detail,
                        fontSize = 13.sp,
                        fontWeight = if (current) FontWeight.ExtraBold else FontWeight.Normal,
                        color = if (current) AppColors.Accent else AppColors.Muted,
                    )
                }
            }
        }
    }
}
