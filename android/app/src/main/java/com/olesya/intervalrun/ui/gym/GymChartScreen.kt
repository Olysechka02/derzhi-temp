package com.olesya.intervalrun.ui.gym

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.olesya.intervalrun.domain.gym.ChartPoint
import com.olesya.intervalrun.domain.gym.ChartSeries
import com.olesya.intervalrun.domain.gym.GymChart
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.GymColors
import com.olesya.intervalrun.ui.theme.SegmentedOption
import com.olesya.intervalrun.ui.theme.TopBar
import java.time.Instant
import java.time.ZoneId

const val GYM_CHART_TAG = "gym_chart"
const val GYM_CHART_VALUE_TAG = "gym_chart_value"
const val GYM_CHART_EMPTY_TAG = "gym_chart_empty"
const val GYM_CHART_LINK_TAG = "gym_chart_link"
fun gymChartSeriesTag(i: Int) = "gym_chart_series_$i"

/** Ссылка «График ›» на экране упражнения. */
@Composable
fun GymChartLink(onClick: () -> Unit) {
    Text(
        "График ›",
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(GYM_CHART_LINK_TAG)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        color = GymColors.Indigo,
        fontSize = 14.sp,
        fontWeight = FontWeight.ExtraBold,
    )
}

/**
 * График упражнения: переключатель линий (максимальный вес / объём или повторы / секунды), линия индиго
 * с точками по датам; тап по точке показывает её значение (по умолчанию — последняя).
 * [series] null — ещё грузится.
 */
@Composable
fun GymChartScreen(
    exerciseName: String,
    series: List<ChartSeries>?,
    onBack: () -> Unit,
    zone: ZoneId = ZoneId.systemDefault(),
) {
    var which by rememberSaveable { mutableIntStateOf(0) }
    Surface(Modifier.fillMaxSize(), color = AppColors.Bg) {
        Column(Modifier.fillMaxSize()) {
            TopBar("График", onBack = onBack)
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(exerciseName, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                when {
                    series == null -> Text("Загружаю…", color = AppColors.Muted)
                    series.all { it.points.isEmpty() } -> Text(
                        "Пока нет сохранённых тренировок с этим упражнением — график появится после первой.",
                        color = AppColors.Muted, fontSize = 14.sp, modifier = Modifier.testTag(GYM_CHART_EMPTY_TAG),
                    )
                    else -> {
                        val i = which.coerceIn(0, series.lastIndex)
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(AppColors.Surface).padding(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            series.forEachIndexed { n, s ->
                                SegmentedOption(
                                    s.title, n == i, onClick = { which = n },
                                    modifier = Modifier.weight(1f).testTag(gymChartSeriesTag(n)),
                                    selectedColor = GymColors.IndigoDark,
                                )
                            }
                        }
                        SeriesChart(series[i], zone, key = i)
                    }
                }
            }
        }
    }
}

@Composable
private fun SeriesChart(s: ChartSeries, zone: ZoneId, key: Int) {
    val points = s.points
    var selected by remember(key, points) { mutableStateOf(points.lastIndex) }
    val sel = points.getOrNull(selected)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(AppColors.Surface).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (sel != null) {
            Text(
                "${GymFormat.dayHeader(sel.atMs, zone)} · ${GymChart.valueText(sel.value, s.unit)}",
                fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.testTag(GYM_CHART_VALUE_TAG),
            )
        }
        LineChart(points, selected, { selected = it }, zone, s.unit)
        val best = points.maxByOrNull { it.value }
        if (best != null) {
            Text(
                "Лучшее: ${GymChart.valueText(best.value, s.unit)} · тренировок: ${points.size}",
                fontSize = 13.sp, color = AppColors.Muted,
            )
        }
        Text("Нажми на точку, чтобы увидеть значение", fontSize = 12.sp, color = AppColors.Muted)
    }
}

/** Линия по точкам с равным шагом по оси X (подписи — даты первой и последней точек). */
@Composable
private fun LineChart(points: List<ChartPoint>, selected: Int, onSelect: (Int) -> Unit, zone: ZoneId, unit: String) {
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = AppColors.Muted, fontSize = 11.sp)
    val lo0 = points.minOf { it.value }
    val hi0 = points.maxOf { it.value }
    val pad = if (hi0 - lo0 < 1e-9) maxOf(1.0, hi0 * 0.1) else (hi0 - lo0) * 0.12
    val lo = (lo0 - pad).coerceAtLeast(0.0)
    val hi = hi0 + pad
    val line = GymColors.Indigo
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(240.dp)
            .testTag(GYM_CHART_TAG)
            .pointerInput(points) {
                detectTapGestures { tap ->
                    val left = 8.dp.toPx()
                    val right = size.width - 16.dp.toPx()
                    val n = points.size
                    if (n == 0) return@detectTapGestures
                    val idx = if (n == 1) 0 else (((tap.x - left) / (right - left)) * (n - 1)).let { Math.round(it) }.coerceIn(0, n - 1)
                    onSelect(idx)
                }
            },
    ) {
        val left = 8.dp.toPx()
        val right = size.width - 16.dp.toPx()
        val top = 22.dp.toPx()
        val bottom = size.height - 24.dp.toPx()
        fun x(i: Int) = if (points.size == 1) (left + right) / 2 else left + (right - left) * i / (points.size - 1)
        fun y(v: Double) = (bottom - (bottom - top) * ((v - lo) / (hi - lo))).toFloat()

        // Сетка и подписи значений (максимум сверху, минимум снизу).
        listOf(top, (top + bottom) / 2, bottom).forEach { gy ->
            drawLine(AppColors.Line, Offset(left, gy), Offset(right, gy), strokeWidth = 1.dp.toPx())
        }
        drawText(measurer, GymChart.valueText(hi0, unit), Offset(left, 0f), labelStyle)
        if (hi0 - lo0 > 1e-9) {
            drawText(measurer, GymChart.valueText(lo0, unit), Offset(left, bottom - 18.dp.toPx()), labelStyle)
        }
        // Даты: первая и последняя.
        fun date(ms: Long): String {
            val d = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
            return "%02d.%02d".format(d.dayOfMonth, d.monthValue)
        }
        val first = measurer.measure(date(points.first().atMs), labelStyle)
        drawText(first, topLeft = Offset((x(0) - first.size.width / 2f).coerceAtLeast(0f), bottom + 6.dp.toPx()))
        if (points.size > 1) {
            val last = measurer.measure(date(points.last().atMs), labelStyle)
            drawText(last, topLeft = Offset((x(points.lastIndex) - last.size.width / 2f).coerceAtMost(size.width - last.size.width), bottom + 6.dp.toPx()))
        }

        if (points.size > 1) {
            val path = Path()
            points.forEachIndexed { i, p -> if (i == 0) path.moveTo(x(i), y(p.value)) else path.lineTo(x(i), y(p.value)) }
            drawPath(path, line, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        points.forEachIndexed { i, p ->
            val c = Offset(x(i), y(p.value))
            if (i == selected) {
                drawLine(line.copy(alpha = 0.35f), Offset(c.x, top), Offset(c.x, bottom), strokeWidth = 1.dp.toPx())
                drawCircle(Color.White, 7.dp.toPx(), c)
                drawCircle(line, 5.dp.toPx(), c)
            } else {
                drawCircle(line, 4.dp.toPx(), c)
            }
        }
    }
}
