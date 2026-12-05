package com.olesya.intervalrun.domain.voice

import com.olesya.intervalrun.domain.address.Address

/**
 * Клипы с родом («Пробежала, молодец!») и их мужские варианты: к id добавляется суффикс [SUFFIX]. Сами файлы
 * генерирует voicegen (тексты — в `voicegen/clips.py`, `GENDER_M`). При женском обращении играет прежний клип,
 * так что у владельца ничего не меняется. Выбор голоса (женский / мужской) от обращения не зависит.
 */
object VoiceAddress {
    const val SUFFIX = "_m"

    /** Клипы, у которых есть мужской вариант `<id>_m`. */
    val GENDERED: Set<String> = setOf("fast_done", "sum_today", "enc_04", "enc_24")

    /**
     * Какой клип играть вместо [clipId] при обращении [address].
     * Мужское обращение берёт вариант `_m`, если он есть там, откуда играет голос: в записанном пакете — среди его
     * клипов, в стандартном голосе — среди файлов сборки ([standardHas]). Варианта нет (ещё не сгенерирован, не записан
     * в свой пакет) — играет прежний клип: ничего не пропадает и голос не меняется на другой.
     */
    fun resolve(clipId: String, address: Address, pack: VoicePack?, standardHas: (String) -> Boolean): String {
        if (address != Address.MASCULINE || clipId !in GENDERED) return clipId
        val variant = clipId + SUFFIX
        // Прежний клип сыграет пакет, если он в нём записан, иначе стандартный голос: вариант ищем там же.
        val source = pack?.takeIf { clipId in it.clips }
        val has = if (source != null) variant in source.clips else standardHas(variant)
        return if (has) variant else clipId
    }
}
