package com.olesya.intervalrun.domain.model

import com.olesya.intervalrun.domain.plan.IntervalPlan

object StarterQueue {
    fun initial(): List<WorkoutPlan> = listOf(
        IntervalPlan.session(1),
        easyPlan(6.0),
        lightPlan(),
    )
}
