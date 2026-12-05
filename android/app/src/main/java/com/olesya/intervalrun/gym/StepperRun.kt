package com.olesya.intervalrun.gym

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import com.olesya.intervalrun.domain.gym.stepper.StepperPlan
import com.olesya.intervalrun.domain.gym.stepper.StepperRunner
import com.olesya.intervalrun.domain.gym.stepper.StepperTrial
import com.olesya.intervalrun.domain.voice.Phrases
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Идущий блок степпера: один на приложение. Время и голос при погашенном экране — в [StepperService]
 * (foreground), экран только показывает [snapshot]. Все методы — с главного потока.
 */
object StepperRun {
    private const val TAG = "StepperRun"

    /** [version] меняется на паузе/продолжении (для экрана и уведомления). */
    data class Active(val runner: StepperRunner, val startedAtMs: Long, val version: Int = 0)

    /** Блок записан и ждёт ответа «Как было?». */
    data class Done(val blockId: Long)

    /** Записать блок: (активный, конец, фактические секунды по отрезкам) → id. Подключает IntervalApp. */
    var saver: (suspend (Active, Long, List<Int>) -> Long)? = null

    /** Голос сервиса (пауза/продолжение с экрана). */
    internal var voice: ((List<String>) -> Unit)? = null

    internal var clock: () -> Long = System::currentTimeMillis

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _active = MutableStateFlow<Active?>(null)
    val active: StateFlow<Active?> = _active.asStateFlow()
    private val _done = MutableStateFlow<Done?>(null)
    val done: StateFlow<Done?> = _done.asStateFlow()

    /** Итог пробного блока «Не знаю»: [baseLevel] — уровень, который становится базовым. */
    data class TrialResult(val baseLevel: Int)

    private val _trialResult = MutableStateFlow<TrialResult?>(null)
    val trialResult: StateFlow<TrialResult?> = _trialResult.asStateFlow()

    /** Итог пробного блока принят (базовый уровень записан) — сигнал погашен. */
    fun consumeTrial() {
        _trialResult.value = null
    }

    private val _saving = MutableStateFlow(false)

    /** Закончившийся блок ещё записывается (или ждёт «Повторить»): новый начинать нельзя. */
    val saving: StateFlow<Boolean> = _saving.asStateFlow()

    /** Можно ли начать новый блок: ничего не идёт и не записывается. */
    fun canStart(): Boolean = _active.value == null && !_saving.value && pending == null

    /** Начать блок (если нельзя — [canStart] — ничего). Отдых зала гасится: степпер — отдельная активность. */
    fun start(context: Context, plan: StepperPlan): Boolean {
        if (!canStart() || plan.segments.isEmpty()) return false
        val now = clock()
        _active.value = Active(StepperRunner(plan, now), now)
        // Пульс с часов, если они запомнены; пробный блок «Не знаю» никуда не записывается.
        if (!StepperTrial.isTrial(plan)) com.olesya.intervalrun.hr.HrWorkouts.stepperStarted(context, now)
        GymTimer.skip()
        startService(context, null)
        return true
    }

    fun pause() {
        val a = _active.value ?: return
        if (a.runner.paused) return
        a.runner.pause(clock())
        _active.value = a.copy(version = a.version + 1)
        voice?.invoke(Phrases.pauseOn())
    }

    fun resume() {
        val a = _active.value ?: return
        if (!a.runner.paused) return
        a.runner.resume(clock())
        _active.value = a.copy(version = a.version + 1)
        voice?.invoke(Phrases.pauseOff())
    }

    /**
     * Подтверждённый переход на будущий отрезок [index] (долгое нажатие на полоске + «Перейти»).
     * Пропущенное время не засчитывается; новый уровень объявит голос сервиса на ближайшем тике.
     */
    fun jumpTo(index: Int): Boolean {
        val a = _active.value ?: return false
        if (!a.runner.jumpTo(index, clock())) return false
        _active.value = a.copy(version = a.version + 1)
        return true
    }

    /** «Завершить» удержанием: блок записывается с фактическим временем. */
    fun finish() {
        val a = _active.value ?: return
        a.runner.stop(clock())
        complete()
    }

    /** Запасной путь, если сервис не запустился: время плана вышло — блок заканчивается с экрана. */
    fun finishIfOver() {
        val a = _active.value ?: return
        val now = clock()
        if (a.runner.paused || a.runner.snapshot(now).remainingSec > 0) return
        a.runner.stop(now)
        complete()
    }

    /** Блок закончился (конец плана или [finish]): запись в базу и сигнал экрану ответа. Вызывается один раз. */
    internal fun complete() {
        val a = _active.value ?: return
        if (!a.runner.finished) return
        if (StepperTrial.isTrial(a.runner.plan)) {
            // Пробный блок: не записывается и прогрессию не двигает; итог — подобранный базовый уровень.
            _active.value = null
            _trialResult.value = TrialResult(StepperTrial.baseFor(a.runner.actualSeconds(clock())))
            return
        }
        // Сначала «записывается», потом активного нет: окна, где можно начать второй блок, не бывает.
        _saving.value = true
        _active.value = null
        val end = clock()
        val actual = a.runner.actualSeconds(end)
        persist(Pending(a, end, actual))
    }

    /** Блок, который не удалось записать: держится в памяти до «Повторить». */
    private data class Pending(val active: Active, val endMs: Long, val actual: List<Int>)

    private var pending: Pending? = null
    private val _saveFailed = MutableStateFlow(false)

    /** Запись блока не удалась — показать «Повторить» ([retrySave]). */
    val saveFailed: StateFlow<Boolean> = _saveFailed.asStateFlow()

    private fun persist(p: Pending) {
        val save = saver
        if (save == null) {
            Log.e(TAG, "no saver, stepper block kept in memory")
            pending = p
            _saveFailed.value = true
            return
        }
        scope.launch {
            try {
                val id = save(p.active, p.endMs, p.actual)
                pending = null
                _saveFailed.value = false
                _done.value = Done(id)
                _saving.value = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "stepper block save failed", e)
                pending = p
                _saveFailed.value = true
            }
        }
    }

    /** «Повторить» запись блока после ошибки. */
    fun retrySave() {
        val p = pending ?: return
        _saveFailed.value = false
        persist(p)
    }

    private val _openRequests = MutableStateFlow(0)

    /** Растёт на каждый тап по уведомлению степпера: навигация открывает экран идущего блока. */
    val openRequests: StateFlow<Int> = _openRequests.asStateFlow()

    fun requestOpen() {
        _openRequests.value += 1
    }

    /** Интент уведомления степпера (MainActivity передаёт его в [requestOpen]). */
    const val EXTRA_OPEN_STEPPER = "com.olesya.intervalrun.OPEN_STEPPER"

    /** Экран ответа открыт — сигнал погашен. */
    fun consumeDone(blockId: Long) {
        if (_done.value?.blockId == blockId) _done.value = null
    }

    internal fun startService(context: Context, action: String?) {
        val app = context.applicationContext
        try {
            ContextCompat.startForegroundService(app, Intent(app, StepperService::class.java).setAction(action))
        } catch (e: Exception) {
            // Запуск из фона запрещён и т. п.: время на экране идёт, голоса при погашенном экране не будет.
            Log.w(TAG, "cannot start stepper service", e)
        }
    }
}
