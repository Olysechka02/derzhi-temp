package com.olesya.intervalrun.domain.run

import com.olesya.intervalrun.domain.gps.Fix
import com.olesya.intervalrun.domain.gps.GpsDiagnostics
import com.olesya.intervalrun.domain.gps.GpsFilter
import com.olesya.intervalrun.domain.model.Amount
import com.olesya.intervalrun.domain.model.BlockKind
import com.olesya.intervalrun.domain.model.Segment
import com.olesya.intervalrun.domain.model.WorkoutPlan
import com.olesya.intervalrun.domain.model.WorkoutType
import com.olesya.intervalrun.domain.model.isSpeed
import com.olesya.intervalrun.domain.model.segments
import kotlinx.serialization.Serializable
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.random.Random

sealed interface RunEvent {
    data class SegmentStarted(val segment: Segment, val isFirstFast: Boolean, val runWalk: Boolean = false) : RunEvent
    /** [nextKind] — вид следующего отрезка (null — этот последний): фраза восстановления зависит от него. */
    data class SegmentEndingSoon(
        val segment: Segment,
        val remainingMeters: Int?,
        val remainingSeconds: Int?,
        val nextKind: BlockKind? = null,
        /** Следующий — первое ускорение тренировки (тогда звучит подсказка про 80% усилия). */
        val nextIsFirstFast: Boolean = false,
        /** Занятие бега с ходьбой: фразы «Побежали» / «Идём шагом». */
        val runWalk: Boolean = false,
    ) : RunEvent
    data class FastFinished(val segment: Segment) : RunEvent
    data class KmPassed(val km: Int, val avgPaceSecPerKm: Int) : RunEvent
    data object Encourage : RunEvent
    data object EasyReminder : RunEvent
    /** Весь план (с заминкой) пройден; запись продолжается «сверх плана» до «Стоп» (правки 5, пункт 10). */
    data object PlanDone : RunEvent
    /** Только «Стоп» ([WorkoutRunner.finish]): сама тренировка не заканчивается. */
    data object Finished : RunEvent
}

data class SegmentResult(val segment: Segment, val meters: Double, val seconds: Int)

data class RunState(
    val currentIndex: Int,
    val segmentProgress: Float,
    val segmentRemainingMeters: Int?,
    val segmentRemainingSeconds: Int?,
    val totalMeters: Double,
    val elapsedSeconds: Int,
    val currentPaceSecPerKm: Int?,
    val workoutRemainingMeters: Int,
    val workoutRemainingMinutes: Int,
    val paused: Boolean,
    val finished: Boolean,
    val track: List<Fix>,
    val results: List<SegmentResult>,
    /** План пройден, идёт продолжение «сверх плана». */
    val planDone: Boolean = false,
    /** Метры после конца плана. */
    val afterPlanMeters: Double = 0.0,
    /** С начала записи (или восстановления) ещё не принято ни одной точки — на экране «Ищу GPS…». */
    val gpsSearching: Boolean = false,
    /** Принятых точек нет дольше 30 с — на экране «GPS потерян, дистанция не считается» (ставит сервис). */
    val gpsLost: Boolean = false,
)

@Serializable
data class SnapFix(val tMs: Long, val lat: Double, val lon: Double, val accuracyM: Float)

@Serializable
data class SnapResult(val segmentIndex: Int, val meters: Double, val seconds: Int)

@Serializable
data class PaceSample(val t: Int, val d: Double)

/** Everything needed to continue a run, except the GpsFilter buffer (restore starts a fresh filter). */
@Serializable
data class RunSnapshot(
    val startMs: Long,
    val pausedMs: Long,
    val pauseStartMs: Long?,
    val finished: Boolean,
    val startedEmitted: Boolean,
    val currentIndex: Int,
    val segMeters: Double,
    val segSeconds: Int,
    val endingSoonFired: Boolean,
    val totalMeters: Double,
    val elapsedSeconds: Int,
    val kmEmitted: Int,
    val encourageAccumSec: Int,
    val nextEncourageSec: Int,
    val nextReminderAtSec: Int,
    val paceSamples: List<PaceSample>,
    val track: List<SnapFix>,
    val results: List<SnapResult>,
    val planDone: Boolean = false,
    val afterPlanMeters: Double = 0.0,
    val gps: GpsDiagnostics = GpsDiagnostics(),
)

/**
 * Time advances only through [onTick] (wall clock minus paused time). Distance advances only through [onFix].
 * SegmentStarted for segment 0 is emitted by the FIRST [onTick] or [onFix] call (not by the constructor).
 * SegmentEndingSoon carries the announced threshold (100 m / 10 s), not the exact remainder.
 * [finish] does not advance time; it uses the state as of the last tick.
 */
class WorkoutRunner(
    private val plan: WorkoutPlan?,
    nowMs: Long,
    private val random: Random = Random.Default,
) {
    private val segments: List<Segment> = plan?.segments().orEmpty()
    private val runWalk = plan?.runWalkSession != null
    private val filter = GpsFilter()

    private var startMs = nowMs
    private var pausedMs = 0L
    private var pauseStartMs: Long? = null
    private var finished = false
    private var startedEmitted = false
    private var currentIndex = 0
    private var segMeters = 0.0
    private var segSeconds = 0
    private var endingSoonFired = false
    private var totalMeters = 0.0
    private var elapsed = 0
    private var kmEmitted = 0
    private var encourageAccum = 0
    private var nextEncourage = drawEncourage()
    private var nextReminderAt = 600
    private val paceSamples = ArrayDeque<PaceSample>()
    private val track = mutableListOf<Fix>()
    private val results = mutableListOf<SegmentResult>()
    private var planDone = false
    private var afterPlanMeters = 0.0
    private var gps = GpsDiagnostics()
    /** Принятые точки этим экземпляром (после восстановления фильтр новый — снова «Ищу GPS…»). */
    private var acceptedHere = 0

    private fun drawEncourage() = 300 + random.nextInt(121)

    private val current: Segment? get() = segments.getOrNull(currentIndex)
    private val firstFastIndex = segments.indexOfFirst { it.kind == BlockKind.FAST }

    /** [sourceSwitch] — точка источника, сменяющего главный: новая опора без метров за сдвиг между источниками. */
    fun onFix(fix: Fix, sourceSwitch: Boolean = false): List<RunEvent> {
        if (finished || pauseStartMs != null) return emptyList()
        val events = mutableListOf<RunEvent>()
        emitStartIfNeeded(events)
        val reanchorsBefore = filter.stats.reanchors
        val accepted = filter.offer(fix, sourceSwitch)
        gps = gps.record(fix, elapsed, if (accepted == null) filter.lastReject else null, filter.stats.reanchors > reanchorsBefore)
        if (accepted == null) return events
        acceptedHere++
        if (sourceSwitch) gps = gps.copy(sourceSwitches = gps.sourceSwitches + 1)
        track += accepted.fix
        val d = accepted.deltaM
        if (d > 0) {
            totalMeters += d
            segMeters += d
            if (planDone) afterPlanMeters += d
            paceSamples.addLast(PaceSample(elapsed, d))
            trimPace()
        }
        while (totalMeters >= (kmEmitted + 1) * 1000.0) {
            kmEmitted++
            val avg = (elapsed * 1000.0 / totalMeters).roundToInt()
            events += RunEvent.KmPassed(kmEmitted, avg)
        }
        settle(events)
        return events
    }

    fun onTick(nowMs: Long): List<RunEvent> {
        if (finished || pauseStartMs != null) return emptyList()
        val events = mutableListOf<RunEvent>()
        emitStartIfNeeded(events)
        val newElapsed = maxOf(elapsed, ((nowMs - startMs - pausedMs) / 1000).toInt())
        val dt = newElapsed - elapsed
        elapsed = newElapsed
        if (dt > 0) {
            segSeconds += dt
            trimPace()
            val cur = current
            if (plan == null || planDone || (cur != null && cur.kind in ENCOURAGE_KINDS)) {
                encourageAccum += dt
                if (encourageAccum >= nextEncourage) {
                    events += RunEvent.Encourage
                    encourageAccum = 0
                    nextEncourage = drawEncourage()
                }
            }
            if (plan?.type == WorkoutType.EASY && elapsed >= nextReminderAt) {
                events += RunEvent.EasyReminder
                nextReminderAt = (elapsed / 600 + 1) * 600
            }
        }
        settle(events)
        return events
    }

    fun pause(nowMs: Long) {
        if (finished || pauseStartMs != null) return
        pauseStartMs = nowMs
    }

    fun resume(nowMs: Long) {
        val p = pauseStartMs ?: return
        pausedMs += nowMs - p
        pauseStartMs = null
        filter.reset()
    }

    fun finish(nowMs: Long): List<RunEvent> {
        if (finished) return emptyList()
        val cur = current
        if (cur != null && (segMeters > 0 || segSeconds > 0)) {
            results += SegmentResult(cur, segMeters, segSeconds)
        }
        finished = true
        gps = gps.closedAt(elapsed)
        return listOf(RunEvent.Finished)
    }

    val state: RunState
        get() {
            val cur = current
            val progress: Float
            var remM: Int? = null
            var remS: Int? = null
            if (cur == null) {
                progress = if (plan != null && (finished || planDone)) 1f else 0f
            } else when (val a = cur.amount) {
                is Amount.Meters -> {
                    progress = (segMeters / a.m).toFloat().coerceIn(0f, 1f)
                    remM = ceil((a.m - segMeters).coerceAtLeast(0.0)).toInt()
                }
                is Amount.Seconds -> {
                    progress = (segSeconds.toFloat() / a.s).coerceIn(0f, 1f)
                    remS = (a.s - segSeconds).coerceAtLeast(0)
                }
            }
            var wm = 0.0
            var ws = 0.0
            if (!finished) {
                for (i in currentIndex until segments.size) {
                    val seg = segments[i]
                    val first = i == currentIndex
                    when (val a = seg.amount) {
                        is Amount.Meters -> {
                            val rem = if (first) (a.m - segMeters).coerceAtLeast(0.0) else a.m.toDouble()
                            wm += rem
                            ws += rem / 1000.0 * (if (seg.kind.isSpeed) FAST_PACE else EASY_PACE)
                        }
                        is Amount.Seconds -> ws += if (first) (a.s - segSeconds).coerceAtLeast(0) else a.s
                    }
                }
            }
            return RunState(
                currentIndex = currentIndex,
                segmentProgress = progress,
                segmentRemainingMeters = remM,
                segmentRemainingSeconds = remS,
                totalMeters = totalMeters,
                elapsedSeconds = elapsed,
                currentPaceSecPerKm = currentPace(),
                workoutRemainingMeters = ceil(wm).toInt(),
                workoutRemainingMinutes = (ws / 60.0).roundToInt(),
                paused = pauseStartMs != null,
                finished = finished,
                track = track.toList(),
                results = results.toList(),
                planDone = planDone,
                afterPlanMeters = afterPlanMeters,
                gpsSearching = !finished && acceptedHere == 0,
            )
        }

    fun snapshot(): RunSnapshot = RunSnapshot(
        startMs, pausedMs, pauseStartMs, finished, startedEmitted, currentIndex, segMeters, segSeconds,
        endingSoonFired, totalMeters, elapsed, kmEmitted, encourageAccum, nextEncourage, nextReminderAt,
        paceSamples.toList(),
        track.map { SnapFix(it.tMs, it.lat, it.lon, it.accuracyM) },
        results.map { SnapResult(it.segment.index, it.meters, it.seconds) },
        planDone, afterPlanMeters, gps,
    )

    /** Диагностика GPS на сейчас (после [finish] — с хвостом до «Стоп»). */
    fun gpsDiagnostics(): GpsDiagnostics = gps

    /** Сервис отметил переподписку — тоже в диагностику (со временем). */
    fun noteGpsResubscribe() {
        gps = gps.resubscribed(elapsed)
    }

    /** Точка пришла, но фильтру не отдана: сырой GPS жив, это дубль или грубая точка fused (правки 6). */
    fun noteSkippedFix(fix: Fix) {
        if (finished || pauseStartMs != null) return
        gps = gps.skipped(fix)
    }

    /** С чем стартовала запись: точная геолокация, снята ли оптимизация батареи. */
    fun noteGpsEnvironment(fineLocation: Boolean, batteryExempt: Boolean) {
        gps = gps.environment(fineLocation, batteryExempt)
    }

    /** Сигнал пропал дольше 30 с. */
    fun noteGpsLost() {
        gps = gps.copy(lostCount = gps.lostCount + 1)
    }

    private fun currentPace(): Int? {
        val window = paceSamples.filter { it.t > elapsed - PACE_WINDOW }
        val m = window.sumOf { it.d }
        if (m < 20.0) return null
        val secs = minOf(PACE_WINDOW, elapsed)
        if (secs <= 0) return null
        return (secs * 1000.0 / m).roundToInt()
    }

    private fun trimPace() {
        while (paceSamples.isNotEmpty() && paceSamples.first().t <= elapsed - PACE_WINDOW) paceSamples.removeFirst()
    }

    private fun emitStartIfNeeded(events: MutableList<RunEvent>) {
        if (startedEmitted) return
        startedEmitted = true
        current?.let { events += started(it) }
    }

    private fun started(seg: Segment) = RunEvent.SegmentStarted(seg, seg.index == firstFastIndex, runWalk)

    /** Completes segments (with overflow carry), then checks the "ending soon" announcement. */
    private fun settle(events: MutableList<RunEvent>) {
        while (!finished) {
            val seg = current ?: break
            val amount = seg.amount
            val carryM: Double
            val carryS: Int
            val resMeters: Double
            val resSeconds: Int
            when (amount) {
                is Amount.Meters -> {
                    if (segMeters < amount.m) break
                    carryM = segMeters - amount.m; carryS = 0
                    resMeters = amount.m.toDouble(); resSeconds = segSeconds
                }
                is Amount.Seconds -> {
                    if (segSeconds < amount.s) break
                    carryM = 0.0; carryS = segSeconds - amount.s
                    resMeters = segMeters; resSeconds = amount.s
                }
            }
            results += SegmentResult(seg, resMeters, resSeconds)
            if (seg.kind.isSpeed) events += RunEvent.FastFinished(seg)
            currentIndex++
            segMeters = carryM
            segSeconds = carryS
            endingSoonFired = false
            val next = current
            if (next == null) {
                // Конец плана — не конец тренировки: дальше запись «сверх плана», закончить можно только «Стоп».
                planDone = true
                events += RunEvent.PlanDone
            } else {
                events += started(next)
            }
        }
        val seg = current
        if (!finished && seg != null && !endingSoonFired) {
            when (val a = seg.amount) {
                is Amount.Meters -> if (a.m > 150 && a.m - segMeters <= 100) {
                    endingSoonFired = true
                    events += RunEvent.SegmentEndingSoon(seg, 100, null, segments.getOrNull(currentIndex + 1)?.kind, currentIndex + 1 == firstFastIndex, runWalk)
                }
                is Amount.Seconds -> if (a.s > 20 && a.s - segSeconds <= 10) {
                    endingSoonFired = true
                    events += RunEvent.SegmentEndingSoon(seg, null, 10, segments.getOrNull(currentIndex + 1)?.kind, currentIndex + 1 == firstFastIndex, runWalk)
                }
            }
        }
    }

    companion object {
        private val ENCOURAGE_KINDS = setOf(BlockKind.WARMUP, BlockKind.EASY, BlockKind.COOLDOWN)
        private const val PACE_WINDOW = 30
        private const val EASY_PACE = 450
        private const val FAST_PACE = 330

        fun restore(s: RunSnapshot, plan: WorkoutPlan?): WorkoutRunner {
            val r = WorkoutRunner(plan, s.startMs)
            r.startMs = s.startMs
            r.pausedMs = s.pausedMs
            r.pauseStartMs = s.pauseStartMs
            r.finished = s.finished
            r.startedEmitted = s.startedEmitted
            r.currentIndex = s.currentIndex
            r.segMeters = s.segMeters
            r.segSeconds = s.segSeconds
            r.endingSoonFired = s.endingSoonFired
            r.totalMeters = s.totalMeters
            r.elapsed = s.elapsedSeconds
            r.kmEmitted = s.kmEmitted
            r.encourageAccum = s.encourageAccumSec
            r.nextEncourage = s.nextEncourageSec
            r.nextReminderAt = s.nextReminderAtSec
            r.paceSamples.addAll(s.paceSamples)
            r.track.addAll(s.track.map { Fix(it.tMs, it.lat, it.lon, it.accuracyM) })
            val segs = r.segments
            r.results.addAll(s.results.map { SegmentResult(segs[it.segmentIndex], it.meters, it.seconds) })
            r.planDone = s.planDone
            r.afterPlanMeters = s.afterPlanMeters
            r.gps = s.gps
            return r
        }
    }
}
