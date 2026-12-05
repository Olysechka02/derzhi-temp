package com.olesya.intervalrun.ui.home

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Журнал упражнений после бега для плитки «упражнения» на главной: когда закончен комплекс и сколько подходов
 * круговой в нём сделано. Хранится в SharedPreferences строкой «время:подходы;…» (в базе у комплексов только
 * счётчик блоков); записи старше 30 дней выбрасываются.
 *
 * Правки 5 (11, «мне всегда там 0»): раньше запись появлялась только в самом конце комплекса (после растяжки или
 * «Закончить»), а сам комплекс открывался лишь по «Сохранить» на итоге. Теперь запись комплекса (ключ — время
 * его начала) обновляется после каждого сделанного упражнения круга, а [version] сообщает главной, что журнал менялся.
 */
object ExerciseLog {
    data class Entry(val atMs: Long, val sets: Int)

    private const val FILE = "exercise_log"
    private const val KEY = "entries"
    private const val KEEP_MS = 30L * 24 * 60 * 60 * 1000

    fun parse(text: String?): List<Entry> = text.orEmpty().split(';').mapNotNull { part ->
        val (t, n) = part.split(':').takeIf { it.size == 2 } ?: return@mapNotNull null
        val at = t.toLongOrNull() ?: return@mapNotNull null
        val sets = n.toIntOrNull()?.takeIf { it >= 0 } ?: return@mapNotNull null
        Entry(at, sets)
    }

    /** Добавляет запись (0 подходов не пишется) и выбрасывает старше 30 дней от [atMs]. */
    fun append(text: String?, atMs: Long, sets: Int): String {
        val kept = parse(text).filter { it.atMs > atMs - KEEP_MS }
        val all = if (sets > 0) kept + Entry(atMs, sets) else kept
        return all.joinToString(";") { "${it.atMs}:${it.sets}" }
    }

    /** Ставит у комплекса, начатого в [startMs], [sets] подходов (заменяет его прежнюю запись; 0 — убирает). */
    fun put(text: String?, startMs: Long, sets: Int, nowMs: Long = startMs): String {
        val kept = parse(text).filter { it.atMs != startMs && it.atMs > nowMs - KEEP_MS }
        val all = if (sets > 0) kept + Entry(startMs, sets) else kept
        return all.sortedBy { it.atMs }.joinToString(";") { "${it.atMs}:${it.sets}" }
    }

    private val _version = MutableStateFlow(0)

    /** Меняется после каждой записи — главная пересчитывает плитку «упражнения». */
    val version: StateFlow<Int> = _version.asStateFlow()

    fun put(context: Context, startMs: Long, sets: Int) {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY, put(prefs.getString(KEY, null), startMs, sets, System.currentTimeMillis())).apply()
        _version.value++
    }

    fun load(context: Context): List<Entry> =
        parse(context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null))

    fun add(context: Context, atMs: Long, sets: Int) {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY, append(prefs.getString(KEY, null), atMs, sets)).apply()
        _version.value++
    }
}
