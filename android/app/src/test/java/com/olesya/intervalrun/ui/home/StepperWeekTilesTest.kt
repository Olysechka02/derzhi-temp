package com.olesya.intervalrun.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class StepperWeekTilesTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 100 * day

    private fun block(ago: Long, min: Int, sessionId: Long? = null, skipped: Boolean = false, deleted: Boolean = false) =
        WeekStepper(now - ago * day, min * 60, sessionId, skipped, deleted)

    @Test
    fun minutesAndBlocksForSevenDaysWithDeltas() {
        val tiles = stepperWeekTiles(
            emptyList(),
            listOf(block(1, 25), block(3, 27), block(9, 20), block(2, 30, skipped = true), block(2, 30, deleted = true)),
            now,
        )
        assertEquals(listOf("степпер", "блоков"), tiles.map { it.label })
        assertEquals("52 мин", tiles[0].value)
        assertEquals("2", tiles[1].value)
        assertEquals(Trend.BETTER, tiles[0].trend)
        assertEquals("▲ 32 мин", tiles[0].delta)
        assertEquals("▲ 1", tiles[1].delta)
    }

    @Test
    fun emptyIsZeroAndSame() {
        val tiles = stepperWeekTiles(emptyList(), emptyList(), now)
        assertEquals("0 мин", tiles[0].value)
        assertEquals("0", tiles[1].value)
        assertEquals(Trend.SAME, tiles[1].trend)
    }
}
