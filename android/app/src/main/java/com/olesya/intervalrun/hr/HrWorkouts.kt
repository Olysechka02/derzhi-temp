package com.olesya.intervalrun.hr

import android.content.Context
import com.olesya.intervalrun.data.Repository
import com.olesya.intervalrun.domain.hr.PulseOutcome
import com.olesya.intervalrun.domain.hr.PulseRule
import java.util.concurrent.ConcurrentHashMap

/**
 * Пульс с часов на старте и в конце тренировок: бег (RunService), зал (маршрут тренировки + GymRepository),
 * блок степпера (StepperRun + запись блока). Нет запомненных часов — всё молча ничего не делает.
 * В конце: пульс был ≥ 50% времени — пишется в обычные поля пульса, иначе — только подсказка.
 */
object HrWorkouts {
    const val RUN = "run"
    const val STEPPER = "stepper"
    fun gymKey(sessionId: Long) = "gym:$sessionId"

    // ---- бег ----

    fun runStarted(startMs: Long) {
        if (HrMonitor.hasSession(RUN)) return
        if (HrMonitor.acquire(RUN)) HrMonitor.startSession(RUN, startMs)
    }

    /** Конец бега (до показа итога): пульс ≥ 50% — в поля тренировки. Часы отпускаются. */
    suspend fun runFinished(repo: Repository, runId: Long): PulseOutcome {
        val outcome = PulseRule.decide(HrMonitor.endSession(RUN))
        HrMonitor.release(RUN)
        if (outcome is PulseOutcome.Auto) repo.setRunPulse(runId, outcome.avg, outcome.max)
        return outcome
    }

    /** Сервис остановлен (любой путь): ничего не держим. */
    fun runStopped() {
        HrMonitor.endSession(RUN)
        HrMonitor.release(RUN)
    }

    // ---- зал ----

    /** Экран идущей тренировки зала открыт (и после перезапуска приложения): подключаемся, если ещё нет. */
    fun gymOpened(context: Context, sessionId: Long, startedAtMs: Long) {
        val key = gymKey(sessionId)
        if (HrMonitor.hasSession(key)) return
        if (!HrMonitor.acquire(key)) return
        HrMonitor.startSession(key, startedAtMs)
        HrService.update(context)
    }

    /** Тренировка зала завершена или убрана (из GymRepository). */
    fun gymEnded(sessionId: Long): PulseOutcome {
        val key = gymKey(sessionId)
        val outcome = PulseRule.decide(HrMonitor.endSession(key))
        HrMonitor.release(key)
        HrMonitor.appContext?.let { HrService.update(it) }
        return outcome
    }

    // ---- степпер ----

    private var stepperDone: Pair<Long, PulseOutcome>? = null
    private val suggestions = ConcurrentHashMap<Long, Int>()

    fun stepperStarted(context: Context, startMs: Long) {
        if (!HrMonitor.acquire(STEPPER)) return
        HrMonitor.endSession(STEPPER) // хвост прошлого блока, если он не закрылся
        HrMonitor.startSession(STEPPER, startMs)
        HrService.update(context)
    }

    /**
     * Блок степпера, начатый в [startMs], закончился в [endMs]. Повторный вызов для того же блока (повтор записи
     * после ошибки) отдаёт тот же итог.
     */
    @Synchronized
    fun stepperEnded(startMs: Long, endMs: Long): PulseOutcome {
        stepperDone?.let { (s, o) -> if (s == startMs) return o }
        val outcome = PulseRule.decide(HrMonitor.endSession(STEPPER, endMs))
        HrMonitor.release(STEPPER)
        HrMonitor.appContext?.let { HrService.update(it) }
        stepperDone = startMs to outcome
        return outcome
    }

    /** Пульса было мало: запомнить подсказку для экрана «Степпер готов». */
    fun remember(blockId: Long, outcome: PulseOutcome) {
        if (outcome is PulseOutcome.Suggest) suggestions[blockId] = outcome.avg
    }

    fun stepperSuggestion(blockId: Long): Int? = suggestions[blockId]

    fun resetForTests() {
        stepperDone = null
        suggestions.clear()
    }
}
