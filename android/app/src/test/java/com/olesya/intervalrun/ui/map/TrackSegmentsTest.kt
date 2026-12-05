package com.olesya.intervalrun.ui.map

import androidx.compose.ui.graphics.Color
import com.olesya.intervalrun.domain.gps.Fix
import com.olesya.intervalrun.domain.model.Amount
import com.olesya.intervalrun.domain.model.BlockKind
import com.olesya.intervalrun.domain.model.Segment
import com.olesya.intervalrun.domain.run.SegmentResult
import com.olesya.intervalrun.ui.theme.IntervalColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackSegmentsTest {
    /** 11 точек по экватору, шаг 0,001° ≈ 111,2 м, всего ≈ 1112 м. */
    private val track = (0..10).map { Fix(it * 1000L, 0.0, it * 0.001, 5f) }

    private fun res(i: Int, kind: BlockKind, meters: Double, seconds: Int = 60) =
        SegmentResult(Segment(i, kind, Amount.Meters(meters.toInt()), null, null), meters, seconds)

    private val color: (BlockKind) -> Color = { if (it == BlockKind.FAST) Color.Red else Color.Blue }

    @Test
    fun splitsTrackByCumulativeMetersAndSharesBoundaryFix() {
        val ranges = segmentFixRanges(
            track,
            listOf(res(0, BlockKind.EASY, 500.0), res(1, BlockKind.FAST, 612.0)),
            color,
        )
        assertEquals(listOf(0..5 to Color.Blue, 5..10 to Color.Red), ranges)
    }

    @Test
    fun zeroMeterSegmentGetsNoRange() {
        val ranges = segmentFixRanges(
            track,
            listOf(res(0, BlockKind.EASY, 500.0), res(1, BlockKind.WALK, 0.0, 30), res(2, BlockKind.FAST, 612.0)),
            color,
        )
        assertEquals(2, ranges.size)
        assertEquals(5..10, ranges.last().first)
    }

    @Test
    fun noResultsIsSingleFreeLine() {
        val ranges = segmentFixRanges(track, emptyList(), color)
        assertEquals(listOf(0..10 to IntervalColors.Easy), ranges)
    }

    @Test
    fun shortTrackGivesNothing() {
        assertTrue(segmentFixRanges(track.take(1), listOf(res(0, BlockKind.EASY, 10.0)), color).isEmpty())
    }

    @Test
    fun rangesCoverTrackWhenMetersExceedTrack() {
        val ranges = segmentFixRanges(track, listOf(res(0, BlockKind.EASY, 3000.0)), color)
        assertEquals(listOf(0..10 to Color.Blue), ranges)
    }
}
