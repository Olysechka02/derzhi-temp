package com.olesya.intervalrun.domain.gym.stepper

import kotlinx.serialization.Serializable

enum class SegmentKind { WARMUP, STEADY, PEAK, COOLDOWN }

@Serializable
data class StepperSegment(val level: Int, val seconds: Int, val kind: SegmentKind)

/** Stepper block as ordered segments (repeats already expanded). */
@Serializable
data class StepperPlan(val segments: List<StepperSegment>) {
    val totalSeconds: Int get() = segments.sumOf { it.seconds }

    /**
     * План, сдвинутый на [delta] уровней (базовый уровень минус 6): все уровни не ниже 1. При 0 — тот же план.
     * Шаблоны недель заданы для базового уровня 6 (её тренажёр).
     */
    fun shifted(delta: Int): StepperPlan =
        if (delta == 0) this else StepperPlan(segments.map { it.copy(level = (it.level + delta).coerceAtLeast(1)) })

    companion object {
        const val MAX_SECONDS = 35 * 60
        const val WEEKS = 4

        private fun seg(level: Int, minutes: Double, kind: SegmentKind) =
            StepperSegment(level, (minutes * 60).toInt(), kind)

        private fun intervals(
            n: Int, peakLevel: Int, peakMin: Double, recLevel: Int, recMin: Double,
        ): List<StepperSegment> = List(n) {
            listOf(seg(peakLevel, peakMin, SegmentKind.PEAK), seg(recLevel, recMin, SegmentKind.STEADY))
        }.flatten()

        /** Week templates, weekIndex 0..3. Level ranges use the lower bound. */
        fun forWeek(weekIndex: Int, baseLevel: Int = DEFAULT_BASE_LEVEL): StepperPlan = forWeekAt6(weekIndex).shifted(baseLevel - DEFAULT_BASE_LEVEL)

        private fun forWeekAt6(weekIndex: Int): StepperPlan {
            val s = SegmentKind.STEADY
            val p = SegmentKind.PEAK
            val cool = seg(4, 3.0, SegmentKind.COOLDOWN)
            return StepperPlan(
                when (weekIndex) {
                    0 -> listOf(
                        seg(4, 4.0, SegmentKind.WARMUP),
                        seg(6, 6.0, s), seg(7, 3.0, p), seg(6, 6.0, s), seg(7, 3.0, p), cool,
                    )
                    1 -> listOf(seg(4, 4.0, SegmentKind.WARMUP), seg(6, 5.0, s)) +
                        intervals(5, 8, 1.0, 6, 2.0) + cool
                    2 -> listOf(seg(4, 4.0, SegmentKind.WARMUP), seg(7, 4.0, s)) +
                        intervals(6, 8, 1.0, 6, 1.5) + cool
                    3 -> return postCycleAt6(steady = 7, peak = 9, intervals = 8)
                    else -> throw IllegalArgumentException("weekIndex $weekIndex not in 0..3")
                },
            )
        }

        /** Week-4 shape parameterised by levels; week 4 itself is (7, 9, 8). */
        fun postCycle(steady: Int, peak: Int, intervals: Int, baseLevel: Int = DEFAULT_BASE_LEVEL): StepperPlan = postCycleAt6(steady, peak, intervals).shifted(baseLevel - DEFAULT_BASE_LEVEL)

        private fun postCycleAt6(steady: Int, peak: Int, intervals: Int): StepperPlan = StepperPlan(
            listOf(seg(5, 4.0, SegmentKind.WARMUP), seg(steady, 5.0, SegmentKind.STEADY)) +
                intervals(intervals, peak, 1.0, steady - 1, 1.0) +
                listOf(seg(steady, 3.0, SegmentKind.STEADY), seg(4, 3.0, SegmentKind.COOLDOWN)),
        )
    }
}
