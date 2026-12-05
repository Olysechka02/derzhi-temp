package com.olesya.intervalrun.ui.home

/** Вкладки главной в порядке показа. */
enum class HomeTab(val label: String) {
    RUN("Бег"),
    GYM("Зал"),
    STEPPER("Степпер"),
}

/** Правила набора вкладок («Мои тренировки» в настройках): по умолчанию все три, последнюю не выключить. */
object HomeTabs {
    fun parse(text: String?): Set<HomeTab> {
        val found = text.orEmpty().split(',').mapNotNull { n -> HomeTab.entries.firstOrNull { it.name == n.trim() } }.toSet()
        return found.ifEmpty { HomeTab.entries.toSet() }
    }

    fun serialize(tabs: Set<HomeTab>): String = HomeTab.entries.filter { it in tabs }.joinToString(",") { it.name }

    fun canSwitchOff(enabled: Set<HomeTab>, tab: HomeTab): Boolean = tab !in enabled || enabled.size > 1

    /** Новый набор после тапа по галочке; null — тап отклонён (это последняя включённая вкладка). */
    fun toggle(enabled: Set<HomeTab>, tab: HomeTab): Set<HomeTab>? = when {
        tab !in enabled -> enabled + tab
        enabled.size > 1 -> enabled - tab
        else -> null
    }

    /** Выбранная вкладка, если она выключена, — первая из включённых. */
    fun resolve(selected: HomeTab, enabled: Set<HomeTab>): HomeTab =
        if (selected in enabled) selected else HomeTab.entries.first { it in enabled }

    /** Прежняя настройка «Бег / Зал» (до трёх вкладок). */
    fun fromLegacy(gym: Boolean): HomeTab = if (gym) HomeTab.GYM else HomeTab.RUN
}
