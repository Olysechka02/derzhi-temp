package com.olesya.intervalrun.ui.run

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.olesya.intervalrun.domain.model.Amount
import com.olesya.intervalrun.domain.model.BlockKind
import com.olesya.intervalrun.domain.model.isSpeed
import com.olesya.intervalrun.domain.model.Segment
import com.olesya.intervalrun.domain.model.WorkoutType
import com.olesya.intervalrun.ui.theme.AppColors
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp

/** Вес отрезка на полоске: метры, время ≈ 3 м/с. */
private fun stripWeight(seg: Segment): Float = when (val a = seg.amount) {
    is Amount.Meters -> a.m.toFloat()
    is Amount.Seconds -> a.s * 3f // ≈ 3 м/с при беге
}

/** Полоска отрезков бега: длина — по метрам (время ≈ 3 м/с). */
@Composable
fun WorkoutStrip(segments: List<Segment>, currentIndex: Int, modifier: Modifier = Modifier) {
    SegmentStrip(
        weights = segments.map(::stripWeight),
        colors = segments.map { segmentColor(it.kind) },
        currentIndex = currentIndex, // Segment.index — позиция в списке
        modifier = modifier,
    )
}

/**
 * Полоска отрезков: пройденные и текущий — своим цветом (текущий с белой меткой), впереди — тем же цветом на 35%.
 * Общая для бега и степпера.
 */
@Composable
fun SegmentStrip(weights: List<Float>, colors: List<Color>, currentIndex: Int, modifier: Modifier = Modifier, height: Dp = 8.dp) {
    Row(
        modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(4.dp)),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        weights.forEachIndexed { i, w ->
            val color = if (i <= currentIndex) colors[i] else colors[i].copy(alpha = 0.35f)
            Box(
                Modifier
                    .weight(w.coerceAtLeast(1f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(2.dp))
                    .background(color)
                    .then(if (i == currentIndex) Modifier.border(1.dp, Color.White, RoundedCornerShape(2.dp)) else Modifier),
            )
        }
    }
}

const val RUN_STRIP_TAG = "run_strip"
const val RUN_TIP_TAG = "run_strip_tip"
private const val RUN_TIP_MS = 2_000L
private const val TIP_FAST_PACE = 330
private const val TIP_EASY_PACE = 450

/** Отрезок под точкой [fraction] (0..1) ширины полоски — по тем же весам, что у [WorkoutStrip]. */
internal fun runStripIndexAt(segments: List<Segment>, fraction: Float): Int {
    val weights = segments.map { stripWeight(it).coerceAtLeast(1f) }
    val total = weights.sum()
    var acc = 0f
    weights.forEachIndexed { i, w ->
        acc += w
        if (fraction * total < acc) return i
    }
    return segments.lastIndex
}

/** «400 м», «1,5 км», «2:00». */
internal fun amountLabel(a: Amount): String = when (a) {
    is Amount.Meters -> if (a.m >= 1000) {
        val km = a.m / 1000.0
        (if (km % 1.0 == 0.0) km.toInt().toString() else "%.1f".format(java.util.Locale.US, km).replace('.', ',')) + " км"
    } else {
        "${a.m} м"
    }
    is Amount.Seconds -> formatClock(a.s)
}

private fun estSeconds(kind: BlockKind, a: Amount, remMeters: Int? = null, remSeconds: Int? = null): Double = when (a) {
    is Amount.Meters -> (remMeters ?: a.m) / 1000.0 * (if (kind.isSpeed) TIP_FAST_PACE else TIP_EASY_PACE)
    is Amount.Seconds -> (remSeconds ?: a.s).toDouble()
}

/**
 * Подсказка по тапу на отрезок бега: «Ускорение · 400 м · сейчас», «Спокойно · 1:30 · через 20 с»,
 * «… · через ~3 мин», «… · пройден». [currentIndex] < 0 — тренировка не идёт (без «когда»).
 * «через» — оценка по остатку текущего отрезка и промежуточным (метры — по темпу 5:30 / 7:30 на км).
 */
internal fun runSegmentTip(
    segments: List<Segment>,
    index: Int,
    currentIndex: Int,
    remainingMeters: Int?,
    remainingSeconds: Int?,
    planType: WorkoutType?,
): String {
    val seg = segments[index]
    val base = "${segmentName(seg.kind, planType)} · ${amountLabel(seg.amount)}"
    if (currentIndex < 0 || currentIndex >= segments.size) return base
    val wh = when {
        index < currentIndex -> "пройден"
        index == currentIndex -> "сейчас"
        else -> {
            val cur = segments[currentIndex]
            var sec = estSeconds(cur.kind, cur.amount, remainingMeters, remainingSeconds)
            for (i in currentIndex + 1 until index) sec += estSeconds(segments[i].kind, segments[i].amount)
            val s = kotlin.math.round(sec).toInt()
            if (s < 60) "через $s с" else "через ~${(s + 59) / 60} мин"
        }
    }
    return "$base · $wh"
}

/** Полоска отрезков бега, которую можно трогать: тап — подсказка (сама прячется через 2 с), как у степпера. */
@Composable
fun RunTouchStrip(
    segments: List<Segment>,
    currentIndex: Int,
    remainingMeters: Int?,
    remainingSeconds: Int?,
    planType: WorkoutType?,
    modifier: Modifier = Modifier,
) {
    var tip by remember { mutableStateOf<Int?>(null) }
    var tipKey by remember { mutableIntStateOf(0) }
    LaunchedEffect(tipKey) {
        if (tip != null) {
            delay(RUN_TIP_MS)
            tip = null
        }
    }
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(26.dp), contentAlignment = Alignment.Center) {
            tip?.takeIf { it in segments.indices }?.let { i ->
                Text(
                    runSegmentTip(segments, i, currentIndex, remainingMeters, remainingSeconds, planType),
                    Modifier.clip(RoundedCornerShape(10.dp)).background(AppColors.Surface2)
                        .padding(horizontal = 10.dp, vertical = 3.dp).testTag(RUN_TIP_TAG),
                    fontSize = 13.sp, fontWeight = FontWeight.Bold, color = AppColors.Text, maxLines = 1,
                )
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(28.dp)
                .testTag(RUN_STRIP_TAG)
                .pointerInput(segments) {
                    detectTapGestures { o ->
                        tip = runStripIndexAt(segments, o.x / size.width)
                        tipKey++
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            WorkoutStrip(segments, currentIndex)
        }
    }
}
