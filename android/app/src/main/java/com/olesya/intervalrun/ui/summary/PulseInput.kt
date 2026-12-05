package com.olesya.intervalrun.ui.summary

const val PULSE_MIN = 40
const val PULSE_MAX = 230

/** Результат разбора поля пульса: пустое поле допустимо (value = null). */
data class PulseField(val value: Int?, val valid: Boolean)

fun filterPulseDigits(raw: String): String = raw.filter { it in '0'..'9' }.take(3)

fun parsePulse(text: String): PulseField {
    if (text.isEmpty()) return PulseField(null, true)
    val n = text.toIntOrNull()
    return if (n != null && n in PULSE_MIN..PULSE_MAX) PulseField(n, true) else PulseField(null, false)
}
