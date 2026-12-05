package com.olesya.intervalrun.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.olesya.intervalrun.R

/** Палитра приложения (тёмная тема, единственная). */
object AppColors {
    val Bg = Color(0xFF0E1729)
    val Surface = Color(0xFF16223A)
    val Surface2 = Color(0xFF1F2E4D)
    val Text = Color(0xFFEAF1FF)
    val Muted = Color(0xFF8FA3C7)
    val Line = Color(0xFF24365A)
    val Accent = Color(0xFF4FC3F7)
    val Primary = Color(0xFF2F86E0)

    /** Сравнение в шапке и на итоге: лучше / хуже. */
    val Better = Color(0xFF7BE3B6)
    val Worse = Color(0xFFFF9C8F)
}

/** Цвета типов тренировок: сплошной (точки, карта, полоска) и градиент (карточки, плашка бега). */
object IntervalColors {
    val Interval = Color(0xFFF07F70)
    val Easy = Color(0xFF4FA9E8)
    val Light = Color(0xFF4FC79E)
    val Exercises = Color(0xFF9B87F5)
    val WarmupCooldown = Color(0xFF6FA98A)
    /** Ходьба (разминка/заминка плана интервалов) — салатовая, как в её старом приложении. */
    val Walk = Color(0xFF8CC63F)
    /** Ускорение 80 % — фиолетовое, 100 % — розово-коралловое (как в её старом приложении). */
    val Fast80 = Color(0xFFA86BE8)
    val Fast100 = Color(0xFFF0657F)

    val IntervalGradient = listOf(Color(0xFFF28B72), Color(0xFFDB6273))
    val EasyGradient = listOf(Color(0xFF5BB8EE), Color(0xFF2F7FD6))
    val LightGradient = listOf(Color(0xFF55CFA4), Color(0xFF2FA582))
    val ExercisesGradient = listOf(Color(0xFFA994F7), Color(0xFF7D68E0))
    val WarmupGradient = listOf(Color(0xFF7DB898), Color(0xFF55906F))
    val WalkGradient = listOf(Color(0xFF9BD14E), Color(0xFF6A9F2C))
    val Fast80Gradient = listOf(Color(0xFFB57FF0), Color(0xFF8A52D6))
    val Fast100Gradient = listOf(Color(0xFFF57F95), Color(0xFFDA4A68))

    /** Кнопка «Сделала» на упражнениях. */
    val ExercisesButton = Color(0xFF7D68E0)
}

/** Цвет раздела «Зал» — индиго (выбор Олеси). */
object GymColors {
    val Indigo = Color(0xFF6C7CFF)
    val IndigoDark = Color(0xFF3F4BD1)
    val Gradient = listOf(Indigo, IndigoDark)

    /**
     * Свой оттенок индиго у каждой программы (карточки, кольцо в шапке тренировки, итог, точки в истории).
     * Незнакомая программа — общий градиент.
     */
    fun programGradient(programId: String): List<Color> = when (programId) {
        "general" -> Gradient
        "arms" -> listOf(Color(0xFF7C6CFF), Color(0xFF4E3FD1))
        "old" -> listOf(Color(0xFF5C8CFF), Color(0xFF3F63D1))
        "legs" -> listOf(Color(0xFF9C6CFF), Color(0xFF6A3FD1))
        else -> Gradient
    }

    /** Светлый тон программы — им рисуется силуэт группы мышц на карточке (полупрозрачно). */
    fun programTint(programId: String): Color = when (programId) {
        "arms" -> Color(0xFFE0D6FF)
        "old" -> Color(0xFFD6E4FF)
        "legs" -> Color(0xFFFFD3F0)
        else -> Color(0xFFC9D0FF)
    }

    /** Сплошной цвет программы (светлый край её градиента). */
    fun programAccent(programId: String): Color = programGradient(programId).first()

    /** Степпер: пики — тёплый акцент, разминка/заминка — зелёный, как у бега. */
    val StepperPeak = Color(0xFFFF8A65)
    val StepperPeakGradient = listOf(Color(0xFFFF9A76), Color(0xFFE0614A))
    val StepperEasy = Color(0xFF6FA98A)
    val StepperEasyGradient = listOf(Color(0xFF7DB898), Color(0xFF55906F))

    /** «Только степпер» в истории — свой цвет (бирюзовый), не как у бега и программ зала. */
    val StepperSolo = Color(0xFF29D3C2)
}

/**
 * Линейный градиент как в CSS `linear-gradient(<angle>deg, …)`: 0° — вверх, 90° — вправо;
 * линия градиента проходит через центр и касается углов, поэтому угол не зависит от пропорций.
 */
fun cssGradient(angleDeg: Float, colors: List<Color>): Brush = cssGradient(
    angleDeg,
    *colors.mapIndexed { i, c -> (if (colors.size == 1) 0f else i / (colors.size - 1f)) to c }.toTypedArray(),
)

fun cssGradient(angleDeg: Float, vararg stops: Pair<Float, Color>): Brush = object : ShaderBrush() {
    override fun createShader(size: Size): Shader {
        val rad = Math.toRadians(angleDeg.toDouble())
        val dx = sin(rad).toFloat()
        val dy = -cos(rad).toFloat()
        val half = (abs(size.width * dx) + abs(size.height * dy)) / 2f
        val c = Offset(size.width / 2f, size.height / 2f)
        return LinearGradientShader(
            from = Offset(c.x - dx * half, c.y - dy * half),
            to = Offset(c.x + dx * half, c.y + dy * half),
            colors = stops.map { it.second },
            colorStops = stops.map { it.first },
        )
    }
}

/**
 * Статические начертания Nunito (Regular 400, SemiBold 600, Bold 700, ExtraBold 800, Black 900) — срезы
 * переменного шрифта google/fonts ofl/nunito. Переменный шрифт на телефоне рисовал все веса тонкими
 * (вариации не применялись), поэтому каждому FontWeight сопоставлен свой файл.
 */
val NunitoFonts: List<Pair<FontWeight, Int>> = listOf(
    FontWeight.Normal to R.font.nunito_regular,
    FontWeight.SemiBold to R.font.nunito_semibold,
    FontWeight.Bold to R.font.nunito_bold,
    FontWeight.ExtraBold to R.font.nunito_extrabold,
    FontWeight.Black to R.font.nunito_black,
)

val Nunito = FontFamily(NunitoFonts.map { (weight, res) -> Font(res, weight = weight) })

private val Base = Typography()

private fun TextStyle.n(weight: FontWeight) = copy(fontFamily = Nunito, fontWeight = weight)

val AppTypography = Typography(
    displayLarge = Base.displayLarge.n(FontWeight.Black),
    displayMedium = Base.displayMedium.n(FontWeight.Black),
    displaySmall = Base.displaySmall.n(FontWeight.ExtraBold),
    headlineLarge = Base.headlineLarge.n(FontWeight.ExtraBold),
    headlineMedium = Base.headlineMedium.n(FontWeight.ExtraBold),
    headlineSmall = Base.headlineSmall.n(FontWeight.ExtraBold),
    titleLarge = Base.titleLarge.n(FontWeight.ExtraBold),
    titleMedium = Base.titleMedium.n(FontWeight.Bold),
    titleSmall = Base.titleSmall.n(FontWeight.Bold),
    bodyLarge = Base.bodyLarge.n(FontWeight.Normal),
    bodyMedium = Base.bodyMedium.n(FontWeight.Normal),
    bodySmall = Base.bodySmall.n(FontWeight.Normal),
    labelLarge = Base.labelLarge.n(FontWeight.SemiBold),
    labelMedium = Base.labelMedium.n(FontWeight.SemiBold),
    labelSmall = Base.labelSmall.n(FontWeight.SemiBold),
)

/** Стиль цифр (Nunito без tnum — ровную ширину даёт [TabularText]). */
fun numbers(size: Int, weight: FontWeight = FontWeight.ExtraBold) =
    TextStyle(fontFamily = Nunito, fontWeight = weight, fontSize = size.sp)

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(26.dp),
)

private val Scheme = darkColorScheme(
    primary = AppColors.Primary,
    onPrimary = Color.White,
    primaryContainer = AppColors.Primary,
    onPrimaryContainer = Color.White,
    secondary = AppColors.Accent,
    onSecondary = AppColors.Bg,
    secondaryContainer = AppColors.Surface2,
    onSecondaryContainer = AppColors.Text,
    tertiary = IntervalColors.Exercises,
    background = AppColors.Bg,
    onBackground = AppColors.Text,
    surface = AppColors.Surface,
    onSurface = AppColors.Text,
    surfaceVariant = AppColors.Surface2,
    onSurfaceVariant = AppColors.Muted,
    surfaceTint = Color.Transparent,
    surfaceBright = AppColors.Surface2,
    surfaceDim = AppColors.Bg,
    surfaceContainerLowest = AppColors.Bg,
    surfaceContainerLow = AppColors.Surface,
    surfaceContainer = AppColors.Surface,
    surfaceContainerHigh = AppColors.Surface,
    surfaceContainerHighest = AppColors.Surface2,
    inverseSurface = AppColors.Text,
    inverseOnSurface = AppColors.Bg,
    inversePrimary = AppColors.Accent,
    outline = AppColors.Line,
    outlineVariant = AppColors.Line,
    error = AppColors.Worse,
    onError = AppColors.Bg,
    errorContainer = Color(0xFF5A2A2A),
    onErrorContainer = AppColors.Worse,
    scrim = Color(0xCC000000),
)

@Composable
fun IntervalTheme(content: @Composable () -> Unit) {
    // Без этого текст вне Surface (экран настройки, диалоги, заглушки) рисуется чёрным по умолчанию — на тёмном фоне не виден.
    MaterialTheme(colorScheme = Scheme, typography = AppTypography, shapes = AppShapes) {
        CompositionLocalProvider(LocalContentColor provides Scheme.onBackground, content = content)
    }
}
