package com.olesya.intervalrun.domain.gym

/** Переходы по тренировке зала после записанного подхода. */
object GymFlow {
    /** Куда вести после последнего запланированного подхода упражнения. */
    sealed interface Next {
        /** Следующее упражнение (индекс в [SessionPlan.all]). */
        data class Exercise(val index: Int) : Next

        /** Всё записано — экран растяжки, затем «Завершить тренировку?». */
        data object Stretch : Next

        /** Последнее упражнение, но что-то не доделано — к списку тренировки. */
        data object List : Next
    }

    /** «+» записывает ровно последний запланированный подход: до него было [setsBefore] = план − 1. */
    fun isLastPlannedSet(item: PlanItem, setsBefore: Int): Boolean = setsBefore + 1 == item.sets

    /** Записаны все запланированные подходы каждого упражнения (по числу, не по повторам). */
    fun allLogged(plan: SessionPlan, sets: kotlin.collections.List<GymSet>): Boolean =
        plan.all.all { item -> sets.count { it.exerciseId == item.exerciseId } >= item.sets }

    /** После последнего подхода упражнения [index]; [sets] — уже вместе с ним. */
    fun afterLastSet(plan: SessionPlan, index: Int, sets: kotlin.collections.List<GymSet>): Next = when {
        // Всё записано (даже если доделано не последнее по порядку) — растяжка.
        allLogged(plan, sets) -> Next.Stretch
        index < plan.all.lastIndex -> Next.Exercise(index + 1)
        else -> Next.List
    }

    /**
     * Запускать ли отдых после подхода упражнения [index] ([sets] — уже вместе с ним). Нет — если это последний
     * запланированный подход ([lastPlanned]) и дальше не упражнение, а заминка (всё записано).
     * Иначе таймер уходил на заминку и говорил там «Через десять секунд следующий подход» (правки 6).
     */
    fun restAfterSet(
        plan: SessionPlan, index: Int, sets: kotlin.collections.List<GymSet>, lastPlanned: Boolean,
    ): Boolean = !lastPlanned || when (afterLastSet(plan, index, sets)) {
        Next.Stretch -> false
        else -> true
    }

    /** Отдых между подходами живёт только на страницах упражнений: на разминке и заминке он гасится. */
    fun restAllowedOn(page: GymPage): Boolean = page is GymPage.Exercise
}
