package com.olesya.intervalrun.ui.gym

import com.olesya.intervalrun.data.GymSummary
import com.olesya.intervalrun.domain.calories.Activity
import com.olesya.intervalrun.domain.calories.Calories
import com.olesya.intervalrun.domain.calories.Profile
import com.olesya.intervalrun.domain.gym.GymRules
import com.olesya.intervalrun.ui.summary.HeadNumber
import java.time.ZoneId

/** Три главных числа итога зала: «92 % выполнено · 58 мин время · 6 240 кг поднято». */
internal fun gymHeadNumbers(summary: GymSummary): List<HeadNumber> {
    val s = summary.session
    val minutes = (((s.endedAtMs ?: s.startedAtMs) - s.startedAtMs) / 60000).toInt()
    val lifted = GymRules.formatLifted(summary.volumeKg)
    return listOf(
        HeadNumber("${GymRules.percent(summary.completion)}", "%", "выполнено"),
        HeadNumber("$minutes", "мин", "время"),
        // formatLifted даёт «6 240 кг» через неразрывный пробел: единица — после последнего.
        HeadNumber(lifted.substringBeforeLast('\u00A0'), lifted.substringAfterLast('\u00A0', ""), "поднято"),
    )
}

/** «Пн · Общая». */
internal fun gymChip(programName: String, startedAtMs: Long, zone: ZoneId): String {
    val day = java.time.Instant.ofEpochMilli(startedAtMs).atZone(zone).dayOfWeek
        .getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.forLanguageTag("ru"))
        .replaceFirstChar { it.uppercase() }
    return "$day · $programName"
}

/** Калории тренировки зала (null — нет веса). */
internal fun gymKcal(summary: GymSummary, profile: Profile): Int? {
    val s = summary.session
    val sec = (((s.endedAtMs ?: s.startedAtMs) - s.startedAtMs) / 1000).toInt()
    return Calories.estimate(profile, Activity.GYM, sec, s.avgPulse, null)
}
