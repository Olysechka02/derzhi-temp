package com.olesya.intervalrun.ui.summary

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.olesya.intervalrun.data.Repository
import com.olesya.intervalrun.domain.gps.Fix
import com.olesya.intervalrun.domain.model.ExerciseSet
import com.olesya.intervalrun.domain.gps.GpsDiagnostics
import com.olesya.intervalrun.run.GpsDiagStore
import com.olesya.intervalrun.photo.rememberGallerySaver
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import com.olesya.intervalrun.domain.model.WorkoutType
import com.olesya.intervalrun.domain.model.typeTitle
import com.olesya.intervalrun.domain.plan.IntervalPlan
import com.olesya.intervalrun.domain.plan.ProgressionEngine
import com.olesya.intervalrun.domain.result.Comparison
import com.olesya.intervalrun.domain.result.DoneWorkout
import com.olesya.intervalrun.domain.result.compare
import com.olesya.intervalrun.domain.result.IntervalRow
import com.olesya.intervalrun.domain.result.TableKind
import com.olesya.intervalrun.domain.result.intervalTable
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.olesya.intervalrun.domain.result.weekKm
import com.olesya.intervalrun.domain.voice.Phrases
import com.olesya.intervalrun.domain.voice.VoiceQueue
import com.olesya.intervalrun.run.RunController
import com.olesya.intervalrun.ui.map.TrackMap
import com.olesya.intervalrun.ui.map.segmentFixRanges
import com.olesya.intervalrun.ui.run.formatClock
import com.olesya.intervalrun.ui.run.formatKm
import com.olesya.intervalrun.ui.run.formatPace
import com.olesya.intervalrun.domain.calories.Calories
import com.olesya.intervalrun.domain.calories.Profile
import com.olesya.intervalrun.photo.PhotoCardsRow
import com.olesya.intervalrun.photo.PhotoItem
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.SHARE_BUTTON_LABEL
import com.olesya.intervalrun.ui.theme.GhostButton
import com.olesya.intervalrun.ui.theme.IntervalColors
import com.olesya.intervalrun.ui.theme.PrimaryButton
import com.olesya.intervalrun.ui.theme.SoftBox
import com.olesya.intervalrun.ui.theme.TopBar
import com.olesya.intervalrun.ui.theme.numbers
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.ripple
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor

const val SUMMARY_LIST_TAG = "summary_list"
const val SAVE_TAG = "save"
const val PULSE_AVG_TAG = "pulse_avg"
const val PULSE_MAX_TAG = "pulse_max"
const val KNEE_STEPPER_TAG = "knee_stepper"
const val KM_MINUS_TAG = "km_minus"
const val KM_PLUS_TAG = "km_plus"
const val KM_VALUE_TAG = "km_value"
const val GO_HOME_TAG = "go_home"
const val GO_EXERCISES_TAG = "go_exercises"
const val BACK_SAVE_TAG = "back_save"
const val BACK_DISCARD_TAG = "back_discard"
fun kneeTag(n: Int) = "knee_$n"
const val SUMMARY_MAP_TAG = "summary_map"
const val SUMMARY_PAGE_MAP_TAG = "summary_page_map"
const val SUMMARY_PAGE_PHOTO_TAG = "summary_page_photo"
const val SUMMARY_PHOTO_TAG = "summary_photo"
const val INTERVAL_TABLE_TAG = "interval_table"
const val MAP_FULL_TAG = "map_full"
const val MAP_CLOSE_TAG = "map_close"

private const val SHARE_SNAPSHOT_WAIT_MS = 3000L

/** Что Олеся внесла на итоге. */
data class AfterRun(
    val knee: Int?,
    val kneeFromKm: Int?,
    val pulseAvg: Int?,
    val pulseMax: Int?,
    val photoUri: String?,
)

data class SummaryUi(
    val workout: DoneWorkout,
    val comparison: Comparison,
    val weekKm: Double,
    val track: List<Fix>,
    /** Открыто из истории: без голоса, «Сохранить» возвращает назад. */
    val fromHistory: Boolean,
    /** Черновик: незасчитанная тренировка, которая попадёт в историю только по «Сохранить». */
    val provisional: Boolean = false,
    /** «Диагностика GPS» этой тренировки (null — записи нет: старая тренировка). */
    val gps: GpsDiagnostics? = null,
    /** История (для решения по плану интервалов: повтор / дальше / шаг назад, контрольная). */
    val history: List<DoneWorkout> = emptyList(),
    /** Следующая невыполненная тренировка очереди (для строки «что дальше»); null — очередь пуста. */
    val nextPlan: com.olesya.intervalrun.domain.model.WorkoutPlan? = null,
)

const val INTERVAL_PLAN_CARD_TAG = "interval_plan_card"

/**
 * Карточка плана интервалов на итоге: «Неделя 8 пройдена!» (один раз), контрольная против прошлой,
 * что дальше — «Дальше: Неделя 6 · День 2» / «Повторим: …» / «Шаг назад: …». Колено — то, что отмечено сейчас.
 * Пусто — тренировка не из плана.
 */
internal fun intervalPlanLines(w: DoneWorkout, history: List<DoneWorkout>, knee: Int?): List<String> {
    val n = w.plan?.intervalSession ?: return emptyList()
    val cur = w.copy(knee = knee)
    val out = mutableListOf<String>()
    if (IntervalPlan.baseDone(cur, history)) out += "Основа пройдена! Дальше — фаза «${IntervalPlan.phaseName(n + 1)}»"
    IntervalPlan.control(cur, history)?.let { c ->
        val d = c.deltaSec
        out += "Контрольная 5 км: ${formatPace(c.paceSecPerKm)} /км · " + when {
            d == null -> "первая, дальше будет с чем сравнить"
            d < 0 -> "▲ на ${-d} сек быстрее прошлой контрольной"
            d > 0 -> "▼ на $d сек медленнее прошлой контрольной"
            else -> "как прошлая контрольная"
        }
    }
    IntervalPlan.decide(cur, history)?.let { out += IntervalPlan.verdictText(it) }
    return out
}

const val UNCOUNTED_NOTE_TAG = "uncounted_note"

private const val UNCOUNTED_TAIL = " — тренировка не засчитана. Нажми «Сохранить», чтобы оставить её в истории " +
    "(например, чтобы учесть колено)."

internal const val UNCOUNTED_NOTE = "Пройдено меньше 80%$UNCOUNTED_TAIL"

/** Бег с ходьбой засчитывается от половины времени бега ([com.olesya.intervalrun.domain.result.RUN_WALK_COUNTED_SHARE]), а не от 80 %. */
internal const val UNCOUNTED_NOTE_RUN_WALK = "Бега меньше половины плана$UNCOUNTED_TAIL"

/** Пояснение к незасчитанной тренировке — с тем порогом, по которому она считалась. */
internal fun uncountedNote(plan: com.olesya.intervalrun.domain.model.WorkoutPlan?) =
    if (plan?.runWalkSession != null) UNCOUNTED_NOTE_RUN_WALK else UNCOUNTED_NOTE

internal fun typeName(type: WorkoutType) = when (type) {
    WorkoutType.INTERVAL -> "Интервалы"
    WorkoutType.EASY -> "Спокойный бег"
    WorkoutType.LIGHT -> "Лёгкая"
    WorkoutType.FREE -> "Без плана"
}

private fun oneDecimal(v: Double) = "%.1f".format(Locale.US, v).replace('.', ',')

/** Лёгкая / без плана: комплекс не автоматический, а по кнопке. */
internal fun offeredExerciseSet(ui: SummaryUi): ExerciseSet? =
    if (ui.fromHistory || ui.workout.plan?.exercises != null) null else ExerciseSet.KNEE

@Composable
fun SummaryScreen(
    ui: SummaryUi,
    onSave: suspend (AfterRun) -> Unit,
    onHome: () -> Unit,
    onExercises: (ExerciseSet) -> Unit,
    onBack: () -> Unit,
    /** Системный «Назад»: обрываем голос итога, куда бы ни ушли дальше. */
    onStopVoice: () -> Unit = {},
    /** Фото тренировки (ряд широких карточек); добавление и удаление живут в маршруте. */
    photos: List<PhotoItem> = emptyList(),
    onAddPhoto: () -> Unit = {},
    onDeletePhoto: (PhotoItem) -> Unit = {},
    /** Профиль для калорий; без веса в строке «Укажи вес в настройках» ([onOpenSettings] — туда). */
    profile: Profile = Profile(null, null, null),
    onOpenSettings: (() -> Unit)? = null,
    /** Названия достижений, полученных за эту тренировку; тап — экран достижений. */
    achievements: List<String> = emptyList(),
    onOpenAchievement: () -> Unit = {},
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
) {
    val w = ui.workout
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val km = w.meters / 1000.0

    var pulseAvg by rememberSaveable { mutableStateOf(w.pulseAvg?.toString().orEmpty()) }
    var pulseMax by rememberSaveable { mutableStateOf(w.pulseMax?.toString().orEmpty()) }
    var knee by rememberSaveable { mutableStateOf(w.knee) }
    val minFrom = 0
    val maxFrom = ceil(km).toInt()
    val initialFromKm = (w.kneeFromKm ?: floor(km).toInt()).coerceIn(minFrom, maxFrom)
    var fromKm by rememberSaveable { mutableStateOf(initialFromKm) }
    var saving by rememberSaveable { mutableStateOf(false) }
    var saved by rememberSaveable { mutableStateOf(false) }
    var askSave by rememberSaveable { mutableStateOf(false) }
    val share = com.olesya.intervalrun.ui.summary.rememberShareController()
    var detailsOpen by rememberSaveable { mutableStateOf(false) }
    var mapSnapshot by remember { mutableStateOf<Bitmap?>(null) }
    var fullMap by rememberSaveable { mutableStateOf(false) }

    val avgField = parsePulse(pulseAvg)
    val maxField = parsePulse(pulseMax)
    val canSave = avgField.valid && maxField.valid && !saving

    val colorRanges = remember(ui.track, w.results) { segmentFixRanges(ui.track, w.results) }

    // Комплекс из плана уже пройден до итога (бег → упражнения → растяжка → итог); здесь — только «по кнопке».
    // Выключены и упражнения, и растяжка после бега (правки 6) — кнопки комплекса нет.
    val postRun = com.olesya.intervalrun.ui.exercises.rememberPostRunSettings()
    val offered = offeredExerciseSet(ui)?.takeIf { com.olesya.intervalrun.domain.exercise.PostRun.offers(postRun, it) }

    fun save() {
        saving = true
        scope.launch {
            val kn = knee
            onSave(
                AfterRun(
                    knee = kn,
                    kneeFromKm = if (kn != null && kn > 0) fromKm else null,
                    pulseAvg = avgField.value,
                    pulseMax = maxField.value,
                    photoUri = photos.firstOrNull()?.uri,
                ),
            )
            when {
                ui.fromHistory -> onBack()
                offered != null -> { saved = true; saving = false }
                else -> onHome()
            }
        }
    }

    // Что-то введено и ещё не сохранено — системный «Назад» (жест HyperOS) не должен молча это терять.
    // Фото пишутся в базу сразу, в «несохранённое» не входят.
    val changed = pulseAvg != w.pulseAvg?.toString().orEmpty() ||
        pulseMax != w.pulseMax?.toString().orEmpty() ||
        knee != w.knee ||
        ((knee ?: 0) > 0 && fromKm != initialFromKm)
    // Черновик без «Сохранить» удаляется при уходе — поэтому о нём спрашиваем всегда.
    val unsavedDraft = ui.provisional && !saved
    fun back() {
        onStopVoice()
        when {
            saving -> Unit
            unsavedDraft || (!saved && changed) -> askSave = true
            else -> onBack()
        }
    }
    BackHandler { back() }

    val kcal = runKcal(w, avgField.value, profile)
    val intervalVerdict = w.plan?.intervalSession?.let { IntervalPlan.decide(w.copy(knee = knee), ui.history)?.let(IntervalPlan::verdictText) }
    val nextLine = runNextLine(w, intervalVerdict, ui.nextPlan)

    // «Подробнее»: одно содержимое и для экрана, и для картинки «Поделиться» (в картинке — без живой карты и GPS-диагностики).
    val details: @Composable (Boolean) -> Unit = { forShare ->
                    ComparisonCard(ui.comparison)
                    w.plan?.intervalSession?.let { n ->
                        val lines = intervalPlanLines(w, ui.history, knee)
                        SoftBox(title = "План · ${IntervalPlan.weekDayLabel(n)} · ${IntervalPlan.phaseName(n)}") {
                            Column(Modifier.testTag(INTERVAL_PLAN_CARD_TAG), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                lines.forEachIndexed { i, line ->
                                    Text(
                                        line,
                                        fontWeight = if (i == lines.lastIndex) FontWeight.ExtraBold else FontWeight.Normal,
                                        color = if (line.startsWith("Основа пройдена")) AppColors.Better else AppColors.Text,
                                    )
                                }
                            }
                        }
                    }
                    if (w.type == WorkoutType.INTERVAL) {
                        val rows = intervalTable(w.results, w.meters, w.seconds)
                        if (rows.isNotEmpty()) IntervalTableCard(rows)
                    }
                    Text("за неделю ${oneDecimal(ui.weekKm)} км", color = AppColors.Muted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 2.dp))
                    if (forShare) {
                        // В картинке карта — снимок, если он уже снят; живая карта в слой не пишется.
                        mapSnapshot?.let { m ->
                            androidx.compose.foundation.Image(
                                m.asImageBitmap(), contentDescription = "Карта", contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(22.dp)),
                            )
                        }
                    } else {
                        Box(Modifier.fillMaxWidth().height(if (ui.track.size >= 2) 200.dp else 110.dp).clip(RoundedCornerShape(22.dp))) {
                            MapPage(ui.track, colorRanges, onSnapshot = { mapSnapshot = it }, onOpen = { fullMap = true })
                        }
                        ui.gps?.let { d -> GpsDiagCard(d) }
                    }
                }

    fun share() = share.start(context, scope, photos.firstOrNull()?.uri)

    Surface(Modifier.fillMaxSize(), color = AppColors.Bg) {
      Column(Modifier.fillMaxSize()) {
        TopBar("Итог", onBack = ::back)
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f).testTag(SUMMARY_LIST_TAG),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                val (chipColor, chipText) = typeChipColors(w.type)
                SummaryHead(
                    chip = w.plan?.typeTitle() ?: typeName(w.type),
                    chipColor = chipColor,
                    chipTextColor = chipText,
                    date = SimpleDateFormat("d MMMM", Locale("ru")).format(Date(w.startedAtMs)),
                    numbers = listOf(
                        HeadNumber(formatKm(w.meters), "км", "дистанция"),
                        HeadNumber(formatClock(w.seconds), "", "время"),
                        HeadNumber(formatPace(runPace(w)), "", "темп, мин/км"),
                    ),
                )
            }
            if (unsavedDraft) {
                item {
                    Text(
                        uncountedNote(w.plan),
                        color = AppColors.Muted,
                        fontSize = 13.sp,
                        modifier = Modifier.testTag(UNCOUNTED_NOTE_TAG),
                    )
                }
            }
            // Пульс, калории, колено: то, что вносится после тренировки, доступно без раскрытия.
            item {
                SummaryCard(Modifier.testTag(SUMMARY_INFO_TAG)) {
                    InfoLine("Пульс", pulseValue(avgField.value, maxField.value) ?: "не внесён", Modifier.testTag(SUMMARY_PULSE_LINE_TAG))
                    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PulseField("средний", pulseAvg, avgField.valid, PULSE_AVG_TAG, Modifier.weight(1f)) { pulseAvg = filterPulseDigits(it) }
                        PulseField("макс", pulseMax, maxField.valid, PULSE_MAX_TAG, Modifier.weight(1f)) { pulseMax = filterPulseDigits(it) }
                    }
                    InfoLine(
                        "Калории", Calories.text(kcal), Modifier.testTag(SUMMARY_KCAL_TAG),
                        valueColor = if (kcal == null) AppColors.Accent else AppColors.Text,
                        onClick = if (kcal == null) onOpenSettings else null,
                    )
                    InfoLine("Колено", knee?.let { "$it из 10" } ?: "не отмечено")
                    KneeButtons(knee) { knee = if (knee == it) null else it }
                    if ((knee ?: 0) > 0) {
                        Row(
                            Modifier.testTag(KNEE_STEPPER_TAG).padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text("заболело с", color = AppColors.Muted)
                            RoundButton("−", KM_MINUS_TAG, fromKm > minFrom) { fromKm-- }
                            Text("$fromKm", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, modifier = Modifier.testTag(KM_VALUE_TAG))
                            RoundButton("+", KM_PLUS_TAG, fromKm < maxFrom) { fromKm++ }
                            Text("км", color = AppColors.Muted)
                        }
                    }
                }
            }
            nextLine?.let { item { NextLine(it) } }
            if (achievements.isNotEmpty()) {
                item { AchievementLine(achievements.joinToString(", "), onOpenAchievement) }
            }
            item {
                Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(AppColors.Surface).padding(10.dp)) {
                    PhotoCardsRow(photos, onAdd = onAddPhoto, onDelete = onDeletePhoto)
                }
            }
            item {
                MoreCard("километры, карта, GPS", expanded = detailsOpen, onToggle = { detailsOpen = !detailsOpen }) { details(false) }
            }
            item {
                Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GhostButton(
                            SHARE_BUTTON_LABEL, onClick = ::share, enabled = !share.busy,
                            modifier = Modifier.weight(1f).height(52.dp).testTag("share"),
                        )
                        if (saved) {
                            PrimaryButton("На главную", onClick = onHome, modifier = Modifier.weight(1f).testTag(GO_HOME_TAG))
                        } else {
                            PrimaryButton("Сохранить", onClick = ::save, enabled = canSave, modifier = Modifier.weight(1f).testTag(SAVE_TAG))
                        }
                    }
                    if (saved && offered != null) {
                        PrimaryButton(
                            "Упражнения",
                            onClick = { onExercises(offered) },
                            modifier = Modifier.fillMaxWidth().testTag(GO_EXERCISES_TAG),
                            color = IntervalColors.ExercisesButton,
                        )
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.padding(horizontal = 16.dp))
      }
    }

    // «Поделиться»: снимок итога — шапка, пульс, калории и колено, «что дальше», первое фото и раскрытое «Подробнее».
    share.job?.let { job ->
        com.olesya.intervalrun.ui.summary.ShareCaptureHost(
            onBitmap = { bmp ->
                share.finish()
                scope.launch { com.olesya.intervalrun.ui.summary.deliverShare(context, bmp, "run") { snackbar.showSnackbar(it) } }
            },
        ) {
            val (chipColor, chipText) = typeChipColors(w.type)
            SummaryHead(
                chip = w.plan?.typeTitle() ?: typeName(w.type),
                chipColor = chipColor,
                chipTextColor = chipText,
                date = SimpleDateFormat("d MMMM", Locale("ru")).format(Date(w.startedAtMs)),
                numbers = listOf(
                    HeadNumber(formatKm(w.meters), "км", "дистанция"),
                    HeadNumber(formatClock(w.seconds), "", "время"),
                    HeadNumber(formatPace(runPace(w)), "", "темп, мин/км"),
                ),
            )
            SummaryCard {
                InfoLine("Пульс", pulseValue(avgField.value, maxField.value) ?: "не внесён")
                InfoLine("Калории", Calories.text(kcal))
                InfoLine("Колено", knee?.let { "$it из 10" } ?: "не отмечено")
            }
            nextLine?.let { NextLine(it) }
            job.photo?.let { com.olesya.intervalrun.ui.summary.SharePhoto(it) }
            if (detailsOpen) com.olesya.intervalrun.ui.summary.ShareDetailsCard { details(true) }
        }
    }

    if (fullMap && ui.track.size >= 2) {
        FullScreenMap(ui.track, colorRanges, onClose = { fullMap = false })
    }

    if (askSave && !saving) {
        AlertDialog(
            onDismissRequest = { askSave = false },
            title = { Text(if (unsavedDraft) "Сохранить тренировку?" else "Сохранить итог?") },
            text = {
                Text(
                    when {
                        !canSave -> "Пульс введён с ошибкой — исправь его, чтобы сохранить."
                        unsavedDraft -> "Тренировка не засчитана. Если не сохранить, она не останется в истории."
                        else -> "Колено и пульс ещё не сохранены."
                    },
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { askSave = false; save() },
                    enabled = canSave,
                    modifier = Modifier.testTag(BACK_SAVE_TAG),
                ) { Text("Сохранить") }
            },
            dismissButton = {
                TextButton(
                    onClick = { askSave = false; onBack() },
                    modifier = Modifier.testTag(BACK_DISCARD_TAG),
                ) { Text("Не сохранять") }
            },
        )
    }
}

const val GPS_DIAG_TAG = "gps_diag"
const val GPS_DIAG_BODY_TAG = "gps_diag_body"

private fun clockOrDash(sec: Int?) = sec?.let { formatClock(it) } ?: "—"

/** Строки «Диагностики GPS»: подпись → значение (правки 5, пункт 13 — причина нуля км видна после пробежки). */
internal fun gpsDiagLines(d: GpsDiagnostics): List<Pair<String, String>> {
    fun bySource(m: Map<String, Int>) = m.entries.sortedByDescending { it.value }.joinToString(" · ") { "${it.key} ${it.value}" }.ifEmpty { "—" }
    fun yesNo(v: Boolean?) = when (v) {
        true -> "да"
        false -> "НЕТ"
        null -> "—"
    }
    return listOfNotNull(
        "точек пришло" to "${d.received}",
        "принято" to "${d.accepted}",
        "принято по источникам" to bySource(d.acceptedBy),
        "отброшено: точность" to "${d.rejectedAccuracy}",
        "отброшено: время (дубли, порядок)" to "${d.rejectedOrder}",
        "отброшено: скачки" to "${d.rejectedJump}",
        "пропущено (точки второго источника)" to "${d.skipped}",
        "смен главного источника" to "${d.sourceSwitches}",
        "грубых точек fused (> 50 м)" to "${d.coarseFused}",
        "новая опора" to "${d.reanchors}",
        "источник" to bySource(d.providers),
        "средняя точность" to (d.meanAccuracyM?.let { "${Math.round(it)} м" } ?: "—"),
        "первая точка" to (d.firstAcceptedSec?.let { "через ${formatClock(it)}" } ?: "не было"),
        "самый долгий провал" to clockOrDash(d.longestGapSec.takeIf { d.accepted > 0 }),
        "сигнал пропадал (> 30 с)" to "${d.lostCount}",
        // Старые записи (до правок 6): сырой GPS был запасным. Теперь он слушается всю тренировку.
        d.fallbackStartedSec?.let { "запасной GPS" to "с ${formatClock(it)}" },
        "переподписки" to "${d.resubscribes}" +
            if (d.resubscribeSecs.isEmpty()) "" else " (" + d.resubscribeSecs.joinToString(", ") { formatClock(it) } + ")",
        "точная геолокация" to yesNo(d.fineLocation),
        "оптимизация батареи снята" to yesNo(d.batteryExempt),
    )
}

@Composable
private fun GpsDiagCard(d: GpsDiagnostics) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(AppColors.Surface)
            .clickable(onClickLabel = if (open) "Свернуть" else "Раскрыть") { open = !open }
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag(GPS_DIAG_TAG),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Диагностика GPS", color = AppColors.Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(if (open) "▴" else "▾", color = AppColors.Muted, fontSize = 13.sp)
        }
        if (open) {
            Column(Modifier.testTag(GPS_DIAG_BODY_TAG), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                gpsDiagLines(d).forEach { (label, value) ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(label, color = AppColors.Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Text(value, color = AppColors.Text, fontSize = 12.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End)
                    }
                }
            }
        }
    }
}

@Composable
private fun ComparisonCard(c: Comparison) {
    val good = AppColors.Better
    val bad = AppColors.Worse
    when (c) {
        is Comparison.Easy -> SoftBox(title = "Спокойный бег") {
            Text("${formatKm(c.km * 1000)} км · ${formatPace(c.paceSecPerKm)} /км", fontWeight = FontWeight.ExtraBold)
            val d = c.deltaMeters
            when {
                d == null -> Text("первая для сравнения", color = AppColors.Muted)
                d > 0 -> Text("▲ на $d м дальше, чем в прошлый раз", color = good)
                d < 0 -> Text("▼ на ${-d} м короче, чем в прошлый раз", color = bad)
                else -> Text("столько же, сколько в прошлый раз", color = AppColors.Muted)
            }
        }
        is Comparison.Interval -> SoftBox(title = "Ускорения") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(formatPace(c.fast.avgPaceSecPerKm), style = numbers(17))
                val d = c.deltaPaceSec
                when {
                    d == null -> {}
                    d < 0 -> Text("▲ на ${-d} сек быстрее", color = good)
                    d > 0 -> Text("▼ на $d сек медленнее", color = bad)
                    else -> Text("= как в прошлый раз", color = AppColors.Muted)
                }
            }
            Text(
                "самое медленное — ${formatPace(c.fast.slowestPaceSecPerKm)}" + if (c.deltaPaceSec == null) " · первая для сравнения" else "",
                color = AppColors.Muted, fontSize = 12.sp,
            )
        }
        is Comparison.Other -> {}
    }
}

/** Страница карты: карта без жестов (тап открывает полноэкранную), или «Трек не записан». */
@Composable
private fun MapPage(
    track: List<Fix>,
    colors: List<Pair<IntRange, Color>>,
    onSnapshot: (Bitmap) -> Unit,
    onOpen: () -> Unit,
) {
    if (track.size >= 2) {
        Box(Modifier.fillMaxSize()) {
            TrackMap(track = track, segmentColors = colors, modifier = Modifier.fillMaxSize(), onSnapshot = onSnapshot)
            // Слой над картой: тап — полноэкранная карта (там масштаб и сдвиг).
            Box(
                Modifier.matchParentSize()
                    .clickable(onClickLabel = "Открыть карту", onClick = onOpen)
                    .testTag(SUMMARY_MAP_TAG),
            )
            Text(
                "⤢",
                Modifier.align(Alignment.TopEnd).padding(10.dp).clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f)).padding(horizontal = 9.dp, vertical = 3.dp),
                color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold,
            )
        }
    } else {
        Box(Modifier.fillMaxSize().background(Color(0xFF1A2944)), contentAlignment = Alignment.Center) {
            Text("Трек не записан", color = AppColors.Muted)
        }
    }
}

/** Полноэкранная карта трека: щипок, сдвиг, цвета отрезков; «✕» закрывает. */
@Composable
private fun FullScreenMap(track: List<Fix>, colors: List<Pair<IntRange, Color>>, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(AppColors.Bg).testTag(MAP_FULL_TAG)) {
            TrackMap(track = track, segmentColors = colors, modifier = Modifier.fillMaxSize())
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp)
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(AppColors.Surface)
                    .clickable(onClickLabel = "Закрыть карту", onClick = onClose)
                    .testTag(MAP_CLOSE_TAG),
                contentAlignment = Alignment.Center,
            ) {
                Text("✕", color = AppColors.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

private fun tableLabel(k: TableKind) = when (k) {
    TableKind.TOTAL -> "Всего"
    TableKind.EASY -> "Бег"
    TableKind.FAST -> "Ускорение 80%"
    TableKind.SPRINT -> "Ускорение 100%"
    TableKind.WARMUP_WALK -> "Ходьба"
    TableKind.AFTER_PLAN -> "После плана"
}

/** Таблица отрезков интервалов, как в её старом приложении: вид × км · время · темп. */
@Composable
private fun IntervalTableCard(rows: List<IntervalRow>) {
    SoftBox(title = "По отрезкам") {
        Column(Modifier.fillMaxWidth().testTag(INTERVAL_TABLE_TAG), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            TableLine("", "км", "время", "темп", header = true)
            rows.forEach { r ->
                TableLine(
                    tableLabel(r.kind),
                    formatKm(r.meters),
                    formatClock(r.seconds),
                    formatPace(r.paceSecPerKm),
                    bold = r.kind == TableKind.TOTAL,
                )
            }
        }
    }
}

@Composable
private fun TableLine(label: String, km: String, time: String, pace: String, header: Boolean = false, bold: Boolean = false) {
    val color = if (header) AppColors.Muted else AppColors.Text
    val weight = if (bold) FontWeight.ExtraBold else if (header) FontWeight.SemiBold else FontWeight.Normal
    val size = if (header) 12.sp else 14.sp
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1.5f), color = color, fontSize = size, fontWeight = weight, maxLines = 1)
        Text(km, Modifier.weight(1f), color = color, fontSize = size, fontWeight = weight, textAlign = TextAlign.End)
        Text(time, Modifier.weight(1f), color = color, fontSize = size, fontWeight = weight, textAlign = TextAlign.End)
        Text(pace, Modifier.weight(1f), color = color, fontSize = size, fontWeight = weight, textAlign = TextAlign.End)
    }
}

@Composable
private fun PulseField(label: String, value: String, valid: Boolean, tag: String, modifier: Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        isError = !valid,
        supportingText = if (valid) null else ({ Text("$PULSE_MIN–$PULSE_MAX") }),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = AppColors.Surface2,
            unfocusedContainerColor = AppColors.Surface2,
            errorContainerColor = AppColors.Surface2,
            focusedBorderColor = AppColors.Accent,
            unfocusedBorderColor = Color.Transparent,
            focusedLabelColor = AppColors.Accent,
            unfocusedLabelColor = AppColors.Muted,
            cursorColor = AppColors.Accent,
        ),
        modifier = modifier.testTag(tag),
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KneeButtons(selected: Int?, onPick: (Int) -> Unit) {
    // Видимая плашка 38dp, область касания 44dp (соседние касаются краями — визуальный зазор 6dp).
    FlowRow {
        for (n in 0..10) {
            val on = selected == n
            // Касание — по всей 44dp, рябь — только внутри видимой плашки 38dp.
            val interaction = remember { MutableInteractionSource() }
            Box(
                Modifier.size(44.dp)
                    .clickable(interactionSource = interaction, indication = null) { onPick(n) }
                    .testTag(kneeTag(n)),
                contentAlignment = Alignment.Center,
            ) {
              Box(
                Modifier.size(38.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (on) AppColors.Primary else AppColors.Surface2)
                    .indication(interaction, ripple()),
                contentAlignment = Alignment.Center,
              ) {
                Text(
                    "$n",
                    color = if (on) Color.White else AppColors.Text,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                )
              }
            }
        }
    }
}

@Composable
private fun RoundButton(text: String, tag: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clip(CircleShape)
            .background(AppColors.Surface2)
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = if (enabled) AppColors.Text else AppColors.Muted.copy(alpha = 0.5f))
    }
}

/** Экран итога, привязанный к репозиторию и голосу. */
@Composable
fun SummaryRoute(
    runId: Long,
    fromHistory: Boolean,
    repository: Repository,
    voice: VoiceQueue,
    onHome: () -> Unit,
    onBack: () -> Unit,
    onExercises: (ExerciseSet) -> Unit,
    /** Уход с итога черновика без «Сохранить»: удалить его (вызывающий запускает в долгоживущем scope). */
    onDiscard: () -> Unit = {},
    serviceVoiceIdle: StateFlow<Boolean> = RunController.serviceVoiceIdle,
    /** После «Сохранить», до ухода с итога (пересчёт достижений). */
    afterSave: suspend () -> Unit = {},
    /** Строка «Укажи вес в настройках» ведёт сюда. */
    onOpenSettings: () -> Unit = {},
    /** «Новая ачивка: …» ведёт на экран достижений к ней (id). */
    onOpenAchievement: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val app = context.applicationContext as? com.olesya.intervalrun.IntervalApp
    val routeScope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val photos = com.olesya.intervalrun.photo.rememberPhotos(com.olesya.intervalrun.data.PhotoKind.RUN, runId)
    val addPhoto = com.olesya.intervalrun.photo.rememberPhotoCapture(com.olesya.intervalrun.data.PhotoKind.RUN, runId) {
        snackbar.showSnackbar(it, duration = SnackbarDuration.Short)
    }
    val profile = remember { com.olesya.intervalrun.ui.setup.ProfilePrefs.load(context) }
    val loaded by produceState<Pair<Boolean, SummaryUi?>>(false to null, runId) {
        val run = withContext(Dispatchers.IO) { repository.finishedRun(runId) }
        value = if (run == null) {
            true to null
        } else {
            val w = run.workout
            // Черновик не входит в историю, поэтому не влияет ни на сравнение, ни на километраж недели.
            val all = withContext(Dispatchers.IO) { repository.history().first() }
            val track = withContext(Dispatchers.IO) { repository.track(runId) }
            // Неделя, заканчивающаяся этой тренировкой (не считая более поздних, если открыли из истории).
            val upTo = all.filter { it.startedAtMs <= w.startedAtMs }
            val week = weekKm(upTo, w.startedAtMs + w.seconds * 1000L)
            val gps = withContext(Dispatchers.IO) { GpsDiagStore.load(context, runId) }
            val nextPlan = withContext(Dispatchers.IO) { repository.queue().first().firstOrNull { it.doneWorkoutId == null }?.plan }
            true to SummaryUi(w, compare(w, all), week, track, fromHistory, provisional = !run.saved, gps = gps, history = all, nextPlan = nextPlan)
        }
    }
    var spoken by rememberSaveable { mutableStateOf(false) }
    val ui = loaded.second
    // Итог увиден: если теперь уйти без «Сохранить», черновик уберётся (сразу или при следующем запуске).
    LaunchedEffect(ui != null) {
        if (ui != null) withContext(Dispatchers.IO) { repository.markSummaryShown(runId) }
    }
    LaunchedEffect(loaded) {
        if (loaded.first && ui == null) onBack()
        if (ui != null && !fromHistory && !spoken) {
            val plan = ui.workout.plan
            val capReached = plan?.type == WorkoutType.EASY && (plan.easyTargetKm ?: 0.0) >= ProgressionEngine.EASY_CAP_KM
            // Сервис ещё договаривает «Тренировка завершена» — ждём его (не дольше 3 с), чтобы голоса не наложились.
            withTimeoutOrNull(SERVICE_VOICE_WAIT_MS) { serviceVoiceIdle.first { it } }
            spoken = true
            // Занятие 9 плана интервалов пройдено впервые — «Неделя восемь пройдена!» после сводки.
            val week8 = IntervalPlan.baseDone(ui.workout, ui.history)
            voice.say(Phrases.summary(ui.comparison, ui.weekKm, capReached) + if (week8) listOf(Phrases.BASE_DONE) else emptyList())
        }
    }
    if (ui == null) return
    val earned by remember(ui.workout.startedAtMs) {
        app?.achievementRepository?.earnedAtFlow(ui.workout.startedAtMs) ?: kotlinx.coroutines.flow.flowOf(emptyList())
    }.collectAsState(initial = emptyList())
    // Черновик удаляется при любом уходе; после «Сохранить» он уже в истории, и удаление — пустая операция.
    val discardIfDraft = { if (ui.provisional) onDiscard() }
    // Уходя с итога, обрываем голос, чтобы он не накладывался на следующий экран.
    SummaryScreen(
        ui = ui,
        onSave = { a ->
            withContext(Dispatchers.IO) { repository.keepRun(runId, a.knee, a.kneeFromKm, a.pulseAvg, a.pulseMax, a.photoUri) }
            afterSave()
        },
        onHome = { voice.onFocusLost(); discardIfDraft(); onHome() },
        onExercises = { voice.onFocusLost(); onExercises(it) },
        onBack = { voice.onFocusLost(); discardIfDraft(); onBack() },
        onStopVoice = voice::onFocusLost,
        photos = photos,
        onAddPhoto = addPhoto,
        onDeletePhoto = { p ->
            routeScope.launch {
                withContext(Dispatchers.IO) {
                    app?.photoRepository?.remove(p.id)?.let { runCatching { ShareImage.deleteOwnPhoto(context, it) } }
                }
                app?.achievementRepository?.poke()
            }
        },
        profile = profile,
        onOpenSettings = onOpenSettings,
        achievements = earned.map { it.title },
        onOpenAchievement = { earned.firstOrNull()?.let { onOpenAchievement(it.id) } },
        snackbar = snackbar,
    )
}

private const val SERVICE_VOICE_WAIT_MS = 3_000L
