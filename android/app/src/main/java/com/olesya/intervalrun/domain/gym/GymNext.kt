package com.olesya.intervalrun.domain.gym

/** Одно упражнение: что было в плане этой тренировки и что рекомендовано в следующий раз. */
data class NextChange(val name: String, val now: PlanItem, val next: PlanItem)

/** Одна строка «что дальше» итога зала. */
object GymNext {
    const val ALL_SAME = "Всё по плану, в следующий раз те же веса."

    fun line(changes: List<NextChange>): String {
        fun kg(w: Double?) = w?.let { GymRules.formatWeight(it) + " кг" }
        val up = changes.firstOrNull { (it.next.weight ?: 0.0) > (it.now.weight ?: 0.0) + 1e-9 }
        if (up != null) return "${up.name}: в следующий раз ${kg(up.next.weight)}." + more(changes, up)
        val down = changes.firstOrNull { (it.next.weight ?: 0.0) < (it.now.weight ?: 0.0) - 1e-9 }
        if (down != null) return "${down.name}: в следующий раз легче, ${kg(down.next.weight)}." + more(changes, down)
        val other = changes.firstOrNull { it.next != it.now }
        if (other != null) return "${other.name}: в следующий раз ${GymRules.planText(other.next)}." + more(changes, other)
        return ALL_SAME
    }

    private fun more(changes: List<NextChange>, shown: NextChange): String {
        val n = changes.count { it !== shown && it.next != it.now }
        return if (n > 0) " И ещё $n в плане." else ""
    }
}
