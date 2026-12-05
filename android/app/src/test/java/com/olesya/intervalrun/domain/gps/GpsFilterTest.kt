package com.olesya.intervalrun.domain.gps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.PI

class GpsFilterTest {
    private val lat0 = 59.9
    private val lon0 = 30.3
    private val mPerDegLat = 6_371_000.0 * PI / 180.0

    /** Fix displaced [northM] metres north and [eastM] metres east of the origin. */
    private fun fix(tMs: Long, northM: Double, eastM: Double = 0.0, acc: Float = 5f) = Fix(
        tMs,
        lat0 + northM / mPerDegLat,
        lon0 + eastM / (mPerDegLat * cos(Math.toRadians(lat0))),
        acc,
    )

    @Test
    fun dropsInaccurate() {
        assertNull(GpsFilter().offer(fix(0, 0.0, acc = 40f)))
    }

    @Test
    fun dropsJump() {
        val f = GpsFilter()
        var total = 0.0
        var accepted = 0
        for (i in 0 until 60) {
            // 1 point/s at 2.8 m/s; point 30 is 5 km away (the jump)
            val north = if (i == 30) 5_000.0 else i * 2.8
            val r = f.offer(fix(i * 1000L, north))
            if (i == 30) assertNull(r)
            if (r != null) { total += r.deltaM; accepted++ }
        }
        assertEquals(59, accepted)
        assertEquals(168.0, total, 10.0)
    }

    @Test
    fun firstPointZeroDelta() {
        val r = GpsFilter().offer(fix(0, 0.0))
        assertNotNull(r)
        assertEquals(0.0, r!!.deltaM, 0.0)
    }

    @Test
    fun resetStartsNewBase() {
        val f = GpsFilter()
        f.offer(fix(0, 0.0))
        f.offer(fix(1000, 2.8))
        f.reset()
        val r = f.offer(fix(2000, 300.0))
        assertNotNull(r)
        assertEquals(0.0, r!!.deltaM, 0.0)
    }

    @Test
    fun longGapCreditsOnlyAPlausibleStraightLine() {
        // 150 м за 45 с = 3,3 м/с — правдоподобно: провал (> maxGapMs) засчитывается по прямой, а не теряется.
        val f = GpsFilter()
        f.offer(fix(0, 0.0))
        val r = f.offer(fix(45_000, 150.0))
        assertNotNull(r)
        assertEquals(150.0, r!!.deltaM, 1.0)
        // 300 м за 40 с = 7,5 м/с — неправдоподобно для бега: новая опора без метров.
        val g = GpsFilter()
        g.offer(fix(0, 0.0))
        val r2 = g.offer(fix(40_000, 300.0))
        assertNotNull(r2)
        assertEquals(0.0, r2!!.deltaM, 0.0)
        // 200 м за 40 с = 5 м/с — выше 4,5 м/с: без метров.
        val h = GpsFilter()
        h.offer(fix(0, 0.0))
        assertEquals(0.0, h.offer(fix(40_000, 200.0, acc = 20f))!!.deltaM, 0.0)
        // «Телепорт»: 120 м за 40 с (3 м/с), но закрывающая точка с точностью 40 м — без метров.
        val k = GpsFilter()
        k.offer(fix(0, 0.0))
        assertEquals(0.0, k.offer(fix(40_000, 120.0, acc = 40f))!!.deltaM, 0.0)
        // Та же, но 30 м — засчитана.
        val m = GpsFilter()
        m.offer(fix(0, 0.0))
        assertEquals(120.0, m.offer(fix(40_000, 120.0, acc = 30f))!!.deltaM, 1.0)
    }

    @Test
    fun accuracyDipMidRunKeepsTheDistance() {
        // Ревью части H: после одной точки 12 м порог сужался до 25 м, затем 27–34 м отбрасывались 30 с,
        // и провал > 30 с сбрасывался с нулём — терялось ~30 с дистанции на каждой просадке.
        val f = GpsFilter()
        var total = 0.0
        val n = 200
        for (i in 0 until n) {
            val acc = when (i) {
                in 60 until 110 -> 27f + (i % 8) // 27–34 м
                else -> 12f
            }
            // Точки раз в 1,3 с (как у fused при чужом приложении): 30-секундная граница не совпадает с точкой.
            f.offer(rtFix(i * 1300L, i * 3.9, acc))?.let { total += it.deltaM }
        }
        val truth = (n - 1) * 3.9
        assertTrue("total=$total of $truth", total >= truth * 0.95)
    }

    @Test
    fun gateNeverNarrowsBelowThirtyMetres() {
        val f = GpsFilter()
        for (i in 0 until 30) assertNotNull(f.offer(rtFix(i * 1000L, i * 3.0, 4f)))
        assertNotNull(f.offer(rtFix(30_000, 90.0, 29f)))
    }

    @Test
    fun smoothingReducesZigzag() {
        val f = GpsFilter()
        var total = 0.0
        // 100 m straight line, 10 m steps every 5 s (raw zigzag path would be ~141 m), lateral zigzag of +-5 m
        for (i in 0..10) {
            val east = if (i % 2 == 0) 5.0 else -5.0
            val r = f.offer(fix(i * 5000L, i * 10.0, east))
            assertNotNull(r)
            total += r!!.deltaM
        }
        assertTrue("total=$total", total < 115.0)
        assertTrue("total=$total", total > 80.0)
    }

    // --- Поле 5 (13/13b): пачки, дубли, порядок, плохой первый фикс, медленно улучшающаяся точность ---

    /** Фикс с монотонным временем [rtMs] (elapsedRealtime) и произвольным «настенным» [wallMs]. */
    private fun rtFix(rtMs: Long, northM: Double, acc: Float = 5f, wallMs: Long = rtMs) =
        fix(wallMs, northM, acc = acc).copy(rtMs = rtMs)

    @Test
    fun duplicatesInABatchAreDroppedButTheTrackContinues() {
        val f = GpsFilter()
        var total = 0.0
        for (i in 0 until 30) {
            val p = rtFix(i * 1000L, i * 3.0)
            // Пачка: каждый фикс приходит дважды (как при двух подписчиках на GPS).
            f.offer(p)?.let { total += it.deltaM }
            assertNull(f.offer(p))
        }
        assertEquals(87.0, total, 5.0)
        assertEquals(30, f.stats.accepted)
        assertEquals(30, f.stats.rejectedOrder)
    }

    @Test
    fun wallClockFromTheFutureDoesNotFreezeTheFilter() {
        // Сетевой фикс со временем системы, ушедшей на 10 мин вперёд, потом GPS-фиксы с верным временем.
        val f = GpsFilter()
        assertNotNull(f.offer(rtFix(0, 0.0, wallMs = 600_000)))
        var total = 0.0
        for (i in 1..60) f.offer(rtFix(i * 1000L, i * 3.0, wallMs = i * 1000L))?.let { total += it.deltaM }
        assertEquals(180.0, total, 10.0)
    }

    @Test
    fun withoutMonotonicTimeAFutureAnchorIsReplaced() {
        val f = GpsFilter()
        assertNotNull(f.offer(fix(600_000, 0.0)))
        var accepted = 0
        var total = 0.0
        for (i in 1..60) f.offer(fix(i * 1000L, i * 3.0))?.let { accepted++; total += it.deltaM }
        assertTrue("accepted=$accepted", accepted >= 50)
        assertTrue("total=$total", total > 140.0)
    }

    @Test
    fun outOfOrderPointIsDroppedOnly() {
        val f = GpsFilter()
        var total = 0.0
        val order = listOf(0, 1, 2, 4, 3, 5, 6, 7, 8, 9, 10)
        for (i in order) f.offer(rtFix(i * 1000L, i * 3.0))?.let { total += it.deltaM }
        assertEquals(30.0, total, 4.0)
        assertEquals(1, f.stats.rejectedOrder)
    }

    @Test
    fun badFirstFixIsReAnchoredInsteadOfRejectingForever() {
        // Первый фикс (точность 20 м) — в 300 м от правды; дальше она бежит 3 м/с.
        val f = GpsFilter()
        assertNotNull(f.offer(rtFix(0, 300.0, acc = 20f)))
        var total = 0.0
        var lastAccepted = -1
        for (i in 1..120) f.offer(rtFix(i * 1000L, i * 3.0))?.let { total += it.deltaM; lastAccepted = i }
        assertEquals(120, lastAccepted)
        // Пропало максимум несколько секунд в начале, а не километр.
        assertTrue("total=$total", total > 340.0 && total < 370.0)
        assertTrue(f.stats.reanchors >= 1)
    }

    @Test
    fun startAcceptsThirtyMetres() {
        val f = GpsFilter()
        assertNotNull(f.offer(rtFix(0, 0.0, acc = 29f)))
    }

    @Test
    fun slowlyImprovingAccuracyStartsCountingEarly() {
        // Холодный старт: 60 с точность 45 м, потом 35, 28, 20, 12 м по 30 с.
        val f = GpsFilter()
        var firstAcceptedAt: Int? = null
        var total = 0.0
        for (i in 0 until 210) {
            val acc = when {
                i < 60 -> 45f
                i < 90 -> 35f
                i < 120 -> 28f
                i < 150 -> 20f
                else -> 12f
            }
            f.offer(rtFix(i * 1000L, i * 3.0, acc))?.let {
                if (firstAcceptedAt == null) firstAcceptedAt = i
                total += it.deltaM
            }
        }
        val first = firstAcceptedAt!!
        // Ждём не больше минуты, а не до первой точки лучше 25 м (150 с).
        assertTrue("first=$first", first <= 60)
        assertTrue("total=$total", total > (209 - first) * 3.0 - 30)
    }

    @Test
    fun goodAccuracyTightensTheGateAgain() {
        val f = GpsFilter()
        for (i in 0 until 10) assertNotNull(f.offer(rtFix(i * 1000L, i * 3.0, 8f)))
        // Сразу после хороших точек 40 м — шум, не трек.
        assertNull(f.offer(rtFix(10_000, 30.0, 40f)))
        assertEquals(1, f.stats.rejectedAccuracy)
    }

    @Test
    fun statsCountEveryPoint() {
        val f = GpsFilter()
        f.offer(rtFix(0, 0.0, 90f))
        f.offer(rtFix(1000, 0.0, 5f))
        f.offer(rtFix(1000, 0.0, 5f))
        f.offer(rtFix(2000, 3.0, 5f))
        assertEquals(4, f.stats.received)
        assertEquals(2, f.stats.accepted)
        assertEquals(1, f.stats.rejectedAccuracy)
        assertEquals(1, f.stats.rejectedOrder)
        assertEquals(0, f.stats.rejectedJump)
    }
}
