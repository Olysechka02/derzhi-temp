package com.olesya.intervalrun.domain.run

import com.olesya.intervalrun.domain.gps.Fix
import com.olesya.intervalrun.domain.model.Amount
import com.olesya.intervalrun.domain.model.BlockKind
import com.olesya.intervalrun.domain.model.ExerciseSet
import com.olesya.intervalrun.domain.model.PlanItem
import com.olesya.intervalrun.domain.model.WorkoutPlan
import com.olesya.intervalrun.domain.model.WorkoutType
import com.olesya.intervalrun.domain.model.easyPlan
import com.olesya.intervalrun.domain.model.estimatedMinutes
import com.olesya.intervalrun.domain.model.intervalPlan
import com.olesya.intervalrun.domain.model.lightPlan
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.random.Random
import org.junit.Test
import org.junit.Assert.assertEquals


private fun assertTrue(cond: Boolean, msg: String = "") = org.junit.Assert.assertTrue(msg, cond)

class WorkoutRunnerTest {
    private val mPerDeg = 111_195.0

    /** Simulates 1 s steps at 3 m/s heading north: a tick then a fix each second. */
    private class Sim(var runner: WorkoutRunner, private val mPerDeg: Double) {
        var sec = 0
        val events = mutableListOf<Pair<Int, RunEvent>>()
        fun step(withFix: Boolean = true) {
            sec++
            record(runner.onTick(sec * 1000L))
            if (withFix) record(runner.onFix(Fix(sec * 1000L, 59.0 + 3.0 * sec / mPerDeg, 30.0, 5f)))
        }
        fun record(l: List<RunEvent>) = l.forEach { events += sec to it }
        fun run(n: Int, withFix: Boolean = true) = repeat(n) { step(withFix) }
        fun runUntil(maxSec: Int, cond: () -> Boolean) { while (sec < maxSec && !cond()) step() }
        inline fun <reified T : RunEvent> all() = events.map { it.second }.filterIsInstance<T>()
    }

    private fun sim(plan: WorkoutPlan?, seed: Int = 1) = Sim(WorkoutRunner(plan, 0, Random(seed)), mPerDeg)

    private fun plan(type: WorkoutType, vararg b: Pair<BlockKind, Amount>) =
        WorkoutPlan(type, b.map { PlanItem.Block(it.first, it.second) }, ExerciseSet.STRENGTH)

    @Test fun firstCallEmitsSegmentStartedWithFirstFast() {
        val s = sim(plan(WorkoutType.INTERVAL, BlockKind.FAST to Amount.Meters(400), BlockKind.EASY to Amount.Meters(400)))
        s.step()
        val started = s.all<RunEvent.SegmentStarted>()
        assertEquals(1, started.size)
        assertEquals(0, started[0].segment.index)
        assertTrue(started[0].isFirstFast)
    }

    @Test fun distanceSegmentAdvances() {
        val s = sim(plan(WorkoutType.INTERVAL, BlockKind.FAST to Amount.Meters(400), BlockKind.EASY to Amount.Meters(400)))
        s.runUntil(300) { s.runner.state.currentIndex == 1 }
        val evs = s.events.map { it.second }
        val fi = evs.indexOfFirst { it is RunEvent.FastFinished }
        assertTrue(fi >= 0)
        val next = evs[fi + 1] as RunEvent.SegmentStarted
        assertEquals(BlockKind.EASY, next.segment.kind)
        assertTrue(!next.isFirstFast)
        assertTrue(s.runner.state.totalMeters in 400.0..410.0)
        assertEquals(400.0, s.runner.state.results[0].meters, 0.0)
    }

    @Test fun endingSoonOnceForDistanceAndTime() {
        val s = sim(plan(WorkoutType.INTERVAL, BlockKind.FAST to Amount.Meters(400), BlockKind.WARMUP to Amount.Seconds(60)))
        s.run(200)
        val e = s.all<RunEvent.SegmentEndingSoon>()
        assertEquals(1, e.count { it.remainingMeters == 100 })
        assertEquals(1, e.count { it.remainingSeconds == 10 })
        assertEquals(2, e.size)
    }

    @Test fun endingSoonKnowsNextSegment() {
        val s = sim(plan(WorkoutType.INTERVAL, BlockKind.FAST to Amount.Meters(400), BlockKind.WARMUP to Amount.Seconds(60)))
        s.run(200)
        val e = s.all<RunEvent.SegmentEndingSoon>()
        assertEquals(BlockKind.WARMUP, e.first { it.remainingMeters == 100 }.nextKind)
        assertEquals(null, e.first { it.remainingSeconds == 10 }.nextKind)
    }

    @Test fun shortSegmentsGetNoEndingSoon() {
        val s = sim(plan(WorkoutType.INTERVAL, BlockKind.FAST to Amount.Meters(150), BlockKind.WARMUP to Amount.Seconds(20)))
        s.run(120)
        assertEquals(0, s.all<RunEvent.SegmentEndingSoon>().size)
    }

    @Test fun timeSegmentByTicks() {
        val s = sim(plan(WorkoutType.INTERVAL, BlockKind.WARMUP to Amount.Seconds(600), BlockKind.EASY to Amount.Meters(1000)))
        s.run(599, withFix = false)
        assertEquals(0, s.runner.state.currentIndex)
        assertEquals(1, s.all<RunEvent.SegmentStarted>().size)
        s.step(withFix = false)
        assertEquals(1, s.runner.state.currentIndex)
        assertEquals(2, s.all<RunEvent.SegmentStarted>().size)
        assertEquals(600, s.events.last { it.second is RunEvent.SegmentStarted }.first)
    }

    @Test fun overflowCarriesToNextSegment() {
        val r = WorkoutRunner(plan(WorkoutType.INTERVAL, BlockKind.WARMUP to Amount.Seconds(10), BlockKind.EASY to Amount.Seconds(60)), 0, Random(1))
        r.onTick(0)
        r.onTick(15_000)
        assertEquals(1, r.state.currentIndex)
        assertEquals(55, r.state.segmentRemainingSeconds)
    }

    @Test fun kmPassed() {
        val s = sim(easyPlan(5.0))
        s.runUntil(500) { s.all<RunEvent.KmPassed>().isNotEmpty() }
        val km = s.all<RunEvent.KmPassed>()
        assertEquals(1, km.size)
        assertEquals(1, km[0].km)
        assertTrue(km[0].avgPaceSecPerKm in 330..340, "${km[0].avgPaceSecPerKm}")
    }

    @Test fun encourageInterval() {
        val s = sim(lightPlan(), seed = 42)
        s.run(1799, withFix = false)
        val times = s.events.filter { it.second is RunEvent.Encourage }.map { it.first }
        assertTrue(times.size in 4..5, "$times")
        (listOf(0) + times).zipWithNext { a, b -> assertTrue(b - a in 300..420, "gap ${b - a}") }
    }

    @Test fun noEncourageDuringFast() {
        val s = sim(plan(WorkoutType.INTERVAL, BlockKind.FAST to Amount.Seconds(2000)))
        s.run(1500, withFix = false)
        assertEquals(0, s.all<RunEvent.Encourage>().size)
    }

    @Test fun easyReminderEvery10Min() {
        val s = sim(easyPlan(20.0))
        s.run(1300, withFix = false)
        assertEquals(listOf(600, 1200), s.events.filter { it.second is RunEvent.EasyReminder }.map { it.first })
        val l = sim(lightPlan())
        l.run(1300, withFix = false)
        assertEquals(0, l.all<RunEvent.EasyReminder>().size)
    }

    @Test fun pauseDropsMovement() {
        val s = sim(easyPlan(5.0))
        s.run(10)
        val before = s.runner.state
        s.runner.pause(10_000)
        assertTrue(s.runner.state.paused)
        assertTrue(s.runner.onTick(20_000).isEmpty())
        assertTrue(s.runner.onFix(Fix(20_000, 59.0 + 303.0 / mPerDeg, 30.0, 5f)).isEmpty())
        s.runner.resume(40_000)
        val after = s.runner.state
        assertEquals(before.totalMeters, after.totalMeters, 0.0)
        assertEquals(before.elapsedSeconds, after.elapsedSeconds)
        s.runner.onFix(Fix(41_000, 59.0 + 306.0 / mPerDeg, 30.0, 5f))
        s.runner.onTick(41_000)
        assertEquals(before.totalMeters, s.runner.state.totalMeters, 0.0)
        assertEquals(11, s.runner.state.elapsedSeconds)
    }

    @Test fun distanceSegmentWaitsWithoutFix() {
        val s = sim(plan(WorkoutType.INTERVAL, BlockKind.FAST to Amount.Meters(400)))
        s.run(60, withFix = false)
        assertEquals(0, s.runner.state.currentIndex)
        assertEquals(60, s.runner.state.elapsedSeconds)
    }

    @Test fun freeRunNoSegments() {
        val s = sim(null)
        s.run(1100)
        val st = s.runner.state
        assertEquals(0, st.workoutRemainingMeters)
        assertEquals(0, st.workoutRemainingMinutes)
        assertEquals(0f, st.segmentProgress, 0f)
        assertTrue(!st.finished)
        assertTrue(s.events.all { it.second is RunEvent.KmPassed || it.second is RunEvent.Encourage })
        assertTrue(s.all<RunEvent.KmPassed>().isNotEmpty())
        assertTrue(s.all<RunEvent.Encourage>().isNotEmpty())
        assertTrue(st.currentPaceSecPerKm in 330..350, "${st.currentPaceSecPerKm}")
    }

    @Test fun restoresFromSnapshot() {
        val p = plan(
            WorkoutType.INTERVAL,
            BlockKind.FAST to Amount.Meters(400), BlockKind.EASY to Amount.Meters(400),
            BlockKind.FAST to Amount.Meters(400), BlockKind.EASY to Amount.Meters(400),
        )
        val cont = sim(p)
        cont.runUntil(2000) { cont.runner.state.totalMeters >= 1010 }

        val a = sim(p)
        a.runUntil(2000) { a.runner.state.totalMeters >= 700 }
        val snap = Json.decodeFromString<RunSnapshot>(Json.encodeToString(RunSnapshot.serializer(), a.runner.snapshot()))
        val b = Sim(WorkoutRunner.restore(snap, p), mPerDeg).also { it.sec = a.sec }
        b.runUntil(2000) { b.runner.state.totalMeters >= 1005 }

        assertEquals(0, a.all<RunEvent.KmPassed>().size)
        assertEquals(1, b.all<RunEvent.KmPassed>().single().km)
        assertEquals(cont.runner.state.totalMeters, b.runner.state.totalMeters, 5.0)
        assertEquals(
            cont.runner.state.results.map { it.segment.index },
            b.runner.state.results.map { it.segment.index },
        )
        assertEquals(cont.runner.state.currentIndex, b.runner.state.currentIndex)
    }

    @Test fun finishAppendsPartialAndFinishedOnce() {
        val s = sim(plan(WorkoutType.INTERVAL, BlockKind.FAST to Amount.Meters(400)))
        s.run(30)
        val ev = s.runner.finish(31_000)
        assertEquals(listOf<RunEvent>(RunEvent.Finished), ev)
        val st = s.runner.state
        assertTrue(st.finished)
        assertEquals(1, st.results.size)
        assertTrue(st.results[0].meters in 80.0..90.0)
        assertTrue(s.runner.finish(32_000).isEmpty())
        assertTrue(s.runner.onTick(40_000).isEmpty())
    }

    @Test fun lastSegmentCompletionDoesNotFinish() {
        // Правки 5 (10): план выполнен — «План выполнен…», запись идёт дальше до «Стоп».
        val s = sim(easyPlan(0.3))
        s.run(150)
        assertEquals(0, s.all<RunEvent.Finished>().size)
        assertEquals(1, s.all<RunEvent.PlanDone>().size)
        val st = s.runner.state
        assertTrue(!st.finished)
        assertTrue(st.planDone)
        assertEquals(1f, st.segmentProgress, 0f)
        assertEquals(0, st.workoutRemainingMeters)
    }

    @Test fun afterPlanDistanceKeepsCountingUntilStop() {
        val s = sim(easyPlan(1.0))
        s.run(600) // 1,8 км при 3 м/с
        val st = s.runner.state
        assertTrue(st.totalMeters > 1700.0)
        assertEquals(1, s.all<RunEvent.KmPassed>().size)
        // Отрезок плана закрыт ровно на 1000 м, остальное — сверх плана.
        assertEquals(1, st.results.size)
        assertEquals(1000.0, st.results[0].meters, 0.001)
        assertTrue(st.afterPlanMeters > 700.0)
        assertEquals(listOf<RunEvent>(RunEvent.Finished), s.runner.finish(601_000))
        val end = s.runner.state
        assertTrue(end.finished)
        // Сверх плана в отрезки не попадает (их отрезка нет в плане).
        assertEquals(1, end.results.size)
    }

    @Test fun intervalPlanDoesNotFinishAfterCooldownEither() {
        val p = plan(WorkoutType.INTERVAL, BlockKind.WARMUP to Amount.Seconds(30), BlockKind.FAST to Amount.Meters(60), BlockKind.COOLDOWN to Amount.Seconds(30))
        val s = sim(p)
        s.run(200)
        assertEquals(0, s.all<RunEvent.Finished>().size)
        assertEquals(1, s.all<RunEvent.PlanDone>().size)
        assertTrue(s.runner.state.planDone && !s.runner.state.finished)
        assertTrue(s.runner.state.elapsedSeconds >= 200)
    }

    @Test fun lightPlanDoesNotFinishByTime() {
        val s = sim(lightPlan())
        s.run(1900, withFix = false)
        assertEquals(0, s.all<RunEvent.Finished>().size)
        assertEquals(1, s.all<RunEvent.PlanDone>().size)
        assertEquals(1900, s.runner.state.elapsedSeconds)
    }

    @Test fun planDoneSurvivesRestore() {
        val p = easyPlan(0.3)
        val a = sim(p)
        a.run(150)
        val r = WorkoutRunner.restore(Json.decodeFromString(RunSnapshot.serializer(), Json.encodeToString(RunSnapshot.serializer(), a.runner.snapshot())), p)
        assertTrue(r.state.planDone)
        assertTrue(r.onTick(151_000).none { it is RunEvent.PlanDone || it is RunEvent.Finished })
    }

    @Test fun oldSnapshotWithoutNewFieldsDecodes() {
        val p = easyPlan(5.0)
        val a = sim(p)
        a.run(5)
        val full = Json.parseToJsonElement(Json.encodeToString(RunSnapshot.serializer(), a.runner.snapshot())).jsonObject
        val js = kotlinx.serialization.json.JsonObject(full - "planDone" - "gps" - "afterPlanMeters").toString()
        val r = WorkoutRunner.restore(Json.decodeFromString(RunSnapshot.serializer(), js), p)
        assertTrue(!r.state.planDone)
    }

    @Test fun searchingGpsUntilFirstAcceptedPoint() {
        val r = WorkoutRunner(easyPlan(5.0), 0, Random(1))
        r.onTick(1000)
        assertTrue(r.state.gpsSearching)
        r.onFix(Fix(2000, 59.0, 30.0, 80f, rtMs = 2000))
        assertTrue(r.state.gpsSearching)
        r.onFix(Fix(3000, 59.0, 30.0, 8f, rtMs = 3000))
        assertTrue(!r.state.gpsSearching)
    }

    @Test fun gpsDiagnosticsRecordedPerRun() {
        val r = WorkoutRunner(easyPlan(5.0), 0, Random(1))
        for (sec in 1..20) {
            r.onTick(sec * 1000L)
            // 10 первых секунд точность 90 м, потом хорошая; каждая хорошая — дважды (пачка).
            val acc = if (sec <= 10) 90f else 6f
            val f = Fix(sec * 1000L, 59.0 + 3.0 * sec / mPerDeg, 30.0, acc, rtMs = sec * 1000L, provider = "fused")
            r.onFix(f)
            if (sec > 10) r.onFix(f)
        }
        r.finish(21_000)
        val d = r.gpsDiagnostics()
        assertEquals(30, d.received)
        assertEquals(10, d.accepted)
        assertEquals(10, d.rejectedAccuracy)
        assertEquals(10, d.rejectedOrder)
        assertEquals(11, d.firstAcceptedSec)
        assertEquals(30, d.providers["fused"])
        assertEquals((10 * 90.0 + 20 * 6.0) / 30, d.meanAccuracyM!!, 0.01)
    }

    @Test fun gpsDiagnosticsLongestGapIncludesTheTail() {
        val r = WorkoutRunner(null, 0, Random(1))
        for (sec in 1..10) {
            r.onTick(sec * 1000L)
            r.onFix(Fix(sec * 1000L, 59.0 + 3.0 * sec / mPerDeg, 30.0, 5f, rtMs = sec * 1000L))
        }
        for (sec in 11..100) r.onTick(sec * 1000L)
        r.finish(100_000)
        assertEquals(90, r.gpsDiagnostics().longestGapSec)
    }

    @Test fun remainingWorkout() {
        val p = intervalPlan(4, 400, 400)
        val r = WorkoutRunner(p, 0, Random(1))
        assertEquals(3200, r.state.workoutRemainingMeters)
        assertEquals(p.estimatedMinutes(), r.state.workoutRemainingMinutes)
    }

    @Test fun noEncourageDuringWalk() {
        val s = sim(plan(WorkoutType.INTERVAL, BlockKind.WALK to Amount.Seconds(2000)))
        s.run(1500, withFix = false)
        assertEquals(0, s.all<RunEvent.Encourage>().size)
    }

    @Test fun noBurstAfterRestoreGap() {
        val p = easyPlan(20.0)
        val a = sim(p)
        a.run(10, withFix = false)
        val r = WorkoutRunner.restore(a.runner.snapshot(), p)
        val ev = mutableListOf<RunEvent>()
        ev += r.onTick(1_510_000)
        for (i in 1..3) ev += r.onTick(1_510_000 + i * 1000L)
        assertEquals(1, ev.count { it is RunEvent.EasyReminder })
        assertTrue(ev.count { it is RunEvent.Encourage } <= 1)
    }
}
