package com.olesya.intervalrun.domain.hr

/** Итог пульса за тренировку: [coverage] — доля времени тренировки (0..1), когда пульс был. */
data class PulseResult(val avg: Int?, val max: Int?, val samples: Int, val coverage: Double)

/**
 * Накопитель пульса одной тренировки (бег, зал, блок степпера) с момента [startMs].
 * Среднее — взвешенное по времени: значение действует до следующего пакета, но не дольше [maxHoldMs]
 * (связь пропала — время без пакетов не покрыто). Отбрасываются 0, ниже [MIN_BPM], выше [MAX_BPM] и пакеты
 * «нет контакта с кожей». Разрывы связи ([gap]) не ломают накопление: после переподключения считается дальше.
 * Не потокобезопасен — снаружи под общим замком.
 */
class PulseSession(val startMs: Long, private val maxHoldMs: Long = MAX_HOLD_MS) {
    private var lastAt: Long? = null
    private var lastBpm = 0
    private var weighted = 0.0
    private var coveredMs = 0L
    private var max: Int? = null
    private var count = 0
    private var plainSum = 0L

    fun add(tMs: Long, sample: HrSample) {
        val t = maxOf(tMs, startMs)
        if (!valid(sample)) {
            close(t)
            return
        }
        close(t)
        lastAt = t
        lastBpm = sample.bpm
        max = maxOf(max ?: 0, sample.bpm)
        count++
        plainSum += sample.bpm
    }

    /** Связь с датчиком пропала в [tMs]: последнее значение дальше не держим. */
    fun gap(tMs: Long) = close(maxOf(tMs, startMs))

    fun result(endMs: Long): PulseResult {
        val span = endMs - startMs
        val open = lastAt?.let { holdMs(it, endMs) } ?: 0L
        val covered = coveredMs + open
        val sum = weighted + lastBpm.toDouble() * open
        val avg = when {
            covered > 0 -> Math.round(sum / covered).toInt()
            count > 0 -> Math.round(plainSum.toDouble() / count).toInt()
            else -> null
        }
        val coverage = if (span <= 0) 0.0 else (covered.toDouble() / span).coerceIn(0.0, 1.0)
        return PulseResult(avg, max, count, coverage)
    }

    private fun close(t: Long) {
        val from = lastAt ?: return
        val dt = holdMs(from, t)
        weighted += lastBpm.toDouble() * dt
        coveredMs += dt
        lastAt = null
    }

    private fun holdMs(from: Long, to: Long) = (to - from).coerceIn(0L, maxHoldMs)

    companion object {
        const val MAX_HOLD_MS = 5_000L

        /** Ниже — мусор датчика (пульс в покое не бывает 1–29), 0 — «нет значения» по спецификации. */
        const val MIN_BPM = 30
        const val MAX_BPM = 230

        fun valid(s: HrSample): Boolean = s.bpm in MIN_BPM..MAX_BPM && s.contact != Contact.NO_CONTACT
    }
}

/** Что делать с измеренным пульсом в конце тренировки. */
sealed interface PulseOutcome {
    /** Пульс был ≥ 50% времени: пишется в поля пульса, как будто внесла сама. */
    data class Auto(val avg: Int, val max: Int) : PulseOutcome

    /** Пульса мало: обычный ручной ввод, значение — подсказка. */
    data class Suggest(val avg: Int, val max: Int) : PulseOutcome

    data object None : PulseOutcome
}

object PulseRule {
    const val MIN_COVERAGE = 0.5

    /** Как и при ручном вводе пульса степпера: 60–220. */
    private val MANUAL_RANGE = 60..220

    fun decide(r: PulseResult?): PulseOutcome {
        val avg = r?.avg ?: return PulseOutcome.None
        val max = r.max ?: return PulseOutcome.None
        val enterable = avg in MANUAL_RANGE && max in MANUAL_RANGE
        return if (r.coverage >= MIN_COVERAGE && enterable) PulseOutcome.Auto(avg, max) else PulseOutcome.Suggest(avg, max)
    }
}

/** Переподключение к часам: 1, 2, 4, 8, 16, 30, 30… с; после удачного подключения — [reset]. */
class ReconnectPolicy(private val baseMs: Long = 1_000, private val capMs: Long = 30_000) {
    private var attempt = 0

    fun nextDelayMs(): Long {
        val d = (baseMs shl attempt.coerceAtMost(20)).coerceAtMost(capMs)
        attempt++
        return d
    }

    fun reset() {
        attempt = 0
    }
}
