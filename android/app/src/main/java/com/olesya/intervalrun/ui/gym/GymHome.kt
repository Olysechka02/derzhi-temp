package com.olesya.intervalrun.ui.gym

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.olesya.intervalrun.domain.gym.CatalogExercise
import com.olesya.intervalrun.domain.gym.GymProgram
import com.olesya.intervalrun.domain.gym.GymRules
import com.olesya.intervalrun.domain.gym.PlanItem
import com.olesya.intervalrun.domain.gym.TargetGroup
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.GhostButton
import com.olesya.intervalrun.ui.theme.GymColors
import com.olesya.intervalrun.ui.theme.PrimaryButton
import com.olesya.intervalrun.ui.theme.cssGradient

const val GYM_TODAY_CARD_TAG = "gym_today_card"
const val GYM_START_TAG = "gym_start"
const val GYM_ACTIVE_CONTINUE_TAG = "gym_active_continue"
const val GYM_ACTIVE_FINISH_TAG = "gym_active_finish"
const val GYM_ACTIVE_DELETE_TAG = "gym_active_delete"
const val GYM_ACTIVE_ELAPSED_TAG = "gym_active_elapsed"
const val GYM_SWITCH_CONFIRM_TAG = "gym_switch_confirm"
const val GYM_DELETE_CONFIRM_TAG = "gym_delete_confirm"
const val GYM_PROGRAM_PAGER_TAG = "gym_program_pager"
fun gymProgramCardTag(id: String) = "gym_program_card_$id"
fun gymExpandTag(id: String) = "gym_expand_$id"
fun gymStartTag(id: String) = "gym_start_$id"

/** Незавершённая тренировка на главной. [startedAtMs] — для «идёт 34 мин». */
data class ActiveGym(val programId: String, val name: String, val sets: Int, val startedAt: String, val startedAtMs: Long = 0L)

/** «идёт 34 мин» — сколько идёт тренировка к [nowMs]. */
internal fun elapsedText(a: ActiveGym, nowMs: Long): String =
    "идёт ${GymRules.formatDuration(((nowMs - a.startedAtMs) / 1000).toInt())}"

/** Порядок карусели программ: тренировка дня первой, остальные — в порядке программ. */
internal fun pagerOrder(programs: List<GymProgram>, todayId: String?): List<GymProgram> =
    programs.filter { it.id == todayId } + programs.filter { it.id != todayId }

/** Пустая ли программа: ни одного упражнения — начинать нечего. */
internal fun GymProgram.isEmpty(): Boolean = items.isEmpty()

/** «4×12×20», «2×60 с», «3×15» — строка упражнения в раскрытой карточке. */
internal fun compactPlan(item: PlanItem): String = GymRules.planText(item).replace(" × ", "×").replace(" кг", "")

/**
 * Вкладка «Зал» на главной: идущая тренировка (с тикающим временем), одна карусель программ (тренировка
 * дня первой, с отметкой «сегодня · пт»). Карточка — вся информация: состав раскрывается внутри,
 * «Начать» — в карточке, нажатие на карточку тоже начинает. Степпера здесь нет: это отдельная вкладка.
 */
@Composable
fun GymHomeContent(
    programs: List<GymProgram>,
    todayId: String?,
    weekdayName: String,
    /** Дней с последней сохранённой тренировки по программе (null — ещё не было), подпись карточек. */
    since: (String) -> String,
    catalog: Map<String, CatalogExercise>,
    /** Незавершённая тренировка (null — нет). */
    active: ActiveGym?,
    onStart: (String) -> Unit,
    onContinue: () -> Unit,
    onFinishActive: () -> Unit = {},
    onDeleteActive: () -> Unit = {},
    /** Завершить текущую и начать программу [String]. */
    onSwitch: (String) -> Unit = {},
    modifier: Modifier = Modifier,
    /** Текущее время (тикает у вызывающего) — для «идёт 34 мин». */
    nowMs: Long = System.currentTimeMillis(),
    /** Пустая программа: открыть её в редакторе, чтобы добавить упражнения. */
    onEditProgram: (String) -> Unit = {},
) {
    var askSwitchTo by rememberSaveable { mutableStateOf<String?>(null) }
    var askDelete by rememberSaveable { mutableStateOf(false) }
    val order = pagerOrder(programs, todayId)
    val pager = rememberPagerState { order.size }
    fun start(id: String) {
        when {
            active == null -> onStart(id)
            id == active.programId -> onContinue()
            else -> askSwitchTo = id
        }
    }
    Column(modifier) {
        if (active != null) {
            Column(
                Modifier
                    .padding(start = 20.dp, end = 20.dp, top = 16.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(AppColors.Surface)
                    .border(1.5.dp, GymColors.Indigo, RoundedCornerShape(18.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Идёт тренировка", Modifier.weight(1f), fontSize = 12.sp, color = AppColors.Muted, fontWeight = FontWeight.SemiBold)
                    Text(
                        elapsedText(active, nowMs), Modifier.testTag(GYM_ACTIVE_ELAPSED_TAG),
                        fontSize = 13.sp, color = GymColors.Indigo, fontWeight = FontWeight.ExtraBold,
                    )
                }
                Text(active.name, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                Text("${active.sets} ${setsWord(active.sets)} · начата ${active.startedAt}", fontSize = 13.sp, color = AppColors.Muted)
                PrimaryButton("Продолжить", onClick = onContinue, modifier = Modifier.fillMaxWidth().testTag(GYM_ACTIVE_CONTINUE_TAG), color = GymColors.IndigoDark)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton("Завершить", onClick = onFinishActive, modifier = Modifier.weight(1f).testTag(GYM_ACTIVE_FINISH_TAG))
                    GhostButton(
                        "Удалить", onClick = { askDelete = true },
                        modifier = Modifier.weight(1f).testTag(GYM_ACTIVE_DELETE_TAG),
                        contentColor = AppColors.Worse,
                    )
                }
            }
        }
        if (order.isEmpty()) {
            Text("Программы загружаются…", Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp), color = AppColors.Muted)
        } else {
            HorizontalPager(
                state = pager,
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp).testTag(GYM_PROGRAM_PAGER_TAG),
                contentPadding = PaddingValues(start = 20.dp, end = 44.dp),
                pageSpacing = 12.dp,
                verticalAlignment = Alignment.Top,
                key = { order[it].id },
            ) { page ->
                val p = order[page]
                ProgramCard(
                    p, isToday = p.id == todayId, todayChip = "сегодня · ${GymFormat.weekdayShort(weekdayName)}",
                    since = since(p.id), catalog = catalog,
                    continues = active?.programId == p.id,
                    shown = page == pager.currentPage,
                    onStart = { start(p.id) },
                    onEdit = { onEditProgram(p.id) },
                )
            }
            if (order.size > 1) {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.Center) {
                    repeat(order.size) { i ->
                        val on = i == pager.currentPage
                        Box(
                            Modifier.padding(horizontal = 3.dp).height(6.dp).width(if (on) 18.dp else 6.dp)
                                .clip(RoundedCornerShape(3.dp))
                                .background(if (on) AppColors.Accent else AppColors.Muted.copy(alpha = 0.4f)),
                        )
                    }
                }
            }
        }
    }

    val switchTo = askSwitchTo
    if (switchTo != null && active != null) {
        AlertDialog(
            onDismissRequest = { askSwitchTo = null },
            title = { Text("Завершить текущую и начать новую?") },
            text = { Text("«${active.name}» завершится по обычному правилу: от половины подходов — сохранится, меньше — удалится.") },
            confirmButton = {
                TextButton(onClick = { askSwitchTo = null; onSwitch(switchTo) }, modifier = Modifier.testTag(GYM_SWITCH_CONFIRM_TAG)) { Text("Да, начать новую") }
            },
            dismissButton = { TextButton(onClick = { askSwitchTo = null }) { Text("Отмена") } },
        )
    }
    if (askDelete && active != null) {
        AlertDialog(
            onDismissRequest = { askDelete = false },
            title = { Text("Удалить тренировку?") },
            text = { Text("«${active.name}» и все её записанные подходы пропадут.") },
            confirmButton = {
                TextButton(onClick = { askDelete = false; onDeleteActive() }, modifier = Modifier.testTag(GYM_DELETE_CONFIRM_TAG)) {
                    Text("Удалить", color = AppColors.Worse)
                }
            },
            dismissButton = { TextButton(onClick = { askDelete = false }) { Text("Отмена") } },
        )
    }
}

/**
 * Идущая тренировка зала на вкладке «Бег»: название, сколько идёт (тикает) и «Продолжить».
 */
@Composable
fun ActiveGymBanner(active: ActiveGym, nowMs: Long, onContinue: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(AppColors.Surface)
            .border(1.5.dp, GymColors.Indigo, RoundedCornerShape(18.dp))
            .clickable(role = Role.Button, onClickLabel = "Продолжить", onClick = onContinue)
            .testTag(GYM_ACTIVE_BANNER_TAG)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text("Зал: ${active.name}", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(elapsedText(active, nowMs), fontSize = 13.sp, color = GymColors.Indigo, fontWeight = FontWeight.Bold)
        }
        Text("Продолжить ›", fontSize = 13.sp, color = GymColors.Indigo, fontWeight = FontWeight.ExtraBold)
    }
}

const val GYM_ACTIVE_BANNER_TAG = "gym_active_banner"

/** «1 подход», «3 подхода», «5 подходов». */
internal fun setsWord(n: Int): String {
    val m100 = n % 100
    val m10 = n % 10
    return when {
        m100 in 11..14 -> "подходов"
        m10 == 1 -> "подход"
        m10 in 2..4 -> "подхода"
        else -> "подходов"
    }
}

/**
 * Карточка программы: «сегодня · пт», название, «N упражнений · ~время», «Все упражнения ▾» —
 * полный состав внутри карточки (подходы × повторы × вес), белая «Начать». Нажатие на карточку тоже начинает. На фоне — силуэт группы мышц.
 */
@Composable
private fun ProgramCard(
    p: GymProgram,
    isToday: Boolean,
    todayChip: String,
    since: String,
    catalog: Map<String, CatalogExercise>,
    /** По этой программе идёт тренировка: «Продолжить» вместо «Начать». */
    continues: Boolean,
    /** Видимая карточка карусели — у её кнопки общий тег [GYM_START_TAG]. */
    shown: Boolean,
    onStart: () -> Unit,
    onEdit: () -> Unit,
) {
    var expanded by rememberSaveable(p.id) { mutableStateOf(false) }
    val minutes = GymRules.estimateMinutes(p.items, p.abs, p.stretch) { catalog[it] }
    val white = Color.White
    val empty = p.isEmpty()
    val gradient = GymColors.programGradient(p.id)
    val action = if (empty) onEdit else onStart
    val actionLabel = when {
        empty -> "Добавить упражнения"
        continues -> "Продолжить"
        else -> "Начать"
    }
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(cssGradient(135f, gradient))
            .clickable(role = Role.Button, onClickLabel = actionLabel, onClick = action)
            .then(if (isToday) Modifier.testTag(GYM_TODAY_CARD_TAG) else Modifier),
    ) {
        // Силуэт целевой группы — справа сверху, между верхом карточки и «Начать» (никогда не под кнопкой),
        // ≈ 60% высоты карточки, позади текста. Раскладка своя: место под силуэт считается от кнопки.
        androidx.compose.ui.layout.Layout(
            content = {
                // Несколько групп мышц — силуэты первых двух рядом (больше в отведённую ширину не помещается).
                Row(Modifier.fillMaxHeight(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TargetGroup.allOf(p).take(SILHOUETTES_MAX).forEach { g ->
                        MuscleSilhouette(
                            g, GymColors.programTint(p.id),
                            Modifier.fillMaxHeight().weight(1f, fill = false),
                            maxHeight = Dp.Infinity, maxWidth = Dp.Infinity,
                        )
                    }
                }
                Column(
                    Modifier.fillMaxWidth().animateContentSize(),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(Modifier.testTag(gymProgramCardTag(p.id)), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (isToday) Chip(todayChip)
                        Text(since, color = white.copy(alpha = 0.8f), fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    }
                    Text(p.name, Modifier.padding(top = 6.dp), fontSize = 23.sp, fontWeight = FontWeight.Black, color = white, lineHeight = 27.sp)
                    Text(
                        if (empty) {
                            "пока без упражнений"
                        } else {
                            "${p.items.size} ${GymRules.exercisesWord(p.items.size)} · ${GymRules.estimateText(minutes)}"
                        },
                        fontWeight = FontWeight.Bold,
                        color = white.copy(alpha = 0.9f),
                        fontSize = 13.sp,
                    )
                    if (!empty) {
                        Text(
                            if (expanded) "Свернуть ▴" else "Все упражнения ▾",
                            Modifier
                                .padding(top = 8.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(role = Role.Button) { expanded = !expanded }
                                .testTag(gymExpandTag(p.id))
                                .padding(vertical = 4.dp, horizontal = 2.dp),
                            color = white,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.ExtraBold,
                        )
                    }
                    if (expanded && !empty) {
                        Column(Modifier.padding(top = 4.dp)) {
                            p.items.forEach { ListLine("${catalog[it.exerciseId]?.name ?: it.exerciseId} · ${compactPlan(it)}") }
                        }
                    }
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(white)
                        .clickable(role = Role.Button, onClick = action)
                        .testTag(if (shown) GYM_START_TAG else gymStartTag(p.id)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(actionLabel, color = gradient.last(), fontSize = 16.sp, fontWeight = FontWeight.Black)
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { m, c ->
            val pad = CARD_PAD.roundToPx()
            val gap = BUTTON_GAP.roundToPx()
            val w = c.maxWidth
            val inner = androidx.compose.ui.unit.Constraints(maxWidth = (w - 2 * pad).coerceAtLeast(0))
            val upperP = m[1].measure(inner)
            val buttonP = m[2].measure(inner)
            val buttonTop = pad + upperP.height + gap
            val h = maxOf(buttonTop + buttonP.height + pad, c.minHeight)
            val top = SILHOUETTE_TOP_INSET.roundToPx()
            val bottom = buttonTop - SILHOUETTE_BUTTON_GAP.roundToPx()
            val sh = minOf((h * SILHOUETTE_SHARE).toInt(), bottom - top).coerceAtLeast(0)
            val silP = m[0].measure(
                androidx.compose.ui.unit.Constraints(maxWidth = (w * SILHOUETTE_MAX_WIDTH).toInt(), minHeight = sh, maxHeight = sh),
            )
            layout(w, h) {
                // По вертикали — по центру свободного места над кнопкой.
                silP.placeRelative(w - silP.width - SILHOUETTE_END.roundToPx(), top + (bottom - top - sh) / 2)
                upperP.placeRelative(pad, pad)
                buttonP.placeRelative(pad, buttonTop)
            }
        }
    }
}

private val CARD_PAD = 16.dp
private val BUTTON_GAP = 12.dp

/** Силуэт: доля высоты карточки, отступы от верха / от кнопки / справа, предел ширины (доля карточки). */
internal const val SILHOUETTE_SHARE = 0.6f
internal const val SILHOUETTES_MAX = 2
private val SILHOUETTE_TOP_INSET = 10.dp
private val SILHOUETTE_BUTTON_GAP = 6.dp
private val SILHOUETTE_END = 12.dp
private const val SILHOUETTE_MAX_WIDTH = 0.45f

@Composable
private fun ListLine(text: String) {
    Column {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.13f)))
        Text(
            text,
            Modifier.padding(vertical = 3.dp),
            color = Color.White.copy(alpha = 0.95f),
            fontSize = 12.5.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 16.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun Chip(text: String) {
    Text(
        text,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.17f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        color = Color.White,
        fontSize = 11.sp,
        fontWeight = FontWeight.ExtraBold,
    )
}
