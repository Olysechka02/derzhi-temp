package com.olesya.intervalrun.voice

import android.content.Context
import com.olesya.intervalrun.domain.voice.VoicePack
import com.olesya.intervalrun.domain.voice.VoicePacks

/** Пакеты озвучки, встроенные в сборку (assets/voice_packs), и выбранный в настройках. */
object VoicePackStore {
    @Volatile
    private var cached: List<VoicePack>? = null

    /**
     * Пакеты из каталога: [list] — имена папок, [read] — текст файла по пути (null — нет файла).
     * Порядок — как в настройках: женский, мужской, остальные по имени.
     */
    fun load(list: (String) -> List<String>, read: (String) -> String?): List<VoicePack> =
        list(VoicePacks.DIR)
            .mapNotNull { dir -> read("${VoicePacks.DIR}/$dir/manifest.json")?.let { VoicePacks.parse(it, dir) } }
            .sortedWith(compareBy({ ORDER.indexOf(it.id).let { i -> if (i < 0) ORDER.size else i } }, { it.name }))

    fun packs(context: Context): List<VoicePack> = cached ?: run {
        val assets = context.applicationContext.assets
        load(
            list = { runCatching { assets.list(it)?.toList() }.getOrNull().orEmpty() },
            read = { path -> runCatching { assets.open(path).use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull() },
        ).also { cached = it }
    }

    /** Текущий голос: выбранный пакет или null — стандартный (в том числе если пакета больше нет в сборке). */
    fun current(context: Context): VoicePack? = VoicePacks.resolve(SoundPrefs.voicePack(context), packs(context))

    private val ORDER = listOf("female", "male")
}
