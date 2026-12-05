package com.olesya.intervalrun.ui.history

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import com.olesya.intervalrun.data.GymHistoryItem
import com.olesya.intervalrun.domain.gym.GymRules
import com.olesya.intervalrun.domain.gym.stepper.StepperBlock
import com.olesya.intervalrun.domain.model.WorkoutType
import com.olesya.intervalrun.domain.gym.stepper.StepperText
import com.olesya.intervalrun.domain.result.DoneWorkout
import com.olesya.intervalrun.ui.theme.GymColors
import com.olesya.intervalrun.ui.theme.IntervalColors
import com.olesya.intervalrun.ui.home.color
import com.olesya.intervalrun.ui.run.formatKm
import com.olesya.intervalrun.ui.run.formatPace
import com.olesya.intervalrun.ui.summary.typeName
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.SegmentedOption
import com.olesya.intervalrun.ui.theme.TopBar
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.Role
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

const val HISTORY_BACK_TAG = "history_back"
const val HISTORY_CALENDAR_TAB = "history_tab_calendar"
const val HISTORY_LIST_TAB = "history_tab_list"
const val HISTORY_MONTH_TITLE_TAG = "history_month_title"
const val HISTORY_PREV_TAG = "history_prev"
const val HISTORY_NEXT_TAG = "history_next"
const val HISTORY_LIST_TAG = "history_list"
const val DAY_SHEET_TAG = "history_day_sheet"
fun dayTag(date: LocalDate) = "history_day_$date"
fun runRowTag(id: Long) = "history_run_$id"
fun runDeleteTag(id: Long) = "history_run_delete_$id"
fun gymRowTag(id: Long) = "history_gym_$id"
fun gymDeleteTag(id: Long) = "history_gym_delete_$id"
fun stepperRowTag(id: Long) = "history_stepper_$id"
fun historyPulseTag(key: String) = "history_pulse_$key"
fun stepperDeleteTag(id: Long) = "history_stepper_delete_$id"
fun historyFilterTag(f: HistoryFilter) = "history_filter_${f.name}"

/** Записи под фильтр: «Бег» — пробежки, «Зал» — тренировки зала, «Степпер» — блоки степпера. */
internal fun applyFilter(entries: List<HistoryEntry>, filter: HistoryFilter): List<HistoryEntry> = when (filter) {
    HistoryFilter.ALL -> entries
    HistoryFilter.RUN -> entries.filter { it.kind == EntryKind.RUN }
    HistoryFilter.GYM -> entries.filter { it.kind == EntryKind.GYM }
    HistoryFilter.STEPPER -> entries.filter { it.kind == EntryKind.STEPPER }
}

internal enum class EntryKind { RUN, GYM, STEPPER }

/** Запись истории: пробежка, тренировка зала или блок степпера (у них независимые id — ключ различает). */
internal data class HistoryEntry(
    val key: String,
    val id: Long,
    val kind: EntryKind,
    val startedAtMs: Long,
    val color: Color,
    val title: String,
    val subtitle: String,
    /** У блока степпера пульс не внесён: в строке — чип «Внести пульс». */
    val pulseMissing: Boolean = false,
) {
    val rowTag: String get() = when (kind) {
        EntryKind.RUN -> runRowTag(id)
        EntryKind.GYM -> gymRowTag(id)
        EntryKind.STEPPER -> stepperRowTag(id)
    }
    val deleteTag: String get() = when (kind) {
        EntryKind.RUN -> runDeleteTag(id)
        EntryKind.GYM -> gymDeleteTag(id)
        EntryKind.STEPPER -> stepperDeleteTag(id)
    }
}

/** Точка пробежки — цвет её типа (интервалы — коралловый, спокойный — голубой, лёгкая — мятный, без плана — нейтральный). */
internal fun runDotColor(type: WorkoutType): Color = type.color()

/** Точка тренировки зала — оттенок её программы. */
internal fun gymDotColor(programId: String): Color = GymColors.programAccent(programId)

/** Точка степпера. */
internal val STEPPER_DOT: Color get() = GymColors.StepperSolo

/** Цвета активностей в календаре и его легенде: у каждой своя, в строках списка — оттенки типа и программы. */
internal val RUN_ACTIVITY_DOT: Color get() = IntervalColors.Interval
internal val GYM_ACTIVITY_DOT: Color get() = GymColors.Indigo

internal fun activityDot(kind: EntryKind): Color = when (kind) {
    EntryKind.RUN -> RUN_ACTIVITY_DOT
    EntryKind.GYM -> GYM_ACTIVITY_DOT
    EntryKind.STEPPER -> STEPPER_DOT
}

/** Подпись активности в легенде. */
internal fun activityLabel(kind: EntryKind): String = when (kind) {
    EntryKind.RUN -> "Бег"
    EntryKind.GYM -> "Зал"
    EntryKind.STEPPER -> "Степпер"
}

/** Точки дня в календаре: по одной на активность, сделанную в этот день (бег, зал, степпер — не больше трёх). */
internal data class DayDots(val colors: List<Color>, val kinds: List<EntryKind> = emptyList())

internal fun dayDots(list: List<HistoryEntry>): DayDots {
    val kinds = EntryKind.entries.filter { k -> list.any { it.kind == k } }
    return DayDots(kinds.map(::activityDot), kinds)
}

fun dayDotTag(date: LocalDate, kind: String) = "history_day_dot_${date}_$kind"
const val HISTORY_LEGEND_TAG = "history_legend"

private fun DoneWorkout.toEntry(): HistoryEntry {
    val knee = knee?.let { " · колено $it" }.orEmpty()
    return HistoryEntry(
        "r$id", id, EntryKind.RUN, startedAtMs, runDotColor(type), typeName(type),
        "${formatKm(meters)} км · ${formatPace(HistoryDates.avgPaceSecPerKm(this))}/км$knee",
    )
}

private fun GymHistoryItem.toEntry() = HistoryEntry(
    "g$id", id, EntryKind.GYM, startedAtMs, gymDotColor(programId), programName,
    "${GymRules.percent(completion)}% · ${GymRules.formatDuration(durationSec)}",
)

/** «Степпер · 22 мин · пульс 148». */
private fun StepperBlock.toEntry() = HistoryEntry(
    "s$id", id, EntryKind.STEPPER, startedAtMs, STEPPER_DOT, "Степпер",
    listOfNotNull("${StepperText.minutes(actualSeconds)} мин", StepperText.pulseText(avgPulse, pulseUnknown)).joinToString(" · "),
    pulseMissing = pulseMissing,
)

/**
 * История: календарь по месяцам или список; бег и зал — раздельные записи. Точки — по типу тренировки
 * (бег, зал, степпер — у каждой свой цвет и подпись в легенде): одна точка на активность за день, у дня с залом и степпером — две. [runs], [gym] — любой порядок.
 * Долгое нажатие на тренировку выделяет её и показывает «Удалить» ([onDelete]); тап мимо или «Назад» — снять выделение.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(
    runs: List<DoneWorkout>,
    onBack: () -> Unit,
    onOpenRun: (Long) -> Unit,
    zone: ZoneId = ZoneId.systemDefault(),
    today: LocalDate = LocalDate.now(zone),
    onDelete: (Long) -> Unit = {},
    gym: List<GymHistoryItem> = emptyList(),
    onOpenGym: (Long) -> Unit = {},
    onDeleteGym: (Long) -> Unit = {},
    stepper: List<StepperBlock> = emptyList(),
    onOpenStepper: (Long) -> Unit = {},
    onDeleteStepper: (Long) -> Unit = {},
    /** Фильтр «Всё / Бег / Зал» при открытии (запомненный). */
    initialFilter: HistoryFilter = HistoryFilter.ALL,
    /** Выбран другой фильтр — запомнить. */
    onFilterChange: (HistoryFilter) -> Unit = {},
) {
    var filter by rememberSaveable { mutableStateOf(initialFilter) }
    var calendar by rememberSaveable { mutableStateOf(true) }
    var monthKey by rememberSaveable { mutableStateOf(YearMonth.from(today).toString()) }
    var sheetDay by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    val month = YearMonth.parse(monthKey)
    val entries = remember(runs, gym, stepper, filter) {
        applyFilter(runs.map { it.toEntry() } + gym.map { it.toEntry() } + stepper.map { it.toEntry() }, filter)
    }
    val byDay = remember(entries, zone) { HistoryDates.byDayOf(entries, zone) { it.startedAtMs } }
    // Удалённая (или исчезнувшая) тренировка не остаётся выделенной.
    val selected = selectedId?.takeIf { key -> entries.any { it.key == key } }
    val open: (HistoryEntry) -> Unit = { e ->
        when (e.kind) {
            EntryKind.RUN -> onOpenRun(e.id)
            EntryKind.GYM -> onOpenGym(e.id)
            EntryKind.STEPPER -> onOpenStepper(e.id)
        }
    }

    BackHandler(enabled = selected != null) { selectedId = null }
    val clearOnTap = Modifier.pointerInput(selected) {
        if (selected != null) detectTapGestures { selectedId = null }
    }
    val rowActions = RowActions(
        selectedKey = selected,
        onOpen = { e -> if (selected != null) selectedId = null else open(e) },
        onSelect = { e -> selectedId = e.key },
        onDelete = { e ->
            selectedId = null
            when (e.kind) {
                EntryKind.RUN -> onDelete(e.id)
                EntryKind.GYM -> onDeleteGym(e.id)
                EntryKind.STEPPER -> onDeleteStepper(e.id)
            }
        },
    )

    Surface(Modifier.fillMaxSize(), color = AppColors.Bg) {
      Column(Modifier.fillMaxSize().then(clearOnTap)) {
        TopBar("История", onBack = onBack, backTag = HISTORY_BACK_TAG)
        Column(Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(AppColors.Surface).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TabButton("Календарь", calendar, HISTORY_CALENDAR_TAB, Modifier.weight(1f)) { calendar = true; selectedId = null }
                TabButton("Список", !calendar, HISTORY_LIST_TAB, Modifier.weight(1f)) { calendar = false; selectedId = null }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HistoryFilter.entries.forEach { f ->
                    FilterChipView(f.label, filter == f, historyFilterTag(f)) {
                        if (filter != f) {
                            filter = f
                            selectedId = null
                            onFilterChange(f)
                        }
                    }
                }
            }
            if (calendar) {
                CalendarView(
                    month = month,
                    byDay = byDay,
                    onMonth = { monthKey = it.toString() },
                    onDay = { date, list ->
                        if (list.size == 1) {
                            sheetDay = null
                            open(list.first())
                        } else {
                            sheetDay = date.toString()
                        }
                    },
                )
            } else {
                RunList(entries.sortedByDescending { it.startedAtMs }, zone, rowActions)
            }
        }
      }
    }

    val day = sheetDay?.let(LocalDate::parse)
    val dayRuns = day?.let { byDay[it] }.orEmpty()
    // В дне осталась одна тренировка (вторую удалили) — лист закрыт насовсем, «Вернуть» не откроет его снова.
    // Пустой список — ещё не загружена история (после поворота), его не трогаем.
    LaunchedEffect(day, dayRuns.size, entries.isEmpty()) {
        if (day != null && entries.isNotEmpty() && dayRuns.size <= 1) sheetDay = null
    }
    if (day != null && dayRuns.size > 1) {
        ModalBottomSheet(
            onDismissRequest = { sheetDay = null; selectedId = null },
            modifier = Modifier.testTag(DAY_SHEET_TAG),
        ) {
            Column(
                Modifier.then(clearOnTap).padding(horizontal = 16.dp).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(HistoryDates.longDate(day), style = MaterialTheme.typography.titleMedium)
                dayRuns.forEach { w ->
                    RunRow(
                        w, null,
                        rowActions.copy(onOpen = { e -> if (selected != null) selectedId = null else { sheetDay = null; open(e) } }),
                    )
                }
            }
        }
    }
}

/** Что умеет строка тренировки: открыть, выделить долгим нажатием, удалить выделенную. */
private data class RowActions(
    val selectedKey: String?,
    val onOpen: (HistoryEntry) -> Unit,
    val onSelect: (HistoryEntry) -> Unit,
    val onDelete: (HistoryEntry) -> Unit,
)

/** Чип фильтра: выбранный — залит, остальные — контур. */
@Composable
private fun FilterChipView(text: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        Modifier
            .height(32.dp)
            .clip(shape)
            .background(if (selected) AppColors.Primary else AppColors.Surface)
            .border(1.dp, if (selected) AppColors.Primary else AppColors.Line, shape)
            .clickable(role = Role.Tab, onClick = onClick)
            .testTag(tag)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 14.sp, fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold, color = if (selected) Color.White else AppColors.Muted)
    }
}

@Composable
private fun TabButton(text: String, selected: Boolean, tag: String, modifier: Modifier, onClick: () -> Unit) {
    SegmentedOption(text, selected, onClick, modifier.testTag(tag))
}

@Composable
private fun CalendarView(
    month: YearMonth,
    byDay: Map<LocalDate, List<HistoryEntry>>,
    onMonth: (YearMonth) -> Unit,
    onDay: (LocalDate, List<HistoryEntry>) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        MonthArrow("‹", "Предыдущий месяц", HISTORY_PREV_TAG) { onMonth(month.minusMonths(1)) }
        Text(
            HistoryDates.monthTitle(month),
            Modifier.weight(1f).testTag(HISTORY_MONTH_TITLE_TAG),
            fontSize = 17.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
        )
        MonthArrow("›", "Следующий месяц", HISTORY_NEXT_TAG) { onMonth(month.plusMonths(1)) }
    }
    Row(Modifier.fillMaxWidth()) {
        HistoryDates.WEEKDAYS.forEach {
            Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    HistoryDates.monthGrid(month).chunked(7).forEach { week ->
        Row(Modifier.fillMaxWidth()) {
            week.forEach { date ->
                if (date == null) {
                    Box(Modifier.weight(1f).height(52.dp))
                } else {
                    DayCell(date, byDay[date].orEmpty(), Modifier.weight(1f), onDay)
                }
            }
        }
    }
    // Легенда: что значит каждая точка.
    Row(
        Modifier.fillMaxWidth().padding(top = 6.dp).testTag(HISTORY_LEGEND_TAG),
        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EntryKind.entries.forEach { k ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(9.dp).clip(CircleShape).background(activityDot(k)))
                Text(activityLabel(k), fontSize = 13.sp, color = AppColors.Muted)
            }
        }
    }
}

@Composable
private fun MonthArrow(glyph: String, description: String, tag: String, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape).background(AppColors.Surface)
            .clickable(onClickLabel = description, onClick = onClick).testTag(tag),
        contentAlignment = Alignment.Center,
    ) { Text(glyph, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = AppColors.Text) }
}

@Composable
private fun DayCell(date: LocalDate, list: List<HistoryEntry>, modifier: Modifier, onDay: (LocalDate, List<HistoryEntry>) -> Unit) {
    val base = modifier.height(52.dp).padding(2.dp).testTag(dayTag(date)).clip(RoundedCornerShape(12.dp))
    val box = if (list.isEmpty()) base else base.background(AppColors.Surface).clickable { onDay(date, list) }
    Column(box, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(
            "${date.dayOfMonth}",
            fontSize = 14.sp,
            fontWeight = if (list.isEmpty()) FontWeight.Normal else FontWeight.ExtraBold,
            color = if (list.isEmpty()) AppColors.Muted else AppColors.Text,
        )
        val dots = dayDots(list)
        Row(
            Modifier.height(12.dp).padding(top = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            dots.kinds.forEach { k -> Box(Modifier.size(7.dp).clip(CircleShape).background(activityDot(k)).testTag(dayDotTag(date, k.name))) }
        }
    }
}

@Composable
private fun RunList(runs: List<HistoryEntry>, zone: ZoneId, actions: RowActions) {
    if (runs.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Пока нет тренировок", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize().testTag(HISTORY_LIST_TAG), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(runs, key = { it.key }) { w ->
            RunRow(w, HistoryDates.shortDate(HistoryDates.localDate(w.startedAtMs, zone)), actions)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RunRow(w: HistoryEntry, date: String?, actions: RowActions) {
    val selected = actions.selectedKey == w.key
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(18.dp)
    val base = Modifier.fillMaxWidth().testTag(w.rowTag).clip(shape)
        .background(if (selected) AppColors.Surface2 else AppColors.Surface)
    val framed = if (selected) base.border(2.dp, MaterialTheme.colorScheme.error, shape) else base
    Row(
        framed
            .combinedClickable(
                onClick = { actions.onOpen(w) },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    actions.onSelect(w)
                },
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (date != null) Text(date, Modifier.size(width = 54.dp, height = 22.dp), fontSize = 14.sp, fontWeight = FontWeight.Bold, color = AppColors.Muted)
        Box(Modifier.size(10.dp).clip(CircleShape).background(w.color))
        Column(Modifier.weight(1f)) {
            Text(w.title, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
            Text(w.subtitle, fontSize = 13.sp, color = AppColors.Muted)
            if (w.pulseMissing) {
                // Тап по строке открывает запись — там пульс вносится; чип показывает, что его ждут.
                Text(
                    "Внести пульс",
                    Modifier.padding(top = 4.dp).clip(RoundedCornerShape(10.dp)).background(GymColors.Indigo.copy(alpha = 0.16f))
                        .padding(horizontal = 10.dp, vertical = 4.dp).testTag(historyPulseTag(w.key)),
                    fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = GymColors.Indigo,
                )
            }
        }
        if (selected) {
            IconButton(
                onClick = { actions.onDelete(w) },
                modifier = Modifier.size(40.dp).testTag(w.deleteTag),
            ) {
                Icon(Icons.Filled.Delete, contentDescription = "Удалить", tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}
