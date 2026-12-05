package com.olesya.intervalrun.ui.gym

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.olesya.intervalrun.ui.theme.cssGradient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.zIndex
import com.olesya.intervalrun.domain.gym.PlanSection
import com.olesya.intervalrun.domain.gym.GymPages
import com.olesya.intervalrun.domain.plan.moveAmongMovable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.olesya.intervalrun.data.GymSession
import com.olesya.intervalrun.domain.gym.CatalogExercise
import com.olesya.intervalrun.domain.gym.GymRules
import com.olesya.intervalrun.domain.gym.GymSet
import com.olesya.intervalrun.domain.gym.MuscleGroup
import com.olesya.intervalrun.domain.gym.PlanItem
import com.olesya.intervalrun.gym.GymTimer
import com.olesya.intervalrun.ui.run.HoldToFinishButton
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.GhostButton
import com.olesya.intervalrun.ui.theme.GymColors
import com.olesya.intervalrun.ui.theme.GymIcons
import com.olesya.intervalrun.ui.theme.ProgressRing
import com.olesya.intervalrun.ui.theme.TopBar

const val GYM_FINISH_TAG = "gym_finish"
const val GYM_LIST_TAG = "gym_list"
fun gymItemTag(index: Int) = "gym_item_$index"
fun gymItemInfoTag(index: Int) = "gym_item_info_$index"

/** Экран тренировки зала: кольцо выполнения, время, список упражнений, растяжка, «Завершить» удержанием. */
@Composable
fun GymWorkoutScreen(
    session: GymSession,
    sets: List<GymSet>,
    catalog: Map<String, CatalogExercise>,
    nowMs: Long,
    rest: GymTimer.State?,
    onBack: () -> Unit,
    onOpen: (Int) -> Unit,
    onFinish: () -> Unit,
    onRestAdd: (Int) -> Unit,
    onRestSkip: () -> Unit,
    /** Упражнение перетащено с места from на to (только эта тренировка); null — без перетаскивания. */
    onMove: ((PlanSection, Int, Int) -> Unit)? = null,
    /** «Заменить упражнение» (индекс в плане тренировки); null — без значка. */
    onSwap: ((Int) -> Unit)? = null,
    /** Тап по картинке строки — экран техники (id каталога); null — картинка не открывается. */
    onInfo: ((String) -> Unit)? = null,
    /** Снять фото (прикрепляется к этой тренировке); null — кнопки нет. */
    onPhoto: (() -> Unit)? = null,
    /** Сообщение снизу (ошибка камеры); null — без него. */
    snackbar: androidx.compose.material3.SnackbarHostState? = null,
    /** Паузы этой тренировки (null — не было): на паузе время не идёт, вместо кнопки — полоска паузы. */
    pauses: com.olesya.intervalrun.gym.GymPauses? = null,
    /** «Пауза»; null — кнопки нет. */
    onPause: (() -> Unit)? = null,
    onResume: () -> Unit = {},
    /** «Степпер» на полоске паузы — экран блока степпера; null — кнопки нет (степпер выключен). */
    onStepper: (() -> Unit)? = null,
) {
    val plan = session.plan
    val completion = GymRules.completion(plan, sets)
    val lastTouched = sets.maxByOrNull { it.atMs }?.exerciseId
    Surface(Modifier.fillMaxSize(), color = AppColors.Bg) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxWidth()) {
                TopBar(plan.programName, onBack = onBack)
                ProgressRing(
                    completion.toFloat(), "${GymRules.percent(completion)}%",
                    Modifier.align(Alignment.TopEnd).padding(top = 16.dp, end = 16.dp),
                    color = GymColors.programAccent(plan.programId),
                )
            }
            Text(
                gymElapsedText(session.startedAtMs, nowMs, pauses),
                Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
                color = AppColors.Muted,
                fontSize = 13.sp,
            )
            com.olesya.intervalrun.ui.hr.HrLiveChip(Modifier.align(Alignment.CenterHorizontally).padding(top = 4.dp))
            if (pauses?.paused == true) {
                PauseBar(pauses.currentMs(nowMs), onResume, onStepper, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            } else if (onPause != null) {
                Text(
                    "Пауза",
                    Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp)
                        .clip(RoundedCornerShape(12.dp)).background(AppColors.Surface2)
                        .clickable(role = Role.Button, onClick = onPause).testTag(GYM_PAUSE_TAG)
                        .padding(horizontal = 18.dp, vertical = 8.dp),
                    fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = AppColors.Text,
                )
            }
            if (rest != null) RestBar(rest, nowMs, onRestAdd, onRestSkip, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            val listState = rememberLazyListState()
            val reorder = remember(listState) { GymReorderState(listState) }
            // Локальный порядок частей: меняется во время перетаскивания, сбрасывается, когда приходит план из базы.
            val mainOrder = remember(plan.items) { mutableStateListOf(*plan.items.toTypedArray()) }
            if (onMove != null) {
                Text(
                    "Зажми упражнение, чтобы переставить",
                    Modifier.fillMaxWidth().padding(top = 2.dp),
                    textAlign = TextAlign.Center,
                    color = AppColors.Muted,
                    fontSize = 12.sp,
                )
            }
            LazyColumn(
                Modifier.fillMaxWidth().weight(1f).testTag(GYM_LIST_TAG),
                state = listState,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                fun section(sec: PlanSection, order: SnapshotStateList<PlanItem>, persisted: List<PlanItem>, offset: Int) {
                    val keys = planRowKeys(sec, order)
                    itemsIndexed(order, key = { i, _ -> keys[i] }) { i, item ->
                        val key = keys[i]
                        Box(
                            (if (reorder.draggingKey == key) Modifier.zIndex(1f) else Modifier.animateItem()).dragToReorder(
                                reorder, key, enabled = onMove != null,
                                canSwapWith = { (it as? String)?.startsWith(sec.name + ":") == true },
                                onSwap = { target ->
                                    val now = planRowKeys(sec, order)
                                    val from = now.indexOf(key)
                                    val to = now.indexOf(target)
                                    if (from >= 0 && to >= 0) {
                                        val moved = moveAmongMovable(order.toList(), from, to) { true }
                                        moved.forEachIndexed { j, e -> if (order[j] != e) order[j] = e }
                                    }
                                },
                                onEnd = {
                                    val from = planRowKeys(sec, persisted).indexOf(key)
                                    val to = planRowKeys(sec, order).indexOf(key)
                                    if (from >= 0 && to >= 0 && from != to) onMove?.invoke(sec, from, to)
                                },
                                onCancel = { order.clear(); order.addAll(persisted) },
                            ),
                        ) {
                            ExerciseRow(
                                offset + i, item, catalog[item.exerciseId], sets, current = item.exerciseId == lastTouched,
                                onOpen = { if (!reorder.clickSuppressed()) onOpen(it) },
                                modifier = Modifier.liftWhenDragged(reorder, key),
                                onSwap = onSwap,
                                onInfo = onInfo,
                            )
                        }
                    }
                }
                // Разминка — первая строка (и первая страница свайпа); в процент не входит.
                item(key = "warmup") { WarmupRow(session.warmupDone) { onOpen(GymPages.WARMUP_INDEX) } }
                section(PlanSection.MAIN, mainOrder, plan.items, 0)
                // Заминка — последняя строка (и последняя страница свайпа); в процент не входит.
                item(key = "cooldown") { CooldownRow(session.stretchDone) { onOpen(GymPages.COOLDOWN_INDEX) } }
            }
            if (snackbar != null) androidx.compose.material3.SnackbarHost(snackbar, Modifier.padding(horizontal = 16.dp))
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp, top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (onPhoto != null) com.olesya.intervalrun.photo.CameraButton(onPhoto)
                HoldToFinishButton(
                    onFinish,
                    Modifier.weight(1f),
                    ringColor = GymColors.Indigo,
                    tag = GYM_FINISH_TAG,
                )
            }
        }
    }
}

@Composable
private fun ExerciseRow(
    index: Int,
    item: PlanItem,
    ex: CatalogExercise?,
    sets: List<GymSet>,
    current: Boolean,
    onOpen: (Int) -> Unit,
    modifier: Modifier = Modifier,
    onSwap: ((Int) -> Unit)? = null,
    onInfo: ((String) -> Unit)? = null,
) {
    val progress = GymRules.itemProgress(item, sets)
    // Все подходы записаны — строка гаснет (процент по долям может быть и меньше 100).
    val done = GymRules.itemLogged(item, sets)
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier
            .fillMaxWidth()
            .alpha(if (done) 0.6f else 1f)
            .clip(shape)
            .background(AppColors.Surface)
            .then(if (current && !done) Modifier.border(1.5.dp, AppColors.Accent, shape) else Modifier)
            .clickable(role = Role.Button, onClickLabel = "Открыть упражнение") { onOpen(index) }
            .testTag(gymItemTag(index))
            .padding(start = 8.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ExerciseThumb(
            ex?.imageId, ex?.muscle ?: MuscleGroup.CORE,
            Modifier.size(52.dp).then(
                if (onInfo != null) {
                    Modifier.clip(RoundedCornerShape(14.dp))
                        .clickable(role = Role.Button, onClickLabel = "Техника выполнения") { onInfo(item.exerciseId) }
                        .testTag(gymItemInfoTag(index))
                } else {
                    Modifier
                },
            ),
        )
        Column(Modifier.weight(1f)) {
            Text(ex?.name ?: item.exerciseId, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 17.sp)
            Text(GymRules.planText(item), fontSize = 12.sp, color = AppColors.Muted)
        }
        if (onSwap != null) SwapButton({ onSwap(index) }, Modifier.testTag(gymSwapRowTag(index)))
        Text(
            progress,
            fontSize = 13.sp,
            fontWeight = FontWeight.ExtraBold,
            color = when {
                done -> AppColors.Better
                progress == "—" -> AppColors.Muted
                else -> GymColors.Indigo
            },
        )
    }
}

/** Строка разминки: 5 минут, «сделана» после «Сделала» на её странице. */
@Composable
private fun WarmupRow(done: Boolean, onOpen: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .alpha(if (done) 0.6f else 1f)
            .clip(RoundedCornerShape(18.dp))
            .background(AppColors.Surface)
            .clickable(role = Role.Button, onClickLabel = "Открыть разминку", onClick = onOpen)
            .testTag(GYM_WARMUP_ROW_TAG)
            .padding(start = 8.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        MuscleBadge(MuscleGroup.CORE, Modifier.size(52.dp))
        Column(Modifier.weight(1f)) {
            Text("Разминка", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
            Text("5 мин · суставы + лёгкое кардио", fontSize = 12.sp, color = AppColors.Muted)
        }
        Text(
            if (done) "сделана" else "—",
            fontSize = 13.sp, fontWeight = FontWeight.ExtraBold,
            color = if (done) AppColors.Better else AppColors.Muted,
        )
    }
}

/** Строка заминки: ~5 минут растяжки, «сделана» после «Сделала» на её странице. */
@Composable
private fun CooldownRow(done: Boolean, onOpen: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .alpha(if (done) 0.6f else 1f)
            .clip(RoundedCornerShape(18.dp))
            .background(AppColors.Surface)
            .clickable(role = Role.Button, onClickLabel = "Открыть заминку", onClick = onOpen)
            .testTag(GYM_COOLDOWN_ROW_TAG)
            .padding(start = 8.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        MuscleBadge(MuscleGroup.CORE, Modifier.size(52.dp))
        Column(Modifier.weight(1f)) {
            Text("Заминка", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
            Text("5 мин · растяжка", fontSize = 12.sp, color = AppColors.Muted)
        }
        Text(
            if (done) "сделана" else "—",
            fontSize = 13.sp, fontWeight = FontWeight.ExtraBold,
            color = if (done) AppColors.Better else AppColors.Muted,
        )
    }
}

/** Квадрат с иконкой группы мышц — заглушка картинки упражнения. */
@Composable
fun MuscleBadge(group: MuscleGroup, modifier: Modifier = Modifier, iconSize: androidx.compose.ui.unit.Dp = 30.dp, corner: androidx.compose.ui.unit.Dp = 14.dp) {
    Box(modifier.clip(RoundedCornerShape(corner)).background(AppColors.Surface2), contentAlignment = Alignment.Center) {
        Icon(GymIcons.of(group), contentDescription = null, tint = AppColors.Muted, modifier = Modifier.size(iconSize))
    }
}

const val GYM_PAUSE_TAG = "gym_pause"
const val GYM_PAUSE_BAR_TAG = "gym_pause_bar"
const val GYM_PAUSE_RESUME_TAG = "gym_pause_resume"
const val GYM_PAUSE_STEPPER_TAG = "gym_pause_stepper"

/** «идёт 34 мин» без времени пауз; на паузе — «пауза · тренировка 34 мин». */
internal fun gymElapsedText(startedAtMs: Long, nowMs: Long, pauses: com.olesya.intervalrun.gym.GymPauses?): String {
    val sec = ((nowMs - startedAtMs - (pauses?.beforeMs(nowMs) ?: 0L)).coerceAtLeast(0L) / 1000).toInt()
    return if (pauses?.paused == true) "пауза · тренировка ${GymRules.formatDuration(sec)}" else "идёт ${GymRules.formatDuration(sec)}"
}

/** Полоска паузы: сколько она идёт, «Степпер» (сделать блок посреди тренировки) и «Продолжить». */
@Composable
fun PauseBar(pausedMs: Long, onResume: () -> Unit, onStepper: (() -> Unit)?, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(GymColors.IndigoDark.copy(alpha = 0.35f))
            .testTag(GYM_PAUSE_BAR_TAG)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text("Пауза", fontSize = 12.sp, color = Color.White.copy(alpha = 0.8f))
            Text(GymFormat.clock((pausedMs / 1000).toInt()), fontSize = 20.sp, fontWeight = FontWeight.Black, color = Color.White)
        }
        if (onStepper != null) GhostButton("Степпер", onClick = onStepper, modifier = Modifier.testTag(GYM_PAUSE_STEPPER_TAG))
        GhostButton("Продолжить", onClick = onResume, modifier = Modifier.testTag(GYM_PAUSE_RESUME_TAG))
    }
}

/** Полоска идущего отдыха: остаток и кнопки −15 / +15 / «Пропустить». */
@Composable
fun RestBar(
    rest: GymTimer.State,
    nowMs: Long,
    onAdd: (Int) -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val left = (((rest.endAtMs - nowMs) + 999) / 1000).toInt().coerceAtLeast(0)
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(GymColors.IndigoDark.copy(alpha = 0.35f))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text("Отдых", fontSize = 12.sp, color = Color.White.copy(alpha = 0.8f))
            Text(GymFormat.clock(left), fontSize = 20.sp, fontWeight = FontWeight.Black, color = Color.White)
        }
        RestButtons(onAdd, onSkip)
    }
}

const val REST_MINUS_TAG = "rest_minus"
const val REST_PLUS_TAG = "rest_plus"
const val REST_SKIP_TAG = "rest_skip"

@Composable
fun RestButtons(onAdd: (Int) -> Unit, onSkip: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        GhostButton("−15", onClick = { onAdd(-15) }, modifier = Modifier.testTag(REST_MINUS_TAG))
        GhostButton("+15", onClick = { onAdd(15) }, modifier = Modifier.testTag(REST_PLUS_TAG))
        GhostButton("Пропустить", onClick = onSkip, modifier = Modifier.testTag(REST_SKIP_TAG))
    }
}
