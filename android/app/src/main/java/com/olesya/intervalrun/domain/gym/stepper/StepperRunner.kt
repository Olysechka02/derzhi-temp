package com.olesya.intervalrun.domain.gym.stepper

/** Что происходит в блоке степпера (для голоса и уведомления). */
sealed interface StepperEvent {
    /**
     * Начался отрезок [index] (в том числе первый — сразу после старта). [previousEnded] — предыдущий отрезок
     * дошёл до конца по времени (не первый отрезок и не переход с полоски): перед началом звучит сигнал конца.
     */
    data class SegmentStarted(val index: Int, val previousEnded: Boolean = false) : StepperEvent

    /** Через 10 с начнётся отрезок [nextIndex]. */
    data class ChangeSoon(val nextIndex: Int) : StepperEvent

    /** 10 с до конца всего блока. */
    data object EndSoon : StepperEvent

    /** Поддерживающая фраза (в середине длинной ровной части). */
    data object Encourage : StepperEvent

    /** План пройден до конца. */
    data object Finished : StepperEvent
}

/** Срез состояния для экрана и уведомления. */
data class StepperSnapshot(
    val index: Int,
    val segment: StepperSegment,
    val segmentRemainingSec: Int,
    /** 0..1 — доля пройденного времени отрезка (змейка). */
    val segmentProgress: Float,
    val elapsedSec: Int,
    val remainingSec: Int,
    val paused: Boolean,
    val finished: Boolean,
    /** Позиция во времени плана, с (с переходами; для подсказок полоски). */
    val positionSec: Int = elapsedSec,
)

/**
 * Ход блока степпера по времени (без android): отрезки идут подряд, пауза останавливает время.
 * [tick] возвращает события один раз; опоздавший тик (телефон спал) объявляет только текущий отрезок,
 * без пропущенных «через десять секунд».
 */
class StepperRunner(val plan: StepperPlan, private val startMs: Long) {
    private val starts: IntArray = IntArray(plan.segments.size).also { arr ->
        var acc = 0
        plan.segments.forEachIndexed { i, s -> arr[i] = acc; acc += s.seconds }
    }
    private val total = plan.totalSeconds
    private var pausedTotalMs = 0L
    private var pausedAtMs: Long? = null
    private var endedAtElapsedMs: Long? = null
    private var announced = -1
    private var changeSoonFor = -1
    private var encouragedFor = -1
    private var lastEncourageSec = Int.MIN_VALUE / 2
    private var finishedReported = false

    /** Отрезок, на который перешли с полоски: его предыдущий не «закончился». */
    private var jumpedTo = -1

    /** Сдвиг времени плана от переходов на будущие отрезки, мс. */
    private var jumpOffsetMs = 0L

    /** Пропущенные переходом куски времени плана [from, to), мс: в сделанное не входят. */
    private val skipped = mutableListOf<LongRange>()

    val paused: Boolean get() = pausedAtMs != null
    val finished: Boolean get() = endedAtElapsedMs != null

    /** Позиция во времени плана, мс (идущее время без пауз + переходы). */
    fun elapsedMs(nowMs: Long): Long {
        endedAtElapsedMs?.let { return it }
        val ref = pausedAtMs ?: nowMs
        return (ref - startMs - pausedTotalMs + jumpOffsetMs).coerceIn(0L, total * 1000L)
    }

    private fun skippedBefore(posMs: Long): Long = skipped.sumOf { (minOf(it.last, posMs) - it.first).coerceAtLeast(0) }

    /** Можно ли перейти на отрезок [index]: только на будущий, пока блок идёт (или на паузе). */
    fun canJumpTo(index: Int, nowMs: Long): Boolean =
        !finished && index in plan.segments.indices && index > indexAt((elapsedMs(nowMs) / 1000).toInt())

    /**
     * Перейти к началу будущего отрезка [index] (подтверждённый переход с полоски). Пропущенное время
     * не засчитывается: ни в «прошло», ни в фактические секунды (правило 80%). Новый отрезок объявит [tick].
     */
    fun jumpTo(index: Int, nowMs: Long): Boolean {
        if (!canJumpTo(index, nowMs)) return false
        val pos = elapsedMs(nowMs)
        val target = starts[index] * 1000L
        skipped += pos..target
        jumpOffsetMs += target - pos
        // «Через десять секунд» для пропущенного отрезка уже не нужно.
        changeSoonFor = -1
        jumpedTo = index
        return true
    }

    fun pause(nowMs: Long) {
        if (paused || finished) return
        pausedAtMs = nowMs
    }

    fun resume(nowMs: Long) {
        val at = pausedAtMs ?: return
        pausedTotalMs += (nowMs - at).coerceAtLeast(0)
        pausedAtMs = null
    }

    /** Закончить сейчас (удержание «Завершить»): время дальше не идёт. */
    fun stop(nowMs: Long) {
        if (finished) return
        endedAtElapsedMs = elapsedMs(nowMs)
        pausedAtMs = null
    }

    private fun indexAt(elapsedSec: Int): Int {
        if (plan.segments.isEmpty()) return 0
        var i = 0
        while (i + 1 < starts.size && elapsedSec >= starts[i + 1]) i++
        return i
    }

    fun snapshot(nowMs: Long): StepperSnapshot {
        val ms = elapsedMs(nowMs)
        val sec = (ms / 1000).toInt()
        val i = indexAt(sec)
        val seg = plan.segments[i]
        val inSegMs = ms - starts[i] * 1000L
        val segLeftMs = (seg.seconds * 1000L - inSegMs).coerceAtLeast(0)
        return StepperSnapshot(
            index = i,
            segment = seg,
            segmentRemainingSec = ((segLeftMs + 999) / 1000).toInt(),
            segmentProgress = if (seg.seconds <= 0) 1f else (inSegMs.toFloat() / (seg.seconds * 1000f)).coerceIn(0f, 1f),
            // «Прошло» — сделанное время: без пропущенного переходом.
            elapsedSec = ((ms - skippedBefore(ms)) / 1000).toInt(),
            remainingSec = ((total * 1000L - ms + 999) / 1000).toInt().coerceAtLeast(0),
            paused = paused,
            finished = finished,
            positionSec = sec,
        )
    }

    fun tick(nowMs: Long): List<StepperEvent> {
        if (plan.segments.isEmpty()) return emptyList()
        val ms = elapsedMs(nowMs)
        if (!finished && ms >= total * 1000L) {
            endedAtElapsedMs = total * 1000L
        }
        if (finished) {
            if (finishedReported) return emptyList()
            finishedReported = true
            // Остановлен вручную — без «Степпер готов!» (это скажет только конец плана).
            return if (ms >= total * 1000L) listOf(StepperEvent.Finished) else emptyList()
        }
        if (paused) return emptyList()
        val out = mutableListOf<StepperEvent>()
        val sec = (ms / 1000).toInt()
        val i = indexAt(sec)
        val seg = plan.segments[i]
        if (i != announced) {
            announced = i
            out += StepperEvent.SegmentStarted(i, previousEnded = i > 0 && jumpedTo != i)
            return out // в ту же секунду другие фразы не нужны
        }
        val segLeftMs = (starts[i] + seg.seconds) * 1000L - ms
        if (changeSoonFor != i && segLeftMs <= TEN_MS && seg.seconds > MIN_SEGMENT_FOR_WARNING) {
            changeSoonFor = i
            out += if (i == plan.segments.lastIndex) StepperEvent.EndSoon else StepperEvent.ChangeSoon(i + 1)
            return out
        }
        val inSeg = sec - starts[i]
        if (encouragedFor != i && seg.kind == SegmentKind.STEADY && seg.seconds >= ENCOURAGE_MIN_SEGMENT &&
            inSeg >= seg.seconds / 2 && segLeftMs > ENCOURAGE_QUIET_MS && sec - lastEncourageSec >= ENCOURAGE_GAP_SEC
        ) {
            encouragedFor = i
            lastEncourageSec = sec
            out += StepperEvent.Encourage
        }
        return out
    }

    /** Фактические секунды по отрезкам (недошедшие — 0, текущий — сколько прошло). */
    fun actualSeconds(nowMs: Long): List<Int> {
        val pos = elapsedMs(nowMs)
        return plan.segments.mapIndexed { i, s ->
            val from = starts[i] * 1000L
            val to = minOf(from + s.seconds * 1000L, pos)
            if (to <= from) return@mapIndexed 0
            val gaps = skipped.sumOf { (minOf(it.last, to) - maxOf(it.first, from)).coerceAtLeast(0) }
            ((to - from - gaps) / 1000).toInt().coerceIn(0, s.seconds)
        }
    }

    private companion object {
        const val TEN_MS = 10_000L
        /** На коротких отрезках «через десять секунд» не говорим: они начались только что. */
        const val MIN_SEGMENT_FOR_WARNING = 20
        const val ENCOURAGE_MIN_SEGMENT = 240
        const val ENCOURAGE_GAP_SEC = 480
        const val ENCOURAGE_QUIET_MS = 25_000L
    }
}
