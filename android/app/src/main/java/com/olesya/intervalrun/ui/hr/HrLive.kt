package com.olesya.intervalrun.ui.hr

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.olesya.intervalrun.data.GymSession
import com.olesya.intervalrun.domain.hr.HrChip
import com.olesya.intervalrun.hr.HrMonitor
import com.olesya.intervalrun.hr.HrWorkouts
import com.olesya.intervalrun.ui.theme.AppColors
import kotlinx.coroutines.delay

const val HR_CHIP_TAG = "hr_chip"

/** Текущее состояние плашки пульса (пересчёт раз в секунду — чтобы застывшее значение сменилось на «—»). */
@Composable
fun rememberHrChip(): HrChip {
    val s by HrMonitor.status.collectAsState()
    var now by remember { mutableLongStateOf(HrMonitor.clock()) }
    LaunchedEffect(s.remembered) {
        while (s.remembered) {
            now = HrMonitor.clock()
            delay(1_000)
        }
    }
    return HrChip.of(s.remembered, s.connected, s.bpm, s.atMs, maxOf(now, s.atMs ?: 0L))
}

/** «♥ 148» на экранах тренировки; «♥ —» серым без связи; без запомненных часов — ничего. */
@Composable
fun HrLiveChip(modifier: Modifier = Modifier, chip: HrChip = rememberHrChip()) {
    if (chip is HrChip.Hidden) return
    val live = chip is HrChip.Bpm
    Text(
        chip.text,
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (live) Color(0x33FF6B81) else AppColors.Surface2)
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .testTag(HR_CHIP_TAG),
        color = if (live) Color(0xFFFF8FA0) else AppColors.Muted,
        fontSize = 15.sp,
        fontWeight = FontWeight.ExtraBold,
    )
}

/** Экран идущей тренировки зала: подключиться к часам (идемпотентно, и после перезапуска приложения). */
@Composable
fun GymHrEffect(session: GymSession) {
    val context = LocalContext.current
    LaunchedEffect(session.id, session.finished) {
        if (!session.finished) HrWorkouts.gymOpened(context, session.id, session.startedAtMs)
    }
}
