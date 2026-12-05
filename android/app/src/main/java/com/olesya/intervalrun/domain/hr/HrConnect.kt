package com.olesya.intervalrun.domain.hr

/** Что делать на очередной попытке подключиться к запомненным часам. */
enum class ConnectStep {
    /** Подключение по запомненному адресу. */
    CONNECT,

    /** Короткий экономный поиск только этого адреса (тип адреса стеку неизвестен — после перезагрузки телефона). */
    SCAN_ADDRESS,

    /** Адрес давно не виден: ищем адрес или устройство с тем же именем (часы с меняющимся адресом). */
    SCAN_ADDRESS_OR_NAME,
}

enum class ScanPick { USE, ADOPT, IGNORE }

/**
 * Решения переподключения во время тренировки. Общего поиска нет: после [failuresBeforeScan] неудачных подключений
 * подряд — один поиск по адресу (не больше одного на цикл), после [missesBeforeName] таких поисков без находки —
 * поиск ещё и по имени. Найденное устройство с тем же именем, но другим адресом, берётся ([ScanPick.ADOPT]);
 * запоминается новый адрес только после того, как у него нашёлся сервис пульса.
 */
class ConnectPlanner(private val failuresBeforeScan: Int = 2, private val missesBeforeName: Int = 3) {
    private var failures = 0
    private var missedScans = 0

    fun next(hasName: Boolean): ConnectStep = when {
        failures < failuresBeforeScan -> ConnectStep.CONNECT
        hasName && missedScans >= missesBeforeName -> ConnectStep.SCAN_ADDRESS_OR_NAME
        else -> ConnectStep.SCAN_ADDRESS
    }

    fun connectFailed() {
        failures++
    }

    /** Поиск закончился: новый цикл — снова подключения по адресу. */
    fun scanFinished(found: Boolean) {
        failures = 0
        missedScans = if (found) 0 else missedScans + 1
    }

    fun connected() {
        failures = 0
        missedScans = 0
    }

    fun pick(step: ConnectStep, foundAddress: String, foundName: String?, address: String, name: String?): ScanPick = when {
        foundAddress.equals(address, ignoreCase = true) -> ScanPick.USE
        step == ConnectStep.SCAN_ADDRESS_OR_NAME && name != null && foundName == name -> ScanPick.ADOPT
        else -> ScanPick.IGNORE
    }
}

/** Устройство в списке поиска на экране «Часы и пульс». [advertisesHr] — в рекламе есть сервис пульса 0x180D. */
data class SeenDevice(val address: String, val name: String?, val rssi: Int, val advertisesHr: Boolean)

object ScanList {
    /** Сколько ждать устройства с сервисом пульса, прежде чем показать всех рядом. */
    const val WIDEN_AFTER_MS = 8_000L

    fun shouldWiden(elapsedMs: Long, anyHr: Boolean): Boolean = !anyHr && elapsedMs >= WIDEN_AFTER_MS

    /**
     * Видимый список: с сервисом пульса — всегда (первыми, они отмечены); при [showAll] ещё и устройства с именем
     * (безымянные без пульса — шум). Внутри — по силе сигнала.
     */
    fun visible(all: List<SeenDevice>, showAll: Boolean): List<SeenDevice> =
        all.filter { it.advertisesHr || (showAll && it.name != null) }
            .sortedWith(compareBy<SeenDevice> { !it.advertisesHr }.thenByDescending { it.rssi })

    /** Повторный пакет того же устройства: свежий сигнал, имя и признак пульса не теряются. */
    fun merge(old: SeenDevice, new: SeenDevice): SeenDevice =
        new.copy(name = new.name ?: old.name, advertisesHr = new.advertisesHr || old.advertisesHr)
}

/** Проверка устройства после тапа: подключиться и поискать сервис пульса. */
enum class ProbeResult { HAS_HR, NO_HR, FAILED }
