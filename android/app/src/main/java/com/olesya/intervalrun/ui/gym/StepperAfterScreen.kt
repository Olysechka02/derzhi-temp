package com.olesya.intervalrun.ui.gym

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.olesya.intervalrun.domain.gym.stepper.Feel
import com.olesya.intervalrun.domain.gym.stepper.StepperBlock
import com.olesya.intervalrun.domain.gym.stepper.StepperProgress
import com.olesya.intervalrun.domain.gym.stepper.StepperText
import com.olesya.intervalrun.domain.gym.stepper.isComplete
import com.olesya.intervalrun.domain.gym.stepper.next
import com.olesya.intervalrun.domain.calories.Calories
import com.olesya.intervalrun.domain.calories.Profile
import com.olesya.intervalrun.domain.gym.stepper.weekOfPlan
import com.olesya.intervalrun.photo.PhotoCardsRow
import com.olesya.intervalrun.photo.PhotoItem
import com.olesya.intervalrun.ui.summary.AchievementLine
import com.olesya.intervalrun.ui.summary.InfoLine
import com.olesya.intervalrun.ui.summary.MoreCard
import com.olesya.intervalrun.ui.summary.NextLine
import com.olesya.intervalrun.ui.summary.SUMMARY_INFO_TAG
import com.olesya.intervalrun.ui.summary.SUMMARY_KCAL_TAG
import com.olesya.intervalrun.ui.summary.SummaryCard
import com.olesya.intervalrun.ui.summary.SummaryHead
import com.olesya.intervalrun.ui.summary.pulseValue
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.GymColors
import com.olesya.intervalrun.ui.theme.PrimaryButton
import com.olesya.intervalrun.ui.theme.TopBar
import java.time.ZoneId
import kotlinx.coroutines.launch

const val STEPPER_PULSE_TAG = "stepper_pulse"
const val STEPPER_UNKNOWN_TAG = "stepper_pulse_unknown"
const val STEPPER_NEXT_TAG = "stepper_next"
const val STEPPER_BACK_TAG = "stepper_back"
const val STEPPER_SHORT_NOTE_TAG = "stepper_short_note"
const val STEPPER_PREVIEW_TAG = "stepper_preview"
const val STEPPER_LEAVE_CONFIRM_TAG = "stepper_leave_confirm"
const val STEPPER_WATCH_PULSE_TAG = "stepper_watch_pulse"
fun stepperFeelTag(f: Feel) = "stepper_feel_${f.name}"

private fun feelName(f: Feel) = when (f) {
    Feel.EASY -> "Легко"
    Feel.NORMAL -> "Нормально"
    Feel.HARD -> "Тяжело"
}

/**
 * «Степпер готов»: итог блока, средний пульс (60–220) или «Без пульса», «Как было?» и сразу — что будет в
 * следующий раз. «Дальше» сохраняет ответ и сдвигает план. Экран сам не закрывается и «Назад» с него не уводит,
 * пока пульс не внесён или явно не выбрано «Без пульса» (правки 6): тогда блок записан без пульса и план не
 * меняется. [readOnly] — открыт из истории: показ и «Внести пульс» / «Изменить пульс» ([onEditPulse]).
 */
@Composable
fun StepperAfterScreen(
    block: StepperBlock,
    state: StepperProgress,
    readOnly: Boolean,
    /** Ответ: ощущения (null — «Без пульса» из вопроса при выходе, не выбирала), пульс, «без пульса». */
    onAnswer: (Feel?, Int?, Boolean) -> Unit,
    onLeave: () -> Unit,
    zone: ZoneId = ZoneId.systemDefault(),
    /** Пульс прошедшего блока внесён или исправлен (средний, максимальный); null — правки нет. */
    onEditPulse: ((Int, Int?) -> Unit)? = null,
    /** «Без пульса» в окне пульса: блок перестаёт просить пульс; null — кнопки нет. */
    onNoPulse: (() -> Unit)? = null,
    /** Что будет с планом после правки (строка в окне пульса); null — без строки. */
    pulseNote: String? = null,
    /** Заголовок верхней строки (в свайпе тренировки — «8 / 10»); не null — под ней название блока. */
    title: String? = null,
    /** Фото блока: ряд широких карточек. [onAddPhoto] null — блока фото нет. */
    photos: List<PhotoItem> = emptyList(),
    onAddPhoto: (() -> Unit)? = null,
    onDeletePhoto: ((PhotoItem) -> Unit)? = null,
    /** «Поделиться»: готовая картинка итога блока (снимок экрана, см. [ShareCaptureHost]); null — кнопки нет. */
    onShare: (suspend (android.graphics.Bitmap?) -> Unit)? = null,
    /** Профиль для калорий; без веса — «Укажи вес в настройках» ([onOpenSettings] — туда). */
    profile: Profile = Profile(null, null, null),
    onOpenSettings: (() -> Unit)? = null,
    /** Названия достижений, полученных за этот блок; тап — экран достижений. */
    achievements: List<String> = emptyList(),
    onOpenAchievement: () -> Unit = {},
    snackbar: androidx.compose.material3.SnackbarHostState? = null,
    /** Пульс с часов, которого было мало (< 50% блока): подставляется в поле как подсказка. */
    suggestedPulse: Int? = null,
) {
    var pulseText by rememberSaveable { mutableStateOf(suggestedPulse?.toString().orEmpty()) }
    var unknown by rememberSaveable { mutableStateOf(false) }
    var feel by rememberSaveable { mutableStateOf<Feel?>(null) }
    var askLeave by rememberSaveable { mutableStateOf(false) }
    var editPulse by rememberSaveable { mutableStateOf(false) }
    var detailsOpen by rememberSaveable { mutableStateOf(false) }
    val share = com.olesya.intervalrun.ui.summary.rememberShareController()
    val shareContext = androidx.compose.ui.platform.LocalContext.current
    val shareScope = androidx.compose.runtime.rememberCoroutineScope()
    val answerable = !readOnly && !block.answered && !block.skipped
    val complete = isComplete(block.plan, block.actualSeconds)
    // Пульс с часов (≥ 50% блока) записан вместе с блоком: вопрос о пульсе не задаётся, остаётся «Как было?».
    val watchPulse = block.avgPulse.takeIf { answerable }
    val pulse = watchPulse ?: StepperText.parsePulse(pulseText)
    val pulseOk = watchPulse != null || unknown || pulse != null
    val f = feel
    val ready = pulseOk && f != null
    // Калории: по пульсу, который она вводит прямо сейчас, а у записанного блока — по записанному.
    val kcal = StepperShareImage.kcal(block.copy(avgPulse = if (answerable) pulse else block.avgPulse), profile)
    val week = weekOfPlan(block.plan)

    fun back() {
        if (answerable) askLeave = true else onLeave()
    }
    BackHandler { back() }

    // Окно пульса кладётся поверх экрана: содержимое под ним остаётся (ревью правок 6).
    Box(Modifier.fillMaxSize()) {
    Surface(Modifier.fillMaxSize(), color = AppColors.Bg) {
        Column(Modifier.fillMaxSize()) {
            val name = if (readOnly) "Степпер" else "Степпер готов"
            TopBar(title ?: name, onBack = ::back, backTag = STEPPER_BACK_TAG)
            if (title != null) PageHeading(name)
            Column(
                Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SummaryHead(
                    chip = "Степпер",
                    chipColor = Color(0xFFFF8A65),
                    chipTextColor = Color(0xFF0E1729),
                    date = java.text.SimpleDateFormat("d MMMM", java.util.Locale("ru")).format(java.util.Date(block.startedAtMs)),
                    numbers = StepperShareImage.numbers(block, week),
                ) {
                    StepperStrip(block.plan, block.actual.indexOfLast { it > 0 }, Modifier.padding(top = 14.dp))
                    Text(StepperText.shape(block.plan), color = AppColors.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                }
                if (!complete && !block.skipped) {
                    Text(
                        "Блок короче 80% — план степпера повторим.",
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(AppColors.Surface)
                            .padding(12.dp)
                            .testTag(STEPPER_SHORT_NOTE_TAG),
                        fontSize = 14.sp,
                        color = AppColors.Worse,
                    )
                }
                if (block.skipped) {
                    Text(
                        "Степпер пропущен — пульс не нужен, план степпера не менялся.",
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(AppColors.Surface).padding(14.dp),
                        fontSize = 15.sp,
                    )
                } else if (!answerable) {
                    SummaryCard(Modifier.testTag(SUMMARY_INFO_TAG)) {
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Пульс", color = AppColors.Muted, fontSize = 15.sp)
                            Text(
                                pulseValue(block.avgPulse, block.maxPulse) ?: "не внесён",
                                Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.Bold,
                                textAlign = androidx.compose.ui.text.style.TextAlign.End,
                            )
                            if (onEditPulse != null) {
                                PulseChip(if (block.avgPulse == null) "Внести пульс" else "Изменить пульс") { editPulse = true }
                            }
                        }
                        InfoLine(
                            "Калории", Calories.text(kcal), Modifier.testTag(SUMMARY_KCAL_TAG),
                            valueColor = if (kcal == null) AppColors.Accent else AppColors.Text,
                            onClick = if (kcal == null) onOpenSettings else null,
                        )
                        Text(
                            block.feel?.let { "Как было: ${feelName(it).lowercase()}" }
                                ?: if (block.avgPulse == null) "Без пульса блок не идёт ни в плюс, ни в минус" else "Как было — не отмечено",
                            color = AppColors.Muted, fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp),
                        )
                    }
                    NextLine(StepperText.reason(state) + ".")
                } else {
                    if (watchPulse != null) {
                        Text(
                            "Пульс с часов: средний $watchPulse" + (block.maxPulse?.let { ", макс $it" } ?: ""),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(AppColors.Surface)
                                .padding(14.dp)
                                .testTag(STEPPER_WATCH_PULSE_TAG),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    } else {
                        Label("Средний пульс")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = pulseText,
                                onValueChange = { v -> pulseText = v.filter { it in '0'..'9' }.take(3); if (pulseText.isNotEmpty()) unknown = false },
                                placeholder = { Text("например, 148") },
                                singleLine = true,
                                isError = pulseText.isNotEmpty() && pulse == null,
                                supportingText = if (pulseText.isNotEmpty() && pulse == null) ({ Text("${StepperText.PULSE_MIN}–${StepperText.PULSE_MAX}") }) else null,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                shape = RoundedCornerShape(14.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = AppColors.Surface2,
                                    unfocusedContainerColor = AppColors.Surface2,
                                    errorContainerColor = AppColors.Surface2,
                                    focusedBorderColor = GymColors.Indigo,
                                    unfocusedBorderColor = Color.Transparent,
                                    cursorColor = GymColors.Indigo,
                                ),
                                modifier = Modifier.weight(1f).testTag(STEPPER_PULSE_TAG),
                            )
                            Choice("Без пульса", unknown, Modifier.weight(0.7f).testTag(STEPPER_UNKNOWN_TAG)) {
                                unknown = !unknown
                                if (unknown) pulseText = ""
                            }
                        }
                    }
                    Label("Как было?")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Feel.entries.forEach { option ->
                            Choice(feelName(option), feel == option, Modifier.weight(1f).testTag(stepperFeelTag(option))) { feel = option }
                        }
                    }
                    Text(
                        if (ready && f != null) {
                            StepperText.pulseVerdict(pulse, f, complete) + " " +
                                StepperText.preview(state, next(state, f, pulse, complete))
                        }
                        else if (watchPulse != null) "Выбери, как было — покажу, что будет в следующий раз."
                        else "Введи пульс (или «Без пульса») и выбери, как было — покажу, что будет в следующий раз.",
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (ready) AppColors.Better.copy(alpha = 0.13f) else AppColors.Surface)
                            .padding(12.dp)
                            .testTag(STEPPER_PREVIEW_TAG),
                        fontSize = 14.sp,
                        color = if (ready) AppColors.Text else AppColors.Muted,
                    )
                    SummaryCard(Modifier.testTag(SUMMARY_INFO_TAG)) {
                        InfoLine(
                            "Калории", Calories.text(kcal), Modifier.testTag(SUMMARY_KCAL_TAG),
                            valueColor = if (kcal == null) AppColors.Accent else AppColors.Text,
                            onClick = if (kcal == null) onOpenSettings else null,
                        )
                    }
                }
                if (achievements.isNotEmpty()) AchievementLine(achievements.joinToString(", "), onOpenAchievement)
                if (onAddPhoto != null) {
                    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(AppColors.Surface).padding(10.dp)) {
                        PhotoCardsRow(photos, onAdd = onAddPhoto, onDelete = onDeletePhoto)
                    }
                }
                MoreCard("блоки по минутам", expanded = detailsOpen, onToggle = { detailsOpen = !detailsOpen }) {
                    StepperBlocksList(block)
                }
            }
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onShare != null) {
                    com.olesya.intervalrun.ui.theme.GhostButton(
                        com.olesya.intervalrun.ui.theme.SHARE_BUTTON_LABEL, onClick = { share.start(shareContext, shareScope, photos.firstOrNull()?.uri) }, enabled = !share.busy,
                        modifier = Modifier.weight(1f).height(52.dp).testTag(STEPPER_SHARE_TAG),
                    )
                }
                PrimaryButton(
                    if (answerable) "Дальше" else "Готово",
                    onClick = { if (answerable && f != null) onAnswer(f, pulse, unknown && pulse == null) else onLeave() },
                    enabled = !answerable || ready,
                    modifier = Modifier.weight(1f).testTag(STEPPER_NEXT_TAG),
                    color = GymColors.IndigoDark,
                )
            }
            if (snackbar != null) androidx.compose.material3.SnackbarHost(snackbar, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }
    }
    if (editPulse && onEditPulse != null) {
        PulseDialog(
            title = "Пульс на степпере",
            avg = block.avgPulse,
            max = block.maxPulse,
            note = pulseNote,
            onDismiss = { editPulse = false },
            onNoPulse = onNoPulse?.let { none -> { editPulse = false; none() } },
            onSave = { a, m -> editPulse = false; onEditPulse(a, m) },
        )
    }
    }

    // «Поделиться»: снимок итога блока — шапка со стрипом плана, пульс и калории, «что дальше», фото, «Подробнее» если раскрыто.
    share.job?.let { job ->
        com.olesya.intervalrun.ui.summary.ShareCaptureHost(
            onBitmap = { bmp -> share.finish(); shareScope.launch { onShare?.invoke(bmp) } },
        ) {
            SummaryHead(
                chip = "Степпер",
                chipColor = Color(0xFFFF8A65),
                chipTextColor = Color(0xFF0E1729),
                date = java.text.SimpleDateFormat("d MMMM", java.util.Locale("ru")).format(java.util.Date(block.startedAtMs)),
                numbers = StepperShareImage.numbers(block, week),
            ) {
                StepperStrip(block.plan, block.actual.indexOfLast { it > 0 }, Modifier.padding(top = 14.dp))
                Text(StepperText.shape(block.plan), color = AppColors.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
            }
            SummaryCard {
                InfoLine("Пульс", pulseValue(block.avgPulse, block.maxPulse) ?: "не внесён")
                InfoLine("Калории", Calories.text(kcal))
                Text(
                    block.feel?.let { "Как было: ${feelName(it).lowercase()}" } ?: "Как было — не отмечено",
                    color = AppColors.Muted, fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp),
                )
            }
            if (!block.skipped) NextLine(StepperText.reason(state) + ".")
            job.photo?.let { com.olesya.intervalrun.ui.summary.SharePhoto(it) }
            if (detailsOpen) com.olesya.intervalrun.ui.summary.ShareDetailsCard { StepperBlocksList(block) }
        }
    }

    if (askLeave && watchPulse != null) {
        AlertDialog(
            onDismissRequest = { askLeave = false },
            title = { Text("Как было?") },
            text = { Text("Пульс с часов уже записан. Отметь, как было, — от этого зависит следующий блок. Не отметишь — посчитаю как «Нормально».") },
            confirmButton = {
                TextButton(onClick = { askLeave = false }) { Text("Отметить") }
            },
            dismissButton = {
                TextButton(onClick = { askLeave = false; onAnswer(feel, watchPulse, false) }, modifier = Modifier.testTag(STEPPER_LEAVE_CONFIRM_TAG)) { Text("Не отмечать") }
            },
        )
    } else if (askLeave) {
        AlertDialog(
            onDismissRequest = { askLeave = false },
            title = { Text("Сначала пульс") },
            text = { Text("Блок не закроется, пока пульс не внесён. Не знаешь пульс — «Без пульса»: блок останется записанным, план степпера не изменится, пульс можно внести позже в истории.") },
            confirmButton = {
                TextButton(onClick = { askLeave = false }) { Text("Внести пульс") }
            },
            dismissButton = {
                TextButton(onClick = { askLeave = false; onAnswer(feel, null, true) }, modifier = Modifier.testTag(STEPPER_LEAVE_CONFIRM_TAG)) { Text("Без пульса") }
            },
        )
    }
}

const val STEPPER_SHARE_TAG = "stepper_share"
const val STEPPER_BLOCKS_TAG = "stepper_blocks_list"

/** «Блоки по минутам»: разминка, ровные части, пики, заминка — план и сколько сделано. */
@Composable
private fun StepperBlocksList(block: StepperBlock) {
    Column(Modifier.fillMaxWidth().testTag(STEPPER_BLOCKS_TAG), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        block.plan.segments.forEachIndexed { i, seg ->
            val done = block.actual.getOrNull(i) ?: 0
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${StepperText.segmentName(seg.kind)} · ур. ${seg.level}", Modifier.weight(1f),
                    color = AppColors.Muted, fontSize = 14.sp,
                )
                Text(
                    StepperText.span(seg.seconds) + if (done > 0 && done != seg.seconds) " · сделано ${StepperText.span(done)}" else if (done == 0) " · не выполнено" else "",
                    fontSize = 14.sp, fontWeight = FontWeight.Bold, color = if (done == 0) AppColors.Worse else AppColors.Text,
                )
            }
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(text, color = AppColors.Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun Choice(text: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier
            .height(48.dp)
            .clip(shape)
            .background(if (on) GymColors.IndigoDark else AppColors.Surface2)
            .then(if (on) Modifier.border(1.5.dp, GymColors.Indigo, shape) else Modifier)
            .clickable(role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = if (on) Color.White else AppColors.Text)
    }
}
