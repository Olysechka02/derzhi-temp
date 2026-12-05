package com.olesya.intervalrun.hr

import android.content.Context
import com.olesya.intervalrun.domain.hr.HrSample
import com.olesya.intervalrun.domain.hr.PulseResult
import com.olesya.intervalrun.domain.hr.PulseSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Одно соединение с запомненными часами на всё приложение. Соединение держится, пока есть хоть один
 * «владелец» ([acquire]: бег, тренировка зала, блок степпера, экран настроек), и отпускается с последним.
 * Пакеты пульса идут во все открытые накопители ([startSession]) — у бега, зала и степпера свои.
 * Сам по себе процесс не держит: во время бега его держит RunService, в зале и на степпере — HrService.
 */
object HrMonitor {
    data class Status(val remembered: Boolean = false, val connected: Boolean = false, val bpm: Int? = null, val atMs: Long? = null)

    var clock: () -> Long = System::currentTimeMillis

    /** Источник по адресу устройства; тесты подменяют подделкой. */
    var sourceFactory: (Context, HrPrefs.Device) -> HrSource = { c, d -> BleHrSource(c, d.address, d.name) }

    private val lock = Any()
    private var app: Context? = null
    private var device: HrPrefs.Device? = null
    private var source: HrSource? = null
    private val owners = mutableSetOf<String>()
    private val sessions = mutableMapOf<String, PulseSession>()
    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status.asStateFlow()

    val appContext: Context? get() = app

    fun init(context: Context) = synchronized(lock) {
        app = context.applicationContext
        device = HrPrefs.device(context)
        _status.value = Status(remembered = device != null)
    }

    fun device(): HrPrefs.Device? = synchronized(lock) { device }

    /** Запомнить часы (тап в списке). Если соединение нужно — переподключаемся к новым. */
    fun remember(context: Context, d: HrPrefs.Device) {
        HrPrefs.save(context, d)
        synchronized(lock) {
            if (app == null) app = context.applicationContext
            stopSource()
            device = d
            _status.value = Status(remembered = true)
            if (owners.isNotEmpty()) ensureSource()
        }
    }

    /** «Забыть часы»: соединение рвётся, накопители закрываются без итога. */
    fun forget(context: Context) {
        HrPrefs.clear(context)
        synchronized(lock) {
            stopSource()
            device = null
            sessions.clear()
            _status.value = Status()
        }
    }

    /** @return false — часов нет (не запомнены или не было [init]): ничего не делаем. */
    fun acquire(owner: String): Boolean = synchronized(lock) {
        if (device == null || app == null) return false
        owners += owner
        ensureSource()
        true
    }

    fun release(owner: String) = synchronized(lock) {
        owners -= owner
        if (owners.isEmpty()) stopSource()
    }

    fun owners(): Set<String> = synchronized(lock) { owners.toSet() }

    fun startSession(key: String, startMs: Long) {
        synchronized(lock) {
            if (device == null) return
            sessions.getOrPut(key) { PulseSession(startMs) }
        }
    }

    fun hasSession(key: String): Boolean = synchronized(lock) { key in sessions }

    /** Закрыть накопитель и отдать итог; null — накопителя не было. */
    fun endSession(key: String, endMs: Long = clock()): PulseResult? = synchronized(lock) { sessions.remove(key)?.result(endMs) }

    private fun ensureSource() {
        if (source != null) return
        val ctx = app ?: return
        val d = device ?: return
        val s = sourceFactory(ctx, d)
        source = s
        s.start(object : HrListener {
            override fun onSample(sample: HrSample) = synchronized(lock) {
                if (source !== s) return
                val t = clock()
                sessions.values.forEach { it.add(t, sample) }
                if (PulseSession.valid(sample)) {
                    _status.value = _status.value.copy(connected = true, bpm = sample.bpm, atMs = t)
                }
            }

            override fun onConnected(connected: Boolean) = synchronized(lock) {
                if (source !== s) return
                if (!connected) {
                    val t = clock()
                    sessions.values.forEach { it.gap(t) }
                }
                _status.value = _status.value.copy(connected = connected)
            }

            override fun onAddressChanged(address: String) {
                synchronized(lock) {
                    if (source !== s) return
                    val moved = HrPrefs.Device(address, device?.name)
                    device = moved
                    app?.let { HrPrefs.save(it, moved) }
                }
            }
        })
    }

    private fun stopSource() {
        val s = source ?: return
        source = null
        runCatching { s.stop() }
        _status.value = _status.value.copy(connected = false, bpm = null, atMs = null)
    }

    /** Для тестов: всё к исходному состоянию. */
    fun resetForTests() = synchronized(lock) {
        stopSource()
        owners.clear()
        sessions.clear()
        device = null
        app = null
        clock = System::currentTimeMillis
        sourceFactory = { c, d -> BleHrSource(c, d.address, d.name) }
        _status.value = Status()
    }
}
