package com.olesya.intervalrun.gym

import com.olesya.intervalrun.domain.gym.Cooldown
import com.olesya.intervalrun.domain.gym.Warmup
import com.olesya.intervalrun.domain.gym.WarmupClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Таймер разминки (или заминки) одной тренировки на [totalSec]. Держится в долгоживущем scope (навхоста), а не
 * в экране: ушла со страницы — отсчёт идёт, на нуле всё равно вибрация и сигнал ([start] onEnd).
 */
open class PhaseTimer(private val totalSec: Int) {
    data class State(val sessionId: Long, val clock: WarmupClock, val ended: Boolean = false)

    private val _state = MutableStateFlow<State?>(null)
    val state: StateFlow<State?> = _state
    private var job: Job? = null

    fun of(sessionId: Long): State? = _state.value?.takeIf { it.sessionId == sessionId }

    /** Часы тренировки [sessionId] (не запускались — пустые на [totalSec]). */
    fun clockOf(state: State?, sessionId: Long): WarmupClock =
        state?.takeIf { it.sessionId == sessionId }?.clock ?: WarmupClock(totalSec = totalSec)

    /** Сколько уже идёт отсчёт тренировки [sessionId], с; null — не запускала. */
    fun elapsedSecOf(sessionId: Long, nowMs: Long): Int? = of(sessionId)?.clock?.elapsedSec(nowMs)?.takeIf { it > 0 }

    /** Старт или продолжение; дошедший до конца отсчёт начинается заново. */
    fun start(scope: CoroutineScope, sessionId: Long, nowMs: Long, onEnd: () -> Unit) {
        val cur = of(sessionId)?.takeIf { !it.ended } ?: State(sessionId, WarmupClock(totalSec = totalSec))
        val clock = cur.clock.start(nowMs)
        _state.value = State(sessionId, clock)
        job?.cancel()
        job = scope.launch {
            delay(clock.remainingMs(nowMs))
            val s = _state.value
            if (s != null && s.sessionId == sessionId && s.clock.running) {
                _state.value = s.copy(clock = s.clock.finished(), ended = true)
                onEnd()
            }
        }
    }

    fun stop(sessionId: Long, nowMs: Long) {
        val s = of(sessionId) ?: return
        job?.cancel()
        _state.value = s.copy(clock = s.clock.stop(nowMs))
    }

    /** Для тестов и смены тренировки. */
    fun reset() {
        job?.cancel()
        _state.value = null
    }
}

/** Разминка: 5 минут в начале тренировки. */
object WarmupTimer : PhaseTimer(Warmup.TOTAL_SEC)

/** Заминка: 5 минут растяжки в конце тренировки. */
object CooldownTimer : PhaseTimer(Cooldown.TOTAL_SEC)
