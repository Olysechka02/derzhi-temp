package com.olesya.intervalrun.ui.gym

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.olesya.intervalrun.domain.gym.stepper.StepperBlock
import com.olesya.intervalrun.domain.gym.stepper.StepperPlan
import com.olesya.intervalrun.domain.gym.stepper.StepperProgress
import com.olesya.intervalrun.domain.gym.stepper.StepperText
import com.olesya.intervalrun.domain.gym.stepper.planFor
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.GymColors
import com.olesya.intervalrun.ui.theme.PrimaryButton
import java.time.ZoneId

const val STEPPER_TAB_START_TAG = "stepper_tab_start"
const val STEPPER_TAB_PROGRAM_TAG = "stepper_tab_program"
const val STEPPER_TAB_PLAN_TAG = "stepper_tab_plan"
const val STEPPER_TAB_TRIAL_TAG = "stepper_tab_trial"
const val STEPPER_TAB_PULSE_MISSING_TAG = "stepper_tab_pulse_missing"
const val STEPPER_TAB_HISTORY_TAG = "stepper_tab_history"
const val STEPPER_TAB_ALL_HISTORY_TAG = "stepper_tab_all_history"
fun stepperTabBlockTag(id: Long) = "stepper_tab_block_$id"

/** Сколько прошлых блоков показываем на вкладке; остальные — в «Истории». */
const val STEPPER_TAB_HISTORY_LIMIT = 15

/** Подпись строки прошлого блока: «22 мин · ур. 6 / пики 8 · пульс 148». Старые блоки из тренировок зала — такие же отдельные записи. */
internal fun stepperBlockLine(b: StepperBlock): String =
    StepperText.sessionLine(b.plan, b.actualSeconds, b.avgPulse, b.pulseUnknown)

/**
 * Вкладка «Степпер» на главной: текущая неделя плана, блок на сегодня (полоска отрезков), «Начать»,
 * вход в «Программу степпера» и список прошлых блоков. Блок запускается сам по себе, без тренировки зала.
 */
@Composable
fun StepperHomeContent(
    progress: StepperProgress?,
    blocks: List<StepperBlock>,
    /** Идёт блок степпера (в том числе внутри тренировки): «Начать» превращается в «Продолжить». */
    running: Boolean,
    onStart: () -> Unit,
    onProgram: () -> Unit,
    onOpenBlock: (Long) -> Unit,
    /** «Степпер 24.11 — пульс не внесён»; null — таких блоков нет. */
    pulseMissing: String? = null,
    onEnterPulse: () -> Unit = {},
    onAllHistory: () -> Unit = {},
    zone: ZoneId = ZoneId.systemDefault(),
    modifier: Modifier = Modifier,
    /** Первая тренировка — пробный блок (на входе нажато «Не знаю»): вместо плана недели карточка пробы. */
    trialFirst: Boolean = false,
) {
    Column(modifier.fillMaxWidth().padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (trialFirst) {
            Column(
                Modifier.padding(horizontal = 20.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(AppColors.Surface)
                    .padding(16.dp).testTag(STEPPER_TAB_TRIAL_TAG),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("СЕГОДНЯ", fontSize = 12.sp, letterSpacing = 0.7.sp, color = AppColors.Muted, fontWeight = FontWeight.SemiBold)
                Text("Пробный блок · 10 минут", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = AppColors.Text)
                Text(
                    "Подберём твой уровень. Старт с самого лёгкого, каждые 2 минуты голос скажет «прибавь уровень». " +
                        "Нажми «Хватит», когда говорить на ходу станет трудно.",
                    fontSize = 13.sp, color = AppColors.Muted,
                )
            }
        } else if (progress != null) {
            val plan: StepperPlan = planFor(progress)
            Column(
                Modifier.padding(horizontal = 20.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(AppColors.Surface)
                    .padding(16.dp).testTag(STEPPER_TAB_PLAN_TAG),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("СЕГОДНЯ", fontSize = 12.sp, letterSpacing = 0.7.sp, color = AppColors.Muted, fontWeight = FontWeight.SemiBold)
                Text(StepperText.planLine(progress), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = AppColors.Text)
                Text(StepperText.shape(plan), fontSize = 13.sp, color = AppColors.Muted)
                StepperStrip(plan, -1, Modifier.padding(top = 6.dp))
                Text(StepperText.reason(progress), fontSize = 12.sp, color = AppColors.Muted, modifier = Modifier.padding(top = 4.dp))
            }
        }
        if (pulseMissing != null) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp)
                    .clip(RoundedCornerShape(16.dp)).background(AppColors.Surface).padding(horizontal = 14.dp, vertical = 10.dp)
                    .testTag(STEPPER_TAB_PULSE_MISSING_TAG),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(pulseMissing, Modifier.weight(1f), fontSize = 13.sp, color = AppColors.Text)
                PulseChip("Внести пульс", onClick = onEnterPulse)
            }
        }
        PrimaryButton(
            if (running) "Продолжить" else "Начать",
            onClick = onStart,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).testTag(STEPPER_TAB_START_TAG),
            color = GymColors.Indigo,
        )
        Text(
            "Программа степпера ›",
            Modifier.padding(horizontal = 20.dp).clip(RoundedCornerShape(8.dp))
                .clickable(role = Role.Button, onClick = onProgram).testTag(STEPPER_TAB_PROGRAM_TAG).padding(vertical = 6.dp),
            fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = GymColors.Indigo,
        )
        Text(
            "ПРОШЛЫЕ БЛОКИ",
            Modifier.padding(start = 20.dp, top = 6.dp),
            fontSize = 12.sp, letterSpacing = 0.7.sp, color = AppColors.Muted, fontWeight = FontWeight.SemiBold,
        )
        if (blocks.isEmpty()) {
            Text(
                "Пока нет ни одного блока. Первый появится здесь после «Начать».",
                Modifier.padding(horizontal = 20.dp).testTag(STEPPER_TAB_HISTORY_TAG),
                fontSize = 13.sp, color = AppColors.Muted,
            )
        } else {
            Column(Modifier.padding(horizontal = 20.dp).testTag(STEPPER_TAB_HISTORY_TAG), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                blocks.take(STEPPER_TAB_HISTORY_LIMIT).forEach { b ->
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(AppColors.Surface)
                            .clickable(role = Role.Button) { onOpenBlock(b.id) }
                            .padding(horizontal = 14.dp, vertical = 10.dp).testTag(stepperTabBlockTag(b.id)),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            "${GymFormat.dayHeader(b.startedAtMs, zone)} · ${GymFormat.time(b.startedAtMs, zone)}",
                            fontSize = 14.sp, fontWeight = FontWeight.Bold, color = AppColors.Text,
                        )
                        Text(stepperBlockLine(b), fontSize = 12.sp, color = AppColors.Muted)
                        if (b.pulseMissing) Text("пульс не внесён — открой и внеси", fontSize = 12.sp, color = GymColors.Indigo)
                    }
                }
                if (blocks.size > STEPPER_TAB_HISTORY_LIMIT) {
                    Text(
                        "Все блоки в «Истории» ›",
                        Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onAllHistory)
                            .testTag(STEPPER_TAB_ALL_HISTORY_TAG).padding(vertical = 6.dp),
                        fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = GymColors.Indigo,
                    )
                }
            }
        }
    }
}
