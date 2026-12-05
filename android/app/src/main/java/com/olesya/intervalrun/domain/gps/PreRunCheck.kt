package com.olesya.intervalrun.domain.gps

/** Что показать перед стартом пробежки (правки 6, пункты 8–9). */
enum class PreRun {
    /** Всё в порядке — стартуем. */
    OK,

    /** Геолокация не разрешена вовсе — обычная ошибка старта со ссылкой на «Настройки». */
    NO_PERMISSION,

    /** Разрешена только примерная: точки ~80 м и хуже, дистанция не посчитается. Старт блокируется подсказкой. */
    COARSE_ONLY,

    /** Оптимизация батареи не снята: HyperOS душит GPS в фоне. Подсказка один раз, старт не блокируется. */
    BATTERY_HINT,
}

object PreRunCheck {
    fun decide(access: LocationAccess, batteryExempt: Boolean, batteryHintShown: Boolean): PreRun = when {
        access == LocationAccess.COARSE_ONLY -> PreRun.COARSE_ONLY
        access == LocationAccess.NONE -> PreRun.NO_PERMISSION
        !batteryExempt && !batteryHintShown -> PreRun.BATTERY_HINT
        else -> PreRun.OK
    }
}
