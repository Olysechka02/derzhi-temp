package com.olesya.intervalrun.domain.gym

/** Что сказать голосом. */
enum class RestEvent { TEN_LEFT, DONE }

/** Сигналы обратного отсчёта упражнения на время: 3-2-1 — лёгкая вибрация, 0 — голос и вибрация. */
enum class TimedCue { TICK, DONE }

/** Сигнал на секунде [remainingSec] отсчёта (каждая секунда — один раз); null — молча. */
fun timedCue(remainingSec: Int): TimedCue? = when (remainingSec) {
    3, 2, 1 -> TimedCue.TICK
    0 -> TimedCue.DONE
    else -> null
}

/**
 * Логика таймера отдыха (без android): старт после подхода, −15/+15 с, «Пропустить».
 * «Через десять секунд» звучит один раз, если на старте (или после +15) оставалось больше 10 с;
 * «Отдых закончился» — на нуле. Опоздавший тик (телефон спал) — только «закончился».
 * Уход в минус кнопкой −15 заканчивает отдых молча.
 */
class RestTimer {
    var endAtMs: Long? = null
        private set
    var totalSec: Int = 0
        private set
    private var tenArmed = false

    val running: Boolean get() = endAtMs != null

    fun start(nowMs: Long, seconds: Int) {
        totalSec = seconds
        endAtMs = nowMs + seconds * 1000L
        tenArmed = seconds > 10
    }

    fun add(nowMs: Long, deltaSec: Int) {
        val end = endAtMs ?: return
        val newEnd = end + deltaSec * 1000L
        if (newEnd <= nowMs) {
            skip()
            return
        }
        endAtMs = newEnd
        totalSec = (totalSec + deltaSec).coerceAtLeast(1)
        if (newEnd - nowMs > TEN_MS) tenArmed = true
        else if (deltaSec < 0) tenArmed = false
    }

    fun skip() {
        endAtMs = null
        tenArmed = false
    }

    /** Секунды до конца (округление вверх); null — таймер не идёт. */
    fun remainingSec(nowMs: Long): Int? {
        val end = endAtMs ?: return null
        val left = end - nowMs
        return if (left <= 0) 0 else ((left + 999) / 1000).toInt()
    }

    fun tick(nowMs: Long): List<RestEvent> {
        val end = endAtMs ?: return emptyList()
        val left = end - nowMs
        if (left <= 0) {
            skip()
            return listOf(RestEvent.DONE)
        }
        if (tenArmed && left <= TEN_MS) {
            tenArmed = false
            return listOf(RestEvent.TEN_LEFT)
        }
        return emptyList()
    }

    private companion object {
        const val TEN_MS = 10_000L
    }
}
