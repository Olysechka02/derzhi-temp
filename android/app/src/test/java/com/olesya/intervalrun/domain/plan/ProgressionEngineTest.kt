package com.olesya.intervalrun.domain.plan

import com.olesya.intervalrun.domain.model.BlockKind
import com.olesya.intervalrun.domain.model.StarterQueue
import com.olesya.intervalrun.domain.model.WorkoutPlan
import com.olesya.intervalrun.domain.model.WorkoutType
import com.olesya.intervalrun.domain.model.easyPlan
import com.olesya.intervalrun.domain.model.intervalPlan
import com.olesya.intervalrun.domain.model.lightPlan
import com.olesya.intervalrun.domain.model.segments
import com.olesya.intervalrun.domain.model.shortLabel
import com.olesya.intervalrun.domain.model.estimatedMinutes
import com.olesya.intervalrun.domain.result.DoneWorkout
import com.olesya.intervalrun.domain.run.SegmentResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressionEngineTest {
    private val day = 24 * 3600 * 1000L

    private fun ids(start: Long = 1000): () -> Long {
        var next = start
        return { next++ }
    }

    /** Ровные результаты ускорений (80 % и 100 %) в темпе [pace] сек/км. */
    private fun evenFast(plan: WorkoutPlan, pace: Int = 300): List<SegmentResult> =
        plan.segments().filter { it.kind == BlockKind.FAST || it.kind == BlockKind.SPRINT }
            .map { SegmentResult(it, 400.0, pace * 400 / 1000) }

    private fun doneInterval(
        id: Long, at: Long, session: Int, knee: Int? = 0, counted: Boolean = true,
    ): DoneWorkout {
        val plan = IntervalPlan.session(session)
        return DoneWorkout(id, at, plan, WorkoutType.INTERVAL, 7000.0, 3000, evenFast(plan), counted, knee, null, null, null)
    }

    /** Старый план «N × 400/400» (до плана интервалов). */
    private fun doneOldInterval(id: Long, at: Long, reps: Int): DoneWorkout {
        val plan = intervalPlan(reps, 400, 400)
        return DoneWorkout(id, at, plan, WorkoutType.INTERVAL, 5000.0, 1800, evenFast(plan), true, 0, null, null, null)
    }

    private fun s(n: Int) = IntervalPlan.session(n)

    private fun doneEasy(
        id: Long, at: Long, km: Double, knee: Int? = 0, pulse: Int? = null, counted: Boolean = true,
    ) = DoneWorkout(id, at, easyPlan(km), WorkoutType.EASY, km * 1000, 2400, emptyList(), counted, knee, null, pulse, null)

    private fun doneFree(id: Long, at: Long, knee: Int?) =
        DoneWorkout(id, at, null, WorkoutType.FREE, 3000.0, 1200, emptyList(), true, knee, null, null, null)

    private fun doneItem(id: Long, w: DoneWorkout) = QueueItem(id, w.plan!!, manual = false, doneWorkoutId = w.id)
    private fun auto(id: Long, plan: WorkoutPlan) = QueueItem(id, plan, manual = false, doneWorkoutId = null)

    private fun pending(q: List<QueueItem>) = q.filter { it.doneWorkoutId == null }
    private fun firstPending(q: List<QueueItem>, type: WorkoutType) = pending(q).first { it.plan.type == type }

    @Test
    fun easyRules() {
        assertEquals(6.4, ProgressionEngine.nextEasyKm(6.0, 0, 145), 0.0)
        assertEquals(6.0, ProgressionEngine.nextEasyKm(6.0, 2, 155), 0.0)
        assertEquals(6.0, ProgressionEngine.nextEasyKm(6.0, 3, null), 0.0)
        assertEquals(5.3, ProgressionEngine.nextEasyKm(6.0, 5, 140), 0.0)
        assertEquals(4.0, ProgressionEngine.nextEasyKm(4.3, 6, null), 0.0)
        assertEquals(10.0, ProgressionEngine.nextEasyKm(9.8, 0, 140), 0.0)
        assertEquals(10.0, ProgressionEngine.nextEasyKm(10.0, 0, 140), 0.0)
        assertEquals(10.0, ProgressionEngine.EASY_CAP_KM, 0.0)
    }

    @Test
    fun intervalSessionsGoInOrder() {
        val one = doneInterval(1, 0, 1)
        val q = ProgressionEngine.rebuild(listOf(doneItem(1, one), auto(2, s(1)), auto(3, s(1))), listOf(one), ids())
        val intervals = pending(q).filter { it.plan.type == WorkoutType.INTERVAL }
        // Первое невыполненное — следующее занятие, второе — ещё через одно (как будто первое пройдено).
        assertEquals(s(2), intervals[0].plan)
        assertEquals(2L, intervals[0].id)
        assertEquals(s(3), intervals[1].plan)
        // После занятия 9 — продолжение (фаза «Длиннее 80 %»).
        val nine = doneInterval(1, 0, 9)
        assertEquals(s(10), firstPending(ProgressionEngine.rebuild(listOf(doneItem(1, nine), auto(2, s(1))), listOf(nine), ids()), WorkoutType.INTERVAL).plan)
    }

    @Test
    fun intervalKneeRepeatsThenStepsBack() {
        val a = doneInterval(1, 0, 4)
        val bad = doneInterval(2, day, 5, knee = 6)
        val q = ProgressionEngine.rebuild(listOf(doneItem(1, a), doneItem(2, bad), auto(3, s(6))), listOf(a, bad), ids())
        assertEquals(s(5), firstPending(q, WorkoutType.INTERVAL).plan)
        val bad2 = doneInterval(3, 2 * day, 5, knee = 5)
        val q2 = ProgressionEngine.rebuild(
            listOf(doneItem(1, a), doneItem(2, bad), doneItem(3, bad2), auto(4, s(6))), listOf(a, bad, bad2), ids(),
        )
        assertEquals(s(4), firstPending(q2, WorkoutType.INTERVAL).plan)
    }

    @Test
    fun oldQueueMigratesToSessionOne() {
        // Засчитанные «4 × 400/400» до плана и ручная старая: автопредложение — занятие 1, ручная не тронута.
        val one = doneOldInterval(1, 0, 4)
        val two = doneOldInterval(2, day, 4)
        val manual = QueueItem(4, intervalPlan(5, 400, 400), manual = true, doneWorkoutId = null)
        val q = ProgressionEngine.rebuild(
            listOf(doneItem(1, one), doneItem(2, two), auto(3, intervalPlan(5, 400, 400)), manual),
            listOf(one, two), ids(),
        )
        assertEquals(s(1), q.first { it.id == 3L }.plan)
        assertSame(manual, q.first { it.id == 4L })
        val autos = pending(q).filter { it.plan.type == WorkoutType.INTERVAL && !it.manual }
        assertTrue(autos.isNotEmpty())
        assertTrue(autos.all { it.plan.intervalSession != null })
    }

    @Test
    fun ladderOfFieldFourIsIgnored() {
        // Лесенка правок 4 (план без номера занятия, с полем intervalStage в старом JSON) — не в счёт: старт с 1.
        val ladder = DoneWorkout(
            1, 0, intervalPlan(6, 400, 400).copy(fastSeconds = 30, recoverSeconds = 90), WorkoutType.INTERVAL,
            3000.0, 1600, emptyList(), true, 0, null, null, null,
        )
        val q = ProgressionEngine.rebuild(listOf(auto(2, intervalPlan(6, 400, 400))), listOf(ladder), ids())
        assertEquals(s(1), firstPending(q, WorkoutType.INTERVAL).plan)
    }

    @Test
    fun starterIsSessionOne() {
        assertEquals(s(1), StarterQueue.initial().first { it.type == WorkoutType.INTERVAL })
        assertEquals("Неделя 1 · День 1", s(1).shortLabel())
        assertEquals(51, s(1).estimatedMinutes())
    }

    @Test
    fun kneeCrossType() {
        val history = listOf(
            doneEasy(1, 0, 6.0, knee = 0),
            doneInterval(2, day, 4, knee = 7),
            doneFree(3, 2 * day, knee = 1),
        )
        assertEquals(7, ProgressionEngine.kneeFor(WorkoutType.EASY, history))
        assertEquals(7, ProgressionEngine.kneeFor(WorkoutType.INTERVAL, history))
        assertEquals(7, ProgressionEngine.kneeFor(WorkoutType.LIGHT, history))
        assertEquals(0, ProgressionEngine.kneeFor(WorkoutType.EASY, emptyList()))

        // The knee drop reaches the EASY suggestion: 6.0 → 5.3.
        val q = ProgressionEngine.rebuild(listOf(auto(10, easyPlan(6.0))), history, ids())
        assertEquals(5.3, firstPending(q, WorkoutType.EASY).plan.easyTargetKm!!, 0.0)
    }

    @Test
    fun notCountedRepeats() {
        val counted = doneEasy(1, 0, 6.6)
        val missed = doneEasy(2, day, 7.0, counted = false)
        val q = ProgressionEngine.rebuild(
            listOf(doneItem(1, counted), doneItem(2, missed), auto(3, easyPlan(7.4))), listOf(counted, missed), ids(),
        )
        assertEquals(7.0, firstPending(q, WorkoutType.EASY).plan.easyTargetKm!!, 0.0)
    }

    @Test
    fun uncountedEasyKneePainReduces() {
        val counted = doneEasy(1, 0, 6.0)
        val stopped = doneEasy(2, day, 6.0, knee = 7, counted = false)
        val q = ProgressionEngine.rebuild(
            listOf(doneItem(1, counted), doneItem(2, stopped), auto(3, easyPlan(6.4))), listOf(counted, stopped), ids(),
        )
        assertEquals(5.3, firstPending(q, WorkoutType.EASY).plan.easyTargetKm!!, 0.0)
    }

    @Test
    fun uncountedEasyNoKneeKeepsPlan() {
        val counted = doneEasy(1, 0, 6.0)
        val stopped = doneEasy(2, day, 6.0, knee = 0, counted = false)
        val q = ProgressionEngine.rebuild(
            listOf(doneItem(1, counted), doneItem(2, stopped), auto(3, easyPlan(6.4))), listOf(counted, stopped), ids(),
        )
        assertEquals(6.0, firstPending(q, WorkoutType.EASY).plan.easyTargetKm!!, 0.0)
    }

    @Test
    fun uncountedIntervalRepeats() {
        val one = doneInterval(1, 0, 3)
        val stopped = doneInterval(2, day, 4, knee = 0, counted = false)
        val q = ProgressionEngine.rebuild(
            listOf(doneItem(1, one), doneItem(2, stopped), auto(3, s(5))), listOf(one, stopped), ids(),
        )
        assertEquals(s(4), firstPending(q, WorkoutType.INTERVAL).plan)
        // Следующее за ним — +1.
        assertEquals(s(5), pending(q).filter { it.plan.type == WorkoutType.INTERVAL }[1].plan)
    }

    @Test
    fun manualIsBase() {
        val easy = doneEasy(1, 0, 6.0)
        val manual = QueueItem(2, easyPlan(8.0), manual = true, doneWorkoutId = null)
        val q = ProgressionEngine.rebuild(
            listOf(doneItem(1, easy), manual, auto(3, easyPlan(6.4))), listOf(easy), ids(),
        )
        assertSame(manual, q[1])
        assertEquals(8.4, q[2].plan.easyTargetKm!!, 0.0)
        assertEquals(3L, q[2].id)
    }

    @Test
    fun rebuildKeepsTwoAhead() {
        val start = StarterQueue.initial().mapIndexed { i, p -> auto(i + 1L, p) }
        val q = ProgressionEngine.rebuild(start, emptyList(), ids())
        assertEquals(start.map { it.id }, q.take(3).map { it.id })
        assertEquals(s(1), q[0].plan)
        assertEquals(easyPlan(6.0), q[1].plan)
        assertEquals(lightPlan(), q[2].plan)
        assertTwoAheadWithLight(q)

        // Unbalanced pending tail (manual intervals only) still gets two EASY with LIGHT after each.
        val manualOnly = listOf(
            QueueItem(1, intervalPlan(5, 400, 400), manual = true, doneWorkoutId = null),
            QueueItem(2, intervalPlan(5, 400, 400), manual = true, doneWorkoutId = null),
            QueueItem(3, intervalPlan(5, 400, 400), manual = true, doneWorkoutId = null),
        )
        assertTwoAheadWithLight(ProgressionEngine.rebuild(manualOnly, emptyList(), ids()))
    }

    private fun assertTwoAheadWithLight(q: List<QueueItem>) {
        val p = pending(q)
        assertTrue(p.count { it.plan.type == WorkoutType.INTERVAL } >= 2)
        assertTrue(p.count { it.plan.type == WorkoutType.EASY } >= 2)
        p.forEachIndexed { i, item ->
            if (item.plan.type == WorkoutType.EASY) assertEquals(WorkoutType.LIGHT, p[i + 1].plan.type)
        }
        assertEquals(q.size, q.map { it.id }.toSet().size)
    }

    @Test
    fun rebuildKeepsUserOrderEasyBeforeInterval() {
        // Олеся переставила спокойную перед интервальной: движок пересчитывает планы на местах и только дописывает хвост.
        val reordered = listOf(
            auto(2, easyPlan(6.0)), auto(3, lightPlan()), auto(1, intervalPlan(4, 400, 400)),
            auto(5, easyPlan(6.4)), auto(6, lightPlan()), auto(4, intervalPlan(4, 400, 400)),
        )
        val q = ProgressionEngine.rebuild(reordered, emptyList(), ids())
        assertEquals(listOf(2L, 3L, 1L, 5L, 6L, 4L), q.map { it.id })
        assertEquals(WorkoutType.EASY, q[0].plan.type)
        assertEquals(WorkoutType.INTERVAL, q[2].plan.type)

        // Не хватает спокойных — дописывается только в хвост, порядок пользователя сохраняется.
        val short = listOf(auto(2, easyPlan(6.0)), auto(1, intervalPlan(4, 400, 400)))
        val q2 = ProgressionEngine.rebuild(short, emptyList(), ids())
        assertEquals(listOf(2L, 1L), q2.take(2).map { it.id })
        assertTrue(pending(q2).count { it.plan.type == WorkoutType.INTERVAL } >= 2)
        assertTrue(pending(q2).count { it.plan.type == WorkoutType.EASY } >= 2)
    }

    @Test
    fun lateEditRecalculatesOnlySuggestions() {
        val interval = doneInterval(1, 0, 4)
        val easy145 = doneEasy(2, day, 6.0, pulse = 145)
        val manual = QueueItem(3, intervalPlan(6, 200, 200), manual = true, doneWorkoutId = null)
        val queue = listOf(doneItem(1, interval), doneItem(2, easy145), manual, auto(4, easyPlan(6.0)))

        val before = ProgressionEngine.rebuild(queue, listOf(interval, easy145), ids())
        assertEquals(6.4, before.first { it.id == 4L }.plan.easyTargetKm!!, 0.0)

        val easy155 = easy145.copy(pulseAvg = 155)
        val after = ProgressionEngine.rebuild(before, listOf(interval, easy155), ids(5000))
        assertEquals(6.0, after.first { it.id == 4L }.plan.easyTargetKm!!, 0.0)
        assertSame(before[0], after[0])
        assertSame(before[1], after[1])
        assertSame(before[2], after[2])
        assertEquals(before.map { it.id }, after.map { it.id })
    }
}
