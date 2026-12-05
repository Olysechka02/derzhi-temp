package com.olesya.intervalrun.ui.run

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.dp

/** Периметр скруглённого прямоугольника, старт в левом верхнем углу, по часовой стрелке. */
internal fun roundedRectPerimeter(width: Float, height: Float, radius: Float): Path {
    val r = radius.coerceAtMost(minOf(width, height) / 2f)
    val d = 2 * r
    return Path().apply {
        moveTo(r, 0f)
        lineTo(width - r, 0f)
        arcTo(androidx.compose.ui.geometry.Rect(width - d, 0f, width, d), -90f, 90f, false)
        lineTo(width, height - r)
        arcTo(androidx.compose.ui.geometry.Rect(width - d, height - d, width, height), 0f, 90f, false)
        lineTo(r, height)
        arcTo(androidx.compose.ui.geometry.Rect(0f, height - d, d, height), 90f, 90f, false)
        lineTo(0f, r)
        arcTo(androidx.compose.ui.geometry.Rect(0f, 0f, d, d), 180f, 90f, false)
        close()
    }
}

/**
 * Обводка длиной progress × периметр. Внутри отрезка только вперёд и линейно (доползает между секундными обновлениями);
 * при смене [segmentKey] сбрасывается в 0 мгновенно, без обратной анимации.
 */
@Composable
fun SnakeBorder(
    progress: Float,
    modifier: Modifier = Modifier,
    segmentKey: Int = 0,
    color: Color = Color.White,
    corner: Dp = 24.dp,
    /** Полупрозрачная дорожка по всему периметру, по которой ползёт змейка (Transparent — без неё). */
    trackColor: Color = Color.Transparent,
    strokeWidth: Dp = 5.dp,
) {
    val anim = remember { Animatable(progress.coerceIn(0f, 1f)) }
    var lastKey by remember { mutableIntStateOf(segmentKey) }
    LaunchedEffect(segmentKey, progress) {
        if (segmentKey != lastKey) {
            lastKey = segmentKey
            anim.snapTo(0f)
        }
        val target = progress.coerceIn(0f, 1f)
        if (target >= anim.value) anim.animateTo(target, tween(1000, easing = LinearEasing)) else anim.snapTo(target)
    }
    val animated = anim.value
    Canvas(modifier) {
        val sw = strokeWidth.toPx()
        val inset = sw / 2f
        val size = Size(this.size.width - sw, this.size.height - sw)
        if (size.width <= 0f || size.height <= 0f) return@Canvas
        val full = roundedRectPerimeter(size.width, size.height, corner.toPx() - inset)
        if (trackColor.alpha > 0f) translate(inset, inset) { drawPath(full, trackColor, style = Stroke(width = sw)) }
        if (animated <= 0f) return@Canvas
        val measure = PathMeasure().apply { setPath(full, false) }
        val part = Path()
        measure.getSegment(0f, measure.length * animated, part, true)
        translate(inset, inset) {
            drawPath(part, color, style = Stroke(width = sw, cap = StrokeCap.Round))
        }
    }
}
