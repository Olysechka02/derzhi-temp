package com.olesya.intervalrun.ui.history

import android.content.Context

/** Что показывает история: всё или одна из трёх активностей — бег, зал, степпер (степпер — отдельная, правки 7). */
enum class HistoryFilter(val label: String) { ALL("Всё"), RUN("Бег"), GYM("Зал"), STEPPER("Степпер") }

/** Выбранный фильтр истории запоминается между запусками. */
object HistoryPrefs {
    private const val FILE = "history"
    private const val KEY_FILTER = "filter"

    fun filter(context: Context): HistoryFilter {
        val name = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY_FILTER, null)
        return HistoryFilter.entries.firstOrNull { it.name == name } ?: HistoryFilter.ALL
    }

    fun setFilter(context: Context, filter: HistoryFilter) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString(KEY_FILTER, filter.name).apply()
    }
}
