package com.olesya.intervalrun.ui.gym

import android.os.SystemClock
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.olesya.intervalrun.domain.gym.PlanItem
import com.olesya.intervalrun.domain.gym.PlanSection

/**
 * Перетаскивание строк в LazyColumn (как в плане бега): зажала — карточка едет за пальцем, середина
 * заходит на соседнюю строку — они меняются местами. Ключи строк — любые; заголовки списка не мешают.
 */
class GymReorderState(private val list: LazyListState) {
    var draggingKey by mutableStateOf<Any?>(null)
        private set

    private var fingerY by mutableFloatStateOf(0f)
    private var grabY = 0f
    private var lastFingerY = 0f

    /** Индекс поднятой строки после обмена: пока раскладка его не догнала, новый обмен не делаем. */
    private var expectedIndex: Int? = null
    private var endedAtMs = Long.MIN_VALUE / 2

    private fun info(key: Any) = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }

    fun start(key: Any, localY: Float) {
        draggingKey = key
        grabY = localY
        fingerY = (info(key)?.offset ?: 0) + localY
        lastFingerY = fingerY
        expectedIndex = null
    }

    fun offset(key: Any): Float = if (draggingKey != key) 0f else info(key)?.let { fingerY - grabY - it.offset } ?: 0f

    /** Палец на [localY] внутри строки; возвращает строку, с которой пора поменяться (или null). */
    fun dragTo(localY: Float, canSwapWith: (Any) -> Boolean): LazyListItemInfo? {
        val key = draggingKey ?: return null
        val cur = info(key) ?: return null
        fingerY = cur.offset + localY
        val dy = fingerY - lastFingerY
        lastFingerY = fingerY
        expectedIndex?.let { if (cur.index != it) return null }
        expectedIndex = null
        val layout = list.layoutInfo
        val top = fingerY - grabY
        val bottom = top + cur.size
        val edge = 48f
        when {
            bottom > layout.viewportEndOffset - edge && dy > 0 -> list.dispatchRawDelta(dy)
            top < layout.viewportStartOffset + edge && dy < 0 -> list.dispatchRawDelta(dy)
        }
        val middle = (top + cur.size / 2f).toInt()
        val target = layout.visibleItemsInfo.firstOrNull {
            it.key != key && middle in it.offset..(it.offset + it.size) && canSwapWith(it.key)
        } ?: return null
        expectedIndex = target.index
        return target
    }

    fun stop() {
        draggingKey = null
        expectedIndex = null
        endedAtMs = SystemClock.uptimeMillis()
    }

    /** Тап сразу после зажатия (то же касание) — не тап. */
    fun clickSuppressed(): Boolean = draggingKey != null || SystemClock.uptimeMillis() - endedAtMs < 400L
}

/** Ключ строки плана в LazyColumn: часть + упражнение + какое по счёту (одно упражнение может стоять дважды). */
fun planRowKeys(section: PlanSection, items: List<PlanItem>): List<String> {
    val seen = HashMap<String, Int>()
    return items.map { p ->
        val n = seen.merge(p.exerciseId, 1, Int::plus)!!
        "${section.name}:${p.exerciseId}#$n"
    }
}

/**
 * Жест перетаскивания строки [key]. [canSwapWith] — с какими строками можно меняться; [onSwap] — поменять
 * местами в локальном порядке; [onEnd] — отпустила (записать порядок); [onCancel] — вернуть как было.
 */
@Composable
fun Modifier.dragToReorder(
    state: GymReorderState,
    key: Any,
    enabled: Boolean,
    canSwapWith: (Any) -> Boolean,
    onSwap: (targetKey: Any) -> Unit,
    onEnd: () -> Unit,
    onCancel: () -> Unit,
): Modifier {
    if (!enabled) return this
    val haptic = LocalHapticFeedback.current
    val swap by rememberUpdatedState(onSwap)
    val end by rememberUpdatedState(onEnd)
    val cancel by rememberUpdatedState(onCancel)
    val can by rememberUpdatedState(canSwapWith)
    return this.pointerInput(key) {
        detectDragGesturesAfterLongPress(
            onDragStart = { down ->
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                state.start(key, down.y)
            },
            onDrag = { change, _ ->
                change.consume()
                state.dragTo(change.position.y, can)?.let { swap(it.key) }
            },
            onDragEnd = {
                state.stop()
                end()
            },
            onDragCancel = {
                state.stop()
                cancel()
            },
        )
    }
}

/** Поднятая карточка: едет за пальцем, чуть крупнее и с тенью. */
fun Modifier.liftWhenDragged(state: GymReorderState, key: Any): Modifier =
    if (state.draggingKey != key) {
        this
    } else {
        this.graphicsLayer {
            translationY = state.offset(key)
            scaleX = 1.03f
            scaleY = 1.03f
            shadowElevation = 12.dp.toPx()
            shape = RoundedCornerShape(18.dp)
            clip = false
        }
    }
