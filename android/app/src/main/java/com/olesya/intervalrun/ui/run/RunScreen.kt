package com.olesya.intervalrun.ui.run

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.olesya.intervalrun.domain.exercise.ExerciseSession
import com.olesya.intervalrun.domain.model.WorkoutPlan
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.ui.semantics.Role
import com.olesya.intervalrun.domain.model.Amount
import com.olesya.intervalrun.domain.model.BlockKind
import com.olesya.intervalrun.domain.model.Segment
import com.olesya.intervalrun.domain.model.WorkoutType
import com.olesya.intervalrun.domain.run.RunState
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.AppIcons
import com.olesya.intervalrun.ui.theme.IntervalColors
import com.olesya.intervalrun.ui.theme.PrimaryButton
import com.olesya.intervalrun.ui.theme.TabularText
import com.olesya.intervalrun.ui.theme.cssGradient
import com.olesya.intervalrun.ui.theme.numbers
import kotlinx.coroutines.delay
import java.util.Locale

const val FINISH_TAG = "finish"
const val PAUSE_TAG = "pause"
const val PLATE_TAG = "plate"
const val RUN_MORE_TAG = "run_more"
const val RUN_OVERVIEW_CLOSE_TAG = "run_overview_close"
const val PLAN_DONE_TAG = "plan_done"
const val GPS_SEARCH_TAG = "gps_search"
const val GPS_LOST_TAG = "gps_lost"
const val FINISH_HOLD_MS = 1500

internal val WalkColor = IntervalColors.Walk

internal fun segmentColor(kind: BlockKind): Color = when (kind) {
    BlockKind.FAST -> IntervalColors.Fast80
    BlockKind.SPRINT -> IntervalColors.Fast100
    BlockKind.EASY -> IntervalColors.Easy
    BlockKind.WARMUP, BlockKind.COOLDOWN -> IntervalColors.WarmupCooldown
    BlockKind.WALK -> WalkColor
}

internal fun segmentGradient(kind: BlockKind): List<Color> = when (kind) {
    BlockKind.FAST -> IntervalColors.Fast80Gradient
    BlockKind.SPRINT -> IntervalColors.Fast100Gradient
    BlockKind.EASY -> IntervalColors.EasyGradient
    BlockKind.WARMUP, BlockKind.COOLDOWN -> IntervalColors.WarmupGradient
    BlockKind.WALK -> IntervalColors.WalkGradient
}

/** Названия как в её старом приложении: Ходьба / Бег / Ускорение 80% / Ускорение 100%. */
internal fun segmentName(kind: BlockKind, planType: WorkoutType?): String = when (kind) {
    BlockKind.WARMUP -> "Разминка"
    BlockKind.EASY -> when (planType) {
        WorkoutType.EASY -> "Спокойный бег"
        WorkoutType.INTERVAL -> "Бег"
        else -> "Спокойно"
    }
    BlockKind.FAST -> "Ускорение 80%"
    BlockKind.SPRINT -> "Ускорение 100%"
    BlockKind.WALK -> "Ходьба"
    BlockKind.COOLDOWN -> "Заминка"
}

internal fun formatClock(seconds: Int): String {
    val s = seconds.coerceAtLeast(0)
    return "%d:%02d".format(s / 60, s % 60)
}

internal fun formatPace(secPerKm: Int?): String = if (secPerKm == null || secPerKm <= 0) "—" else formatClock(secPerKm)

internal fun formatKm(meters: Double): String = "%.2f".format(java.util.Locale.US, meters / 1000.0).replace('.', ',')

internal fun formatMeters(m: Int): String = "$m м"

/** «до конца»: «2,1 км · ~16 мин». */
internal fun formatRemaining(meters: Int, minutes: Int): String =
    "${String.format(Locale.US, "%.1f", meters / 1000.0).replace('.', ',')} км · ~$minutes мин"

private val PlateCorner = 30.dp

@Composable
fun RunScreen(
    state: RunState?,
    segments: List<Segment>,
    planType: WorkoutType?,
    error: String?,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onFinish: () -> Unit,
    onHome: () -> Unit,
    /** План и комплекс после бега — для «…» (вся тренировка одним списком); null — кнопки нет. */
    plan: WorkoutPlan? = null,
    exercises: ExerciseSession? = null,
    setLabel: String? = null,
    /** Снять фото (прикрепляется к этой тренировке); null — кнопки нет. */
    onPhoto: (() -> Unit)? = null,
    /** Сообщение снизу (ошибка камеры); null — без него. */
    snackbar: androidx.compose.material3.SnackbarHostState? = null,
) {
    // Экран не держим включённым: в поясе он гаснет сам, и касание телом не ставит случайную паузу.

    Surface(Modifier.fillMaxSize(), color = AppColors.Bg) {
        when {
            state == null && error != null -> Column(
                Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(error, fontSize = 18.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                PrimaryButton("На главную", onClick = onHome, modifier = Modifier.fillMaxWidth())
            }
            state == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Ищу спутники…", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            }
            else -> Box(Modifier.fillMaxSize()) {
                RunContent(state, segments, planType, onPause, onResume, onFinish, plan, exercises, setLabel, onPhoto)
                if (snackbar != null) {
                    androidx.compose.material3.SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp, vertical = 90.dp))
                }
            }
        }
    }
}

@Composable
private fun RunContent(
    s: RunState,
    segments: List<Segment>,
    planType: WorkoutType?,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onFinish: () -> Unit,
    plan: WorkoutPlan?,
    exercises: ExerciseSession?,
    setLabel: String?,
    onPhoto: (() -> Unit)?,
) {
    var showOverview by remember { mutableStateOf(false) }
    val free = segments.isEmpty()
    val seg = segments.getOrNull(s.currentIndex)
    val plateBrush: Brush = if (free || seg == null) {
        Brush.linearGradient(listOf(AppColors.Surface2, AppColors.Surface2))
    } else {
        cssGradient(145f, segmentGradient(seg.kind))
    }
    val plateText = if (free || seg == null) AppColors.Text else Color.White

    Column(
        Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .testTag(PLATE_TAG)
                .clip(RoundedCornerShape(PlateCorner))
                .background(plateBrush, alpha = if (s.paused) 0.45f else 1f),
            contentAlignment = Alignment.Center,
        ) {
            if (!free) {
                SnakeBorder(
                    s.segmentProgress,
                    Modifier.fillMaxSize(),
                    segmentKey = s.currentIndex,
                    corner = PlateCorner,
                    trackColor = Color.White.copy(alpha = 0.2f),
                )
            }
            com.olesya.intervalrun.ui.hr.HrLiveChip(Modifier.align(Alignment.TopEnd).padding(14.dp))
            Column(
                Modifier.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (s.paused) {
                    Text("Пауза", fontSize = 36.sp, fontWeight = FontWeight.ExtraBold, color = plateText)
                } else if (free || seg == null) {
                    // План пройден, а «Стоп» не нажат — запись идёт дальше «сверх плана» (правки 5, пункт 10).
                    if (s.planDone) {
                        Text(
                            "План выполнен ✓", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp,
                            color = AppColors.Better, modifier = Modifier.testTag(PLAN_DONE_TAG),
                        )
                    } else {
                        Text("Без плана", fontSize = 15.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp, color = AppColors.Muted)
                    }
                    TabularText(formatKm(s.totalMeters) + " км", style = numbers(58), color = plateText, minFontSize = 36.sp)
                    TabularText(formatClock(s.elapsedSeconds), style = numbers(30, FontWeight.Bold), color = plateText)
                } else {
                    Text(
                        segmentName(seg.kind, planType),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp,
                        color = Color.White.copy(alpha = 0.95f),
                    )
                    val remaining = s.segmentRemainingMeters?.let { formatMeters(it) }
                        ?: s.segmentRemainingSeconds?.let { formatClock(it) }
                        ?: when (val a = seg.amount) {
                            is Amount.Meters -> formatMeters(a.m)
                            is Amount.Seconds -> formatClock(a.s)
                        }
                    TabularText(remaining, style = numbers(64), color = Color.White, minFontSize = 40.sp)
                    if (seg.repTotal != null && seg.repIndex != null) {
                        Text("${seg.repIndex} из ${seg.repTotal}", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.9f))
                    }
                }
            }
        }

        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = if (free) Arrangement.Center else Arrangement.SpaceBetween) {
            Stat("темп", formatPace(s.currentPaceSecPerKm))
            if (!free) Stat("км", formatKm(s.totalMeters))
            if (!free) Stat("время", formatClock(s.elapsedSeconds))
        }
        // До первой принятой точки километры не идут — честно говорим, что ловим GPS.
        if (s.gpsSearching && !s.paused) {
            Text(
                "Ищу GPS…", Modifier.fillMaxWidth().testTag(GPS_SEARCH_TAG), color = AppColors.Muted, fontSize = 14.sp,
                fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            )
        }
        // Принятых точек нет дольше 30 с: она должна знать это на бегу, а не из итога (правки 6).
        if (s.gpsLost && !s.gpsSearching && !s.paused) {
            Text(
                "GPS потерян, дистанция не считается",
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(AppColors.Worse.copy(alpha = 0.16f))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .testTag(GPS_LOST_TAG),
                color = AppColors.Worse, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center,
            )
        }
        if (!free) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(AppColors.Surface)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp),
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(if (s.planDone) "сверх плана" else "до конца", color = AppColors.Muted, fontSize = 13.sp)
                    TabularText(
                        if (s.planDone) "${formatKm(s.afterPlanMeters)} км" else formatRemaining(s.workoutRemainingMeters, s.workoutRemainingMinutes),
                        style = numbers(13, FontWeight.Bold),
                        color = AppColors.Text,
                    )
                }
                RunTouchStrip(segments, s.currentIndex, s.segmentRemainingMeters, s.segmentRemainingSeconds, planType)
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val desc = if (s.paused) "Продолжить" else "Пауза"
            Box(
                Modifier
                    .size(60.dp)
                    .clip(CircleShape)
                    .background(AppColors.Surface2)
                    .testTag(PAUSE_TAG)
                    .semantics { contentDescription = desc }
                    .pointerInput(s.paused) {
                        awaitEachGesture {
                            awaitFirstDown()
                            val up = waitForUpOrCancellation()
                            if (up != null) {
                                if (s.paused) onResume() else onPause()
                            }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(if (s.paused) AppIcons.Play else AppIcons.Pause, contentDescription = null, tint = AppColors.Text, modifier = Modifier.size(22.dp))
            }
            HoldToFinishButton(onFinish, Modifier.weight(1f))
            if (onPhoto != null) com.olesya.intervalrun.photo.CameraButton(onPhoto)
            if (plan != null && !free) {
                Box(
                    Modifier
                        .size(60.dp)
                        .clip(CircleShape)
                        .background(AppColors.Surface2)
                        .clickable(role = Role.Button, onClickLabel = "Вся тренировка") { showOverview = true }
                        .semantics { contentDescription = "Вся тренировка" }
                        .testTag(RUN_MORE_TAG),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("•••", fontSize = 15.sp, fontWeight = FontWeight.Black, color = AppColors.Text)
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
    if (showOverview && plan != null) {
        AlertDialog(
            onDismissRequest = { showOverview = false },
            title = { Text("Вся тренировка") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    WorkoutOverviewList(overviewRows(plan, exercises, setLabel, s.currentIndex))
                }
            },
            confirmButton = {
                TextButton(onClick = { showOverview = false }, modifier = Modifier.testTag(RUN_OVERVIEW_CLOSE_TAG)) { Text("Закрыть") }
            },
        )
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = AppColors.Muted, fontSize = 12.sp)
        TabularText(value, style = numbers(24), color = AppColors.Text)
    }
}

/**
 * «Завершить»: удержание ≥ 1,5 с с заполняющимся кольцом; раньше отпустила — отмена.
 * Общая для бега и зала ([ringColor] — цвет раздела).
 */
@Composable
internal fun HoldToFinishButton(
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
    ringColor: Color = IntervalColors.Interval,
    tag: String = FINISH_TAG,
) {
    val finish by rememberUpdatedState(onFinish)
    val ring = remember { Animatable(0f) }
    var pressing by remember { mutableStateOf(false) }
    val fired = remember { booleanArrayOf(false) }
    var hint by remember { mutableStateOf(false) }
    LaunchedEffect(hint) {
        if (hint) {
            delay(2000)
            hint = false
        }
    }

    LaunchedEffect(pressing) {
        if (pressing) {
            ring.animateTo(1f, tween(FINISH_HOLD_MS, easing = LinearEasing))
            if (!fired[0]) {
                fired[0] = true
                finish()
            }
        } else {
            ring.snapTo(0f)
        }
    }

    Box(
        modifier
            .height(60.dp)
            .drawBehind {
                val sw = 1.5.dp.toPx()
                val radius = size.height / 2f
                drawRoundRect(
                    AppColors.Line,
                    topLeft = Offset(sw / 2, sw / 2),
                    size = Size(size.width - sw, size.height - sw),
                    cornerRadius = CornerRadius(radius - sw / 2),
                    style = Stroke(sw),
                )
                if (ring.value > 0f) {
                    val rw = 4.dp.toPx()
                    val p = roundedRectPerimeter(size.width - rw, size.height - rw, radius - rw / 2)
                    val m = PathMeasure().apply { setPath(p, false) }
                    val part = Path()
                    m.getSegment(0f, m.length * ring.value, part, true)
                    translate(rw / 2, rw / 2) {
                        drawPath(part, ringColor, style = Stroke(rw, cap = StrokeCap.Round))
                    }
                }
            }
            .testTag(tag)
            .semantics(mergeDescendants = true) {
                onLongClick(label = "Завершить") {
                    finish()
                    true
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    fired[0] = false
                    pressing = true
                    val up = waitForUpOrCancellation()
                    pressing = false
                    // Страховка по времени событий: удержание засчитано, даже если анимация кольца не успела дойти до конца.
                    if (up != null && !fired[0] && up.uptimeMillis - down.uptimeMillis >= FINISH_HOLD_MS) {
                        fired[0] = true
                        finish()
                    } else if (up != null && !fired[0]) {
                        hint = true
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Завершить", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
            // Подписи «удерживай» нет; короткий тап — подсказка на 2 с.
            if (hint) {
                Text(
                    "Не отпускай, пока кольцо не заполнится",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = AppColors.Text,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
