package com.olesya.intervalrun.ui.gym

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.ui.semantics.Role
import com.olesya.intervalrun.domain.gym.MuscleGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.olesya.intervalrun.data.GymSummary
import com.olesya.intervalrun.domain.gym.CatalogExercise
import com.olesya.intervalrun.domain.gym.GymRules
import com.olesya.intervalrun.domain.gym.PlanItem
import com.olesya.intervalrun.domain.calories.Calories
import com.olesya.intervalrun.domain.calories.Profile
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
import com.olesya.intervalrun.ui.theme.GhostButton
import com.olesya.intervalrun.ui.theme.SHARE_BUTTON_LABEL
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.GymColors
import com.olesya.intervalrun.ui.theme.PrimaryButton
import com.olesya.intervalrun.ui.theme.ProgressRing
import com.olesya.intervalrun.ui.theme.TopBar
import com.olesya.intervalrun.ui.theme.cssGradient
import kotlinx.coroutines.launch
import java.time.ZoneId

const val GYM_SUMMARY_LIST_TAG = "gym_summary_list"
const val GYM_SUMMARY_PULSE_TAG = "gym_summary_pulse"
const val GYM_SAVE_TAG = "gym_save"
const val GYM_SUMMARY_STRETCH_TAG = "gym_summary_stretch"
const val GYM_SUMMARY_WARMUP_TAG = "gym_summary_warmup"
const val GYM_SUMMARY_REST_TAG = "gym_summary_rest"
fun gymSummaryExerciseTag(id: String) = "gym_summary_ex_$id"

/**
 * Строка разминки / заминки итога и картинки: сделана с таймером — сколько он шёл («Заминка · 6:40 ✓»),
 * «Сделала» без таймера — план без лишней точности («Заминка ✓ · план 5 мин»), не отмечена — «пропущена».
 */
internal fun phaseLine(name: String, elapsedSec: Int?, plannedMinutes: Int, done: Boolean): String = when {
    !done -> "$name · пропущена"
    elapsedSec != null && elapsedSec > 0 -> "$name · ${GymFormat.clock(elapsedSec)} ✓"
    else -> "$name ✓ · план $plannedMinutes мин"
}

/** Строка разминки; null — у тренировки её не было (импорт, до правок 5). */
internal fun warmupLine(s: com.olesya.intervalrun.data.GymSession): String? =
    if (s.plan.phases) phaseLine("Разминка", s.warmupSec, GymRules.warmupMinutes(), s.warmupDone) else null

/** Строка заминки (план — по позам её чек-листа); null — заминки не было. */
internal fun cooldownLine(s: com.olesya.intervalrun.data.GymSession): String? =
    if (s.plan.phases) phaseLine("Заминка", s.cooldownSec, GymRules.cooldownMinutes(s.plan.stretch), s.stretchDone) else null

/** «1:32» — среднее время между подходами; null — не посчитать (один подход, импорт). */
internal fun averageRestText(summary: GymSummary): String? =
    GymRules.averageRestSec(summary.sets)?.let(GymFormat::clock)
const val GYM_DONE_TAG = "gym_done"
const val GYM_DRAFT_NOTE_TAG = "gym_draft_note"
const val GYM_BACK_SAVE_TAG = "gym_back_save"
const val GYM_BACK_DISCARD_TAG = "gym_back_discard"

/**
 * Итог тренировки зала (M1): % и время, подходы и объём, рекорды, все упражнения в формате
 * «подходы × повторы × вес», несделанное. Черновик (<50%) сохраняется только кнопкой.
 */
@Composable
fun GymSummaryScreen(
    summary: GymSummary,
    catalog: Map<String, CatalogExercise>,
    fromHistory: Boolean,
    onSave: suspend () -> Unit,
    /** Уйти с итога (черновик без «Сохранить» вызывающий удаляет сам). */
    onLeave: () -> Unit,
    zone: ZoneId = ZoneId.systemDefault(),
    /** Снекбар итога (ошибки «Поделиться» и камеры); null — без него. */
    snackbar: androidx.compose.material3.SnackbarHostState? = null,
    /** Тап по упражнению — экран техники (id каталога); null — строки не открываются. */
    onOpenExercise: ((String) -> Unit)? = null,
    /** Пульс тренировки внесён или исправлен (средний, максимальный); null — правки нет. */
    onSessionPulse: ((Int, Int?) -> Unit)? = null,
    /** Фото тренировки: ряд широких карточек. [onAddPhoto] null — блока фото нет. */
    photos: List<PhotoItem> = emptyList(),
    onAddPhoto: (() -> Unit)? = null,
    onDeletePhoto: ((PhotoItem) -> Unit)? = null,
    /** «Поделиться»: готовая картинка итога (снимок экрана, см. [ShareCaptureHost]); null — кнопки нет. */
    onShare: (suspend (android.graphics.Bitmap?) -> Unit)? = null,
    /** Профиль для калорий; без веса — «Укажи вес в настройках» ([onOpenSettings] — туда). */
    profile: Profile = Profile(null, null, null),
    onOpenSettings: (() -> Unit)? = null,
    /** Названия достижений, полученных за эту тренировку; тап — экран достижений. */
    achievements: List<String> = emptyList(),
    onOpenAchievement: () -> Unit = {},
) {
    val s = summary.session
    var editSessionPulse by rememberSaveable { mutableStateOf(false) }
    val plan = s.plan
    val scope = rememberCoroutineScope()
    var saved by rememberSaveable { mutableStateOf(s.saved) }
    var saving by rememberSaveable { mutableStateOf(false) }
    var askSave by rememberSaveable { mutableStateOf(false) }
    val draft = !saved

    fun save() {
        saving = true
        scope.launch {
            onSave()
            saved = true
            saving = false
            onLeave()
        }
    }

    fun back() {
        when {
            saving -> Unit
            draft -> askSave = true
            else -> onLeave()
        }
    }
    BackHandler { back() }

    fun name(id: String) = catalog[id]?.name ?: id
    val skipped = plan.all.filter { p -> summary.sets.none { it.exerciseId == p.exerciseId } }
    val strength = GymRules.strengthSets(summary.sets)
    val partial = plan.all.filter { p ->
        summary.sets.any { it.exerciseId == p.exerciseId } && GymRules.doneSetsOf(p, summary.sets) < p.sets
    }
    val kcal = gymKcal(summary, profile)

    var detailsOpen by rememberSaveable { mutableStateOf(false) }
    val share = com.olesya.intervalrun.ui.summary.rememberShareController()
    val shareContext = androidx.compose.ui.platform.LocalContext.current
    // «Подробнее»: одно содержимое и для экрана, и для картинки «Поделиться».
    val details: @Composable () -> Unit = {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Stat("${strength.size}", "подходов", Modifier.weight(1f))
                            Stat("${GymRules.doneSets(plan, summary.sets)}/${plan.plannedSets}", "засчитано", Modifier.weight(1f))
                        }
                        averageRestText(summary)?.let { rest ->
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(AppColors.Surface2)
                                    .padding(horizontal = 14.dp, vertical = 10.dp).testTag(GYM_SUMMARY_REST_TAG),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Между подходами", Modifier.weight(1f), fontSize = 14.sp, color = AppColors.Muted, fontWeight = FontWeight.SemiBold)
                                Text(rest, fontSize = 17.sp, fontWeight = FontWeight.Black)
                            }
                        }
                        summary.compare?.let { c -> CompareBox(c) }
                        if (summary.records.isNotEmpty()) {
                            SummaryBox("Рекорды сегодня") {
                                summary.records.forEach { r ->
                                    Row(Modifier.fillMaxWidth()) {
                                        Text(name(r.exerciseId), Modifier.weight(1f), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                        Text(
                                            "${GymRules.formatWeight(r.weight)} кг · +${GymRules.formatWeight(r.weight - r.previous)}",
                                            color = AppColors.Better, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold,
                                        )
                                    }
                                }
                            }
                        }
                        SummaryBox("Упражнения") {
                            @Composable
                            fun line(i: Int, p: PlanItem) {
                                val mine = summary.sets.filter { it.exerciseId == p.exerciseId }
                                ExerciseSummaryRow(
                                    name(p.exerciseId), catalog[p.exerciseId], GymFormat.setsLayout(mine),
                                    first = i == 0,
                                    onClick = onOpenExercise?.let { open -> { open(p.exerciseId) } },
                                    modifier = Modifier.testTag(gymSummaryExerciseTag(p.exerciseId)),
                                )
                            }
                            @Composable
                            fun phase(text: String, done: Boolean, tag: String) {
                                Text(
                                    text, color = if (done) AppColors.Better else AppColors.Muted, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.testTag(tag),
                                )
                            }
                            warmupLine(s)?.let { phase(it, s.warmupDone, GYM_SUMMARY_WARMUP_TAG) }
                            plan.items.forEachIndexed { i, p -> line(i, p) }
                            cooldownLine(s)?.let { phase(it, s.stretchDone, GYM_SUMMARY_STRETCH_TAG) }
                            Text("подходы × повторы × вес (кг)", color = AppColors.Muted, fontSize = 11.sp)
                        }
                        if (skipped.isNotEmpty() || partial.isNotEmpty()) {
                            SummaryBox("Не сделано") {
                                skipped.forEach { Text("${name(it.exerciseId)} — пропущено", color = AppColors.Worse, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
                                partial.forEach { p ->
                                    Text(
                                        "${name(p.exerciseId)} — ${GymRules.doneSetsOf(p, summary.sets)} из ${p.sets} подходов засчитано",
                                        fontSize = 14.sp, fontWeight = FontWeight.Bold,
                                    )
                                }
                                if (skipped.isNotEmpty()) Text("у пропущенных рекомендация не меняется", color = AppColors.Muted, fontSize = 12.sp)
                            }
                        }
                    }

    // Окно пульса кладётся поверх итога: содержимое под ним остаётся.
    Box(Modifier.fillMaxSize()) {
    Surface(Modifier.fillMaxSize(), color = AppColors.Bg) {
        Column(Modifier.fillMaxSize()) {
            TopBar("Итог", onBack = ::back)
            LazyColumn(
                Modifier.fillMaxWidth().weight(1f).testTag(GYM_SUMMARY_LIST_TAG),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    SummaryHead(
                        chip = gymChip(plan.programName, s.startedAtMs, zone),
                        chipColor = GymColors.Indigo,
                        chipTextColor = Color.White,
                        date = GymFormat.heroDate(s.startedAtMs, zone),
                        numbers = gymHeadNumbers(summary),
                    )
                }
                if (draft) {
                    item {
                        Text(
                            "Сделано меньше половины подходов — тренировка не попадёт в историю, если не нажать «Сохранить».",
                            color = AppColors.Muted, fontSize = 13.sp, modifier = Modifier.testTag(GYM_DRAFT_NOTE_TAG),
                        )
                    }
                }
                // Пульс и калории; внести пульс можно, не раскрывая «Подробнее».
                item {
                    SummaryCard(Modifier.testTag(SUMMARY_INFO_TAG)) {
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Пульс", color = AppColors.Muted, fontSize = 15.sp)
                            Text(
                                pulseValue(s.avgPulse, s.maxPulse) ?: "не внесён",
                                Modifier.weight(1f).testTag(GYM_SUMMARY_PULSE_TAG),
                                fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.End,
                            )
                            if (onSessionPulse != null) {
                                PulseChip(if (s.avgPulse == null) "Внести пульс" else "Изменить") { editSessionPulse = true }
                            }
                        }
                        InfoLine(
                            "Калории", Calories.text(kcal), Modifier.testTag(SUMMARY_KCAL_TAG),
                            valueColor = if (kcal == null) AppColors.Accent else AppColors.Text,
                            onClick = if (kcal == null) onOpenSettings else null,
                        )
                    }
                }
                summary.next?.let { item { NextLine(it) } }
                if (achievements.isNotEmpty()) {
                    item { AchievementLine(achievements.joinToString(", "), onOpenAchievement) }
                }
                if (onAddPhoto != null) {
                    item {
                        Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(AppColors.Surface).padding(10.dp)) {
                            PhotoCardsRow(photos, onAdd = onAddPhoto, onDelete = onDeletePhoto)
                        }
                    }
                }
                item {
                    MoreCard("упражнения, отдых", expanded = detailsOpen, onToggle = { detailsOpen = !detailsOpen }) { details() }
                }
                item {
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (onShare != null) {
                            GhostButton(
                                SHARE_BUTTON_LABEL, onClick = { share.start(shareContext, scope, photos.firstOrNull()?.uri) }, enabled = !share.busy,
                                modifier = Modifier.weight(1f).height(52.dp).testTag(GYM_SHARE_TAG),
                            )
                        }
                        if (draft) {
                            PrimaryButton(
                                "Сохранить", onClick = ::save, enabled = !saving,
                                modifier = Modifier.weight(1f).testTag(GYM_SAVE_TAG),
                                color = GymColors.IndigoDark,
                            )
                        } else {
                            PrimaryButton(
                                if (fromHistory) "Назад" else "Готово", onClick = onLeave,
                                modifier = Modifier.weight(1f).testTag(GYM_DONE_TAG),
                                color = GymColors.IndigoDark,
                            )
                        }
                    }
                }
            }
            if (snackbar != null) androidx.compose.material3.SnackbarHost(snackbar, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }
    }
    if (editSessionPulse && onSessionPulse != null) {
        PulseDialog(
            title = "Пульс тренировки", avg = s.avgPulse, max = s.maxPulse,
            onDismiss = { editSessionPulse = false },
            onSave = { a, m -> editSessionPulse = false; onSessionPulse(a, m) },
        )
    }
    }

    // «Поделиться»: снимок итога — шапка, пульс и калории, «что дальше», первое фото и раскрытое «Подробнее».
    share.job?.let { job ->
        com.olesya.intervalrun.ui.summary.ShareCaptureHost(
            onBitmap = { bmp -> share.finish(); scope.launch { onShare?.invoke(bmp) } },
        ) {
            SummaryHead(
                chip = gymChip(plan.programName, s.startedAtMs, zone),
                chipColor = GymColors.Indigo,
                chipTextColor = Color.White,
                date = GymFormat.heroDate(s.startedAtMs, zone),
                numbers = gymHeadNumbers(summary),
            )
            SummaryCard {
                InfoLine("Пульс", pulseValue(s.avgPulse, s.maxPulse) ?: "не внесён")
                InfoLine("Калории", Calories.text(kcal))
            }
            summary.next?.let { NextLine(it) }
            job.photo?.let { com.olesya.intervalrun.ui.summary.SharePhoto(it) }
            if (detailsOpen) com.olesya.intervalrun.ui.summary.ShareDetailsCard { details() }
        }
    }

    if (askSave && !saving) {
        AlertDialog(
            onDismissRequest = { askSave = false },
            title = { Text("Сохранить тренировку?") },
            text = { Text("Сделано меньше половины подходов. Если не сохранить, тренировка не останется в истории.") },
            confirmButton = {
                TextButton(onClick = { askSave = false; save() }, modifier = Modifier.testTag(GYM_BACK_SAVE_TAG)) { Text("Сохранить") }
            },
            dismissButton = {
                TextButton(onClick = { askSave = false; onLeave() }, modifier = Modifier.testTag(GYM_BACK_DISCARD_TAG)) { Text("Не сохранять") }
            },
        )
    }
}

const val GYM_SUMMARY_COMPARE_TAG = "gym_summary_compare"

fun gymSummarySetRowTag(id: String, i: Int) = "gym_summary_set_${id}_$i"
const val GYM_SUMMARY_SETS_SAME_TAG = "gym_summary_sets_same"

/**
 * Строка упражнения итога (правки 7): картинка слева на всю высоту строки; справа название в одну-две строки
 * (дальше «…») и подходы — одной строкой, если все одинаковые, иначе столбиком с выровненными цифрами. Сверху
 * разделитель (кроме первой строки).
 */
@Composable
internal fun ExerciseSummaryRow(
    name: String,
    ex: CatalogExercise?,
    layout: SetsLayout,
    first: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        if (!first) Box(Modifier.fillMaxWidth().height(1.dp).background(AppColors.Line))
        Row(
            Modifier
                .fillMaxWidth()
                .height(androidx.compose.foundation.layout.IntrinsicSize.Min)
                .then(
                    if (onClick != null) Modifier.clickable(role = Role.Button, onClickLabel = "Техника выполнения", onClick = onClick) else Modifier,
                )
                .padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ExerciseThumb(
                ex?.imageId, ex?.muscle ?: MuscleGroup.CORE,
                Modifier.width(72.dp).fillMaxHeight().heightIn(min = 64.dp),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    name, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 19.sp,
                    maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                )
                when (layout) {
                    SetsLayout.None -> Text("пропущено", fontSize = 14.sp, color = AppColors.Worse, fontWeight = FontWeight.Bold)
                    is SetsLayout.Same -> Text(layout.text, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.testTag(GYM_SUMMARY_SETS_SAME_TAG))
                    is SetsLayout.Column -> Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        layout.rows.forEachIndexed { i, r ->
                            Row(Modifier.testTag(gymSummarySetRowTag(ex?.id ?: name, i)), verticalAlignment = Alignment.CenterVertically) {
                                SetCell(r.no.toString(), 22.dp, AppColors.Muted, end = false)
                                SetCell(r.amount, 44.dp, AppColors.Text, end = true)
                                if (r.load != null) {
                                    Text("×", Modifier.width(16.dp), color = AppColors.Muted, fontSize = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                    SetCell(r.load, 80.dp, AppColors.Text, end = false)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Ячейка столбика подходов фиксированной ширины, число — к правому краю; цифры одной ширины (tnum). Без
 * [com.olesya.intervalrun.ui.theme.TabularText]: он на subcompose, а строке нужна высота по содержимому (картинка во всю высоту).
 */
@Composable
private fun SetCell(text: String, width: androidx.compose.ui.unit.Dp, color: Color, end: Boolean) {
    Text(
        text, Modifier.width(width), color = color, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        textAlign = if (end) androidx.compose.ui.text.style.TextAlign.End else androidx.compose.ui.text.style.TextAlign.Start,
        style = androidx.compose.ui.text.TextStyle(fontFeatureSettings = "tnum"),
    )
}

/** «К прошлой такой же»: поднято (+ лучше) и время (+ дольше, цвет — хуже). */
@Composable
private fun CompareBox(c: com.olesya.intervalrun.data.GymCompare) {
    SummaryBox("К прошлой такой же", Modifier.testTag(GYM_SUMMARY_COMPARE_TAG)) {
        fun signed(v: Double) = (if (v >= 0) "+ " else "− ") + GymRules.formatWeight(kotlin.math.abs(v)) + " кг"
        Row(Modifier.fillMaxWidth()) {
            Text("Поднято", Modifier.weight(1f), color = AppColors.Muted, fontSize = 14.sp)
            Text(
                signed(c.volumeDeltaKg), fontSize = 14.sp, fontWeight = FontWeight.Bold,
                color = when {
                    c.volumeDeltaKg > 0 -> AppColors.Better
                    c.volumeDeltaKg < 0 -> AppColors.Worse
                    else -> AppColors.Muted
                },
            )
        }
        c.durationDeltaSec?.let { d ->
            Row(Modifier.fillMaxWidth()) {
                Text("Время", Modifier.weight(1f), color = AppColors.Muted, fontSize = 14.sp)
                val min = kotlin.math.abs(d) / 60
                Text(
                    (if (d >= 0) "+ " else "− ") + "$min мин", fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    color = when {
                        min == 0 -> AppColors.Muted
                        d > 0 -> AppColors.Worse
                        else -> AppColors.Better
                    },
                )
            }
        }
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(AppColors.Surface2).padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Длинное («12 050 кг») ужимается, а не переносится.
        com.olesya.intervalrun.ui.theme.TabularText(
            value, style = com.olesya.intervalrun.ui.theme.numbers(19, FontWeight.Black), color = AppColors.Text,
            modifier = Modifier.padding(horizontal = 4.dp), minFontSize = 12.sp,
        )
        Text(
            label, Modifier.padding(horizontal = 4.dp), fontSize = 11.sp, color = AppColors.Muted, fontWeight = FontWeight.SemiBold,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center, lineHeight = 13.sp,
        )
    }
}

@Composable
private fun SummaryBox(title: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(AppColors.Surface2).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(title, fontSize = 13.sp, color = AppColors.Muted, fontWeight = FontWeight.Bold)
        content()
    }
}
