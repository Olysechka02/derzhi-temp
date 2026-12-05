package com.olesya.intervalrun.ui.plan

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.olesya.intervalrun.domain.model.ExerciseSet
import com.olesya.intervalrun.domain.model.WorkoutPlan
import com.olesya.intervalrun.domain.model.WorkoutType
import com.olesya.intervalrun.ui.home.color
import com.olesya.intervalrun.ui.home.title
import com.olesya.intervalrun.ui.theme.IntervalColors
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.PrimaryButton
import com.olesya.intervalrun.ui.theme.SegmentedOption
import com.olesya.intervalrun.ui.theme.SoftBox
import com.olesya.intervalrun.ui.theme.TopBar
import com.olesya.intervalrun.ui.theme.numbers
import com.olesya.intervalrun.ui.home.gradient
import com.olesya.intervalrun.ui.home.label
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import java.util.Locale

const val EDIT_SAVE_TAG = "edit_save"
const val EDIT_BACK_TAG = "edit_back"
const val EDIT_POST_RUN_TAG = "edit_post_run"
fun stepTag(field: String, plus: Boolean) = "edit_${field}_${if (plus) "plus" else "minus"}"
fun stepValueTag(field: String) = "edit_${field}_value"
fun exercisesTag(set: ExerciseSet?) = "edit_exercises_${set?.name ?: "NONE"}"

/** Редактор тренировки. Тип задан и не меняется; поля — шаговые кнопки ± с границами. */
@Composable
fun EditWorkoutScreen(
    initial: WorkoutPlan,
    isNew: Boolean,
    onSave: (WorkoutPlan) -> Unit,
    onBack: () -> Unit,
    /** Строка «Упражнения после бега» — редактор блока для выбранного комплекса; null — строки нет. */
    onPostRun: ((ExerciseSet) -> Unit)? = null,
) {
    var type by rememberSaveable { mutableStateOf(initial.type) }
    var reps by rememberSaveable { mutableStateOf(initial.toDraft().reps) }
    var fastM by rememberSaveable { mutableStateOf(initial.toDraft().fastM) }
    var recoverM by rememberSaveable { mutableStateOf(initial.toDraft().recoverM) }
    var warmup by rememberSaveable { mutableStateOf(initial.toDraft().warmupMin) }
    var cooldown by rememberSaveable { mutableStateOf(initial.toDraft().cooldownMin) }
    var tenths by rememberSaveable { mutableStateOf(initial.toDraft().easyTenths) }
    var lightMin by rememberSaveable { mutableStateOf(initial.toDraft().lightMin) }
    var exercises by rememberSaveable { mutableStateOf(initial.exercises) }
    val color = type.color()

    Surface(Modifier.fillMaxSize(), color = AppColors.Bg) {
      Column(Modifier.fillMaxSize()) {
        TopBar(if (isNew) "Новая: ${type.title()}" else type.title(), onBack = onBack, backTag = EDIT_BACK_TAG, titleColor = color)
        Column(Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (type) {
                    WorkoutType.INTERVAL -> {
                        Stepper("Повторы", "reps", "$reps", reps > PlanLimits.REPS.first, reps < PlanLimits.REPS.last,
                            { reps = reps.stepped(-1, PlanLimits.REPS) }, { reps = reps.stepped(1, PlanLimits.REPS) })
                        Stepper("Ускорение, м", "fast", "$fastM", fastM > PlanLimits.FAST_M.first, fastM < PlanLimits.FAST_M.last,
                            { fastM = fastM.stepped(-PlanLimits.METERS_STEP, PlanLimits.FAST_M) },
                            { fastM = fastM.stepped(PlanLimits.METERS_STEP, PlanLimits.FAST_M) })
                        Stepper("Восстановление, м", "recover", "$recoverM", recoverM > PlanLimits.RECOVER_M.first, recoverM < PlanLimits.RECOVER_M.last,
                            { recoverM = recoverM.stepped(-PlanLimits.METERS_STEP, PlanLimits.RECOVER_M) },
                            { recoverM = recoverM.stepped(PlanLimits.METERS_STEP, PlanLimits.RECOVER_M) })
                        Stepper("Разминка, мин", "warmup", "$warmup", warmup > PlanLimits.WARMUP_MIN.first, warmup < PlanLimits.WARMUP_MIN.last,
                            { warmup = warmup.stepped(-1, PlanLimits.WARMUP_MIN) }, { warmup = warmup.stepped(1, PlanLimits.WARMUP_MIN) })
                        Stepper("Заминка, мин", "cooldown", "$cooldown", cooldown > PlanLimits.COOLDOWN_MIN.first, cooldown < PlanLimits.COOLDOWN_MIN.last,
                            { cooldown = cooldown.stepped(-1, PlanLimits.COOLDOWN_MIN) }, { cooldown = cooldown.stepped(1, PlanLimits.COOLDOWN_MIN) })
                    }
                    WorkoutType.EASY -> Stepper(
                        "Дистанция, км", "km", String.format(Locale.US, "%.1f", tenths / 10.0).replace('.', ','),
                        tenths > PlanLimits.EASY_TENTHS.first, tenths < PlanLimits.EASY_TENTHS.last,
                        { tenths = tenths.stepped(-1, PlanLimits.EASY_TENTHS) }, { tenths = tenths.stepped(1, PlanLimits.EASY_TENTHS) },
                    )
                    WorkoutType.LIGHT -> Stepper(
                        "Длительность, мин", "light", "$lightMin",
                        lightMin > PlanLimits.LIGHT_MIN.first, lightMin < PlanLimits.LIGHT_MIN.last,
                        { lightMin = lightMin.stepped(-PlanLimits.LIGHT_STEP, PlanLimits.LIGHT_MIN) },
                        { lightMin = lightMin.stepped(PlanLimits.LIGHT_STEP, PlanLimits.LIGHT_MIN) },
                    )
                    WorkoutType.FREE -> Unit
                }
                SoftBox(title = "Упражнения после") {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(AppColors.Surface2).padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        ExerciseChoice("Нет", null, exercises, Modifier.weight(1f)) { exercises = it }
                        ExerciseChoice(ExerciseSet.STRENGTH.label(), ExerciseSet.STRENGTH, exercises, Modifier.weight(1f)) { exercises = it }
                        ExerciseChoice(ExerciseSet.KNEE.label(), ExerciseSet.KNEE, exercises, Modifier.weight(1f)) { exercises = it }
                    }
                    // Что именно делать после бега (свой набор, порядок, растяжка) — в редакторе блока (правки 6).
                    val chosen = exercises
                    if (onPostRun != null && chosen != null) {
                        com.olesya.intervalrun.ui.theme.GhostButton(
                            "Упражнения после бега", onClick = { onPostRun(chosen) },
                            modifier = Modifier.fillMaxWidth().testTag(EDIT_POST_RUN_TAG),
                        )
                    }
                }
            }
            PrimaryButton(
                "Сохранить",
                onClick = {
                    val draft = initial.toDraft().copy(
                        type = type, reps = reps, fastM = fastM, recoverM = recoverM, warmupMin = warmup,
                        cooldownMin = cooldown, easyTenths = tenths, lightMin = lightMin, exercises = exercises,
                    )
                    onSave(draft.toPlan())
                },
                modifier = Modifier.fillMaxWidth().testTag(EDIT_SAVE_TAG),
                color = type.gradient().last(),
            )
        }
      }
    }
}

@Composable
private fun Stepper(
    label: String,
    field: String,
    value: String,
    canMinus: Boolean,
    canPlus: Boolean,
    onMinus: () -> Unit,
    onPlus: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(AppColors.Surface).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        StepButton("−", canMinus, stepTag(field, false), onMinus)
        Text(
            value,
            Modifier.padding(horizontal = 4.dp).size(width = 64.dp, height = 26.dp).testTag(stepValueTag(field)),
            style = numbers(18),
            textAlign = TextAlign.Center,
        )
        StepButton("+", canPlus, stepTag(field, true), onPlus)
    }
}

@Composable
private fun StepButton(text: String, enabled: Boolean, tag: String, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).background(AppColors.Surface2)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = if (enabled) AppColors.Text else AppColors.Muted.copy(alpha = 0.4f))
    }
}

@Composable
private fun ExerciseChoice(
    text: String,
    value: ExerciseSet?,
    selected: ExerciseSet?,
    modifier: Modifier,
    onPick: (ExerciseSet?) -> Unit,
) {
    SegmentedOption(
        text,
        selected = value == selected,
        onClick = { onPick(value) },
        modifier = modifier.testTag(exercisesTag(value)),
        selectedColor = IntervalColors.ExercisesButton,
    )
}
