package com.olesya.intervalrun.ui.gym

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.olesya.intervalrun.data.ExerciseDay
import com.olesya.intervalrun.domain.gym.CatalogExercise
import com.olesya.intervalrun.domain.gym.ExerciseKind
import com.olesya.intervalrun.domain.gym.ExerciseTechnique
import com.olesya.intervalrun.domain.gym.GymRules
import com.olesya.intervalrun.domain.gym.MuscleGroup
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.GymColors
import com.olesya.intervalrun.ui.theme.PrimaryButton
import com.olesya.intervalrun.ui.theme.TopBar
import java.time.ZoneId

const val GYM_DETAIL_EDIT_TAG = "gym_detail_edit"
const val GYM_DETAIL_HISTORY_TAG = "gym_detail_history"
const val GYM_DETAIL_STEPS_TAG = "gym_detail_steps"
const val GYM_DETAIL_MISTAKES_TAG = "gym_detail_mistakes"
const val GYM_DETAIL_BREATHING_TAG = "gym_detail_breathing"
const val GYM_DETAIL_MUSCLES_TAG = "gym_detail_muscles"

/** Сводка истории упражнения для карточки: лучшее, последний раз, сколько тренировок. */
internal fun detailHistoryLines(ex: CatalogExercise?, history: List<ExerciseDay>, zone: ZoneId): List<String> {
    if (history.isEmpty()) return listOf("Ещё не выполнялось")
    val all = history.flatMap { it.sets }
    val best = when (ex?.kind) {
        ExerciseKind.TIMED -> all.mapNotNull { it.seconds }.maxOrNull()?.let { "Лучшее: $it с" }
        ExerciseKind.BODYWEIGHT -> all.mapNotNull { it.reps }.maxOrNull()?.let { "Лучшее: $it повт." }
        else -> all.mapNotNull { it.weight }.maxOrNull()?.let { "Лучший вес: ${GymRules.formatWeight(it)} кг" }
    }
    val last = history.maxBy { it.startedAtMs }
    return listOfNotNull(
        best,
        "Последний раз: ${GymFormat.dayHeader(last.startedAtMs, zone)} · ${GymRules.formatSets(last.sets)}",
        "Всего: ${GymFormat.workouts(history.size)}",
    )
}

/**
 * Экран упражнения (из программы, из тренировки, с итога): большая анимированная картинка, название,
 * подробная техника — «Как выполнять» (шаги), «Частые ошибки», «Дыхание», «Что работает» ([technique]; нет
 * текста — группы мышц и подсказки из библиотеки), инвентарь, её история (лучшее, последний раз) и
 * «Изменить в программе» ([onEdit] null — без кнопки). [history] null — ещё грузится.
 */
@Composable
fun GymExerciseDetailScreen(
    exercise: CatalogExercise?,
    exerciseId: String,
    history: List<ExerciseDay>?,
    onBack: () -> Unit,
    onEdit: (() -> Unit)?,
    onChart: (() -> Unit)? = null,
    zone: ZoneId = ZoneId.systemDefault(),
    technique: ExerciseTechnique? = null,
) {
    val d = exercise?.details
    Surface(Modifier.fillMaxSize(), color = AppColors.Bg) {
        Column(Modifier.fillMaxSize()) {
            TopBar("Упражнение", onBack = onBack)
            Column(
                Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ExerciseAnimation(exercise?.imageId, exercise?.muscle ?: MuscleGroup.CORE, Modifier.fillMaxWidth().height(260.dp))
                Text(exercise?.name ?: exerciseId, fontSize = 20.sp, fontWeight = FontWeight.Black, lineHeight = 24.sp)
                if (technique != null) {
                    Column(Modifier.testTag(GYM_DETAIL_STEPS_TAG), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Label("Как выполнять")
                        technique.steps.forEachIndexed { i, step ->
                            Row {
                                Text("${i + 1}.", Modifier.padding(end = 6.dp), color = GymColors.Indigo, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                                Text(step, color = COMMENT_COLOR, fontSize = 14.sp, lineHeight = 18.sp)
                            }
                        }
                    }
                    if (technique.mistakes.isNotEmpty()) {
                        Column(Modifier.testTag(GYM_DETAIL_MISTAKES_TAG), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Label("Частые ошибки")
                            technique.mistakes.forEach { Text("• $it", color = COMMENT_COLOR, fontSize = 14.sp, lineHeight = 18.sp) }
                        }
                    }
                    if (technique.breathing.isNotBlank()) Info("Дыхание", technique.breathing, Modifier.testTag(GYM_DETAIL_BREATHING_TAG))
                    if (technique.muscles.isNotBlank()) Info("Что работает", technique.muscles, Modifier.testTag(GYM_DETAIL_MUSCLES_TAG))
                    if (d != null && d.equipment.isNotBlank()) Info("Инвентарь", d.equipment)
                } else {
                    if (d != null) {
                        Info("Мышцы", (listOf(d.group) + d.secondary).joinToString(", "))
                        if (d.equipment.isNotBlank()) Info("Инвентарь", d.equipment)
                    }
                    d?.cues?.takeIf { it.isNotEmpty() }?.let { cues ->
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Label("Техника")
                            cues.forEach { Text("• $it", color = COMMENT_COLOR, fontSize = 14.sp, lineHeight = 18.sp) }
                        }
                    }
                }
                exercise?.maxWeight?.let { Info("Макс. вес", "${GymRules.formatWeight(it)} кг — дальше растут повторы, потом подходы") }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { Label("История") }
                    if (onChart != null) GymChartLink(onChart)
                }
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(AppColors.Surface).padding(12.dp)
                        .testTag(GYM_DETAIL_HISTORY_TAG),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (history == null) {
                        Text("Загружаю…", color = AppColors.Muted, fontSize = 14.sp)
                    } else {
                        detailHistoryLines(exercise, history, zone).forEach { Text(it, fontSize = 14.sp) }
                    }
                }
            }
            if (onEdit != null) {
                PrimaryButton(
                    "Изменить в программе", onClick = onEdit,
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp, top = 6.dp).testTag(GYM_DETAIL_EDIT_TAG),
                    color = GymColors.IndigoDark,
                )
            }
        }
    }
}

@Composable
private fun Info(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Label(label)
        Text(value, fontSize = 14.sp)
    }
}

@Composable
private fun Label(text: String) {
    Text(text.uppercase(), fontSize = 12.sp, letterSpacing = 0.7.sp, color = AppColors.Muted, fontWeight = FontWeight.SemiBold)
}
