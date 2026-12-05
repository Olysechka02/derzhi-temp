package com.olesya.intervalrun.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.olesya.intervalrun.IntervalApp
import com.olesya.intervalrun.domain.onboarding.OnboardingFlow
import com.olesya.intervalrun.domain.onboarding.Pursuit
import com.olesya.intervalrun.domain.gym.stepper.MAX_BASE_LEVEL
import com.olesya.intervalrun.ui.home.HomePrefs
import com.olesya.intervalrun.ui.setup.StepperPrefs
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.GhostButton
import com.olesya.intervalrun.ui.theme.SoftBox
import kotlinx.coroutines.launch

fun programLevelChangeTag(p: Pursuit) = "program_level_change_${p.name}"
const val PROGRAM_LEVEL_OK_TAG = "program_level_ok"
const val PROGRAM_RESTART_CONFIRM_TAG = "program_restart_confirm"
const val PROGRAM_RESTART_CANCEL_TAG = "program_restart_cancel"
const val PROGRAM_LEVEL_DONE_TAG = "program_level_done"

const val RESTART_TITLE = "Начать программу заново?"
const val RESTART_TEXT = "История останется: тренировки, фото и достижения не удаляются. Заново собираются только план, очередь и программы этой тренировки."

/** Ответы настроек в выбор для записи; null — ответов не хватает. */
internal fun LevelAnswers.toChoice(p: Pursuit): LevelChoice? {
    val l = level ?: return null
    return when (p) {
        Pursuit.RUN -> LevelChoice(l, runDays = if (l == com.olesya.intervalrun.domain.start.Level.BEGINNER) 3 else runDays)
        Pursuit.GYM -> LevelChoice(l, gymPlace = gymPlace ?: return null, gymDays = gymDays)
        Pursuit.STEPPER -> {
            val base = stepperBase.trim().toIntOrNull()?.takeIf { it in 1..MAX_BASE_LEVEL }
            if (!stepperUnknown && base == null) return null
            LevelChoice(l, stepperBase = if (stepperUnknown) null else base)
        }
    }
}

/**
 * «Уровень и программа» в настройках: по строке на тренировку, «Изменить» открывает те же вопросы, что на входе,
 * затем «Начать программу заново? История останется». История, фото и достижения не трогаются: пересобираются только
 * план, очередь и программы этой тренировки (зал: новые программы добавляются, неправленые прежние стартовые убираются,
 * правленые и свои остаются).
 */
@Composable
fun ProgramLevelBox() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<Pursuit?>(null) }
    var answers by remember { mutableStateOf(LevelAnswers()) }
    var confirming by remember { mutableStateOf<Pair<Pursuit, LevelChoice>?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableStateOf(0) }

    SoftBox(title = "Уровень и программа") {
        Text("Уровень задаёт, с чего начинается программа. Менять можно отдельно для каждой тренировки.", style = MaterialTheme.typography.bodyMedium)
        Pursuit.entries.forEach { p ->
            val level = remember(tick) { ProgramPrefs.level(context, p) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(p.title, fontSize = 15.sp, color = AppColors.Text)
                    Text(level?.let(OnboardingFlow::levelTitle) ?: "не выбран", fontSize = 13.sp, color = AppColors.Muted)
                }
                GhostButton("Изменить", onClick = {
                    answers = LevelAnswers(
                        level = level, runDays = ProgramPrefs.runDays(context),
                        gymPlace = ProgramPrefs.gymPlace(context), gymDays = ProgramPrefs.gymDays(context),
                        stepperBase = ProgramPrefs.stepperBase(context)?.toString().orEmpty(),
                    )
                    editing = p
                }, modifier = Modifier.testTag(programLevelChangeTag(p)))
            }
        }
        message?.let { Text(it, Modifier.testTag(PROGRAM_LEVEL_DONE_TAG), style = MaterialTheme.typography.bodyMedium) }
    }

    editing?.let { p ->
        AlertDialog(
            onDismissRequest = { editing = null },
            containerColor = AppColors.Surface,
            title = { Text("Уровень · ${p.title.lowercase()}", color = AppColors.Text) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    LevelQuestions(p, answers, onChange = { answers = it })
                }
            },
            confirmButton = {
                val choice = answers.toChoice(p)
                TextButton(onClick = { choice?.let { confirming = p to it; editing = null } }, enabled = choice != null, modifier = Modifier.testTag(PROGRAM_LEVEL_OK_TAG)) {
                    Text("Дальше")
                }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Отмена") } },
        )
    }

    confirming?.let { (p, choice) ->
        AlertDialog(
            onDismissRequest = { confirming = null },
            containerColor = AppColors.Surface,
            title = { Text(RESTART_TITLE, color = AppColors.Text) },
            text = { Text(RESTART_TEXT, color = AppColors.Text) },
            confirmButton = {
                TextButton(onClick = {
                    confirming = null
                    scope.launch {
                        val app = context.applicationContext as IntervalApp
                        ProgramSetup.apply(context, p, choice, fresh = false, app.repository, app.gymRepository)
                        tick++
                        val hidden = p.tab() !in HomePrefs.enabledTabs(context)
                        message = "Готово: ${p.title.lowercase()}, ${OnboardingFlow.levelTitle(choice.level).lowercase()} уровень." +
                            if (hidden) " Вкладка выключена, включи её в «Мои тренировки»." else ""
                    }
                }, modifier = Modifier.testTag(PROGRAM_RESTART_CONFIRM_TAG)) { Text("Начать заново") }
            },
            dismissButton = {
                TextButton(onClick = { confirming = null }, modifier = Modifier.testTag(PROGRAM_RESTART_CANCEL_TAG)) { Text("Отмена") }
            },
        )
    }
}
