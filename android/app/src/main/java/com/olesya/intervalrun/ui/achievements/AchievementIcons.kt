package com.olesya.intervalrun.ui.achievements

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import com.olesya.intervalrun.domain.achievements.Tier

/** Простые контурные иконки достижений (24×24, цвет — tint). */
object AchievementIcons {
    private fun circle(cx: Float, cy: Float, r: Float) =
        "M${cx - r},${cy} a$r,$r 0 1,0 ${2 * r},0 a$r,$r 0 1,0 ${-2 * r},0 z"

    private fun icon(name: String, strokes: List<String>, fills: List<String> = emptyList()): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            strokes.forEach {
                addPath(
                    pathData = addPathNodes(it), fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = 2f,
                    strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
                )
            }
            fills.forEach { addPath(pathData = addPathNodes(it), fill = SolidColor(Color.Black)) }
        }.build()

    private const val CALENDAR_SMALL = "M3,3 H9 V7 H3 Z"

    private const val CALENDAR = "M7,5 H17 A3,3 0 0,1 20,8 V17 A3,3 0 0,1 17,20 H7 A3,3 0 0,1 4,17 V8 A3,3 0 0,1 7,5 Z"

    val Trophy = icon(
        "ach_trophy",
        listOf("M7,4 H17 V9 A5,5 0 0,1 7,9 Z", "M7,6 H4.5 A2.5,2.5 0 0,0 7,11 M17,6 H19.5 A2.5,2.5 0 0,1 17,11", "M12,14 V18 M8,20 H16"),
    )

    private val ICONS: Map<String, ImageVector> = mapOf(
        "first_step" to icon("ach_flag", listOf("M6,21 V4 M6,4 H17 L14.5,8 L17,12 H6")),
        "week_perfect" to icon("ach_week", listOf(CALENDAR, "M4,10 H20", "M9,15 L11,17 L15,13")),
        "month_rhythm" to icon("ach_month", listOf(CALENDAR, "M4,10 H20"), listOf(circle(8f, 14f, 1.2f), circle(12f, 14f, 1.2f), circle(16f, 14f, 1.2f), circle(8f, 17.2f, 1.2f))),
        "five_of_seven" to icon(
            "ach_five",
            listOf(circle(19f, 9f, 1.5f), circle(19f, 15f, 1.5f)),
            listOf(circle(5f, 9f, 1.8f), circle(12f, 9f, 1.8f), circle(5f, 15f, 1.8f), circle(12f, 15f, 1.8f), circle(8.5f, 12f, 1.8f)),
        ),
        "comeback" to icon("ach_back", listOf("M9,6 L5,10 L9,14", "M5,10 H14 A5,5 0 0,1 14,20 H10")),
        "early_bird" to icon("ach_sun", listOf("M3,18 H21", "M7,18 A5,5 0 0,1 17,18", "M12,6 V9 M5.5,10.5 L7.5,12.5 M18.5,10.5 L16.5,12.5")),
        "new_weight" to icon("ach_dumbbell", listOf("M6,8 V16 M18,8 V16 M3,10 V14 M21,10 V14 M6,12 H18")),
        "hat_trick" to icon("ach_hat", listOf("M4,15 L6.5,11 L9,15 M9.5,12 L12,8 L14.5,12 M15,9 L17.5,5 L20,9", "M3,19 H21")),
        "faster" to icon("ach_bolt", listOf("M13,2 L5,13 H11 L10,22 L19,10 H13 Z")),
        "ten_km" to icon("ach_pin", listOf("M12,21 C12,21 5,14.5 5,9.5 A7,7 0 0,1 19,9.5 C19,14.5 12,21 12,21 Z", circle(12f, 9.5f, 2.5f))),
        "interval_girl" to icon("ach_intervals", listOf("M3,15 H5.5 V9 H8.5 V15 H11.5 V9 H14.5 V15 H17.5 V9 H21")),
        "full_workout" to icon("ach_full", listOf(circle(12f, 12f, 9f), "M8,12 L11,15 L16,9")),
        "km_month" to icon("ach_road", listOf("M8,21 L10,3 M16,21 L14,3", "M12,6 V8 M12,11 V13 M12,16 V18")),
        "half_marathon" to icon("ach_medal", listOf(circle(12f, 15f, 5f), "M8,3 L10,10.5 M16,3 L14,10.5")),
        "hundred_tons" to icon("ach_kettle", listOf(circle(12f, 15f, 5.5f), "M9,10.5 V7 A3,3 0 0,1 15,7 V10.5")),
        "stepper_10h" to icon("ach_stairs", listOf("M3,20 H8 V15 H13 V10 H18 V5 H21", "M3,20 H21")),
        "fifty_workouts" to icon("ach_star", listOf("M12,3 L14.6,8.6 L20.6,9.2 L16,13.2 L17.4,19.2 L12,16 L6.6,19.2 L8,13.2 L3.4,9.2 L9.4,8.6 Z")),
        "stepper_plan" to icon("ach_plan", listOf("M3,20 H7 V16 H11 V12 H15 V20 Z", "M15,12 V3 L20,5 L15,7")),
        "even_pulse" to icon("ach_heart", listOf("M12,20 C5,14.5 3,11.5 3,8.5 A4.5,4.5 0 0,1 12,6.5 A4.5,4.5 0 0,1 21,8.5 C21,11.5 19,14.5 12,20 Z")),
        "no_pain" to icon("ach_shield", listOf("M12,3 L19,6 V11 C19,16 15.5,19.5 12,21 C8.5,19.5 5,16 5,11 V6 Z", "M9,12 L11,14 L15,10")),
        "stretch_master" to icon("ach_stretch", listOf("M12,7 V14 M12,9 L5,6 M12,9 L19,6 M12,14 L7,20 M12,14 L17,20"), listOf(circle(12f, 4f, 2f))),
        "photo_report" to icon("ach_camera", listOf("M4,8 H7.5 L9,5.5 H15 L16.5,8 H20 V19 H4 Z", circle(12f, 13f, 3.5f))),
        "first_photo" to icon("ach_first_photo", listOf("M4,8 H7.5 L9,5.5 H15 L16.5,8 H20 V19 H4 Z", circle(12f, 13f, 3.5f), "M12,11.5 V14.5 M10.5,13 H13.5")),
        "pulse_5" to icon("ach_pulse", listOf("M2,12 H7 L9,7 L12,17 L14.5,10 L16,12 H22")),
        "pulse_20" to icon("ach_pulse_long", listOf("M2,12 H5 L7,8 L9,16 L11,6 L13,18 L15,9 L17,12 H22")),
        "stepper_weeks" to icon("ach_stairs_weeks", listOf("M3,20 H8 V15 H13 V10 H18 V5 H21", "M3,20 H21", CALENDAR_SMALL)),
        "stepper_10_blocks" to icon("ach_stairs_ten", listOf("M3,20 H8 V15 H13 V10 H18 V5 H21", "M3,20 H21", "M3,8 H9")),
        "two_months" to icon("ach_two_months", listOf(CALENDAR, "M4,10 H20", "M8,15 H16")),
        "post_run_10" to icon("ach_post_run", listOf("M12,7 V14 M12,9 L5,6 M12,9 L19,6 M12,14 L7,20 M12,14 L17,20", circle(12f, 4f, 2f))),
    )

    /** У каких достижений есть своя иконка. */
    val ids: Set<String> get() = ICONS.keys

    fun of(id: String): ImageVector = ICONS[id] ?: Trophy
}

/** Цвет уровня: бронза, серебро, золото. */
fun Tier.color(): Color = when (this) {
    Tier.BRONZE -> Color(0xFFE0A274)
    Tier.SILVER -> Color(0xFFC3D1E8)
    Tier.GOLD -> Color(0xFFF7C948)
}
