package com.olesya.intervalrun.run

import com.olesya.intervalrun.domain.gps.Fix
import com.olesya.intervalrun.domain.gps.GpsDiagnostics
import com.olesya.intervalrun.domain.gps.LocationAccess
import com.olesya.intervalrun.domain.gps.Reject
import com.olesya.intervalrun.domain.gps.SourceMerge
import com.olesya.intervalrun.domain.gps.SourceMerge.Admit
import com.olesya.intervalrun.domain.run.WorkoutRunner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Правки 6 (8–9): два источника сразу, редкая переподписка, «GPS потерян», только примерная геолокация. */
class RunSessionGpsTest {
    private val start = 1_000_000L

    /** Градусов широты в метре и градусов долготы в метре на широте Петербурга. */
    private val latM = 1.0 / 111_320.0
    private val lonM = 1.0 / (111_320.0 * Math.cos(Math.toRadians(59.9)))

    private fun fused(rt: Long, acc: Float = 12f, north: Double = 0.0, east: Double = 0.0) =
        Fix(rt, 59.9 + north * latM, 30.3 + east * lonM, acc, rtMs = rt, provider = "fused")

    private fun gps(rt: Long, acc: Float = 8f, north: Double = 0.0, east: Double = 0.0) =
        Fix(rt, 59.9 + north * latM, 30.3 + east * lonM, acc, rtMs = rt, provider = "gps")

    private fun SourceMerge.accepted(fix: Fix): Admit = admit(fix).also { if (it != Admit.SKIP) onResult(fix, accepted = true) }

    /** Как в сервисе: слияние → фильтр → обратная связь «принята ли». */
    private fun feed(r: WorkoutRunner, l: RunSessionLogic, fix: Fix) {
        when (val a = l.admit(fix)) {
            Admit.SKIP -> r.noteSkippedFix(fix)
            else -> {
                val before = r.gpsDiagnostics().accepted
                r.onFix(fix, sourceSwitch = a == Admit.SWITCH)
                l.onFix(start + (fix.rtMs ?: 0), accepted = r.gpsDiagnostics().accepted > before, fix = fix)
            }
        }
    }

    private fun session(): Pair<WorkoutRunner, RunSessionLogic> {
        val r = WorkoutRunner(null, start)
        r.onTick(start)
        return r to RunSessionLogic(start, announceSearchingGps = true)
    }

    // --- слияние двух источников: главный источник «липкий» ---

    @Test
    fun firstAcceptedSourceLeadsAndTheOtherIsSkipped() {
        val m = SourceMerge()
        assertEquals(Admit.PASS, m.accepted(fused(1_000)))
        // Одинокая точка сырого GPS не глушит fused и сама в трек не идёт (ревью, пункт 2).
        assertEquals(Admit.SKIP, m.admit(gps(1_500)))
        for (s in 2..20) assertEquals(Admit.PASS, m.accepted(fused(s * 1000L)))
    }

    @Test
    fun beforeAnythingIsAcceptedBothSourcesAreOffered() {
        val m = SourceMerge()
        assertEquals(Admit.PASS, m.admit(gps(1_000, acc = 120f)))
        m.onResult(gps(1_000, acc = 120f), accepted = false)
        assertEquals(Admit.PASS, m.admit(fused(1_500, acc = 90f)))
    }

    @Test
    fun otherSourceTakesOverOnlyAfterSixSecondsOfSilenceAndOnlyWhenAccepted() {
        val m = SourceMerge()
        m.accepted(gps(1_000))
        assertEquals(Admit.SKIP, m.admit(fused(5_000)))
        assertEquals(Admit.SKIP, m.admit(fused(7_000)))
        val f = fused(7_001, acc = 80f)
        assertEquals(Admit.SWITCH, m.admit(f))
        // Фильтр её отбросил (грубая) — главный по-прежнему GPS.
        m.onResult(f, accepted = false)
        assertEquals(Admit.PASS, m.admit(gps(7_500)))
        val f2 = fused(8_000)
        assertEquals(Admit.SWITCH, m.admit(f2))
        m.onResult(f2, accepted = true)
        assertEquals(Admit.PASS, m.admit(fused(9_000)))
        assertEquals(Admit.SKIP, m.admit(gps(9_500)))
    }

    @Test
    fun rejectedGpsFixesDoNotKeepGpsAlive() {
        // Ревью, пункт 1: точка GPS 31–50 м «годная» по старому правилу, но фильтр её отбрасывает.
        val m = SourceMerge()
        m.accepted(gps(1_000))
        for (s in 2..7) {
            val g = gps(s * 1000L, acc = 40f)
            assertEquals(Admit.PASS, m.admit(g))
            m.onResult(g, accepted = false)
        }
        assertEquals(Admit.SWITCH, m.admit(fused(7_500)))
    }

    @Test
    fun clearlyBetterSourceTakesOverAfterThreeFixesInARow() {
        val m = SourceMerge()
        m.accepted(gps(1_000, acc = 40f))
        m.accepted(gps(2_000, acc = 40f))
        assertEquals(Admit.SKIP, m.admit(fused(2_100, acc = 12f)))
        m.accepted(gps(3_000, acc = 40f))
        assertEquals(Admit.SKIP, m.admit(fused(3_100, acc = 12f)))
        m.accepted(gps(4_000, acc = 40f))
        assertEquals(Admit.SWITCH, m.accepted(fused(4_100, acc = 12f)))
        assertEquals(Admit.SKIP, m.admit(gps(5_000, acc = 40f)))
        // Чуть лучше (меньше чем на 10 м) — не повод прыгать между источниками.
        for (s in 6..12) {
            m.accepted(fused(s * 1000L, acc = 12f))
            assertEquals(Admit.SKIP, m.admit(gps(s * 1000L + 300, acc = 8f)))
        }
    }

    @Test
    fun betterFixesWithPausesBetweenThemDoNotTakeOver() {
        val m = SourceMerge()
        for (s in 1..30) {
            m.accepted(fused(s * 1000L, acc = 25f))
            if (s % 4 == 0) assertEquals(Admit.SKIP, m.admit(gps(s * 1000L + 300, acc = 8f)))
        }
    }

    @Test
    fun lateFixOfTheOtherSourceIsSkipped() {
        val m = SourceMerge()
        m.accepted(gps(20_000))
        assertEquals(Admit.SKIP, m.admit(fused(9_000)))
    }

    // --- оба потока через фильтр ---

    @Test
    fun gps40mAndFused12mKeepThePreciseFusedTrack() {
        val (r, l) = session()
        for (s in 0 until 120) {
            feed(r, l, gps(s * 1000L, acc = 40f, north = s * 3.0))
            feed(r, l, fused(s * 1000L + 500, acc = 12f, north = (s + 0.5) * 3.0))
            assertEquals(GpsSignal.NONE, l.gpsSignal(start + s * 1000L + 900, paused = false))
        }
        val d = r.gpsDiagnostics()
        assertEquals(120, d.acceptedBy["fused"])
        assertEquals(null, d.acceptedBy["gps"])
        assertEquals(0, d.sourceSwitches)
        assertEquals(357.0, r.state.totalMeters, 357.0 * 0.03)
    }

    @Test
    fun twoHealthyStreamsGiveOneTrackWithoutDoubleMeters() {
        val (r, l) = session()
        // 60 с бега 3 м/с: оба источника каждую секунду, дорожки разнесены на 15 м.
        for (s in 0 until 60) {
            feed(r, l, gps(s * 1000L, north = s * 3.0, east = 15.0))
            feed(r, l, fused(s * 1000L + 500, north = (s + 0.5) * 3.0))
        }
        val d = r.gpsDiagnostics()
        assertEquals(60, d.accepted)
        assertEquals(mapOf("gps" to 60), d.acceptedBy)
        assertEquals(120, d.received)
        assertEquals(60, d.skipped)
        assertEquals(mapOf("gps" to 60, "fused" to 60), d.providers)
        assertEquals(0, d.rejectedOrder)
        assertEquals(0, d.sourceSwitches)
        assertEquals(177.0, r.state.totalMeters, 6.0)
    }

    @Test
    fun standingStillWithAlternatingSourcesFifteenMetersApartAddsNoDistance() {
        val (r, l) = session()
        // 10 минут на месте: источники сменяют друг друга каждые 10 с и расходятся на 15 м (ревью, пункт 2).
        for (s in 0 until 600) {
            if ((s / 10) % 2 == 0) feed(r, l, fused(s * 1000L, acc = 15f)) else feed(r, l, gps(s * 1000L, acc = 8f, east = 15.0))
        }
        assertTrue("switches ${r.gpsDiagnostics().sourceSwitches}", r.gpsDiagnostics().sourceSwitches >= 20)
        assertEquals(0.0, r.state.totalMeters, 5.0)
    }

    @Test
    fun standingStillWithLonelyGpsFixesAddsNoDistance() {
        val (r, l) = session()
        for (s in 0 until 600) {
            feed(r, l, fused(s * 1000L, acc = 20f))
            if (s % 7 == 0) feed(r, l, gps(s * 1000L + 400, acc = 6f, east = 15.0))
        }
        assertEquals(0, r.gpsDiagnostics().sourceSwitches)
        assertEquals(0.0, r.state.totalMeters, 1.0)
    }

    @Test
    fun movingWithAlternatingSourcesKeepsTheTruePath() {
        val (r, l) = session()
        // 20 минут 3 м/с = 3597 м; источники меняются каждую минуту, дорожки разнесены на 15 м.
        for (s in 0 until 1200) {
            if ((s / 60) % 2 == 0) feed(r, l, fused(s * 1000L, north = s * 3.0)) else feed(r, l, gps(s * 1000L, north = s * 3.0, east = 15.0))
        }
        assertEquals(19, r.gpsDiagnostics().sourceSwitches)
        val truth = 1199 * 3.0
        assertEquals(truth, r.state.totalMeters, truth * 0.03)
    }

    @Test
    fun coarseFusedWithSparseGpsCountsTheGpsPath() {
        val (r, l) = session()
        // Как в её пробежке: fused — грубые сетевые 80 м каждую секунду, сырой GPS — годная точка раз в 5 с.
        for (s in 0 until 600) {
            feed(r, l, fused(s * 1000L, acc = 80f, north = s * 3.0, east = 40.0))
            if (s % 5 == 0) feed(r, l, gps(s * 1000L + 200, north = s * 3.0))
        }
        val d = r.gpsDiagnostics()
        assertEquals(120, d.acceptedBy["gps"])
        assertEquals(null, d.acceptedBy["fused"])
        assertEquals(600, d.coarseFused)
        val truth = 595 * 3.0
        assertEquals(truth, r.state.totalMeters, truth * 0.03)
    }

    // --- повторное ревью: метры при смене источника, слабый главный ---

    @Test
    fun switchTenSecondsAfterStartKeepsTheMetersOfTheGap() {
        val (r, l) = session()
        // Старт: 3 точки fused, дальше он грубый (80 м); сырой GPS «холодный» — годен только с 20-й секунды, в 10 м сбоку.
        // Скорость фильтру ещё неизвестна — раньше за промежуток до смены не засчитывалось ничего.
        for (s in 0 until 60) {
            feed(r, l, fused(s * 1000L, acc = if (s < 3) 12f else 80f, north = s * 3.0))
            if (s >= 20) feed(r, l, gps(s * 1000L + 300, north = (s + 0.3) * 3.0, east = 10.0))
        }
        assertEquals(1, r.gpsDiagnostics().sourceSwitches)
        val truth = 59.3 * 3.0
        assertTrue("total ${r.state.totalMeters}", r.state.totalMeters in (truth - 25.0)..(truth + 3.0))
        // Без засчитанного промежутка (18 секунд бега) было бы около 117 м.
        assertTrue("total ${r.state.totalMeters}", r.state.totalMeters > 140.0)
    }

    @Test
    fun switchAtTheStartOfAFastSegmentIsNotCreditedByTheSlowPaceOnly() {
        val (r, l) = session()
        // Минута трусцой 2 м/с на fused, потом ускорение 4,4 м/с — и тут же fused становится грубым; GPS подхватывает через 11 с.
        fun north(s: Double) = if (s <= 60) s * 2.0 else 120.0 + (s - 60) * 4.4
        for (s in 0 until 120) {
            feed(r, l, fused(s * 1000L, acc = if (s <= 60) 12f else 80f, north = north(s.toDouble())))
            if (s > 70) feed(r, l, gps(s * 1000L + 300, north = north(s + 0.3), east = 10.0))
        }
        assertEquals(1, r.gpsDiagnostics().sourceSwitches)
        val truth = north(119.3)
        // По одной «трусце» (2 м/с × 11 с) промежуток дал бы 23 м из 50; теперь — расстояние по прямой минус допуск.
        assertTrue("total ${r.state.totalMeters}", r.state.totalMeters in (truth - 25.0)..(truth + 3.0))
        assertTrue("total ${r.state.totalMeters}", r.state.totalMeters > 355.0)
    }

    @Test
    fun switchCreditIsBoundedByRunningSpeed() {
        val (r, l) = session()
        for (s in 0..10) feed(r, l, fused(s * 1000L, north = s * 3.0))
        // GPS «подхватывает» через 7 с в 300 м от последней точки: столько не пробежать — засчитывается не больше 4,5 м/с.
        for (s in 17..20) feed(r, l, gps(s * 1000L, north = 330.0 + (s - 17) * 3.0))
        assertTrue("total ${r.state.totalMeters}", r.state.totalMeters < 30.0 + 7 * 4.5 + 10.0)
    }

    @Test
    fun weakLeaderGivesWayToAHealthySecondSource() {
        // Главный принят раз в 5 с — «жив» по старому правилу и на всю пробежку закрывал здоровый источник 1 Гц.
        val m = SourceMerge()
        m.accepted(gps(0))
        var switchedAt = -1L
        for (t in 500L..20_000L step 500) {
            val fix = if (t % 5000 == 0L) gps(t) else if (t % 1000 == 500L) fused(t) else continue
            val a = m.accepted(fix)
            if (a == Admit.SWITCH && switchedAt < 0) switchedAt = t
        }
        // Первые 6 с — фора новому главному, потом слабый уступает.
        assertEquals(6_500L, switchedAt)
        // Дальше редкие точки GPS здоровому fused не мешают.
        for (t in 21_000L..40_000L step 1000) {
            assertEquals(Admit.PASS, m.accepted(fused(t)))
            if (t % 5000 == 0L) assertEquals(Admit.SKIP, m.admit(gps(t + 200)))
        }
    }

    @Test
    fun weakLeaderStaysWhenTheSecondSourceIsNoBetter() {
        val m = SourceMerge()
        m.accepted(gps(0))
        // Оба редкие (раз в 5 с): качаться между ними незачем.
        for (t in 5_000L..60_000L step 5000) {
            assertEquals(Admit.PASS, m.accepted(gps(t)))
            assertEquals(Admit.SKIP, m.admit(fused(t + 2_500)))
        }
    }

    @Test
    fun sparseGpsLeaderDoesNotBlockHealthyFusedForTheWholeRun() {
        val (r, l) = session()
        for (s in 0 until 300) {
            if (s % 5 == 0) feed(r, l, gps(s * 1000L, north = s * 3.0, east = 10.0))
            feed(r, l, fused(s * 1000L + 500, north = (s + 0.5) * 3.0))
        }
        val d = r.gpsDiagnostics()
        assertEquals(1, d.sourceSwitches)
        assertTrue("fused ${d.acceptedBy}", (d.acceptedBy["fused"] ?: 0) >= 290)
        val truth = 299.5 * 3.0
        assertEquals(truth, r.state.totalMeters, truth * 0.03)
    }

    // --- диагностика ---

    @Test
    fun diagnosticsCountAcceptedPerSourceAndCoarseFused() {
        var d = GpsDiagnostics()
        d = d.record(fused(1_000, acc = 80f), 1, Reject.ACCURACY, false)
        d = d.record(fused(2_000, acc = 50f), 2, null, false)
        d = d.record(gps(3_000), 3, null, false)
        d = d.skipped(fused(3_500, acc = 51f))
        assertEquals(mapOf("fused" to 1, "gps" to 1), d.acceptedBy)
        assertEquals(2, d.coarseFused)
        assertEquals(1, d.skipped)
        assertEquals(4, d.received)
        d = d.resubscribed(61).resubscribed(181).environment(fineLocation = true, batteryExempt = false)
        assertEquals(2, d.resubscribes)
        assertEquals(listOf(61, 181), d.resubscribeSecs)
        assertEquals(true, d.fineLocation)
        assertEquals(false, d.batteryExempt)
    }

    // --- переподписка с нарастающей паузой ---

    @Test
    fun resubscribeBacksOffOneTwoFiveTenMinutes() {
        val l = RunSessionLogic(start, announceSearchingGps = true)
        val fired = (0..(40 * 60)).filter { l.shouldResubscribe(start + it * 1000L, paused = false) }
        // 1 мин → +2 → +5 → +10 → +10 → +10 мин: за 40 минут тишины — шесть, а не сорок.
        assertEquals(listOf(60, 180, 480, 1080, 1680, 2280), fired)
    }

    @Test
    fun acceptedPointResetsTheBackoff() {
        val l = RunSessionLogic(start, announceSearchingGps = true)
        assertTrue(l.shouldResubscribe(start + 60_000, paused = false))
        assertFalse(l.shouldResubscribe(start + 120_000, paused = false))
        l.onFix(start + 130_000, accepted = true)
        assertFalse(l.shouldResubscribe(start + 189_999, paused = false))
        assertTrue(l.shouldResubscribe(start + 190_000, paused = false))
    }

    @Test
    fun rejectedPointsDoNotResetTheBackoff() {
        val l = RunSessionLogic(start, announceSearchingGps = true)
        assertTrue(l.shouldResubscribe(start + 60_000, paused = false))
        for (s in 61..179) {
            l.onFix(start + s * 1000L, accepted = false)
            assertFalse(l.shouldResubscribe(start + s * 1000L, paused = false))
        }
        assertTrue(l.shouldResubscribe(start + 180_000, paused = false))
    }

    @Test
    fun elevenMinuteHoleGivesThreeResubscribesNotEleven() {
        val l = RunSessionLogic(start, announceSearchingGps = true)
        l.onFix(start, accepted = true)
        val n = (1..(11 * 60)).count { l.shouldResubscribe(start + it * 1000L, paused = false) }
        assertEquals(3, n)
    }

    // --- «GPS потерян» ---

    @Test
    fun gpsLostAfterThirtySecondsSaidOnceAndBackOnlyAfterThreePointsInTenSeconds() {
        val l = RunSessionLogic(start, announceSearchingGps = true)
        l.onFix(start + 1_000, accepted = true)
        assertEquals(GpsSignal.NONE, l.gpsSignal(start + 31_000, paused = false))
        assertFalse(l.gpsLost)
        // Отброшенные точки (грубые) сигнал не «возвращают».
        l.onFix(start + 31_000, accepted = false)
        assertEquals(GpsSignal.LOST, l.gpsSignal(start + 31_001, paused = false))
        assertTrue(l.gpsLost)
        for (s in 32..300) assertEquals(GpsSignal.NONE, l.gpsSignal(start + s * 1000L, paused = false))
        assertTrue(l.gpsLost)
        // Первая принятая: плашка на экране уходит сразу, голос ждёт, что сигнал и правда держится.
        l.onFix(start + 301_000, accepted = true)
        assertFalse(l.gpsLost)
        assertEquals(GpsSignal.NONE, l.gpsSignal(start + 301_000, paused = false))
        l.onFix(start + 302_000, accepted = true)
        assertEquals(GpsSignal.NONE, l.gpsSignal(start + 302_000, paused = false))
        l.onFix(start + 303_000, accepted = true)
        assertEquals(GpsSignal.BACK, l.gpsSignal(start + 303_000, paused = false))
        assertEquals(GpsSignal.NONE, l.gpsSignal(start + 304_000, paused = false))
    }

    @Test
    fun onePointEveryFortySecondsDoesNotMakeTheVoiceLoop() {
        // Ревью, пункт 3: раньше — «вернулся» / «потерян» по кругу.
        val l = RunSessionLogic(start, announceSearchingGps = true)
        l.onFix(start, accepted = true)
        val said = mutableListOf<GpsSignal>()
        var plateFlips = 0
        var plate = false
        for (s in 1..1200) {
            if (s % 40 == 0) l.onFix(start + s * 1000L, accepted = true)
            l.gpsSignal(start + s * 1000L, paused = false).let { if (it != GpsSignal.NONE && it != GpsSignal.LOST_SILENT) said += it }
            if (l.gpsLost != plate) { plate = l.gpsLost; plateFlips++ }
        }
        assertEquals(listOf(GpsSignal.LOST), said)
        // Плашка на экране при этом честно мигает вслед за сигналом.
        assertTrue(plateFlips > 10)
    }

    @Test
    fun lostIsNotSpokenMoreOftenThanOnceInTwoMinutes() {
        val l = RunSessionLogic(start, announceSearchingGps = true)
        val said = mutableListOf<Pair<Int, GpsSignal>>()
        var counted = 0
        // Сигнал рвётся: 5 с точек, 40 с тишины, и так 6 минут.
        for (s in 0..360) {
            if (s % 45 < 5) l.onFix(start + s * 1000L, accepted = true)
            val sig = l.gpsSignal(start + s * 1000L, paused = false)
            if (sig == GpsSignal.LOST || sig == GpsSignal.LOST_SILENT) counted++
            if (sig != GpsSignal.NONE && sig != GpsSignal.LOST_SILENT) said += s to sig
        }
        val lost = said.filter { it.second == GpsSignal.LOST || it.second == GpsSignal.LOST_VOICE_ONLY }.map { it.first }
        assertTrue("lost at $lost", lost.size >= 2)
        assertTrue(lost.zipWithNext().all { (a, b) -> b - a >= 120 })
        // «Вернулся» — только после сказанного «потерян», по одному на каждое.
        assertTrue(said.map { it.second }.zipWithNext().none { (a, b) -> a == GpsSignal.BACK && b == GpsSignal.BACK })
        assertEquals(GpsSignal.LOST, said.first().second)
        // Каждая потеря посчитана ровно один раз, сказана или нет.
        assertEquals(8, counted)
    }

    @Test
    fun gpsNotLostBeforeFirstPointOrOnPause() {
        val l = RunSessionLogic(start, announceSearchingGps = true)
        // До первой принятой — это «Ищу GPS…», а не потеря.
        assertEquals(GpsSignal.NONE, l.gpsSignal(start + 120_000, paused = false))
        l.onFix(start + 121_000, accepted = true)
        // Пауза: точки не принимаются по определению.
        assertEquals(GpsSignal.NONE, l.gpsSignal(start + 200_000, paused = true))
        assertFalse(l.gpsLost)
        l.onResumed(start + 200_000)
        assertEquals(GpsSignal.NONE, l.gpsSignal(start + 229_000, paused = false))
        assertEquals(GpsSignal.LOST, l.gpsSignal(start + 230_001, paused = false))
    }

    @Test
    fun lossWhileLocationIsOffIsCountedButNeverSpokenAndNeitherIsTheReturn() {
        val l = RunSessionLogic(start, announceSearchingGps = true)
        l.onFix(start + 1_000, accepted = true)
        assertEquals(LocationAction.ANNOUNCE_GPS_OFF, l.onLocationEnabled(false, start + 2_000))
        // «Геолокация выключена» уже сказано — про то же второй раз не говорим, но потеря посчитана и видна на экране.
        assertEquals(GpsSignal.LOST_SILENT, l.gpsSignal(start + 40_000, paused = false))
        assertTrue(l.gpsLost)
        assertEquals(LocationAction.RESUBSCRIBE, l.onLocationEnabled(true, start + 50_000))
        // Сигнал вернулся сразу: «потерян» не звучало — не звучит и «вернулся» (ревью, замечание a).
        for (s in 51..60) {
            l.onFix(start + s * 1000L, accepted = true)
            assertEquals(GpsSignal.NONE, l.gpsSignal(start + s * 1000L, paused = false))
        }
        assertFalse(l.gpsLost)
    }

    @Test
    fun weakReturnThenLongLossIsAnnouncedAgain() {
        // Повторное ревью, пункт 5: «вернулся» не прозвучало (точки редкие), и вторая потеря раньше молчала.
        val l = RunSessionLogic(start, announceSearchingGps = true)
        l.onFix(start, accepted = true)
        val said = mutableListOf<Pair<Int, GpsSignal>>()
        for (s in 1..600) {
            // С 100-й по 200-ю секунду — одна точка в 6 с: сигнал есть, но «вернулся» не заслужил.
            if (s in 100..200 && s % 6 == 0) l.onFix(start + s * 1000L, accepted = true)
            val sig = l.gpsSignal(start + s * 1000L, paused = false)
            if (sig == GpsSignal.LOST || sig == GpsSignal.LOST_VOICE_ONLY || sig == GpsSignal.BACK) said += s to sig
        }
        assertEquals(listOf(31 to GpsSignal.LOST, 229 to GpsSignal.LOST), said)
    }

    @Test
    fun backIsNotSpokenOnPause() {
        val l = RunSessionLogic(start, announceSearchingGps = true)
        l.onFix(start, accepted = true)
        assertEquals(GpsSignal.LOST, l.gpsSignal(start + 31_000, paused = false))
        for (s in 40..42) l.onFix(start + s * 1000L, accepted = true)
        // Пауза нажата в ту же секунду: «вернулся» на паузе не звучит, а после снятия — звучит.
        assertEquals(GpsSignal.NONE, l.gpsSignal(start + 42_000, paused = true))
        assertEquals(GpsSignal.NONE, l.gpsSignal(start + 50_000, paused = true))
        l.onResumed(start + 55_000)
        for (s in 56..58) l.onFix(start + s * 1000L, accepted = true)
        assertEquals(GpsSignal.BACK, l.gpsSignal(start + 58_000, paused = false))
    }

    // --- только примерная геолокация ---

    @Test
    fun coarseOnlyPermissionIsDetected() {
        assertEquals(LocationAccess.FINE, LocationAccess.of(fine = true, coarse = true))
        assertEquals(LocationAccess.COARSE_ONLY, LocationAccess.of(fine = false, coarse = true))
        assertEquals(LocationAccess.NONE, LocationAccess.of(fine = false, coarse = false))
        assertEquals(LocationAccess.FINE, LocationAccess.of(fine = true, coarse = false))
    }
}
