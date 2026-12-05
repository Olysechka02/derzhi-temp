package com.olesya.intervalrun.domain.gym.stepper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StepperRunnerTest {
    private val plan = StepperPlan(
        listOf(
            StepperSegment(4, 60, SegmentKind.WARMUP),
            StepperSegment(6, 300, SegmentKind.STEADY),
            StepperSegment(8, 15, SegmentKind.PEAK),
            StepperSegment(4, 60, SegmentKind.COOLDOWN),
        ),
    )
    private val t0 = 1_000_000L
    private fun at(sec: Double) = t0 + (sec * 1000).toLong()

    /** Все события при тике каждые 250 мс от 0 до [toSec]. */
    private fun run(r: StepperRunner, toSec: Int): List<Pair<Double, StepperEvent>> {
        val out = mutableListOf<Pair<Double, StepperEvent>>()
        var ms = 0L
        while (ms <= toSec * 1000L) {
            r.tick(t0 + ms).forEach { out += ms / 1000.0 to it }
            ms += 250
        }
        return out
    }

    @Test fun announcesSegmentsWarningsAndFinish() {
        val ev = run(StepperRunner(plan, t0), 436)
        val kinds = ev.map { it.second }
        assertEquals(
            listOf(
                StepperEvent.SegmentStarted(0),
                StepperEvent.ChangeSoon(1),
                StepperEvent.SegmentStarted(1, previousEnded = true),
                StepperEvent.Encourage,
                StepperEvent.ChangeSoon(2),
                StepperEvent.SegmentStarted(2, previousEnded = true), // 15-second peak: no warning inside it
                StepperEvent.SegmentStarted(3, previousEnded = true),
                StepperEvent.EndSoon,
                StepperEvent.Finished,
            ),
            kinds,
        )
        assertEquals(50.0, ev[1].first, 0.01)
        assertEquals(60.0, ev[2].first, 0.01)
        assertEquals(210.0, ev[3].first, 0.01) // middle of the 300-second steady part
        assertEquals(435.0, ev.last().first, 0.01)
    }

    @Test fun pauseStopsTime() {
        val r = StepperRunner(plan, t0)
        r.tick(at(0.0))
        r.pause(at(30.0))
        assertTrue(r.tick(at(100.0)).isEmpty())
        assertEquals(30, r.snapshot(at(100.0)).elapsedSec)
        assertTrue(r.snapshot(at(100.0)).paused)
        r.resume(at(100.0))
        assertEquals(40, r.snapshot(at(110.0)).elapsedSec)
        assertEquals(0, r.snapshot(at(110.0)).index)
        assertEquals(20, r.snapshot(at(110.0)).segmentRemainingSec)
    }

    @Test fun lateTickAnnouncesOnlyCurrentSegment() {
        val r = StepperRunner(plan, t0)
        r.tick(at(0.0))
        assertEquals(listOf<StepperEvent>(StepperEvent.SegmentStarted(2, previousEnded = true)), r.tick(at(365.0)))
    }

    @Test fun manualStopKeepsActualSecondsAndIsSilent() {
        val r = StepperRunner(plan, t0)
        r.tick(at(0.0))
        r.stop(at(90.5))
        assertTrue(r.finished)
        assertEquals(listOf(60, 30, 0, 0), r.actualSeconds(at(500.0)))
        assertTrue(r.tick(at(91.0)).isEmpty())
        assertEquals(90, r.snapshot(at(500.0)).elapsedSec)
    }

    @Test fun snapshotNumbers() {
        val r = StepperRunner(plan, t0)
        val s = r.snapshot(at(90.0))
        assertEquals(1, s.index)
        assertEquals(270, s.segmentRemainingSec)
        assertEquals(0.1f, s.segmentProgress, 0.001f)
        assertEquals(345, s.remainingSec)
        assertFalse(s.finished)
        assertEquals(listOf(60, 300, 15, 60), StepperRunner(plan, t0).actualSeconds(at(9999.0)))
    }

    /** Переход на будущий отрезок: время плана прыгает, пропущенное не засчитывается, голос объявляет новый отрезок. */
    @Test fun jumpToFutureSegmentSkipsTimeAsNotDone() {
        val r = StepperRunner(plan, t0)
        run(r, 30) // 30 с разминки
        assertTrue(r.canJumpTo(2, at(30.0)))
        assertFalse(r.canJumpTo(0, at(30.0)))
        assertTrue(r.jumpTo(2, at(30.0)))
        val s = r.snapshot(at(30.0))
        assertEquals(2, s.index)
        assertEquals(15, s.segmentRemainingSec)
        assertEquals(30, s.elapsedSec) // «прошло» — сделанное время, без пропущенного
        assertEquals(75, s.remainingSec) // пик 15 + заминка 60
        assertEquals(listOf(StepperEvent.SegmentStarted(2)), r.tick(at(30.25)))
        // 10 с пика: разминка 30 (остальное пропущено), ровная часть 0.
        assertEquals(listOf(30, 0, 10, 0), r.actualSeconds(at(40.0)))
        assertEquals(40, r.snapshot(at(40.0)).elapsedSec)
        // До конца плана — сделано 30 + 15 + 60 = 105 с из 435: меньше 80%.
        val later = (160..800).flatMap { r.tick(at(it / 4.0)) } // 40…200 с
        assertTrue(StepperEvent.Finished in later)
        assertTrue(r.finished)
        assertEquals(listOf(30, 0, 15, 60), r.actualSeconds(at(500.0)))
        assertFalse(isComplete(plan, r.actualSeconds(at(500.0)).sum()))
        assertFalse(r.jumpTo(3, at(500.0)))
    }

    /** На паузе тоже можно перейти; текущий и прошлые отрезки — нельзя. */
    @Test fun jumpWhilePausedAndOnlyForward() {
        val r = StepperRunner(plan, t0)
        r.tick(at(0.0))
        r.pause(at(70.0))
        assertEquals(1, r.snapshot(at(80.0)).index)
        assertFalse(r.jumpTo(1, at(80.0)))
        assertTrue(r.jumpTo(3, at(80.0)))
        r.resume(at(90.0))
        val s = r.snapshot(at(100.0))
        assertEquals(3, s.index)
        assertEquals(50, s.segmentRemainingSec)
        assertEquals(80, s.elapsedSec)
        assertEquals(listOf(60, 10, 0, 10), r.actualSeconds(at(100.0)))
    }
}
