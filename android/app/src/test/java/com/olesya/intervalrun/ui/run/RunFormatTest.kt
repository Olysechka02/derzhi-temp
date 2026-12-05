package com.olesya.intervalrun.ui.run

import com.olesya.intervalrun.domain.model.BlockKind
import com.olesya.intervalrun.domain.model.WorkoutType
import org.junit.Assert.assertEquals
import org.junit.Test

class RunFormatTest {
    @Test
    fun clockAndPace() {
        assertEquals("5:30", formatPace(330))
        assertEquals("—", formatPace(null))
        assertEquals("0:09", formatClock(9))
        assertEquals("12:05", formatClock(725))
    }

    @Test
    fun kmUsesCommaAndTwoDecimals() {
        assertEquals("1,50", formatKm(1500.0))
        assertEquals("0,00", formatKm(0.0))
    }

    @Test
    fun easyNameDependsOnPlanType() {
        assertEquals("Бег", segmentName(BlockKind.EASY, WorkoutType.INTERVAL))
        assertEquals("Спокойно", segmentName(BlockKind.EASY, WorkoutType.LIGHT))
        assertEquals("Ускорение 80%", segmentName(BlockKind.FAST, WorkoutType.INTERVAL))
        assertEquals("Ускорение 100%", segmentName(BlockKind.SPRINT, WorkoutType.INTERVAL))
        assertEquals("Ходьба", segmentName(BlockKind.WALK, WorkoutType.INTERVAL))
        assertEquals("Спокойный бег", segmentName(BlockKind.EASY, WorkoutType.EASY))
        assertEquals("Заминка", segmentName(BlockKind.COOLDOWN, null))
    }

    @Test
    fun meters() = assertEquals("230 м", formatMeters(230))
}
