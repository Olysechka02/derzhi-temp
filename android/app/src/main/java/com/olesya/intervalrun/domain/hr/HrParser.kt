package com.olesya.intervalrun.domain.hr

/** Датчик контакта с кожей (флаги 0x2A37, биты 1–2). */
enum class Contact { NOT_SUPPORTED, NO_CONTACT, CONTACT }

/**
 * Один пакет пульса со стандартного Bluetooth-датчика (часы в режиме трансляции пульса, нагрудный пояс):
 * [bpm] — уд/мин, [energyKj] — накопленная энергия (если есть), [rrMs] — RR-интервалы в миллисекундах.
 */
data class HrSample(
    val bpm: Int,
    val contact: Contact = Contact.NOT_SUPPORTED,
    val energyKj: Int? = null,
    val rrMs: List<Int> = emptyList(),
)

/** Разбор характеристики Heart Rate Measurement (0x2A37) по спецификации Bluetooth SIG. */
object HrParser {
    private const val FLAG_UINT16 = 0x01
    private const val FLAG_CONTACT_DETECTED = 0x02
    private const val FLAG_CONTACT_SUPPORTED = 0x04
    private const val FLAG_ENERGY = 0x08
    private const val FLAG_RR = 0x10

    /** null — пакет обрезан или пуст. */
    fun parse(data: ByteArray): HrSample? {
        if (data.isEmpty()) return null
        val flags = data[0].toInt() and 0xFF
        var i = 1
        fun u8(at: Int) = data[at].toInt() and 0xFF
        fun u16(at: Int) = u8(at) or (u8(at + 1) shl 8)

        val bpm: Int
        if (flags and FLAG_UINT16 != 0) {
            if (data.size < i + 2) return null
            bpm = u16(i)
            i += 2
        } else {
            if (data.size < i + 1) return null
            bpm = u8(i)
            i += 1
        }
        val contact = when {
            flags and FLAG_CONTACT_SUPPORTED == 0 -> Contact.NOT_SUPPORTED
            flags and FLAG_CONTACT_DETECTED != 0 -> Contact.CONTACT
            else -> Contact.NO_CONTACT
        }
        var energy: Int? = null
        if (flags and FLAG_ENERGY != 0) {
            if (data.size < i + 2) return null
            energy = u16(i)
            i += 2
        }
        val rr = mutableListOf<Int>()
        if (flags and FLAG_RR != 0) {
            while (i + 1 < data.size) {
                rr += Math.round(u16(i) * 1000.0 / 1024).toInt()
                i += 2
            }
        }
        return HrSample(bpm, contact, energy, rr)
    }
}
