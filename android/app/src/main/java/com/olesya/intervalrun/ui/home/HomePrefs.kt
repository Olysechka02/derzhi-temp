package com.olesya.intervalrun.ui.home

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Выбранная вкладка главной («Бег» / «Зал» / «Степпер») запоминается между запусками; там же — какие вкладки
 * показывать («Мои тренировки» в настройках). Старое значение «Бег / Зал» читается как раньше.
 */
object HomePrefs {
    private const val FILE = "home"
    private const val KEY_GYM = "gym_selected"
    private const val KEY_TAB = "tab_selected"
    private const val KEY_ENABLED = "tabs_enabled"

    private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Выбранная вкладка с учётом выключенных (выключенная заменяется первой включённой). */
    fun tab(context: Context): HomeTab {
        val p = prefs(context)
        val saved = HomeTab.entries.firstOrNull { it.name == p.getString(KEY_TAB, null) }
            ?: HomeTabs.fromLegacy(p.getBoolean(KEY_GYM, false))
        return HomeTabs.resolve(saved, enabledTabs(context))
    }

    fun setTab(context: Context, tab: HomeTab) {
        prefs(context).edit().putString(KEY_TAB, tab.name).putBoolean(KEY_GYM, tab == HomeTab.GYM).apply()
    }

    fun isGym(context: Context): Boolean = tab(context) == HomeTab.GYM

    fun setGym(context: Context, gym: Boolean) = setTab(context, HomeTabs.fromLegacy(gym))

    fun enabledTabs(context: Context): Set<HomeTab> = HomeTabs.parse(prefs(context).getString(KEY_ENABLED, null))

    /** Сохраняет набор вкладок; пустой набор не принимается (хоть одна остаётся). */
    fun setEnabledTabs(context: Context, tabs: Set<HomeTab>) {
        if (tabs.isEmpty()) return
        prefs(context).edit().putString(KEY_ENABLED, HomeTabs.serialize(tabs)).apply()
    }
}

/**
 * Тап по напоминанию: открыть главную на нужной вкладке. Значение снимает тот,
 * кто его выполнил (null — запроса нет).
 */
object HomeTabRequest {
    val request = MutableStateFlow<HomeTab?>(null)

    fun open(context: Context, tab: HomeTab) {
        // Выключенную в настройках вкладку не открываем: выбор сам заменится первой включённой.
        HomePrefs.setTab(context, tab)
        request.value = tab
    }
}
