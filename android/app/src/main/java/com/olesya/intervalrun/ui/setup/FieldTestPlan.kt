package com.olesya.intervalrun.ui.setup

import com.olesya.intervalrun.domain.model.Amount
import com.olesya.intervalrun.domain.model.BlockKind
import com.olesya.intervalrun.domain.model.PlanItem
import com.olesya.intervalrun.domain.model.WorkoutPlan
import com.olesya.intervalrun.domain.model.WorkoutType

/**
 * Полевой тест Task 9: 2 × 200/200 с разминкой и заминкой по 60 с.
 * Тип FREE, а не INTERVAL: иначе тестовый забег попадёт в историю интервальных и сбросит прогрессию очереди к 2 × 200.
 */
object FieldTestPlan {
    val plan = WorkoutPlan(
        type = WorkoutType.FREE,
        items = listOf(
            PlanItem.Block(BlockKind.WARMUP, Amount.Seconds(60)),
            PlanItem.Repeat(
                2,
                listOf(
                    PlanItem.Block(BlockKind.FAST, Amount.Meters(200)),
                    PlanItem.Block(BlockKind.EASY, Amount.Meters(200)),
                ),
            ),
            PlanItem.Block(BlockKind.COOLDOWN, Amount.Seconds(60)),
        ),
        exercises = null,
    )
}
