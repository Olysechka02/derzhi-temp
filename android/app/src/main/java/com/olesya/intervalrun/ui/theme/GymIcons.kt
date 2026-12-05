package com.olesya.intervalrun.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import com.olesya.intervalrun.domain.gym.MuscleGroup

/** Схематичные иконки групп мышц — заглушки вместо картинок упражнений (контур, цвет задаётся tint). */
object GymIcons {
    private fun circle(cx: Float, cy: Float, r: Float) =
        "M${cx - r},${cy} a$r,$r 0 1,0 ${2 * r},0 a$r,$r 0 1,0 ${-2 * r},0 z"

    private fun icon(name: String, strokes: List<String>, fills: List<String> = emptyList()): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            strokes.forEach {
                addPath(
                    pathData = addPathNodes(it),
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = 1.8f,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                )
            }
            fills.forEach { addPath(pathData = addPathNodes(it), fill = SolidColor(Color.Black)) }
        }.build()

    /** Тяга сверху: перекладина и руки к груди. */
    val Back = icon("gym_back", listOf("M3,4 H21", "M7,4 L9,11 L12,12 L15,11 L17,4", "M12,12 V18", "M12,18 L9,22 M12,18 L15,22"), listOf(circle(12f, 8.5f, 1.8f)))

    /** Жим лёжа: гриф, блины, скамья. */
    val Chest = icon("gym_chest", listOf("M3,8 H21", "M5,5.5 V10.5 M19,5.5 V10.5", "M9,8 L9.5,13 M15,8 L14.5,13", "M4,15 H20", "M7,15 V20 M17,15 V20"), listOf(circle(4f, 13.2f, 1.5f)))

    /** Разведение в стороны: руки с гантелями. */
    val Shoulders = icon("gym_shoulders", listOf("M4,9 L12,9 L20,9", "M3,7 V11 M21,7 V11", "M12,9 V15", "M12,15 L9,21 M12,15 L15,21"), listOf(circle(12f, 5.2f,2f)))

    /** Сгибание руки с гантелью. */
    val Arms = icon("gym_arms", listOf("M5,20 L11,14", "M11,14 L14.5,7", "M12,6.2 L17,7.8", "M11.5,4.5 L12.5,8 M16.5,6 L17.5,9.5"))

    /** Присед. */
    val Legs = icon("gym_legs", listOf("M13,8 L11,14", "M11,14 L16,16 L15,21", "M11,14 L7,16 L8,21", "M12.5,10 L18,10.5"), listOf(circle(14f, 4.5f, 2f)))

    /** Ягодичный мост. */
    val Glutes = icon("gym_glutes", listOf("M3,19 H21", "M6,17 L12,11.5 L17,13.5 L19,18.5", "M12,11.5 L10,9"), listOf(circle(4.6f, 16f, 1.7f)))

    /** Планка. */
    val Core = icon("gym_core", listOf("M3,20 H21", "M6.5,15.5 L19,13", "M7,15.5 L7,20", "M19,13 L20.5,20"), listOf(circle(4.6f, 14f, 1.7f)))

    /** Степпер: ступени. */
    val Stepper = icon("gym_stepper", listOf("M3,20 H8 V15 H13 V10 H18 V5 H21", "M3,20 H21"))

    /** Заменить упражнение: две круговые стрелки. */
    val Swap = icon(
        "gym_swap",
        listOf("M19,9.5 A7.5,7.5 0 0,0 5.2,8.2", "M19.2,4.6 V9.6 H14.2", "M5,14.5 A7.5,7.5 0 0,0 18.8,15.8", "M4.8,19.4 V14.4 H9.8"),
    )

    fun of(group: MuscleGroup): ImageVector = when (group) {
        MuscleGroup.BACK -> Back
        MuscleGroup.CHEST -> Chest
        MuscleGroup.SHOULDERS -> Shoulders
        MuscleGroup.ARMS -> Arms
        MuscleGroup.LEGS -> Legs
        MuscleGroup.GLUTES -> Glutes
        MuscleGroup.CORE -> Core
    }
}
