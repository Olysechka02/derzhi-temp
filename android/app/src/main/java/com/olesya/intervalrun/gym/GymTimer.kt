package com.olesya.intervalrun.gym

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import com.olesya.intervalrun.domain.gym.RestEvent
import com.olesya.intervalrun.domain.gym.RestTimer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Таймер отдыха зала: один на приложение, живёт между упражнениями. Голос и работа при погашенном
 * экране — в [GymTimerService] (foreground). Все методы — с главного потока.
 */
object GymTimer {
    private const val TAG = "GymTimer"

    /** Идущий отдых: конец (System.currentTimeMillis) и полная длительность. */
    data class State(val endAtMs: Long, val totalSec: Int)

    private val timer = RestTimer()
    private val _state = MutableStateFlow<State?>(null)
    val state: StateFlow<State?> = _state.asStateFlow()

    /** Подставляется в тестах. */
    internal var clock: () -> Long = System::currentTimeMillis

    val running: Boolean get() = timer.running

    fun start(context: Context, seconds: Int) {
        timer.start(clock(), seconds)
        publish()
        startService(context, null)
    }

    /** −15 / +15 с. */
    fun add(deltaSec: Int) {
        timer.add(clock(), deltaSec)
        publish()
    }

    fun skip() {
        timer.skip()
        publish()
    }

    /** Секунды до конца; null — отдыха нет. */
    fun remainingSec(nowMs: Long = clock()): Int? = timer.remainingSec(nowMs)

    internal fun tick(nowMs: Long): List<RestEvent> {
        val events = timer.tick(nowMs)
        if (events.isNotEmpty()) publish()
        return events
    }

    private fun publish() {
        val end = timer.endAtMs
        _state.value = if (end == null) null else State(end, timer.totalSec)
    }

    internal fun startService(context: Context, action: String?) {
        val app = context.applicationContext
        try {
            ContextCompat.startForegroundService(app, Intent(app, GymTimerService::class.java).setAction(action))
        } catch (e: Exception) {
            // Запуск из фона запрещён и т. п.: таймер на экране идёт, голоса при погашенном экране не будет.
            Log.w(TAG, "cannot start gym timer service", e)
        }
    }
}
