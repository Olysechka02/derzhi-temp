package com.olesya.intervalrun.ui.gym

import com.olesya.intervalrun.domain.calories.Activity
import com.olesya.intervalrun.domain.calories.Calories
import com.olesya.intervalrun.domain.calories.Profile
import com.olesya.intervalrun.domain.gym.stepper.StepperBlock
import com.olesya.intervalrun.domain.gym.stepper.StepperText
import com.olesya.intervalrun.ui.summary.HeadNumber

/** Числа и калории итога блока степпера (общие для экрана и картинки «Поделиться»). */
object StepperShareImage {
    /** Три числа блока: «30 мин время · 5 неделя · 8 пиков». */
    internal fun numbers(block: StepperBlock, weekNumber: Int?): List<HeadNumber> = listOf(
        HeadNumber("${StepperText.minutes(block.actualSeconds)}", "мин", "время"),
        HeadNumber(weekNumber?.toString() ?: "—", "", "неделя"),
        HeadNumber("${StepperText.peakCount(block.plan)}", "", "пиков"),
    )

    fun kcal(block: StepperBlock, profile: Profile): Int? = Calories.estimate(
        profile,
        if (StepperText.peakCount(block.plan) > 0) Activity.STEPPER_PEAKS else Activity.STEPPER,
        block.actualSeconds, block.avgPulse, null,
    )
}
