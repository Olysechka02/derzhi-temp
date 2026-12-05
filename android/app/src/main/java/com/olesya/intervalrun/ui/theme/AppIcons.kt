package com.olesya.intervalrun.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Иконки из макета (visual-v3): контурные, цвет задаётся tint. */
object AppIcons {
    private fun circle(cx: Float, cy: Float, r: Float) =
        "M${cx - r},${cy} a$r,$r 0 1,0 ${2 * r},0 a$r,$r 0 1,0 ${-2 * r},0 z"

    private fun icon(
        name: String,
        viewport: Float = 24f,
        strokeWidth: Float = 2.2f,
        strokes: List<String> = emptyList(),
        fills: List<String> = emptyList(),
        translateX: Float = 0f,
        translateY: Float = 0f,
    ): ImageVector = ImageVector.Builder(name, 24.dp, 24.dp, viewport, viewport).apply {
        addGroup(translationX = translateX, translationY = translateY)
        strokes.forEach {
            addPath(
                pathData = addPathNodes(it),
                fill = null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = strokeWidth,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
        }
        fills.forEach { addPath(pathData = addPathNodes(it), fill = SolidColor(Color.Black)) }
        clearGroup()
    }.build()

    /** Бегунья (viewBox макета «8 1 46 58», вписана в квадрат 58). */
    val Runner: ImageVector = icon(
        "runner",
        viewport = 58f,
        strokeWidth = 5.5f,
        strokes = listOf("M36,19 L30,34 M36,19 L44,26 L50,21 M36,19 L27,22 L22,29 M30,34 L40,40 L38,53 M30,34 L23,44 L13,45"),
        fills = listOf(circle(40f, 9f, 5f)),
        translateX = -2f,
        translateY = -1f,
    )

    val Plus: ImageVector = icon("plus", strokeWidth = 2.4f, strokes = listOf("M12,5 V19 M5,12 H19"))

    val Home: ImageVector = icon("home", strokes = listOf("M4,11 L12,4 L20,11 V19 A1,1 0 0,1 19,20 H15 V14 H9 V20 H5 A1,1 0 0,1 4,19 Z"))

    val Calendar: ImageVector = icon(
        "calendar",
        strokes = listOf("M7,5 H17 A3,3 0 0,1 20,8 V17 A3,3 0 0,1 17,20 H7 A3,3 0 0,1 4,17 V8 A3,3 0 0,1 7,5 Z", "M4,10 H20 M9,3 V7 M15,3 V7"),
    )

    val List: ImageVector = icon(
        "list",
        strokes = listOf("M9,6 H20 M9,12 H20 M9,18 H20"),
        fills = listOf(circle(4.5f, 6f, 1.3f), circle(4.5f, 12f, 1.3f), circle(4.5f, 18f, 1.3f)),
    )

    /** Шестерёнка «Настройки»: зубчатый контур и отверстие (прежние лучи вокруг круга читались как солнце — смена темы). */
    val Gear: ImageVector = icon(
        "gear",
        strokeWidth = 1.7f,
        strokes = listOf(
            "M19.14,12.94 c0.04,-0.3 0.06,-0.61 0.06,-0.94 c0,-0.32 -0.02,-0.64 -0.07,-0.94 l2.03,-1.58 c0.18,-0.14 0.23,-0.41 0.12,-0.61 " +
                "l-1.92,-3.32 c-0.12,-0.22 -0.37,-0.29 -0.59,-0.22 l-2.39,0.96 c-0.5,-0.38 -1.03,-0.7 -1.62,-0.94 L14.4,2.81 " +
                "c-0.04,-0.24 -0.24,-0.41 -0.48,-0.41 h-3.84 c-0.24,0 -0.43,0.17 -0.47,0.41 L9.25,5.35 C8.66,5.59 8.12,5.92 7.63,6.29 " +
                "L5.24,5.33 c-0.22,-0.08 -0.47,0 -0.59,0.22 L2.74,8.87 C2.62,9.08 2.66,9.34 2.86,9.48 l2.03,1.58 " +
                "C4.84,11.36 4.8,11.69 4.8,12 s0.02,0.64 0.07,0.94 l-2.03,1.58 c-0.18,0.14 -0.23,0.41 -0.12,0.61 l1.92,3.32 " +
                "c0.12,0.22 0.37,0.29 0.59,0.22 l2.39,-0.96 c0.5,0.38 1.03,0.7 1.62,0.94 l0.36,2.54 c0.05,0.24 0.24,0.41 0.48,0.41 " +
                "h3.84 c0.24,0 0.44,-0.17 0.47,-0.41 l0.36,-2.54 c0.59,-0.24 1.13,-0.56 1.62,-0.94 l2.39,0.96 c0.22,0.08 0.47,0 0.59,-0.22 " +
                "l1.92,-3.32 c0.12,-0.22 0.07,-0.47 -0.12,-0.61 L19.14,12.94 z",
            circle(12f, 12f, 3.4f),
        ),
    )

    val Back: ImageVector = icon("back", strokeWidth = 2.6f, strokes = listOf("M15,5 L8,12 L15,19"))

    val Pause: ImageVector = icon(
        "pause",
        fills = listOf(
            "M7.5,5 H8.5 A1.5,1.5 0 0,1 10,6.5 V17.5 A1.5,1.5 0 0,1 8.5,19 H7.5 A1.5,1.5 0 0,1 6,17.5 V6.5 A1.5,1.5 0 0,1 7.5,5 Z",
            "M15.5,5 H16.5 A1.5,1.5 0 0,1 18,6.5 V17.5 A1.5,1.5 0 0,1 16.5,19 H15.5 A1.5,1.5 0 0,1 14,17.5 V6.5 A1.5,1.5 0 0,1 15.5,5 Z",
        ),
    )

    val Play: ImageVector = icon("play", fills = listOf("M8,5.5 C8,4.7 8.9,4.2 9.6,4.7 L19,11.2 C19.6,11.6 19.6,12.4 19,12.8 L9.6,19.3 C8.9,19.8 8,19.3 8,18.5 Z"))

    /** Пламя бренда (viewBox 64, как в иконке приложения). */
    val Flame: ImageVector = icon(
        "flame",
        viewport = 64f,
        fills = listOf("M32,4 C35,13 46,18 46,34 A14,14 0 0,1 18,34 C18,26 22,22 25,18 C25,24 28,27 31,27 C29,19 32,11 32,4 Z"),
    )
}
