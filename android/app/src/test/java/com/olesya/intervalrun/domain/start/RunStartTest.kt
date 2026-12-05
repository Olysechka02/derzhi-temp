package com.olesya.intervalrun.domain.start

import com.olesya.intervalrun.domain.model.Amount
import com.olesya.intervalrun.domain.model.BlockKind
import com.olesya.intervalrun.domain.model.PlanItem
import com.olesya.intervalrun.domain.model.StarterQueue
import com.olesya.intervalrun.domain.model.WorkoutPlan
import com.olesya.intervalrun.domain.model.WorkoutType
import com.olesya.intervalrun.domain.model.segments
import com.olesya.intervalrun.domain.model.shortLabel
import com.olesya.intervalrun.domain.model.typeTitle
import com.olesya.intervalrun.domain.plan.IntervalPlan
import com.olesya.intervalrun.domain.plan.ProgressionEngine
import com.olesya.intervalrun.domain.plan.QueueItem
import com.olesya.intervalrun.domain.result.DoneWorkout
import com.olesya.intervalrun.domain.result.isCounted
import com.olesya.intervalrun.domain.run.SegmentResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RunStartTest {
    private val day = 24 * 3600 * 1000L
    private val E = WorkoutType.EASY
    private val I = WorkoutType.INTERVAL
    private val L = WorkoutType.LIGHT

    private fun types(l: Level, runs: Int) = runStart(l, runs).map { it.type }

    @Test
    fun weekCompositionFollowsRunsPerWeek() {
        for (l in listOf(Level.INTERMEDIATE, Level.ADVANCED)) {
            assertEquals(listOf(E, I), types(l, 2))
            assertEquals(listOf(E, I, E), types(l, 3))
            assertEquals(listOf(E, I, E, L), types(l, 4))
            assertEquals(types(l, 3), types(l, 3).let { runStart(l).map { p -> p.type } }) // по умолчанию три
        }
        // Начальный: три занятия бега с ходьбой при любом выборе.
        for (r in 2..4) assertEquals(listOf(1, 2, 3), runStart(Level.BEGINNER, r).map { it.runWalkSession })
    }

    @Test
    fun advancedStartIsTodaysWorkoutsInChosenComposition() {
        val w = runStart(Level.ADVANCED, 3)
        assertEquals(6.0, w[0].easyTargetKm!!, 0.0)
        assertEquals(IntervalPlan.session(1), w[1])
        // Очередь Олеси (StarterQueue) осталась прежней: интервальная, спокойный, лёгкая.
        assertEquals(listOf(I, E, L), StarterQueue.initial().map { it.type })
    }

    @Test
    fun intermediateIsEasyFourAndSixTimesTwoHundred() {
        val q = runStart(Level.INTERMEDIATE, 4)
        assertEquals(4.0, q[0].easyTargetKm!!, 0.0)
        val iv = q[1]
        val segs = iv.segments()
        assertEquals(BlockKind.WALK, segs.first().kind)
        assertEquals(Amount.Seconds(IntervalPlan.WALK_SEC), segs.first().amount)
        assertEquals(BlockKind.WALK, segs.last().kind)
        assertEquals(Amount.Seconds(IntervalPlan.WALK_SEC), segs.last().amount)
        val reps = segs.drop(1).dropLast(1)
        assertEquals(12, reps.size)
        assertEquals(List(6) { BlockKind.FAST to Amount.Meters(200) }, reps.filter { it.kind == BlockKind.FAST }.map { it.kind to it.amount })
        assertEquals("6 × 200/200", iv.shortLabel())
        assertTrue(q[0].fixed && iv.fixed)
    }

    @Test
    fun beginnerProgrammeIsEightWeeksOfThree() {
        assertEquals(24, RunWalk.SESSIONS)
        val s1 = RunWalk.session(1)
        assertEquals(
            listOf<PlanItem>(
                PlanItem.Block(BlockKind.WALK, Amount.Seconds(300)),
                PlanItem.Repeat(8, listOf(PlanItem.Block(BlockKind.EASY, Amount.Seconds(60)), PlanItem.Block(BlockKind.WALK, Amount.Seconds(120)))),
                PlanItem.Block(BlockKind.WALK, Amount.Seconds(300)),
            ),
            s1.items,
        )
        val last = RunWalk.session(24)
        val main = last.segments().drop(1).dropLast(1)
        assertEquals(listOf(BlockKind.EASY to Amount.Seconds(1800)), main.map { it.kind to it.amount })
        val minutes = (1..24).map(RunWalk::runMinutes)
        assertEquals(8, minutes.first())
        assertEquals(30, minutes.last())
        assertEquals(minutes.sorted(), minutes)
        for (n in 1..24) {
            val p = RunWalk.session(n)
            assertEquals(n, p.runWalkSession)
            assertEquals(E, p.type)
            assertNull(p.easyTargetKm)
            assertEquals(BlockKind.WALK, p.segments().first().kind)
            assertEquals(BlockKind.WALK, p.segments().last().kind)
        }
        assertEquals("Бег с ходьбой · Неделя 1 · День 1", s1.shortLabel())
        assertEquals("Бег с ходьбой · Неделя 8 · День 3", last.shortLabel())
        assertEquals("Бег с ходьбой", last.typeTitle())
    }

    private fun results(plan: WorkoutPlan, share: Double) =
        plan.segments().map { SegmentResult(it, 0.0, ((it.amount as Amount.Seconds).s * share).toInt()) }

    @Test
    fun runWalkCountsByRunTimeOnly() {
        val p = RunWalk.session(1) // бега 8 минут
        assertTrue(isCounted(p, results(p, 1.0), 2000.0))
        assertTrue(isCounted(p, results(p, 0.81), 1500.0))
        assertTrue(isCounted(p, results(p, 0.5), 1500.0))
        assertTrue(isCounted(p, results(p, 0.7), 1500.0))
        assertFalse(isCounted(p, results(p, 0.49), 1500.0))
        val onlyRun = p.segments().map { SegmentResult(it, 0.0, if (it.kind == BlockKind.EASY) (it.amount as Amount.Seconds).s else 0) }
        assertTrue(isCounted(p, onlyRun, 1500.0))
        assertFalse(isCounted(p, emptyList(), 0.0))
    }

    // --- Движок очереди ---

    private fun ids(): () -> Long {
        var n = 1000L
        return { n++ }
    }

    private fun doneRw(id: Long, k: Int, counted: Boolean) =
        DoneWorkout(id, id * day, RunWalk.session(k), E, 3000.0, 2000, emptyList(), counted, 0, null, null, null)

    private fun fromStart(level: Level, runs: Int = 3): List<QueueItem> {
        val queue = runStart(level, runs).mapIndexed { i, p -> QueueItem(i + 1L, p, manual = false, doneWorkoutId = null) }
        return ProgressionEngine.rebuild(queue, emptyList(), ids(), runs)
    }

    private fun idsFrom(start: Long): () -> Long {
        var n = start
        return { n++ }
    }

    private fun pending(q: List<QueueItem>) = q.filter { it.doneWorkoutId == null }

    @Test
    fun beginnerQueueHoldsThreeSessionsAndNothingElse() {
        val q = fromStart(Level.BEGINNER)
        assertEquals(listOf(1, 2, 3), pending(q).map { it.plan.runWalkSession })
        assertTrue(pending(q).all { it.plan.type == E })
    }

    @Test
    fun finishedSessionAdvancesAndFailedRepeats() {
        var q = fromStart(Level.BEGINNER)
        var history = listOf(doneRw(1, 1, counted = true))
        q = ProgressionEngine.rebuild(q.map { if (it.id == 1L) it.copy(doneWorkoutId = 1) else it }, history, ids(), 3)
        assertEquals(listOf(2, 3, 4), pending(q).map { it.plan.runWalkSession })
        history = history + doneRw(2, 2, counted = false)
        val second = pending(q).first().id
        q = ProgressionEngine.rebuild(q.map { if (it.id == second) it.copy(doneWorkoutId = 2) else it }, history, ids(), 3)
        assertEquals(listOf(2, 3, 4), pending(q).map { it.plan.runWalkSession })
    }

    @Test
    fun afterTheLastSessionQueueContinuesAsIntermediate() {
        var q = fromStart(Level.BEGINNER)
        val history = mutableListOf<DoneWorkout>()
        for (k in 1..24) {
            val cur = pending(q).first { it.plan.runWalkSession != null }
            assertEquals(k, cur.plan.runWalkSession)
            history += doneRw(k.toLong(), k, counted = true)
            q = ProgressionEngine.rebuild(q.map { if (it.id == cur.id) it.copy(doneWorkoutId = k.toLong()) else it }, history, ids(), 3)
            if (k < 24) assertTrue("после $k не только бег с ходьбой", pending(q).all { it.plan.runWalkSession != null })
        }
        val p = pending(q)
        assertTrue(p.none { it.plan.runWalkSession != null })
        assertEquals(4.0, p.first { it.plan.type == E }.plan.easyTargetKm!!, 0.0)
        val iv = p.first { it.plan.type == I }.plan
        assertEquals(6, iv.intervalReps)
        assertEquals(200, iv.fastMeters)
        assertEquals(4.4, p.filter { it.plan.type == E }[1].plan.easyTargetKm!!, 0.0)
        assertEquals(1, p.filter { it.plan.type == I }[1].plan.intervalSession)
        assertEquals(q, ProgressionEngine.rebuild(q, history, ids(), 3))
    }

    @Test
    fun intermediateStartIsKeptThenOrdinaryProgression() {
        val p = pending(fromStart(Level.INTERMEDIATE))
        assertEquals(4.0, p.first { it.plan.type == E }.plan.easyTargetKm!!, 0.0)
        assertEquals(6, p.first { it.plan.type == I }.plan.intervalReps)
        assertEquals(4.4, p.filter { it.plan.type == E }[1].plan.easyTargetKm!!, 0.0)
        assertEquals(1, p.filter { it.plan.type == I }[1].plan.intervalSession)
    }

    @Test
    fun ownersQueueIsUnchangedWithoutAChoice() {
        // Без выбора (runsPerWeek = null) движок ведёт очередь как раньше: интервальная, спокойный 6 км, лёгкая.
        val q = ProgressionEngine.rebuild(
            StarterQueue.initial().mapIndexed { i, pl -> QueueItem(i + 1L, pl, false, null) }, emptyList(), ids(),
        )
        assertEquals(IntervalPlan.session(1), q[0].plan)
        assertEquals(6.0, q[1].plan.easyTargetKm!!, 0.0)
        assertEquals(L, q[2].plan.type)
        assertTrue(q.none { it.plan.fixed || it.plan.runWalkSession != null })
    }

    /** Три недели подряд: каждый раз проходим первый обязательный бег; очередь целиком остаётся в составе недели. */
    private fun simulate(level: Level, runs: Int, weeks: Int) {
        val mainsPerWeek = if (runs == 2) 2 else 3
        val cycle = when (runs) {
            2 -> listOf(E, I)
            3 -> listOf(E, I, E)
            else -> listOf(E, I, E, L)
        }
        var q = fromStart(level, runs)
        val history = mutableListOf<DoneWorkout>()
        val order = mutableListOf<WorkoutType>()
        val nextId = ids()
        val gen = idsFrom(5000)
        repeat(mainsPerWeek * weeks) { n ->
            val prefix = q.map { it.plan.type }
            assertEquals("$level/$runs, шаг $n: $prefix", List(prefix.size) { cycle[it % cycle.size] }, prefix)
            // Впереди как минимум две недели обязательных пробежек.
            assertTrue(pending(q).count { it.plan.type != L } >= mainsPerWeek * 2)
            val cur = pending(q).first { it.plan.type != L }
            order += cur.plan.type
            val id = nextId()
            history += DoneWorkout(id, id * day, cur.plan, cur.plan.type, 5000.0, 2400, emptyList(), true, 0, null, null, null)
            q = ProgressionEngine.rebuild(q.map { if (it.id == cur.id) it.copy(doneWorkoutId = id) else it }, history, gen, runs)
        }
        assertEquals(List(mainsPerWeek * weeks) { cycle.filter { it != L }[it % mainsPerWeek] }, order)
    }

    @Test
    fun threeWeeksKeepTheChosenComposition() {
        for (level in listOf(Level.INTERMEDIATE, Level.ADVANCED)) for (runs in 2..4) simulate(level, runs, 3)
    }

    @Test
    fun progressionContinuesInsideTheWeeks() {
        // Три недели при трёх пробежках: километраж спокойных растёт (4 → 4,4 → 4,8 …), интервальные идут по плану.
        val runs = 3
        var q = fromStart(Level.INTERMEDIATE, runs)
        val history = mutableListOf<DoneWorkout>()
        val nextId = ids()
        val gen = idsFrom(5000)
        val doneEasy = mutableListOf<Double>()
        val doneIntervals = mutableListOf<Int?>()
        repeat(9) {
            val cur = pending(q).first { it.plan.type != L }
            if (cur.plan.type == E) doneEasy += cur.plan.easyTargetKm!! else doneIntervals += cur.plan.intervalSession
            val id = nextId()
            history += DoneWorkout(id, id * day, cur.plan, cur.plan.type, 5000.0, 2400, emptyList(), true, 0, null, null, null)
            q = ProgressionEngine.rebuild(q.map { if (it.id == cur.id) it.copy(doneWorkoutId = id) else it }, history, gen, runs)
        }
        assertEquals(listOf(4.0, 4.4, 4.8, 5.2, 5.6, 6.0), doneEasy)
        assertEquals(listOf(null, 1, 2), doneIntervals)
    }
}
