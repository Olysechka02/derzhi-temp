package com.olesya.intervalrun.domain.hr

/** Плашка пульса на экранах тренировки: нет запомненных часов — нет плашки; нет свежего значения — «♥ —». */
sealed interface HrChip {
    val text: String

    data object Hidden : HrChip {
        override val text = ""
    }

    data object NoSignal : HrChip {
        override val text = "♥ —"
    }

    data class Bpm(val bpm: Int) : HrChip {
        override val text get() = "♥ $bpm"
    }

    companion object {
        /** Значение старше этого — уже не «сейчас». */
        const val STALE_MS = 5_000L

        fun of(remembered: Boolean, connected: Boolean, lastBpm: Int?, lastAtMs: Long?, nowMs: Long): HrChip = when {
            !remembered -> Hidden
            !connected || lastBpm == null || lastAtMs == null || nowMs - lastAtMs > STALE_MS -> NoSignal
            else -> Bpm(lastBpm)
        }
    }
}

/** Что известно о Bluetooth на телефоне (для строки состояния в настройках). */
data class HrEnv(
    val hasBle: Boolean = true,
    val bluetoothOn: Boolean = true,
    val permitted: Boolean = true,
    /** Android 11 и ниже: поиск Bluetooth требует включённой геолокации, а она выключена. */
    val locationNeededOff: Boolean = false,
)

object HrSetupText {
    /** Одна строка, почему поиск/подключение сейчас не работают; null — всё в порядке. */
    fun status(e: HrEnv): String? = when {
        !e.hasBle -> "На телефоне нет Bluetooth — подключить часы не получится"
        !e.bluetoothOn -> "Bluetooth выключен — включи его в шторке"
        !e.permitted -> "Нет разрешения на поиск устройств рядом — нажми «Подключить часы» и разреши"
        e.locationNeededOff -> "Включи геолокацию — на этой версии Android без неё Bluetooth-поиск не работает"
        else -> null
    }

    /** Итог проверки выбранного устройства; null — пульс есть, запоминаем. */
    fun verify(r: ProbeResult): String? = when (r) {
        ProbeResult.HAS_HR -> null
        ProbeResult.NO_HR -> "Это устройство не передаёт пульс"
        ProbeResult.FAILED ->
            "Не получилось подключиться. Проверь, что часы рядом, трансляция пульса включена и они не подключены к другому приложению"
    }

    /** Список пуст. */
    const val EMPTY_HINT = "Проверь, что на часах включена трансляция пульса и они не подключены к другому приложению"

    fun signal(rssi: Int): String = when {
        rssi >= -60 -> "сильный сигнал"
        rssi >= -80 -> "средний сигнал"
        else -> "слабый сигнал"
    }
}
