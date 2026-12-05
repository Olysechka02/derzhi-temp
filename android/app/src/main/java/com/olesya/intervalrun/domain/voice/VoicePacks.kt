package com.olesya.intervalrun.domain.voice

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Пакет озвучки Олеси (assets/voice_packs/<id>/): имя для настроек и записанные id клипов. */
data class VoicePack(val id: String, val name: String, val clips: Set<String>)

/**
 * Выбор голоса: стандартный (нейросеть, assets/voice) или пакет из записей (voicegen/pack.py).
 * Клипа нет в пакете — берётся из стандартного голоса; сигналы степпера (tone_…) — всегда assets/tones.
 */
object VoicePacks {
    const val DIR = "voice_packs"
    const val STANDARD_NAME = "Стандартный (нейросеть)"

    /** Запасная фраза для ▶ в настройках (стандартный голос или пакет без клипов). */
    const val PREVIEW_FALLBACK = "gym_rest_done"

    /** Фраза для ▶: первый клип, который в пакете действительно записан (порядок манифеста). */
    fun preview(pack: VoicePack?): List<String> = listOf(pack?.clips?.firstOrNull() ?: PREVIEW_FALLBACK)

    private val json = Json { ignoreUnknownKeys = true }

    /** Манифест пакета → пакет; битый, без id или без клипов — null (такой пакет не показываем). */
    fun parse(text: String, dirName: String): VoicePack? = runCatching {
        val o = json.parseToJsonElement(text).jsonObject
        val id = o["id"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: dirName
        if (id != dirName) return null // путь к файлам строится по id — он обязан совпадать с папкой
        val name = o["name"]?.jsonPrimitive?.content?.takeIf { it.isNotBlank() } ?: id
        val clips = o["clips"]?.jsonArray.orEmpty().mapNotNull { c ->
            val cid = c.jsonObject["id"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val file = c.jsonObject["file"]?.jsonPrimitive?.content ?: "$cid.ogg"
            cid.takeIf { file == "$cid.ogg" }
        }.toSet()
        VoicePack(id, name, clips).takeIf { clips.isNotEmpty() }
    }.getOrNull()

    /** Выбранный пакет; сохранённого id больше нет (пакет убрали из сборки) — стандартный голос (null). */
    fun resolve(selectedId: String?, packs: List<VoicePack>): VoicePack? = packs.firstOrNull { it.id == selectedId }

    /** Путь клипа в assets с запасным вариантом: пакет → стандартный голос. */
    fun path(clipId: String, pack: VoicePack?): String = when {
        clipId.startsWith("tone_") -> "tones/$clipId.ogg"
        pack != null && clipId in pack.clips -> "$DIR/${pack.id}/$clipId.ogg"
        else -> "voice/$clipId.ogg"
    }
}
