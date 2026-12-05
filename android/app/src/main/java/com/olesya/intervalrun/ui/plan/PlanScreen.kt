package com.olesya.intervalrun.ui.plan

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import android.os.SystemClock
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import com.olesya.intervalrun.domain.plan.moveAmongMovable
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.olesya.intervalrun.domain.model.WorkoutType
import com.olesya.intervalrun.domain.model.typeTitle
import com.olesya.intervalrun.domain.model.estimatedMinutes
import com.olesya.intervalrun.domain.model.shortLabel
import com.olesya.intervalrun.domain.plan.QueueItem
import com.olesya.intervalrun.ui.history.HistoryDates
import com.olesya.intervalrun.ui.home.color
import com.olesya.intervalrun.ui.home.title
import com.olesya.intervalrun.ui.home.gradient
import com.olesya.intervalrun.ui.home.label
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.PrimaryButton
import com.olesya.intervalrun.ui.theme.TopBar
import com.olesya.intervalrun.ui.theme.cssGradient
import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import java.time.ZoneId

const val PLAN_LIST_TAG = "plan_list"
const val PLAN_ADD_TAG = "plan_add"
const val PLAN_BACK_TAG = "plan_back"
fun planItemTag(id: Long) = "plan_item_$id"
fun planEditTag(id: Long) = "plan_edit_$id"
fun planPickTag(type: WorkoutType) = "plan_pick_${type.name}"

/** Типы, которые можно добавить в план вручную. */
val ADDABLE_TYPES = listOf(WorkoutType.INTERVAL, WorkoutType.EASY, WorkoutType.LIGHT)

/**
 * Очередь тренировок. [doneStartedAtMs] — время старта выполненной тренировки по её id (для даты у галочки).
 */
@Composable
fun PlanScreen(
    items: List<QueueItem>,
    doneStartedAtMs: Map<Long, Long>,
    onBack: () -> Unit,
    onOpenPending: (Long) -> Unit,
    onOpenDone: (Long) -> Unit,
    onAdd: (WorkoutType) -> Unit,
    zone: ZoneId = ZoneId.systemDefault(),
    /** Элемент, на котором сейчас идёт тренировка: он не открывается на редактирование и не переставляется. */
    activeItemId: Long? = null,
    /** Невыполненный элемент перетащен на [toIndex] среди переставляемых (невыполненных, кроме идущего). */
    onMove: (itemId: Long, toIndex: Int) -> Unit = { _, _ -> },
) {
    var picking by remember { mutableStateOf(false) }
    // Локальный порядок: меняется во время перетаскивания, сбрасывается, когда приходит очередь из базы.
    val order = remember(items) { mutableStateListOf(*items.toTypedArray()) }
    val listState = rememberLazyListState()
    val drag = remember(listState) { PlanDragState(listState) }
    val haptic = LocalHapticFeedback.current
    // Жесты живут дольше одной композиции — читают свежие значения через State.
    val currentOrder by rememberUpdatedState(order)
    val currentItems by rememberUpdatedState(items)
    val currentActive by rememberUpdatedState(activeItemId)
    val currentOnMove by rememberUpdatedState(onMove)
    fun movable(item: QueueItem) = item.doneWorkoutId == null && item.id != currentActive
    val firstPending = order.firstOrNull { it.doneWorkoutId == null }?.id

    Surface(Modifier.fillMaxSize(), color = AppColors.Bg) {
      Column(Modifier.fillMaxSize()) {
        TopBar("План", onBack = onBack, backTag = PLAN_BACK_TAG)
        Column(Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "Зажми тренировку, чтобы переставить",
                modifier = Modifier.fillMaxWidth(),
                fontSize = 13.sp,
                color = AppColors.Muted,
                textAlign = TextAlign.Center,
            )
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth().testTag(PLAN_LIST_TAG),
                state = listState,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(order, key = { it.id }) { item ->
                    val doneId = item.doneWorkoutId
                    val date = doneId?.let { doneStartedAtMs[it] }?.let { HistoryDates.shortDate(HistoryDates.localDate(it, zone)) }
                    val dragging = drag.draggingId == item.id
                    // Жест висит на неподвижной обёртке, а едет только карточка внутри: координаты пальца
                    // не зависят от сдвига карточки (иначе перетаскивание «отставало» бы от пальца).
                    val reorder = if (!movable(item)) {
                        Modifier
                    } else {
                        Modifier.pointerInput(item.id) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { down ->
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    drag.start(item.id, down.y)
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    val list = currentOrder
                                    val from = list.indexOfFirst { it.id == item.id }
                                    drag.dragTo(change.position.y, from) { key -> list.firstOrNull { it.id == key }?.let(::movable) == true }
                                        ?.let { target ->
                                            val to = list.indexOfFirst { it.id == target }
                                            val toMovable = list.filter(::movable).indexOfFirst { it.id == target }
                                            if (from < 0 || to < 0 || toMovable < 0) return@let
                                            // Как в демо Compose: обмен с первым видимым не должен прокручивать список
                                            // (иначе карточка уезжает за край и перетаскивание замирает).
                                            val first = listState.firstVisibleItemIndex
                                            if (from == first || to == first) {
                                                listState.requestScrollToItem(first, listState.firstVisibleItemScrollOffset)
                                            }
                                            // Выполненные и идущий остаются на своих местах и во время перетаскивания.
                                            val moved = moveAmongMovable(list.toList(), from, toMovable, ::movable)
                                            moved.forEachIndexed { i, e -> if (list[i] != e) list[i] = e }
                                        }
                                },
                                onDragEnd = {
                                    drag.stop()
                                    val newIndex = currentOrder.filter(::movable).indexOfFirst { it.id == item.id }
                                    val oldIndex = currentItems.filter(::movable).indexOfFirst { it.id == item.id }
                                    if (newIndex >= 0 && newIndex != oldIndex) currentOnMove(item.id, newIndex)
                                },
                                onDragCancel = {
                                    drag.stop()
                                    currentOrder.clear()
                                    currentOrder.addAll(currentItems)
                                },
                            )
                        }
                    }
                    val lift = if (dragging) {
                        Modifier.graphicsLayer {
                            translationY = drag.offset()
                            scaleX = 1.03f
                            scaleY = 1.03f
                            shadowElevation = 12.dp.toPx()
                            shape = RoundedCornerShape(14.dp)
                            clip = false
                        }
                    } else {
                        Modifier
                    }
                    Box(
                        (if (dragging) Modifier.zIndex(1f) else Modifier.animateItem()).then(reorder),
                    ) {
                        PlanRow(
                            item = item,
                            doneDate = date,
                            current = item.id == firstPending,
                            running = doneId == null && item.id == activeItemId,
                            onClick = {
                                // Зажала и отпустила (с перетаскиванием или без) — это не тап, редактор не открываем.
                                if (!drag.clickSuppressed()) {
                                    if (doneId != null) onOpenDone(doneId) else onOpenPending(item.id)
                                }
                            },
                            modifier = lift,
                            // Карандаш — правка этой тренировки (то же, что тап по строке): правки 6.
                            onEdit = if (doneId == null && item.id != activeItemId) ({ onOpenPending(item.id) }) else null,
                            lifted = dragging,
                        )
                    }
                }
            }
            PrimaryButton(
                "+ Добавить тренировку",
                onClick = { picking = true },
                modifier = Modifier.fillMaxWidth().testTag(PLAN_ADD_TAG),
            )
        }
      }
    }
    if (picking) {
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text("Какая тренировка?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ADDABLE_TYPES.forEach { type ->
                        Box(
                            Modifier.fillMaxWidth().height(52.dp).clip(RoundedCornerShape(18.dp))
                                .background(cssGradient(135f, type.gradient()))
                                .clickable { picking = false; onAdd(type) }
                                .testTag(planPickTag(type))
                                .padding(horizontal = 16.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) { Text(type.title(), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { picking = false }) { Text("Отмена") } },
        )
    }
}

/**
 * Перетаскивание элемента плана (как в демо Compose «LazyColumn drag and drop»): карточка едет за пальцем,
 * а когда её середина заходит на другой переставляемый элемент, они меняются местами в списке.
 */
private class PlanDragState(private val list: LazyListState) {
    var draggingId by mutableStateOf<Long?>(null)
        private set

    /** Где палец в координатах окна списка и за какую точку карточки её взяли. */
    private var fingerY by mutableFloatStateOf(0f)
    private var grabY = 0f
    private var lastFingerY = 0f

    /** Когда закончилось последнее зажатие: отпускание после него не считается тапом. */
    private var endedAtMs = Long.MIN_VALUE / 2

    private fun info(id: Long) = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == id }

    fun start(id: Long, localY: Float) {
        draggingId = id
        grabY = localY
        fingerY = (info(id)?.offset ?: 0) + localY
        lastFingerY = fingerY
    }

    /** Смещение поднятой карточки относительно её места в раскладке (читается при отрисовке — без рывков после обмена). */
    fun offset(): Float = draggingId?.let(::info)?.let { fingerY - grabY - it.offset } ?: 0f

    /**
     * Палец на [localY] внутри обёртки элемента; возвращает ключ элемента, с которым пора поменяться (или null).
     * [listIndex] — где поднятая карточка сейчас в списке: пока раскладка не догнала прошлый обмен,
     * новый не делаем (иначе карточки поменялись бы обратно).
     */
    fun dragTo(localY: Float, listIndex: Int, canSwapWith: (Long) -> Boolean): Long? {
        val id = draggingId ?: return null
        val cur = info(id) ?: return null
        fingerY = cur.offset + localY
        val dy = fingerY - lastFingerY
        lastFingerY = fingerY
        if (cur.index != listIndex) return null
        val layout = list.layoutInfo
        val top = fingerY - grabY
        val bottom = top + cur.size
        // У края списка — подкручиваем, чтобы можно было утащить за пределы экрана.
        val edge = 48f
        when {
            bottom > layout.viewportEndOffset - edge && dy > 0 -> list.dispatchRawDelta(dy)
            top < layout.viewportStartOffset + edge && dy < 0 -> list.dispatchRawDelta(dy)
        }
        val middle = (top + cur.size / 2f).toInt()
        val target = layout.visibleItemsInfo.firstOrNull {
            it.key != id && middle in it.offset..(it.offset + it.size) && canSwapWith(it.key as Long)
        } ?: return null
        return target.key as Long
    }

    fun stop() {
        draggingId = null
        endedAtMs = SystemClock.uptimeMillis()
    }

    /** Тап сразу после зажатия (то же касание) игнорируется. */
    fun clickSuppressed(): Boolean = draggingId != null || SystemClock.uptimeMillis() - endedAtMs < CLICK_AFTER_DRAG_MS

    private companion object {
        const val CLICK_AFTER_DRAG_MS = 400L
    }
}

@Composable
private fun PlanRow(
    item: QueueItem,
    doneDate: String?,
    current: Boolean,
    running: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    lifted: Boolean = false,
    onEdit: (() -> Unit)? = null,
) {
    val done = item.doneWorkoutId != null
    val color = item.plan.type.color()
    val shape = RoundedCornerShape(18.dp)
    val base = modifier
        .fillMaxWidth()
        .testTag(planItemTag(item.id))
        .alpha(if (done) 0.45f else 1f)
        .clip(shape)
        .background(if (lifted) AppColors.Surface2 else AppColors.Surface)
    val framed = if (current) base.border(1.5.dp, color, shape) else base
    Row(
        framed.clickable(enabled = !running, onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Column(Modifier.weight(1f)) {
            Text(item.plan.typeTitle(), fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
            val extra = item.plan.exercises?.let { " · + ${it.label().lowercase()}" }.orEmpty()
            Text(
                "${item.plan.shortLabel()} · ~${item.plan.estimatedMinutes()} мин$extra",
                fontSize = 13.sp,
                color = AppColors.Muted,
            )
        }
        when {
            done -> Text("✓ ${doneDate.orEmpty()}".trim(), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = AppColors.Muted)
            running -> Text("идёт", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = color)
            item.manual -> Text("изменено", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = color)
            else -> Text("предложено", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = AppColors.Muted)
        }
        if (onEdit != null) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(AppColors.Surface2)
                    .clickable(role = Role.Button, onClickLabel = "Изменить тренировку", onClick = onEdit)
                    .semantics { contentDescription = "Изменить тренировку" }
                    .testTag(planEditTag(item.id)),
                contentAlignment = Alignment.Center,
            ) { Text("✎", fontSize = 16.sp, color = AppColors.Text) }
        }
    }
}
