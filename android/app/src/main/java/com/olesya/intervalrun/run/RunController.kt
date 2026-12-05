package com.olesya.intervalrun.run

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.olesya.intervalrun.IntervalApp
import com.olesya.intervalrun.domain.model.WorkoutPlan
import com.olesya.intervalrun.domain.run.RunState
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

/**
 * Связка UI ↔ [RunService]. Сервис владеет WorkoutRunner и публикует состояние сюда.
 * Все методы вызываются с главного потока.
 */
object RunController {
    private const val TAG = "RunController"

    private val _state = MutableStateFlow<RunState?>(null)
    val state: StateFlow<RunState?> = _state.asStateFlow()

    private val _plan = MutableStateFlow<WorkoutPlan?>(null)

    /** План текущей тренировки (null — «Без плана» или тренировки нет). */
    val plan: StateFlow<WorkoutPlan?> = _plan.asStateFlow()

    private val _lastFinishedRunId = MutableStateFlow<Long?>(null)
    val lastFinishedRunId: StateFlow<Long?> = _lastFinishedRunId.asStateFlow()

    private val _serviceVoiceIdle = MutableStateFlow(true)

    /** false, пока голос сервиса договаривает финальную фразу; экран итога ждёт его, чтобы голоса не наложились. */
    val serviceVoiceIdle: StateFlow<Boolean> = _serviceVoiceIdle.asStateFlow()

    /** Текст ошибки для UI (например, нет разрешения на геолокацию); null — всё в порядке. */
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val scope = MainScope()
    private var service: RunService? = null
    private var runId: Long? = null

    private val _activeRunId = MutableStateFlow<Long?>(null)

    /** Идущая (или только что начатая) тренировка в базе: к ней крепятся фото с экрана бега. */
    val activeRunId: StateFlow<Long?> = _activeRunId.asStateFlow()
    private var cleanupJob: Job? = null

    /** Итог попытки старта. */
    enum class StartResult {
        STARTED,

        /** Геолокация выключена в системе — не стартуем, UI предлагает её включить. */
        LOCATION_OFF,

        /** Другая причина — текст в [error]. */
        FAILED,
    }

    /** Запускает тренировку из очереди; null → «Без плана». */
    fun start(context: Context, queueItemId: Long?): StartResult = launch(context, queueItemId, plan = null)

    /** Запуск с явно заданным планом (debug-кнопка полевого теста), без привязки к очереди. */
    fun startWithPlan(context: Context, plan: WorkoutPlan): StartResult = launch(context, null, plan)

    fun pause() {
        service?.requestPause()
    }

    fun resume() {
        service?.requestResume()
    }

    /** Завершает тренировку; возвращает runId для экрана итога (запись в базу дописывается асинхронно → [lastFinishedRunId]). */
    fun finish(): Long? {
        val s = service ?: return null
        s.requestFinish()
        return runId
    }

    fun clearError() {
        _error.value = null
    }

    /**
     * При создании активности: убираем брошенные черновики (незасчитанные без «Сохранить»).
     * [freshStart] — активность создана с нуля (не восстановлена), значит итог черновика точно не открыт:
     * убираются черновики, чей итог уже показывался. Неувиденные остаются — их итог откроет AppNavHost.
     */
    fun cleanupProvisional(context: Context, freshStart: Boolean) {
        val app = context.applicationContext as? IntervalApp ?: return
        val serviceRunning = service != null
        cleanupJob = scope.launch {
            try {
                // Удалённые без «Вернуть» стираются только на свежем запуске: при повороте снекбар живёт дальше.
                app.repository.cleanupOnActivityCreate(freshStart, serviceRunning)
                app.gymRepository.cleanupOnActivityCreate(freshStart)
            } catch (e: Exception) {
                Log.w(TAG, "startup cleanup failed", e)
            }
        }
    }

    /** При открытии приложения: если в базе есть незавершённая тренировка, а сервиса нет — поднимаем его. */
    fun restoreIfNeeded(context: Context) {
        if (service != null) return
        val app = context.applicationContext
        scope.launch {
            cleanupJob?.join() // уборка до восстановления: дописанный при восстановлении черновик она не заденет
            val active = runCatching { (app as IntervalApp).repository.activeRun() }.getOrNull() ?: return@launch
            if (service != null) return@launch
            if (!hasLocationPermission(app)) {
                _error.value = "Не могу продолжить тренировку: нет доступа к точной геолокации"
                return@launch
            }
            Log.i(TAG, "restoring run ${active.first}")
            startService(app, Intent(app, RunService::class.java).setAction(RunService.ACTION_RESTORE))
        }
    }

    fun hasLocationPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    private fun launch(context: Context, queueItemId: Long?, plan: WorkoutPlan?): StartResult {
        val app = context.applicationContext
        if (service != null) {
            _error.value = "Тренировка уже идёт"
            return StartResult.FAILED
        }
        if (!hasLocationPermission(app)) {
            _error.value = "Нет доступа к точной геолокации — открой «Настройки»"
            return StartResult.FAILED
        }
        if (!LocationSource.isLocationEnabled(app)) return StartResult.LOCATION_OFF
        _error.value = null
        _state.value = null
        _plan.value = null
        runId = null
        _activeRunId.value = null
        val intent = Intent(app, RunService::class.java).setAction(RunService.ACTION_START)
        queueItemId?.let { intent.putExtra(RunService.EXTRA_QUEUE_ITEM_ID, it) }
        plan?.let { intent.putExtra(RunService.EXTRA_PLAN_JSON, Json.encodeToString(WorkoutPlan.serializer(), it)) }
        return if (startService(app, intent)) StartResult.STARTED else StartResult.FAILED
    }

    private fun startService(context: Context, intent: Intent): Boolean = try {
        ContextCompat.startForegroundService(context, intent)
        true
    } catch (e: Exception) {
        // ForegroundServiceStartNotAllowedException / SecurityException — не падаем.
        Log.w(TAG, "cannot start run service", e)
        _error.value = "Не удалось запустить запись тренировки"
        false
    }

    internal fun attach(s: RunService) {
        service = s
    }

    internal fun detach(s: RunService) {
        if (service === s) service = null
    }

    internal fun publish(state: RunState) {
        _state.value = state
    }

    internal fun onRunStarted(id: Long, plan: WorkoutPlan? = null) {
        runId = id
        _activeRunId.value = id
        _plan.value = plan
    }

    internal fun onRunFinished(id: Long) {
        _lastFinishedRunId.value = id
    }

    internal fun onServiceVoiceIdle(idle: Boolean) {
        _serviceVoiceIdle.value = idle
    }

    internal fun onServiceError(message: String) {
        _error.value = message
    }
}
