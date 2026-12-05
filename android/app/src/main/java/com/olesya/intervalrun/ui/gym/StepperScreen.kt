package com.olesya.intervalrun.ui.gym

import com.olesya.intervalrun.domain.gym.stepper.StepperProgress

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.olesya.intervalrun.domain.gym.stepper.SegmentKind
import com.olesya.intervalrun.domain.gym.stepper.StepperPlan
import com.olesya.intervalrun.domain.gym.stepper.StepperSnapshot
import com.olesya.intervalrun.domain.gym.stepper.StepperText
import com.olesya.intervalrun.domain.gym.stepper.StepperTrial
import com.olesya.intervalrun.ui.run.HoldToFinishButton
import com.olesya.intervalrun.ui.run.SegmentStrip
import com.olesya.intervalrun.ui.run.SnakeBorder
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.AppIcons
import com.olesya.intervalrun.ui.theme.GymColors
import com.olesya.intervalrun.ui.theme.PrimaryButton
import com.olesya.intervalrun.ui.theme.TabularText
import com.olesya.intervalrun.ui.theme.TopBar
import com.olesya.intervalrun.ui.theme.cssGradient
import com.olesya.intervalrun.ui.theme.numbers

const val STEPPER_PLATE_TAG = "stepper_plate"
const val STEPPER_START_TAG = "stepper_start"
const val STEPPER_PAUSE_TAG = "stepper_pause"
const val STEPPER_FINISH_TAG = "stepper_finish"
/** «Хватит» в пробном блоке «Не знаю». */
const val STEPPER_ENOUGH_TAG = "stepper_enough"

private val PlateCorner = 30.dp

internal fun stepperColor(kind: SegmentKind): Color = when (kind) {
    SegmentKind.WARMUP, SegmentKind.COOLDOWN -> GymColors.StepperEasy
    SegmentKind.STEADY -> GymColors.Indigo
    SegmentKind.PEAK -> GymColors.StepperPeak
}

private fun stepperGradient(kind: SegmentKind): List<Color> = when (kind) {
    SegmentKind.WARMUP, SegmentKind.COOLDOWN -> GymColors.StepperEasyGradient
    SegmentKind.STEADY -> GymColors.Gradient
    SegmentKind.PEAK -> GymColors.StepperPeakGradient
}

private fun kindName(kind: SegmentKind): String = when (kind) {
    SegmentKind.WARMUP -> "Разминка · уровень"
    SegmentKind.COOLDOWN -> "Заминка · уровень"
    SegmentKind.STEADY -> "Уровень"
    SegmentKind.PEAK -> "Пик · уровень"
}

private fun clock(sec: Int): String = "%d:%02d".format(sec.coerceAtLeast(0) / 60, sec.coerceAtLeast(0) % 60)

@Composable
fun StepperStrip(plan: StepperPlan, currentIndex: Int, modifier: Modifier = Modifier) {
    SegmentStrip(
        weights = plan.segments.map { it.seconds.toFloat() },
        colors = plan.segments.map { stepperColor(it.kind) },
        currentIndex = currentIndex,
        modifier = modifier,
        height = 10.dp,
    )
}

/**
 * Блок степпера, как экран бега: плашка «Уровень N» цветом отрезка, остаток отрезка и змейка по его времени,
 * «3 из 5 · дальше ур. 6», прошло/осталось, полоска отрезков, пауза и «Завершить» удержанием.
 * [snapshot] null — блок ещё не начат: показывается план и «Начать».
 */
@Composable
fun StepperScreen(
    plan: StepperPlan,
    stage: String,
    snapshot: StepperSnapshot?,
    onBack: () -> Unit,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onFinish: () -> Unit,
    /** Прогрессия степпера — для выбора недели на экране старта; null — выбора нет. */
    progress: StepperProgress? = null,
    /** Неделя плана выбрана вручную (1–4). */
    onSetWeek: ((Int) -> Unit)? = null,
    /** Заголовок верхней строки (в свайпе тренировки — «8 / 10»); не null — под ней строка «Степпер». */
    title: String? = null,
    /** Подтверждённый переход на будущий отрезок; null — переходов нет. */
    onJump: ((Int) -> Unit)? = null,
    /** false — прошлый блок ещё записывается или у тренировки уже есть блок: «Начать» неактивна. */
    startEnabled: Boolean = true,
    /** «Изменить программу» на экране старта (неделя и свой блок); null — без кнопки. */
    onProgram: (() -> Unit)? = null,
    /** Снять фото (прикрепляется к идущему блоку); null — кнопки нет. */
    onPhoto: (() -> Unit)? = null,
    /** Сообщение снизу (ошибка камеры); null — без него. */
    snackbar: androidx.compose.material3.SnackbarHostState? = null,
) {
    Surface(Modifier.fillMaxSize(), color = AppColors.Bg) {
        Column(Modifier.fillMaxSize()) {
            TopBar(title ?: "Степпер", onBack = onBack)
            if (title != null) PageHeading("Степпер")
            com.olesya.intervalrun.ui.hr.HrLiveChip(Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp))
            Column(
                Modifier.fillMaxSize().padding(start = 18.dp, end = 18.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (snapshot == null) {
                    Ready(plan, stage, onStart, progress, onSetWeek, startEnabled, onProgram)
                } else {
                    Running(plan, snapshot, onPause, onResume, onFinish, onJump, onPhoto)
                    if (snackbar != null) androidx.compose.material3.SnackbarHost(snackbar)
                }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.Ready(
    plan: StepperPlan,
    stage: String,
    onStart: () -> Unit,
    progress: StepperProgress?,
    onSetWeek: ((Int) -> Unit)?,
    startEnabled: Boolean,
    onProgram: (() -> Unit)?,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .weight(1f)
            .clip(RoundedCornerShape(PlateCorner))
            .background(cssGradient(145f, GymColors.Gradient))
            .testTag(STEPPER_PLATE_TAG),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stage.uppercase(), fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp, color = Color.White.copy(alpha = 0.9f))
            TabularText("${StepperText.minutes(plan.totalSeconds)} мин", style = numbers(64), color = Color.White, minFontSize = 40.sp)
            Text(
                StepperText.shape(plan),
                fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.92f), textAlign = TextAlign.Center,
            )
            Text(
                "Начни с уровня ${plan.segments.firstOrNull()?.level ?: 0}. Голос подскажет каждую смену.",
                fontSize = 13.sp, color = Color.White.copy(alpha = 0.85f), textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
        }
    }
    StepperTouchStrip(plan, -1, positionSec = null, onJump = null)
    if (progress != null && onSetWeek != null) WeekPicker(progress, onSetWeek)
    if (onProgram != null) {
        Text(
            "Изменить программу ›",
            Modifier
                .align(Alignment.CenterHorizontally)
                .clip(RoundedCornerShape(10.dp))
                .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onProgram)
                .testTag(STEPPER_PROGRAM_OPEN_TAG)
                .padding(horizontal = 12.dp, vertical = 8.dp),
            color = GymColors.Indigo, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold,
        )
    }
    PrimaryButton(
        "Начать", onClick = onStart, enabled = startEnabled,
        modifier = Modifier.fillMaxWidth().testTag(STEPPER_START_TAG), color = GymColors.IndigoDark,
    )
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun androidx.compose.foundation.layout.ColumnScope.Running(
    plan: StepperPlan,
    s: StepperSnapshot,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onFinish: () -> Unit,
    onJump: ((Int) -> Unit)?,
    onPhoto: (() -> Unit)? = null,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .weight(1f)
            .testTag(STEPPER_PLATE_TAG)
            .clip(RoundedCornerShape(PlateCorner))
            .background(cssGradient(145f, stepperGradient(s.segment.kind)), alpha = if (s.paused) 0.45f else 1f),
        contentAlignment = Alignment.Center,
    ) {
        SnakeBorder(
            s.segmentProgress,
            Modifier.fillMaxSize(),
            segmentKey = s.index,
            corner = PlateCorner,
            trackColor = Color.White.copy(alpha = 0.2f),
        )
        Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (s.paused) {
                Text("Пауза", fontSize = 36.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                Text("уровень ${s.segment.level}", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.9f))
            } else {
                Text(kindName(s.segment.kind).uppercase(), fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp, color = Color.White.copy(alpha = 0.95f))
                TabularText("${s.segment.level}", style = numbers(84), color = Color.White, minFontSize = 56.sp)
                TabularText(clock(s.segmentRemainingSec), style = numbers(30, FontWeight.Bold), color = Color.White)
                Text(
                    StepperText.position(plan, s.index),
                    fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.9f),
                )
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Stat("прошло", clock(s.elapsedSec))
        Stat("осталось", clock(s.remainingSec))
    }
    // Пробный блок «Не знаю»: переходов по полоске нет, вместо «Завершить» удержанием — «Хватит».
    val trial = StepperTrial.isTrial(plan)
    StepperTouchStrip(plan, s.index, positionSec = s.positionSec, onJump = if (trial) null else onJump)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        val desc = if (s.paused) "Продолжить" else "Пауза"
        Box(
            Modifier
                .size(60.dp)
                .clip(CircleShape)
                .background(AppColors.Surface2)
                .testTag(STEPPER_PAUSE_TAG)
                .semantics { contentDescription = desc }
                .pointerInput(s.paused) {
                    awaitEachGesture {
                        awaitFirstDown()
                        if (waitForUpOrCancellation() != null) {
                            if (s.paused) onResume() else onPause()
                        }
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(if (s.paused) AppIcons.Play else AppIcons.Pause, contentDescription = null, tint = AppColors.Text, modifier = Modifier.size(22.dp))
        }
        if (trial) {
            PrimaryButton("Хватит", onFinish, Modifier.weight(1f).testTag(STEPPER_ENOUGH_TAG), color = GymColors.IndigoDark)
        } else {
            HoldToFinishButton(onFinish, Modifier.weight(1f), ringColor = GymColors.Indigo, tag = STEPPER_FINISH_TAG)
        }
        if (onPhoto != null && !trial) com.olesya.intervalrun.photo.CameraButton(onPhoto)
    }
    Spacer(Modifier.height(4.dp))
}

/**
 * «Неделя плана: ‹ 2 из 4 ›» и подсказка. Смена недели сразу меняет общий план степпера (серии
 * обнуляются) — длительность и отрезки выше перерисовываются.
 */
@Composable
private fun WeekPicker(progress: StepperProgress, onSetWeek: (Int) -> Unit) {
    val prev = StepperText.prevWeek(progress)
    val next = StepperText.nextWeek(progress)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Неделя плана:", fontSize = 14.sp, color = AppColors.Muted, fontWeight = FontWeight.SemiBold)
            WeekArrow("‹", "Предыдущая неделя", STEPPER_WEEK_PREV_TAG, prev?.let { { onSetWeek(it) } })
            Text(StepperText.weekLabel(progress), Modifier.testTag(STEPPER_WEEK_TAG), fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
            WeekArrow("›", "Следующая неделя", STEPPER_WEEK_NEXT_TAG, next?.let { { onSetWeek(it) } })
        }
        // Почему план такой и что его сдвинет: «Удачно 1 из 2 — ещё один, и неделя 5».
        Text(StepperText.reason(progress), Modifier.testTag(STEPPER_REASON_TAG), fontSize = 12.sp, color = AppColors.Muted, textAlign = TextAlign.Center)
    }
}

@Composable
private fun WeekArrow(glyph: String, description: String, tag: String, onClick: (() -> Unit)?) {
    Box(
        Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(if (onClick != null) AppColors.Surface2 else AppColors.Surface)
            .clickable(enabled = onClick != null, role = androidx.compose.ui.semantics.Role.Button, onClickLabel = description) { onClick?.invoke() }
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Text(glyph, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = if (onClick != null) AppColors.Text else AppColors.Muted.copy(alpha = 0.5f))
    }
}

const val STEPPER_REASON_TAG = "stepper_reason"
const val STEPPER_PROGRAM_OPEN_TAG = "stepper_program_open"
const val STEPPER_WEEK_TAG = "stepper_week"
const val STEPPER_WEEK_PREV_TAG = "stepper_week_prev"
const val STEPPER_WEEK_NEXT_TAG = "stepper_week_next"

@Composable
private fun Stat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = AppColors.Muted, fontSize = 12.sp)
        TabularText(value, style = numbers(24), color = AppColors.Text)
    }
}

/** Название страницы под «N / M» в свайпе тренировки — как имя упражнения. */
@Composable
internal fun PageHeading(text: String) {
    Text(
        text,
        Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, bottom = 10.dp),
        fontSize = 20.sp,
        fontWeight = FontWeight.Black,
    )
}

const val STEPPER_STRIP_TAG = "stepper_strip"
const val STEPPER_TIP_TAG = "stepper_tip"
const val STEPPER_JUMP_CONFIRM_TAG = "stepper_jump_confirm"

/** Отрезок под точкой [fraction] (0..1) ширины полоски — по длительностям. */
internal fun stripIndexAt(plan: StepperPlan, fraction: Float): Int {
    val weights = plan.segments.map { it.seconds.toFloat().coerceAtLeast(1f) }
    val total = weights.sum()
    var acc = 0f
    weights.forEachIndexed { i, w ->
        acc += w
        if (fraction * total < acc) return i
    }
    return plan.segments.lastIndex
}

/**
 * Полоска отрезков, которую можно трогать: тап — подсказка «Уровень 8 · 1 мин · через 6 мин» (сама
 * прячется через 2 с); долгое нажатие на будущем отрезке — «Перейти к …?» и переход только после
 * «Перейти». Короткие тапы и свайпы отрезок не меняют.
 */
@Composable
fun StepperTouchStrip(plan: StepperPlan, currentIndex: Int, positionSec: Int?, onJump: ((Int) -> Unit)?, modifier: Modifier = Modifier) {
    var tip by remember { mutableStateOf<Int?>(null) }
    var tipKey by remember { mutableIntStateOf(0) }
    var ask by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(tipKey) {
        if (tip != null) {
            delay(TIP_MS)
            tip = null
        }
    }
    fun showTip(i: Int) {
        tip = i
        tipKey++
    }
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(30.dp), contentAlignment = Alignment.Center) {
            tip?.takeIf { it in plan.segments.indices }?.let { i ->
                Text(
                    StepperText.segmentTip(plan, i, positionSec),
                    Modifier.clip(RoundedCornerShape(10.dp)).background(AppColors.Surface2).padding(horizontal = 10.dp, vertical = 4.dp).testTag(STEPPER_TIP_TAG),
                    fontSize = 13.sp, fontWeight = FontWeight.Bold, color = AppColors.Text, maxLines = 1,
                )
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(32.dp)
                .testTag(STEPPER_STRIP_TAG)
                .pointerInput(plan, currentIndex, onJump != null) {
                    detectTapGestures(
                        onTap = { o -> showTip(stripIndexAt(plan, o.x / size.width)) },
                        onLongPress = { o ->
                            val i = stripIndexAt(plan, o.x / size.width)
                            if (onJump != null && currentIndex >= 0 && i > currentIndex) ask = i else showTip(i)
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            StepperStrip(plan, currentIndex)
        }
    }
    ask?.let { i ->
        AlertDialog(
            onDismissRequest = { ask = null },
            title = { Text("Перейти?") },
            text = { Text(StepperText.jumpQuestion(plan, i)) },
            confirmButton = {
                TextButton(onClick = { ask = null; onJump?.invoke(i) }, modifier = Modifier.testTag(STEPPER_JUMP_CONFIRM_TAG)) { Text("Перейти") }
            },
            dismissButton = { TextButton(onClick = { ask = null }) { Text("Отмена") } },
        )
    }
}

private const val TIP_MS = 2_000L
