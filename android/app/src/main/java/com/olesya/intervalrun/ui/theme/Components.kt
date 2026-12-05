package com.olesya.intervalrun.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.TextUnit
import androidx.compose.foundation.layout.BoxWithConstraints

val ButtonShape = RoundedCornerShape(26.dp)

/**
 * Текст с цифрами одинаковой ширины: каждая цифра стоит в ячейке ширины самой широкой цифры этого стиля
 * (в Nunito нет tnum), поэтому обратный отсчёт и статистика не дёргаются. Прочие символы — своей ширины.
 */
@Composable
fun TabularText(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    /** Не null — при нехватке ширины шрифт уменьшается пропорционально, но не ниже этого размера. */
    minFontSize: TextUnit? = null,
) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier.clearAndSetSemantics { this.text = AnnotatedString(text) }, contentAlignment = Alignment.Center) {
        val available = if (constraints.hasBoundedWidth) constraints.maxWidth.toFloat() else Float.POSITIVE_INFINITY
        val fitted = remember(text, style, available, minFontSize) { fittedStyle(text, style, available, minFontSize, measurer) }
        val cellPx = remember(fitted) { digitCellPx(fitted, measurer) }
        val cell = with(LocalDensity.current) { cellPx.toDp() }
        Row(verticalAlignment = Alignment.CenterVertically) {
            text.forEach { ch ->
                if (ch.isDigit()) {
                    Box(Modifier.width(cell), contentAlignment = Alignment.Center) {
                        Text(ch.toString(), style = fitted, color = color, maxLines = 1, softWrap = false)
                    }
                } else {
                    Text(ch.toString(), style = fitted, color = color, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

private fun digitCellPx(style: TextStyle, measurer: TextMeasurer): Int =
    ('0'..'9').maxOf { measurer.measure(it.toString(), style).size.width }

/** Ширина строки в раскладке [TabularText]: цифры — по ячейке, прочие символы — своей ширины. */
internal fun tabularWidthPx(text: String, style: TextStyle, measurer: TextMeasurer): Float {
    val cell = digitCellPx(style, measurer)
    return text.sumOf { ch -> if (ch.isDigit()) cell else measurer.measure(ch.toString(), style).size.width }.toFloat()
}

/** Стиль [TabularText], ужатый под [availablePx] (не меньше [minFontSize]; null — без ужатия). */
internal fun fittedStyle(text: String, style: TextStyle, availablePx: Float, minFontSize: TextUnit?, measurer: TextMeasurer): TextStyle {
    if (minFontSize == null || !style.fontSize.isSp || !minFontSize.isSp) return style
    val scale = fitScale(tabularWidthPx(text, style, measurer), availablePx, minFontSize.value / style.fontSize.value)
    return if (scale >= 1f) style else style.copy(fontSize = style.fontSize * scale)
}

/** Во сколько раз уменьшить шрифт, чтобы [contentPx] влез в [availablePx]; не меньше [minScale], не больше 1. */
fun fitScale(contentPx: Float, availablePx: Float, minScale: Float): Float =
    if (contentPx <= availablePx || contentPx <= 0f) 1f else (availablePx / contentPx).coerceIn(minScale.coerceAtMost(1f), 1f)

/**
 * Верх внутренних экранов: круглая кнопка «Назад» 40dp и заголовок, отцентрованный по всей ширине.
 * [onBack] = null — кнопки нет (заголовок остаётся по центру).
 */
@Composable
fun TopBar(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    backTag: String? = null,
    titleTag: String? = null,
    titleColor: Color = AppColors.Text,
) {
    Box(modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 10.dp)) {
        if (onBack != null) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(AppColors.Surface)
                    .clickable(role = Role.Button, onClickLabel = "Назад", onClick = onBack)
                    .then(if (backTag != null) Modifier.testTag(backTag) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                Icon(AppIcons.Back, contentDescription = "Назад", tint = AppColors.Text, modifier = Modifier.size(18.dp))
            }
        }
        Text(
            title,
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 52.dp)
                .semantics { heading() }
                .then(if (titleTag != null) Modifier.testTag(titleTag) else Modifier),
            fontSize = 18.sp,
            fontWeight = FontWeight.ExtraBold,
            color = titleColor,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Основная кнопка: ровная заливка, пилюля 52dp. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = AppColors.Primary,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(52.dp),
        shape = ButtonShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = color,
            contentColor = Color.White,
            disabledContainerColor = AppColors.Surface2,
            disabledContentColor = AppColors.Muted,
        ),
        elevation = null,
    ) { Text(text, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold) }
}

/** Второстепенная кнопка: прозрачная с тонкой рамкой. */
@Composable
fun GhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    borderColor: Color = AppColors.Line,
    contentColor: Color = AppColors.Text,
    /** Значок слева от текста (как «⛰ Только степпер» в макете); null — только текст. */
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(48.dp),
        shape = ButtonShape,
        border = BorderStroke(1.5.dp, if (enabled) borderColor else AppColors.Line.copy(alpha = 0.5f)),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = contentColor, disabledContentColor = AppColors.Muted),
        contentPadding = PaddingValues(horizontal = 16.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(20.dp))
        }
        Text(text, fontWeight = FontWeight.Bold)
    }
}

const val PHOTO_BUTTON_LABEL = "Фото"
const val PHOTO_RETAKE_LABEL = "Переснять"
const val SHARE_BUTTON_LABEL = "Поделиться"

/**
 * «Фото» / «Переснять» и «Поделиться» — две одинаковые пилюли в одной строке. Одна и та же строка
 * на итоге бега и итоге зала, сразу под цифрами.
 */
@Composable
fun PhotoShareRow(
    hasPhoto: Boolean,
    onPhoto: () -> Unit,
    onShare: () -> Unit,
    sharing: Boolean,
    photoTag: String,
    shareTag: String,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        GhostButton(if (hasPhoto) PHOTO_RETAKE_LABEL else PHOTO_BUTTON_LABEL, onClick = onPhoto, modifier = Modifier.weight(1f).testTag(photoTag))
        GhostButton(SHARE_BUTTON_LABEL, onClick = onShare, enabled = !sharing, modifier = Modifier.weight(1f).testTag(shareTag))
    }
}

/** Мягкая карточка (surface, радиус 18). */
@Composable
fun SoftBox(
    modifier: Modifier = Modifier,
    title: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(AppColors.Surface)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (title != null) Text(title, fontSize = 13.sp, color = AppColors.Muted)
        content()
    }
}

/** Сегментированный переключатель (вкладки, выбор комплекса). */
@Composable
fun SegmentedOption(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selectedColor: Color = AppColors.Primary,
) {
    Box(
        modifier
            .height(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) selectedColor else Color.Transparent)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { this.selected = selected },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
            color = if (selected) Color.White else AppColors.Muted,
            fontSize = 14.sp,
        )
    }
}

/** Кольцо выполнения: дуга [fraction] (0..1) поверх дорожки, внутри — [label]. */
@Composable
fun ProgressRing(
    fraction: Float,
    label: String,
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp = 40.dp,
    stroke: androidx.compose.ui.unit.Dp = 4.dp,
    color: Color = GymColors.Indigo,
    track: Color = AppColors.Line,
    labelColor: Color = AppColors.Text,
    labelSize: TextUnit = 10.sp,
) {
    Box(
        modifier.size(size).semantics(mergeDescendants = true) { text = AnnotatedString(label) },
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.Canvas(Modifier.size(size)) {
            val sw = stroke.toPx()
            val inset = sw / 2
            val arcSize = androidx.compose.ui.geometry.Size(this.size.width - sw, this.size.height - sw)
            val topLeft = androidx.compose.ui.geometry.Offset(inset, inset)
            drawArc(track, 0f, 360f, false, topLeft, arcSize, style = androidx.compose.ui.graphics.drawscope.Stroke(sw))
            val f = fraction.coerceIn(0f, 1f)
            if (f > 0f) {
                drawArc(
                    color, -90f, 360f * f, false, topLeft, arcSize,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(sw, cap = androidx.compose.ui.graphics.StrokeCap.Round),
                )
            }
        }
        Text(label, fontSize = labelSize, fontWeight = FontWeight.ExtraBold, color = labelColor, maxLines = 1)
    }
}
