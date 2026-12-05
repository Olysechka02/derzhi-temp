package com.olesya.intervalrun.hr

import com.olesya.intervalrun.domain.hr.HrSample
import java.util.UUID

/** Слушатель источника пульса. Вызывается с главного потока. */
interface HrListener {
    fun onSample(sample: HrSample)

    /** true — подключено и уведомления о пульсе включены; false — нет связи (источник сам переподключается). */
    fun onConnected(connected: Boolean)

    /** Часы сменили адрес (то же имя, сервис пульса есть): запомнить новый. */
    fun onAddressChanged(address: String) {}
}

/** Источник пульса по адресу запомненного устройства: Bluetooth LE (в приложении) или подделка (в тестах). */
interface HrSource {
    fun start(listener: HrListener)

    /** Отпускает всё: соединение, таймеры переподключения. Повторный вызов безопасен. */
    fun stop()
}

/** Стандартный профиль пульса Bluetooth SIG — ничего специфичного для COROS. */
object HrUuids {
    val SERVICE: UUID = UUID.fromString("0000180d-0000-1000-8000-00805f9b34fb")
    val MEASUREMENT: UUID = UUID.fromString("00002a37-0000-1000-8000-00805f9b34fb")
    val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
}
