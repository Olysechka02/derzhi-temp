package com.olesya.intervalrun.run

import com.olesya.intervalrun.domain.model.Amount
import com.olesya.intervalrun.domain.model.BlockKind
import com.olesya.intervalrun.domain.model.Segment
import com.olesya.intervalrun.domain.model.intervalPlan
import com.olesya.intervalrun.domain.model.segments
import com.olesya.intervalrun.domain.run.RunEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class RunSessionLogicTest {
    private val start = 1_000_000L

    @Test
    fun searchingGpsAnnouncedOnceAfterFiveSecondsWithoutFix() {
        val l = RunSessionLogic(start, announceSearchingGps = true)
        assertFalse(l.shouldAnnounceSearchingGps(start + 4_999, paused = false))
        assertTrue(l.shouldAnnounceSearchingGps(start + 5_000, paused = false))
        assertFalse(l.shouldAnnounceSearchingGps(start + 6_000, paused = false))
        assertFalse(l.shouldAnnounceSearchingGps(start + 60_000, paused = false))
    }

    @Test
    fun searchingGpsNotAnnouncedWhenFixArrived() {
        val l = RunSessionLogic(start, announceSearchingGps = true)
        l.onFix(start)
        assertFalse(l.shouldAnnounceSearchingGps(start + 5_000, paused = false))
        assertFalse(l.shouldAnnounceSearchingGps(start + 20_000, paused = false))
    }

    @Test
    fun searchingGpsNotAnnouncedWhilePausedButLaterIs() {
        val l = RunSessionLogic(start, announceSearchingGps = true)
        assertFalse(l.shouldAnnounceSearchingGps(start + 5_000, paused = true))
        assertTrue(l.shouldAnnounceSearchingGps(start + 9_000, paused = false))
    }

    @Test
    fun searchingGpsDisabled() {
        val l = RunSessionLogic(start, announceSearchingGps = false)
        assertFalse(l.shouldAnnounceSearchingGps(start + 10_000, paused = false))
    }

    @Test
    fun flushEveryTenSeconds() {
        val l = RunSessionLogic(start, announceSearchingGps = false)
        assertFalse(l.shouldFlush(start + 1_000))
        assertFalse(l.shouldFlush(start + 9_999))
        assertTrue(l.shouldFlush(start + 10_000))
        assertFalse(l.shouldFlush(start + 11_000))
        assertFalse(l.shouldFlush(start + 19_999))
        assertTrue(l.shouldFlush(start + 20_500))
        assertFalse(l.shouldFlush(start + 30_000))
        assertTrue(l.shouldFlush(start + 30_500))
    }

    @Test
    fun explicitFlushRestartsTheTenSecondWindow() {
        val l = RunSessionLogic(start, announceSearchingGps = false)
        l.flushed(start + 7_000)
        assertFalse(l.shouldFlush(start + 10_000))
        assertTrue(l.shouldFlush(start + 17_000))
    }

    @Test
    fun notificationUpdatedAtMostEveryFiveSecondsAndOnlyWhenTextChanged() {
        val l = RunSessionLogic(start, announceSearchingGps = false)
        assertTrue(l.shouldUpdateNotification(start, "a"))
        assertFalse(l.shouldUpdateNotification(start + 1_000, "b"))
        assertFalse(l.shouldUpdateNotification(start + 4_999, "b"))
        assertTrue(l.shouldUpdateNotification(start + 5_000, "b"))
        assertFalse(l.shouldUpdateNotification(start + 20_000, "b"))
        assertTrue(l.shouldUpdateNotification(start + 21_000, "c"))
    }

    // --- геолокация выключена / включена, переподписка ---

    @Test
    fun locationTurnedOffAnnouncesGpsOffOncePerTransition() {
        val l = RunSessionLogic(start, announceSearchingGps = true)
        assertEquals(LocationAction.NONE, l.onLocationEnabled(true, start))
        assertEquals(LocationAction.ANNOUNCE_GPS_OFF, l.onLocationEnabled(false, start + 1_000))
        assertEquals(LocationAction.NONE, l.onLocationEnabled(false, start + 2_000)) // повторный broadcast
        assertEquals(LocationAction.RESUBSCRIBE, l.onLocationEnabled(true, start + 3_000))
        assertEquals(LocationAction.NONE, l.onLocationEnabled(true, start + 3_500))
        assertEquals(LocationAction.ANNOUNCE_GPS_OFF, l.onLocationEnabled(false, start + 4_000))
    }

    @Test
    fun startedWithLocationOffAnnouncesGpsOffAndNoSearching() {
        val l = RunSessionLogic(start, announceSearchingGps = true)
        assertEquals(LocationAction.ANNOUNCE_GPS_OFF, l.onLocationEnabled(false, start))
        assertFalse(l.shouldAnnounceSearchingGps(start + 5_000, paused = false))
        assertFalse(l.shouldAnnounceSearchingGps(start + 60_000, paused = false))
    }

    @Test
    fun reEnablingLocationResetsSearchingAnnouncement() {
        val l = RunSessionLogic(start, announceSearchingGps = true)
        assertTrue(l.shouldAnnounceSearchingGps(start + 5_000, paused = false))
        l.onFix(start + 6_000)
        l.onLocationEnabled(false, start + 10_000)
        assertEquals(LocationAction.RESUBSCRIBE, l.onLocationEnabled(true, start + 20_000))
        assertFalse(l.shouldAnnounceSearchingGps(start + 24_999, paused = false))
        assertTrue(l.shouldAnnounceSearchingGps(start + 25_000, paused = false))
        assertFalse(l.shouldAnnounceSearchingGps(start + 26_000, paused = false))
    }

    @Test
    fun reEnabledAndFixArrivedBeforeFiveSecondsNoSearching() {
        val l = RunSessionLogic(start, announceSearchingGps = false)
        l.onLocationEnabled(false, start)
        l.onLocationEnabled(true, start + 1_000)
        l.onFix(start + 2_000)
        assertFalse(l.shouldAnnounceSearchingGps(start + 10_000, paused = false))
    }

    @Test
    fun missedEnableBroadcastRecoveredByPeriodicCheck() {
        val l = RunSessionLogic(start, announceSearchingGps = true)
        assertEquals(LocationAction.ANNOUNCE_GPS_OFF, l.onLocationEnabled(false, start + 1_000))
        // Ежесекундная проверка из tick(): пока выключено — ничего, повторов нет.
        for (t in 2..9) assertEquals(LocationAction.NONE, l.onLocationEnabled(false, start + t * 1_000L))
        // Broadcast о включении потерян (OEM) — первая же периодическая проверка видит включение.
        assertEquals(LocationAction.RESUBSCRIBE, l.onLocationEnabled(true, start + 10_000))
        for (t in 11..20) assertEquals(LocationAction.NONE, l.onLocationEnabled(true, start + t * 1_000L))
        assertTrue(l.shouldAnnounceSearchingGps(start + 15_000, paused = false))
        assertTrue(l.shouldResubscribe(start + 70_000, paused = false))
    }

    @Test
    fun watchdogCountsFromLastFix() {
        val l = RunSessionLogic(start, announceSearchingGps = true)
        l.onFix(start + 50_000)
        assertFalse(l.shouldResubscribe(start + 109_999, paused = false))
        assertTrue(l.shouldResubscribe(start + 110_000, paused = false))
    }

    @Test
    fun watchdogQuietWhilePausedOrLocationOff() {
        val l = RunSessionLogic(start, announceSearchingGps = true)
        assertFalse(l.shouldResubscribe(start + 70_000, paused = true))
        l.onLocationEnabled(false, start + 70_000)
        assertFalse(l.shouldResubscribe(start + 200_000, paused = false))
        // включили — свежая подписка сразу, следующий сторож через минуту после неё
        assertEquals(LocationAction.RESUBSCRIBE, l.onLocationEnabled(true, start + 210_000))
        assertFalse(l.shouldResubscribe(start + 269_999, paused = false))
        assertTrue(l.shouldResubscribe(start + 270_000, paused = false))
    }

    @Test
    fun clipsForEventsConcatenatesPhrasesAndReportsFinish() {
        val seg = Segment(0, BlockKind.FAST, Amount.Meters(200), 1, 2)
        val (clips, finished) = RunSessionLogic.clipsFor(
            listOf(RunEvent.FastFinished(seg), RunEvent.Finished),
            Random(1),
        )
        assertEquals(listOf("fast_done", "finished"), clips)
        assertTrue(finished)
        val (none, notFinished) = RunSessionLogic.clipsFor(emptyList(), Random(1))
        assertEquals(emptyList<String>(), none)
        assertFalse(notFinished)
    }

    @Test
    fun notificationTextShowsSegmentRemainder() {
        val segs = intervalPlan(2, 400, 400).segments()
        assertEquals(
            "Ускорение 80% 1 из 2 · осталось 230 м · 1,23 км",
            RunNotificationText.of(segs, 1, 1234.0, paused = false, finished = false, remainingMeters = 230),
        )
        assertEquals(
            "Бег 2 из 2 · осталось 1:05 · 2,01 км",
            RunNotificationText.of(segs, 4, 2010.0, paused = false, finished = false, remainingSeconds = 65),
        )
        assertEquals(
            "Спокойный бег · осталось 3,46 км · 1,54 км",
            RunNotificationText.of(
                listOf(Segment(0, BlockKind.EASY, Amount.Meters(5000), null, null)), 0, 1540.0,
                paused = false, finished = false, remainingMeters = 3460,
            ),
        )
        // Пауза и финиш — без остатка.
        assertEquals("Пауза · Ускорение 80% 1 из 2 · 1,23 км", RunNotificationText.of(segs, 1, 1234.0, paused = true, finished = false, remainingMeters = 230))
        assertEquals("Готово · 3,10 км", RunNotificationText.of(segs, 6, 3100.0, paused = false, finished = true, remainingMeters = 0))
    }

    @Test
    fun notificationTextShowsSegmentInRussianAndKmWithTwoDecimals() {
        val segs = intervalPlan(2, 200, 200).segments()
        assertEquals("Разминка · 0,00 км", RunNotificationText.of(segs, 0, 0.0, paused = false, finished = false))
        assertEquals("Ускорение 80% 1 из 2 · 1,23 км", RunNotificationText.of(segs, 1, 1234.0, paused = false, finished = false))
        assertEquals("Бег 2 из 2 · 2,01 км", RunNotificationText.of(segs, 4, 2010.0, paused = false, finished = false))
        assertEquals("Заминка · 3,00 км", RunNotificationText.of(segs, 5, 2999.6, paused = false, finished = false))
        assertEquals("Пауза · Заминка · 3,00 км", RunNotificationText.of(segs, 5, 3000.0, paused = true, finished = false))
        assertEquals("Готово · 3,10 км", RunNotificationText.of(segs, 6, 3100.0, paused = false, finished = true))
    }

    @Test
    fun notificationTextWithoutPlan() {
        assertEquals("Без плана · 0,50 км", RunNotificationText.of(emptyList(), 0, 500.0, paused = false, finished = false))
        val easy = listOf(Segment(0, BlockKind.EASY, Amount.Meters(5000), null, null))
        assertEquals("Спокойный бег · 0,00 км", RunNotificationText.of(easy, 0, 0.0, paused = false, finished = false))
        val walk = listOf(Segment(0, BlockKind.WALK, Amount.Seconds(60), null, null))
        assertEquals("Ходьба · 0,00 км", RunNotificationText.of(walk, 0, 0.0, paused = false, finished = false))
    }

    // --- Правки 5 (13): сторожа смотрят на ПРИНЯТЫЕ точки, запасной GPS ---

    @Test
    fun rejectedFixesDoNotSilenceTheWatchdogs() {
        val l = RunSessionLogic(start, announceSearchingGps = true)
        for (s in 0 until 70) l.onFix(start + s * 1000L, accepted = false)
        assertTrue(l.shouldAnnounceSearchingGps(start + 5_000, paused = false))
        assertTrue(l.shouldResubscribe(start + 60_000, paused = false))
    }

    @Test
    fun notificationAfterPlanSaysPlanDone() {
        val segs = intervalPlan(2, 400, 400).segments()
        assertEquals("План выполнен · 3,10 км", RunNotificationText.of(segs, segs.size, 3100.0, paused = false, finished = false))
    }

    /** «Звуковые сигналы»: новый отрезок — сигнал перед фразой; первый отрезок и выключенные сигналы — без него. */
    @Test
    fun beepMarksEverySegmentChange() {
        val first = RunEvent.SegmentStarted(Segment(0, BlockKind.WARMUP, Amount.Seconds(300), null, null), isFirstFast = false)
        val fast = RunEvent.SegmentStarted(Segment(1, BlockKind.FAST, Amount.Meters(200), 1, 2), isFirstFast = false)
        val (on, _) = RunSessionLogic.clipsFor(listOf(fast), Random(1), beeps = true)
        assertEquals(com.olesya.intervalrun.domain.voice.Phrases.TONE_START, on.first())
        assertEquals("seg_fast80", on[1])
        val (off, _) = RunSessionLogic.clipsFor(listOf(fast), Random(1), beeps = false)
        assertFalse(off.any { it.startsWith("tone_") })
        val (start, _) = RunSessionLogic.clipsFor(listOf(first), Random(1), beeps = true)
        assertFalse(start.any { it.startsWith("tone_") })
        val (done, _) = RunSessionLogic.clipsFor(listOf(RunEvent.PlanDone), Random(1), beeps = true)
        assertEquals(listOf(com.olesya.intervalrun.domain.voice.Phrases.TONE_END, "plan_done"), done)
    }
}
