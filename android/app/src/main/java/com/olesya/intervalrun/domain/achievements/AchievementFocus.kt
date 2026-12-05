package com.olesya.intervalrun.domain.achievements

/**
 * Куда прокрутить экран «Достижения» (без android). Порядок строк списка: «Получено N из M», затем по разделам
 * [AchSection.entries]: заголовок и карточки по две в строке.
 */
object AchievementFocus {
    /** Номер элемента списка со строкой, где лежит [id]; null — такого достижения нет. */
    fun itemIndex(states: List<AchievementState>, id: String): Int? {
        var index = 1 // 0 — «Получено N из M»
        for (section in AchSection.entries) {
            val list = states.filter { it.section == section }
            if (list.isEmpty()) continue
            index++ // заголовок раздела
            val row = list.indexOfFirst { it.id == id }
            if (row >= 0) return index + row / 2
            index += (list.size + 1) / 2
        }
        return null
    }

    /**
     * Что подсветить и к чему прокрутить: [focus] (из итога тренировки), если он есть на экране; иначе первое из новых
     * [newIds] в порядке экрана. null — прокручивать некуда.
     */
    fun target(states: List<AchievementState>, newIds: Set<String>, focus: String?): String? {
        if (focus != null && states.any { it.id == focus }) return focus
        for (section in AchSection.entries) {
            states.filter { it.section == section }.firstOrNull { it.id in newIds }?.let { return it.id }
        }
        return null
    }
}
