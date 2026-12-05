package com.olesya.intervalrun.ui.gym

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.olesya.intervalrun.domain.gym.Warmup
import com.olesya.intervalrun.domain.gym.WarmupClock
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.GhostButton
import com.olesya.intervalrun.ui.theme.GymColors
import com.olesya.intervalrun.ui.theme.PrimaryButton
import com.olesya.intervalrun.ui.theme.ProgressRing
import com.olesya.intervalrun.ui.theme.TopBar

const val GYM_WARMUP_TIMER_TAG = "gym_warmup_timer"
const val GYM_WARMUP_DONE_TAG = "gym_warmup_done"
const val GYM_WARMUP_ROW_TAG = "gym_warmup_row"
fun gymWarmupJointTag(i: Int) = "gym_warmup_joint_$i"

/**
 * Разминка — первая страница свайпа тренировки: 5 минут (3 суставная с чек-листом, 2 лёгкое кардио /
 * степпер 3–4), таймер «Старт / Стоп» и «Сделала» (отметка у тренировки, в процент не входит).
 * Часы [clock] живут вне экрана (WarmupTimer): уход со страницы их не останавливает; [onStart] / [onStop] —
 * старт (и «Заново» после конца) и пауза.
 */
@Composable
fun GymWarmupScreen(
    title: String,
    done: Boolean,
    nowMs: Long,
    onBack: () -> Unit,
    onDone: (Boolean) -> Unit,
    onNext: (() -> Unit)?,
    clock: WarmupClock = WarmupClock(),
    onStart: () -> Unit = {},
    onStop: () -> Unit = {},
) {
    val running = clock.running
    val elapsedSec = clock.elapsedSec(nowMs)
    val left = Warmup.remaining(elapsedSec)
    val joints = rememberSaveable { mutableStateOf(List(Warmup.JOINTS.size) { false }) }
    Surface(Modifier.fillMaxSize(), color = AppColors.Bg) {
        Column(Modifier.fillMaxSize()) {
            TopBar(title, onBack = onBack)
            Column(
                Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Разминка", fontSize = 20.sp, fontWeight = FontWeight.Black)
                Text("5 минут · в процент не входит", color = AppColors.Muted, fontSize = 13.sp)
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    ProgressRing(
                        fraction = left.toFloat() / Warmup.TOTAL_SEC,
                        label = GymFormat.clock(left),
                        size = 140.dp,
                        stroke = 12.dp,
                        color = if (running) GymColors.Indigo else AppColors.Line,
                        labelSize = 30.sp,
                    )
                    Text(
                        if (left == 0) "Готово" else Warmup.phase(elapsedSec),
                        Modifier.padding(top = 6.dp),
                        fontSize = 15.sp, fontWeight = FontWeight.ExtraBold,
                    )
                }
                GhostButton(
                    when {
                        running -> "Стоп"
                        left == 0 -> "Заново"
                        elapsedSec > 0 -> "Продолжить"
                        else -> "Старт"
                    },
                    onClick = { if (running) onStop() else onStart() },
                    modifier = Modifier.fillMaxWidth().testTag(GYM_WARMUP_TIMER_TAG),
                )
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(AppColors.Surface).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text("Суставная разминка", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    Text(Warmup.JOINTS_HINT, color = AppColors.Muted, fontSize = 13.sp)
                    Warmup.JOINTS.forEachIndexed { i, name ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .toggleable(joints.value[i], role = Role.Checkbox) { on ->
                                    joints.value = joints.value.toMutableList().also { it[i] = on }
                                }
                                .testTag(gymWarmupJointTag(i)),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = joints.value[i], onCheckedChange = null,
                                colors = CheckboxDefaults.colors(checkedColor = GymColors.Indigo),
                                modifier = Modifier.padding(8.dp),
                            )
                            Text(name, fontSize = 15.sp)
                        }
                    }
                }
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(AppColors.Surface).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text("Лёгкое кардио", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    Text(Warmup.CARDIO_HINT, color = AppColors.Muted, fontSize = 13.sp)
                }
            }
            Column(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp, top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (done) {
                    GhostButton(
                        "Разминка сделана ✓ (снять отметку)", onClick = { onDone(false) },
                        modifier = Modifier.fillMaxWidth().testTag(GYM_WARMUP_DONE_TAG),
                        contentColor = AppColors.Better,
                    )
                } else {
                    PrimaryButton(
                        "Сделано", onClick = { onDone(true); onNext?.invoke() },
                        modifier = Modifier.fillMaxWidth().testTag(GYM_WARMUP_DONE_TAG), color = GymColors.IndigoDark,
                    )
                }
                if (onNext != null) GhostButton("К первому упражнению ›", onClick = onNext, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
