package com.olesya.intervalrun.ui.gym

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.olesya.intervalrun.data.ExerciseDay
import com.olesya.intervalrun.data.GymSession
import com.olesya.intervalrun.domain.gym.CatalogExercise
import com.olesya.intervalrun.domain.gym.ExerciseKind
import com.olesya.intervalrun.domain.gym.GymRules
import com.olesya.intervalrun.domain.start.firstWeightHint
import com.olesya.intervalrun.domain.gym.GymSet
import com.olesya.intervalrun.domain.gym.MuscleGroup
import com.olesya.intervalrun.domain.gym.PlanItem
import com.olesya.intervalrun.domain.gym.TimedCue
import com.olesya.intervalrun.domain.gym.timedCue
import androidx.compose.runtime.LaunchedEffect
import com.olesya.intervalrun.gym.GymTimer
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.GhostButton
import com.olesya.intervalrun.ui.theme.GymColors
import com.olesya.intervalrun.ui.theme.ProgressRing
import com.olesya.intervalrun.ui.theme.TopBar
import java.time.ZoneId

const val GYM_ADD_TAG = "gym_add_set"
const val GYM_WEIGHT_TAG = "gym_weight"
const val GYM_REPS_TAG = "gym_reps"
const val GYM_SECONDS_TAG = "gym_seconds"
const val GYM_TIMED_TAG = "gym_timed_start"
const val GYM_REST_CIRCLE_TAG = "gym_rest_circle"
const val GYM_PREV_TAG = "gym_prev"
const val GYM_NEXT_TAG = "gym_next"
const val GYM_SETS_CIRCLE_TAG = "gym_sets_circle"
fun gymSetCommentTag(n: Int) = "gym_set_comment_$n"

/** Комментарий к подходу: светлый текст 80% — читается на тёмной карточке (не приглушённый). */
internal val COMMENT_COLOR = AppColors.Text.copy(alpha = 0.8f)

/** «как считаю ⓘ» под рекомендацией и сама строка пояснения. */
const val GYM_WHY_TAG = "gym_why"
/** Строка «Возьми вес, с которым сделаешь 12 повторов…» — пока у упражнения нет веса (первая тренировка стартовой программы). */
const val GYM_FIRST_HINT_TAG = "gym_first_hint"
const val GYM_WHY_TEXT_TAG = "gym_why_text"

/** «Показать ещё» под историей выполнения. */
const val GYM_HISTORY_MORE_TAG = "gym_history_more"

/** Название упражнения (тап — техника) и ссылка «Техника выполнения ›». */
const val GYM_EX_NAME_TAG = "gym_ex_name"
const val GYM_EX_TECHNIQUE_TAG = "gym_ex_technique"

/** Подсказки по технике под названием упражнения. */
const val GYM_CUES_TAG = "gym_cues"
fun gymSetDeleteTag(n: Int) = "gym_set_delete_$n"
fun gymSetEditTag(n: Int) = "gym_set_edit_$n"
fun gymTodaySetTag(n: Int) = "gym_today_set_$n"
fun gymHistoryDayTag(sessionId: Long) = "gym_history_day_$sessionId"
fun gymHistorySetTag(sessionId: Long, n: Int) = "gym_history_set_${sessionId}_$n"

/** Высота полей ввода, «Старт» и «+» — одна строка, всё по центру. */
private val FIELD_HEIGHT = 56.dp

/** Вид упражнения: из каталога, а если его нет — по строке плана. */
internal fun kindOf(item: PlanItem, ex: CatalogExercise?): ExerciseKind = ex?.kind ?: when {
    item.seconds != null -> ExerciseKind.TIMED
    item.weight != null -> ExerciseKind.WEIGHTED
    else -> ExerciseKind.BODYWEIGHT
}

/** Ввод подхода: что можно записать (null — поля заполнены неверно). */
data class SetInput(val weight: Double?, val reps: Int?, val seconds: Int?)

internal fun parseSetInput(kind: ExerciseKind, weight: String, reps: String, seconds: String): SetInput? {
    val w = if (weight.isBlank()) null else GymRules.parseWeight(weight) ?: return null
    return when (kind) {
        ExerciseKind.TIMED -> {
            val s = seconds.trim().toIntOrNull()?.takeIf { it in 1..3600 } ?: return null
            SetInput(w, null, s)
        }
        ExerciseKind.WEIGHTED -> {
            if (w == null) return null
            SetInput(w, reps.trim().toIntOrNull()?.takeIf { it in 1..999 } ?: return null, null)
        }
        ExerciseKind.BODYWEIGHT -> SetInput(w, reps.trim().toIntOrNull()?.takeIf { it in 1..999 } ?: return null, null)
    }
}

/**
 * Экран упражнения: картинка-заглушка, рекомендация, три круга (повторы / отдых / подходы),
 * ввод подхода с «+» (сразу в базу, затем сам стартует отдых), подходы сегодня и история по датам.
 */
@Composable
fun GymExerciseScreen(
    session: GymSession,
    index: Int,
    sets: List<GymSet>,
    catalog: Map<String, CatalogExercise>,
    history: List<ExerciseDay>,
    rest: GymTimer.State?,
    nowMs: Long,
    onBack: () -> Unit,
    onPrev: (() -> Unit)?,
    onNext: (() -> Unit)?,
    onAdd: (SetInput, String?) -> Unit,
    onUpdate: (GymSet, SetInput, String?) -> Unit,
    onDelete: (GymSet) -> Unit,
    onRestStart: (Int) -> Unit,
    onRestAdd: (Int) -> Unit,
    onRestSkip: () -> Unit,
    zone: ZoneId = ZoneId.systemDefault(),
    /** Отсчёт упражнения на время: 3-2-1 и ноль (вибрация, голос). */
    onTimedCue: (TimedCue) -> Unit = {},
    /** «График ›» — максимальный вес и объём по датам; null — ссылки нет. */
    onChart: (() -> Unit)? = null,
    /** Место в свайпе тренировки (с 0) и сколько страниц (упражнения и степпер) — для «N / M». */
    position: Int = index,
    pageCount: Int = session.plan.all.size,
    /** «Показать ещё» в истории выполнения; null — показано всё. */
    onMoreHistory: (() -> Unit)? = null,
    /** Значок «Заменить упражнение» у названия; null — без него. */
    onSwap: (() -> Unit)? = null,
    /** Тап по названию / «Техника выполнения ›» — экран техники; null — без перехода. */
    onInfo: (() -> Unit)? = null,
) {
    val all = session.plan.all
    val item = all[index]
    val ex = catalog[item.exerciseId]
    val kind = kindOf(item, ex)
    val restSec = item.restSec ?: ex?.restSec ?: CatalogExercise.DEFAULT_REST_SEC
    val mine = sets.filter { it.exerciseId == item.exerciseId }.sortedBy { it.index }

    // Поля пустые: рекомендация — строкой над кругами; тап по прошлому подходу копирует его в поля.
    var weightText by rememberSaveable(index) { mutableStateOf("") }
    var repsText by rememberSaveable(index) { mutableStateOf("") }
    var secondsText by rememberSaveable(index) { mutableStateOf("") }
    val copySet: (GymSet) -> Unit = { s ->
        weightText = s.weight?.let(GymRules::formatWeight).orEmpty()
        repsText = s.reps?.toString().orEmpty()
        secondsText = s.seconds?.toString().orEmpty()
    }
    var comment by rememberSaveable(index) { mutableStateOf("") }
    var showComment by rememberSaveable(index) { mutableStateOf(false) }
    var timedStartMs by rememberSaveable(index) { mutableLongStateOf(0L) }
    var editing by remember { mutableStateOf<GymSet?>(null) }
    var editingNumber by remember { mutableStateOf(0) }
    val timedRunning = timedStartMs > 0
    val timedElapsed = if (timedRunning) ((nowMs - timedStartMs) / 1000).toInt().coerceAtLeast(0) else 0
    // Идёт отсчёт планки — «+» записывает фактическое время.
    val input = parseSetInput(kind, weightText, repsText, if (timedRunning) timedElapsed.coerceAtLeast(1).toString() else secondsText)
    val timedRemaining = (item.seconds ?: 0) - timedElapsed
    // Каждая секунда отсчёта — один раз: 3-2-1 лёгкая вибрация, на нуле «Время! Отдыхай».
    LaunchedEffect(timedRunning, timedRemaining) {
        if (timedRunning) timedCue(timedRemaining)?.let(onTimedCue)
    }

    Surface(Modifier.fillMaxSize(), color = AppColors.Bg) {
        Column(Modifier.fillMaxSize()) {
            TopBar("${position + 1} / $pageCount", onBack = onBack)
            Column(
                Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ExerciseAnimation(ex?.imageId, ex?.muscle ?: MuscleGroup.CORE, Modifier.fillMaxWidth().height(220.dp))
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            ex?.name ?: item.exerciseId,
                            Modifier.weight(1f).then(
                                if (onInfo != null) Modifier.clickable(role = Role.Button, onClickLabel = "Техника выполнения", onClick = onInfo) else Modifier,
                            ).testTag(GYM_EX_NAME_TAG),
                            fontSize = 20.sp, fontWeight = FontWeight.Black, lineHeight = 24.sp,
                        )
                        if (onSwap != null) SwapButton(onSwap, Modifier.testTag(GYM_SWAP_TAG))
                    }
                    ex?.details?.cues?.takeIf { it.isNotEmpty() }?.let { cues ->
                        Column(
                            Modifier.padding(top = 4.dp, bottom = 4.dp).testTag(GYM_CUES_TAG),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            cues.forEach { Text("• $it", color = COMMENT_COLOR, fontSize = 13.sp, lineHeight = 17.sp) }
                        }
                    }
                    if (onInfo != null) {
                        Text(
                            "Техника выполнения ›",
                            Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onInfo)
                                .testTag(GYM_EX_TECHNIQUE_TAG).padding(vertical = 4.dp),
                            color = GymColors.Indigo, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        )
                    }
                    // Тап по рекомендации подставляет её в поля текущего подхода (подход не записывается).
                    Row(
                        Modifier
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(GymColors.Indigo.copy(alpha = 0.12f))
                            .clickable(role = Role.Button, onClickLabel = "Подставить рекомендацию в поля") {
                                val (w, r, sec) = applyRecommendation(Triple(weightText, repsText, secondsText), item, kind)
                                weightText = w
                                repsText = r
                                secondsText = sec
                            }
                            .testTag(GYM_RECOMMEND_TAG)
                            .padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(recommendationText(item, kind, ex), Modifier.weight(1f, fill = false), color = AppColors.Text, fontSize = 13.sp)
                        Text("подставить ↓", color = GymColors.Indigo, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                    if (kind == ExerciseKind.WEIGHTED && item.weight == null) {
                        Text(
                            firstWeightHint(item.reps),
                            Modifier.testTag(GYM_FIRST_HINT_TAG).padding(bottom = 4.dp),
                            color = COMMENT_COLOR, fontSize = 13.sp, lineHeight = 17.sp,
                        )
                    }
                    session.plan.why[item.exerciseId]?.let { why ->
                        var open by rememberSaveable(index) { mutableStateOf(false) }
                        Text(
                            "как считаю ⓘ",
                            Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(role = Role.Button, onClickLabel = "Как считается рекомендация") { open = !open }
                                .testTag(GYM_WHY_TAG)
                                .padding(vertical = 4.dp),
                            color = GymColors.Indigo, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                        )
                        if (open) Text(why, Modifier.testTag(GYM_WHY_TEXT_TAG), color = COMMENT_COLOR, fontSize = 13.sp, lineHeight = 17.sp)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround, verticalAlignment = Alignment.CenterVertically) {
                    StatCircle(
                        if (kind == ExerciseKind.TIMED) "${item.seconds ?: 0}" else "${item.reps ?: 0}",
                        if (kind == ExerciseKind.TIMED) "секунд" else "повторов",
                        fraction = 1f,
                        ring = AppColors.Accent,
                    )
                    val left = rest?.let { (((it.endAtMs - nowMs) + 999) / 1000).toInt().coerceAtLeast(0) }
                    Box(
                        Modifier.clip(CircleShape)
                            .clickable(enabled = rest == null, role = Role.Button, onClickLabel = "Начать отдых") { onRestStart(restSec) }
                            .testTag(GYM_REST_CIRCLE_TAG),
                    ) {
                        ProgressRing(
                            fraction = if (rest != null && left != null) left.toFloat() / rest.totalSec.coerceAtLeast(1) else 1f,
                            label = GymFormat.clock(left ?: restSec),
                            size = 96.dp,
                            stroke = REST_STROKE,
                            color = if (rest != null) GymColors.Indigo else AppColors.Line,
                            labelSize = 24.sp,
                        )
                        Text(
                            "отдых", Modifier.align(Alignment.BottomCenter).padding(bottom = 20.dp),
                            fontSize = 10.sp, color = AppColors.Muted, fontWeight = FontWeight.Bold,
                        )
                    }
                    StatCircle(
                        "${mine.size}/${item.sets}", "подходов",
                        fraction = setsArc(item, mine.size),
                        ring = if (GymRules.doneSetsOf(item, mine) >= item.sets) AppColors.Better else GymColors.Indigo,
                        modifier = Modifier.testTag(GYM_SETS_CIRCLE_TAG),
                    )
                }
                if (rest != null) ExerciseRestControls(onRestAdd, onRestSkip)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (kind == ExerciseKind.TIMED) {
                        NumberField(secondsText, "секунды", "с", GYM_SECONDS_TAG, Modifier.weight(1f), KeyboardType.Number) { secondsText = it.filter(Char::isDigit).take(4) }
                        val running = timedRunning
                        val elapsed = timedElapsed
                        val target = item.seconds ?: 0
                        Box(
                            Modifier
                                .weight(1f)
                                .height(FIELD_HEIGHT)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (running) GymColors.IndigoDark else AppColors.Surface2)
                                .clickable(role = Role.Button) {
                                    if (running) {
                                        secondsText = elapsed.coerceAtLeast(1).toString()
                                        timedStartMs = 0L
                                    } else {
                                        timedStartMs = System.currentTimeMillis()
                                    }
                                }
                                .testTag(GYM_TIMED_TAG),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                if (running) "Стоп · ${GymFormat.clock(target - elapsed)}" else "Старт",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 16.sp,
                                color = Color.White,
                            )
                        }
                    } else {
                        NumberField(weightText, if (kind == ExerciseKind.WEIGHTED) "кг" else "кг, если есть", "кг", GYM_WEIGHT_TAG, Modifier.weight(1f), KeyboardType.Decimal) {
                            weightText = it.filter { c -> c.isDigit() || c == ',' || c == '.' }.take(6)
                        }
                        NumberField(repsText, "повторы", "повт.", GYM_REPS_TAG, Modifier.weight(1f), KeyboardType.Number) { repsText = it.filter(Char::isDigit).take(3) }
                    }
                    Box(
                        Modifier
                            .size(FIELD_HEIGHT)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (input != null) GymColors.IndigoDark else AppColors.Surface2)
                            .clickable(enabled = input != null, role = Role.Button, onClickLabel = "Добавить подход") {
                                input?.let { onAdd(it, comment.takeIf { c -> c.isNotBlank() }) }
                                // После «+» поля чистые: следующий подход вписывается заново или копируется тапом.
                                weightText = ""
                                repsText = ""
                                secondsText = ""
                                comment = ""
                                showComment = false
                                timedStartMs = 0L
                            }
                            .testTag(GYM_ADD_TAG),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("+", fontSize = 28.sp, fontWeight = FontWeight.Black, color = if (input != null) Color.White else AppColors.Muted)
                    }
                }
                if (showComment) {
                    OutlinedTextField(
                        comment, { comment = it.take(200) },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Комментарий к подходу") },
                        singleLine = true,
                        colors = fieldColors(),
                    )
                } else {
                    Text(
                        "Добавить комментарий к подходу",
                        Modifier.clickable(role = Role.Button) { showComment = true }.padding(vertical = 2.dp),
                        color = AppColors.Accent,
                        fontSize = 13.sp,
                    )
                }
                if (mine.isNotEmpty()) {
                    Label("Сегодня")
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(AppColors.Surface).padding(horizontal = 12.dp, vertical = 4.dp),
                    ) {
                        // Свежие сверху; номер — по порядку подходов. Тап по строке — вес и повторы в поля.
                        mine.withIndex().reversed().forEach { (n, s) ->
                            Row(
                                Modifier.clickable(role = Role.Button, onClickLabel = "Повторить подход") { copySet(s) }.testTag(gymTodaySetTag(n)),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                                    Text("№${n + 1} · ${GymFormat.setText(s)}", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    s.comment?.let { Text(it, Modifier.testTag(gymSetCommentTag(n)), fontSize = 13.sp, color = COMMENT_COLOR) }
                                }
                                Text(GymFormat.time(s.atMs, zone), fontSize = 12.sp, color = AppColors.Muted)
                                IconButton(onClick = { editing = s; editingNumber = n + 1 }, modifier = Modifier.size(40.dp).testTag(gymSetEditTag(n))) {
                                    Icon(Icons.Filled.Edit, contentDescription = "Изменить", tint = AppColors.Muted, modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { onDelete(s) }, modifier = Modifier.size(40.dp).testTag(gymSetDeleteTag(n))) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Удалить", tint = AppColors.Worse, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { Label("История выполнения") }
                    if (onChart != null) GymChartLink(onChart)
                }
                if (history.isEmpty()) {
                    Text("Раньше не выполнялось — начни с рекомендации", color = AppColors.Muted, fontSize = 13.sp)
                }
                // Общая история упражнения во всех программах: свежие даты сверху, внутри — свежие подходы сверху.
                history.sortedByDescending { it.startedAtMs }.forEach { day ->
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(AppColors.Surface).testTag(gymHistoryDayTag(day.sessionId))) {
                        Row(
                            Modifier.fillMaxWidth().background(AppColors.Surface2).padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(GymFormat.dayHeader(day.startedAtMs, zone), Modifier.weight(1f), fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                            if (day.programName.isNotBlank()) {
                                Text(day.programName, color = AppColors.Muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }
                        }
                        // Номера — по порядку, без дыр от удалённых подходов; свежие сверху. Тап — вес и повторы в поля.
                        day.sets.sortedWith(compareBy({ it.index }, { it.atMs })).withIndex().reversed().forEach { (n, s) ->
                            Row(
                                Modifier.fillMaxWidth()
                                    .clickable(role = Role.Button, onClickLabel = "Повторить подход") { copySet(s) }
                                    .testTag(gymHistorySetTag(day.sessionId, n))
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Text("№${n + 1}", color = GymColors.Indigo, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 8.dp))
                                Text(GymFormat.setText(s), Modifier.weight(1f), fontSize = 13.sp)
                                Text(GymFormat.time(s.atMs, zone), fontSize = 12.sp, color = AppColors.Muted)
                            }
                        }
                    }
                }
                if (onMoreHistory != null) {
                    GhostButton("Показать ещё", onClick = onMoreHistory, modifier = Modifier.fillMaxWidth().testTag(GYM_HISTORY_MORE_TAG))
                }
                Spacer(Modifier.height(4.dp))
            }
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GhostButton("‹ Предыдущее", onClick = { onPrev?.invoke() }, enabled = onPrev != null, modifier = Modifier.weight(1f).testTag(GYM_PREV_TAG))
                if (onNext != null) {
                    GhostButton("Следующее ›", onClick = onNext, modifier = Modifier.weight(1f).testTag(GYM_NEXT_TAG))
                } else {
                    GhostButton("К списку", onClick = onBack, modifier = Modifier.weight(1f).testTag(GYM_NEXT_TAG))
                }
            }
        }
    }

    editing?.let { s ->
        EditSetDialog(
            s, editingNumber, kind,
            onDismiss = { editing = null },
            onSave = { inp, c -> editing = null; onUpdate(s, inp, c) },
            onDelete = { editing = null; onDelete(s) },
        )
    }
}

/** Строка рекомендации: тап подставляет её в поля. */
const val GYM_RECOMMEND_TAG = "gym_recommend"

/**
 * Поля (вес, повторы, секунды) после тапа по рекомендации: ставится только то, что в рекомендации есть;
 * чего в ней нет (вес у упражнения без веса, пустой план) — остаётся как она вписала.
 */
internal fun applyRecommendation(current: Triple<String, String, String>, item: PlanItem, kind: ExerciseKind): Triple<String, String, String> {
    val (w, r, sec) = recommendedFields(item, kind)
    return Triple(w.ifEmpty { current.first }, r.ifEmpty { current.second }, sec.ifEmpty { current.third })
}

/** Что подставить в поля (вес, повторы, секунды) по рекомендации: на время — секунды, без веса — только повторы. */
internal fun recommendedFields(item: PlanItem, kind: ExerciseKind): Triple<String, String, String> = when (kind) {
    ExerciseKind.TIMED -> Triple("", "", item.seconds?.toString().orEmpty())
    ExerciseKind.WEIGHTED -> Triple(item.weight?.let(GymRules::formatWeight).orEmpty(), item.reps?.toString().orEmpty(), "")
    ExerciseKind.BODYWEIGHT -> Triple("", item.reps?.toString().orEmpty(), "")
}

/** «Рекомендуемый вес: 22,5 кг», для гантелей — «на одну гантель»; без веса и на время — план подходов. */
internal fun recommendationText(item: PlanItem, kind: ExerciseKind, ex: CatalogExercise?): String = when (kind) {
    // После замены упражнения без истории вес не подставлен — подбирает сама.
    ExerciseKind.WEIGHTED -> if (item.weight == null) {
        "Впервые: подбери рабочий вес · ${item.sets} × ${item.reps ?: 0}"
    } else {
        val perDumbbell = if (ex != null && ex.weightStep < 2.5) " на одну гантель" else ""
        "Рекомендуемый вес: ${GymRules.formatWeight(item.weight)} кг$perDumbbell · ${item.sets} × ${item.reps ?: 0}"
    }
    ExerciseKind.BODYWEIGHT -> "Рекомендация: ${item.sets} × ${item.reps ?: 0}, без веса"
    ExerciseKind.TIMED -> "Рекомендация: ${item.sets} × ${item.seconds ?: 0} с"
}

/**
 * Управление идущим отдыхом под кругами: две одинаковые «пилюли» «−15 с» и «+15 с», между ними —
 * текстовая «Пропустить»; всё по центру одной строки, по оси круга отдыха.
 */
@Composable
private fun ExerciseRestControls(onAdd: (Int) -> Unit, onSkip: () -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RestPill("−15 с", REST_MINUS_TAG) { onAdd(-15) }
        Box(
            Modifier
                .height(40.dp)
                .widthIn(min = 104.dp)
                .clip(RoundedCornerShape(20.dp))
                .clickable(role = Role.Button, onClick = onSkip)
                .testTag(REST_SKIP_TAG)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("Пропустить", color = GymColors.Indigo, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
        }
        RestPill("+15 с", REST_PLUS_TAG) { onAdd(15) }
    }
}

@Composable
private fun RestPill(text: String, tag: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(width = 80.dp, height = 40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(AppColors.Surface2)
            .border(1.dp, AppColors.Line, RoundedCornerShape(20.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun Label(text: String) {
    Text(text.uppercase(), fontSize = 12.sp, letterSpacing = 0.7.sp, color = AppColors.Muted, fontWeight = FontWeight.SemiBold)
}

/** Дуга круга «подходов»: записано / запланировано (0..1). */
internal fun setsArc(item: PlanItem, logged: Int): Float =
    if (item.sets <= 0) 0f else logged.coerceIn(0, item.sets).toFloat() / item.sets

/** Толщина колец на экране упражнения (вдвое толще прежних). */
private val STAT_STROKE = 10.dp
private val REST_STROKE = 12.dp

/**
 * Круг со значением: дорожка и дуга [fraction] цветом [ring] (дуга плавно дорастает при новом подходе).
 * Доля — в семантике (ProgressBarRangeInfo), чтобы её видели тесты и TalkBack.
 */
@Composable
private fun StatCircle(value: String, label: String, fraction: Float, ring: Color, modifier: Modifier = Modifier) {
    val shown by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(600, easing = FastOutSlowInEasing), label = "stat_arc")
    Box(
        modifier.size(84.dp).semantics { progressBarRangeInfo = ProgressBarRangeInfo(fraction.coerceIn(0f, 1f), 0f..1f) },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = STAT_STROKE.toPx()
            val arcSize = Size(size.width - sw, size.height - sw)
            val topLeft = Offset(sw / 2, sw / 2)
            drawArc(AppColors.Line, 0f, 360f, false, topLeft, arcSize, style = Stroke(sw))
            if (shown > 0f) drawArc(ring, -90f, 360f * shown, false, topLeft, arcSize, style = Stroke(sw, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Text(value, fontSize = 20.sp, fontWeight = FontWeight.Black)
            Text(label, fontSize = 10.sp, color = AppColors.Muted, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = GymColors.Indigo,
    unfocusedBorderColor = AppColors.Line,
    focusedLabelColor = GymColors.Indigo,
    cursorColor = GymColors.Indigo,
)

/**
 * Поле числа без плавающей подписи (она добавляет отступ сверху и сдвигает строку): пустое — подсказка
 * [hint], заполненное — единица [unit] справа.
 */
@Composable
private fun NumberField(value: String, hint: String, unit: String, tag: String, modifier: Modifier, type: KeyboardType, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, onChange,
        modifier = modifier.height(FIELD_HEIGHT).testTag(tag),
        placeholder = { Text(hint, maxLines = 1, fontSize = 15.sp, color = AppColors.Muted) },
        suffix = if (value.isNotEmpty()) ({ Text(unit, fontSize = 14.sp, color = AppColors.Muted) }) else null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = type),
        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 18.sp, fontWeight = FontWeight.ExtraBold),
        colors = fieldColors(),
    )
}

@Composable
private fun EditSetDialog(
    s: GymSet,
    number: Int,
    kind: ExerciseKind,
    onDismiss: () -> Unit,
    onSave: (SetInput, String?) -> Unit,
    onDelete: () -> Unit,
) {
    var w by rememberSaveable { mutableStateOf(s.weight?.let(GymRules::formatWeight).orEmpty()) }
    var r by rememberSaveable { mutableStateOf(s.reps?.toString().orEmpty()) }
    var sec by rememberSaveable { mutableStateOf(s.seconds?.toString().orEmpty()) }
    var c by rememberSaveable { mutableStateOf(s.comment.orEmpty()) }
    val parsed = parseSetInput(kind, w, r, sec)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Подход №$number") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (kind == ExerciseKind.TIMED) {
                    NumberField(sec, "секунды", "с", "edit_seconds", Modifier.fillMaxWidth(), KeyboardType.Number) { sec = it.filter(Char::isDigit).take(4) }
                } else {
                    NumberField(w, "кг", "кг", "edit_weight", Modifier.fillMaxWidth(), KeyboardType.Decimal) { w = it.filter { ch -> ch.isDigit() || ch == ',' || ch == '.' }.take(6) }
                    NumberField(r, "повторы", "повт.", "edit_reps", Modifier.fillMaxWidth(), KeyboardType.Number) { r = it.filter(Char::isDigit).take(3) }
                }
                OutlinedTextField(c, { c = it.take(200) }, label = { Text("Комментарий") }, singleLine = true, colors = fieldColors())
            }
        },
        confirmButton = {
            TextButton(onClick = { parsed?.let { onSave(it, c.takeIf { t -> t.isNotBlank() }) } }, enabled = parsed != null) { Text("Сохранить") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onDelete) { Text("Удалить", color = AppColors.Worse) }
                TextButton(onClick = onDismiss) { Text("Отмена") }
            }
        },
    )
}
