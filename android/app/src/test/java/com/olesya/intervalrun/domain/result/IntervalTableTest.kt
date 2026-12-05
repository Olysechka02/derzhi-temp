package com.olesya.intervalrun.domain.result

import com.olesya.intervalrun.domain.model.Amount
import com.olesya.intervalrun.domain.model.BlockKind
import com.olesya.intervalrun.domain.model.Segment
import com.olesya.intervalrun.domain.run.SegmentResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IntervalTableTest {
    private fun r(kind: BlockKind, m: Double, s: Int) = SegmentResult(Segment(0, kind, Amount.Seconds(s), null, null), m, s)

    @Test
    fun rowsByKindWithAveragePace() {
        val rows = intervalTable(
            listOf(
                r(BlockKind.WARMUP, 1500.0, 600),
                r(BlockKind.FAST, 120.0, 30), r(BlockKind.EASY, 200.0, 90),
                r(BlockKind.FAST, 130.0, 30), r(BlockKind.EASY, 210.0, 90),
                r(BlockKind.SPRINT, 150.0, 30),
                r(BlockKind.COOLDOWN, 700.0, 300),
                r(BlockKind.WALK, 50.0, 60),
            ),
        )
        // Порядок как в её старом приложении: Всего / Бег / 80% / 100% / Ходьба.
        assertEquals(
            listOf(TableKind.TOTAL, TableKind.EASY, TableKind.FAST, TableKind.SPRINT, TableKind.WARMUP_WALK),
            rows.map { it.kind },
        )
        val total = rows[0]
        assertEquals(3060.0, total.meters, 0.0)
        assertEquals(1230, total.seconds)
        assertEquals(402, total.paceSecPerKm) // 1230 / 3,06
        assertEquals(410.0, rows[1].meters, 0.0)
        assertEquals(439, rows[1].paceSecPerKm)
        assertEquals(250.0, rows[2].meters, 0.0)
        assertEquals(60, rows[2].seconds)
        assertEquals(240, rows[2].paceSecPerKm)
        assertEquals(150.0, rows[3].meters, 0.0)
        assertEquals(200, rows[3].paceSecPerKm)
        assertEquals(2250.0, rows[4].meters, 0.0)
        assertEquals(960, rows[4].seconds)
    }

    @Test
    fun emptyKindsSkippedAndNoDistanceHasNoPace() {
        val rows = intervalTable(listOf(r(BlockKind.FAST, 0.0, 30), r(BlockKind.EASY, 100.0, 60)))
        assertEquals(listOf(TableKind.TOTAL, TableKind.EASY, TableKind.FAST), rows.map { it.kind })
        assertNull(rows[2].paceSecPerKm)
        assertEquals(emptyList<IntervalRow>(), intervalTable(emptyList()))
    }

    @Test
    fun partAfterThePlanIsItsOwnRow() {
        val res = listOf(r(BlockKind.WARMUP, 1500.0, 600), r(BlockKind.FAST, 120.0, 30), r(BlockKind.COOLDOWN, 700.0, 300))
        val rows = intervalTable(res, totalMeters = 3320.0, totalSeconds = 1530)
        assertEquals(listOf(TableKind.TOTAL, TableKind.FAST, TableKind.WARMUP_WALK, TableKind.AFTER_PLAN), rows.map { it.kind })
        assertEquals(3320.0, rows[0].meters, 0.0)
        assertEquals(1530, rows[0].seconds)
        assertEquals(1000.0, rows[3].meters, 0.001)
        assertEquals(600, rows[3].seconds)
        assertEquals(600, rows[3].paceSecPerKm)
        // Финиш до конца плана — строки нет.
        assertEquals(3, intervalTable(res, 2320.0, 930).size)
    }
}
