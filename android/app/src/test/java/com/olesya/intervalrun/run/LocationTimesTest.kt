package com.olesya.intervalrun.run

import com.olesya.intervalrun.domain.gps.Fix
import com.olesya.intervalrun.domain.gps.GpsFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ревью части H, пункт 4: точки без elapsedRealtimeNanos не должны получать одно и то же время приёма. */
class LocationTimesTest {
    @Test
    fun nativeMonotonicTimeIsKept() {
        assertEquals(listOf(5_000L, 6_000L), LocationSource.monotonicTimes(listOf(100L, 200L), listOf(5_000L, 6_000L), nowRt = 9_000))
    }

    @Test
    fun batchWithoutMonotonicTimeIsSpreadByWallTimeEndingNow() {
        // Пачка из 3 точек раз в секунду пришла одним колбэком: последняя — «сейчас», остальные раньше на свой сдвиг.
        val rt = LocationSource.monotonicTimes(listOf(1_000L, 2_000L, 3_000L), listOf(null, null, null), nowRt = 50_000)
        assertEquals(listOf(48_000L, 49_000L, 50_000L), rt)
    }

    @Test
    fun missingTimeFollowsTheNearestNativePointOfTheBatch() {
        val rt = LocationSource.monotonicTimes(listOf(1_000L, 2_000L, 3_000L), listOf(null, 7_000L, null), nowRt = 50_000)
        assertEquals(listOf(6_000L, 7_000L, 8_000L), rt)
    }

    @Test
    fun aBatchIsNotRejectedAsOutOfOrder() {
        val walls = (0 until 5).map { 1_000L * it }
        val rts = LocationSource.monotonicTimes(walls, walls.map { null }, nowRt = 100_000)
        val f = GpsFilter()
        val accepted = rts.mapIndexed { i, rt -> f.offer(Fix(walls[i], 59.9 + i * 3.0 / 111_000, 30.3, 5f, rtMs = rt)) }
            .count { it != null }
        assertEquals(5, accepted)
        assertTrue(f.stats.rejectedOrder == 0)
    }
}
