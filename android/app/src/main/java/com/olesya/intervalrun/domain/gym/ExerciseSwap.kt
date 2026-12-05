package com.olesya.intervalrun.domain.gym

/**
 * Замена упражнения в идущей тренировке (правки 5): альтернативы на ту же основную группу мышц, новая строка
 * плана с теми же подходами и повторами. Заменить можно, только пока у упражнения нет записанных подходов
 * (иначе история и прогресс разъехались бы между двумя упражнениями).
 */
object ExerciseSwap {
    /** Секунды, если на время заменяется упражнение с повторами. */
    const val DEFAULT_SECONDS = 30

    /** Повторы, если упражнение на время заменяется упражнением с повторами. */
    const val DEFAULT_REPS = 12

    /** Можно ли заменить: у упражнения [exerciseId] в этой тренировке ещё нет подходов. */
    fun canSwap(exerciseId: String, sets: List<GymSet>): Boolean = sets.none { it.exerciseId == exerciseId }

    /** Та же основная группа: по группе библиотеки, а у своих упражнений без описания — по значку группы мышц. */
    fun sameTarget(a: CatalogExercise, b: CatalogExercise): Boolean {
        val ga = a.details?.group
        val gb = b.details?.group
        return if (ga != null && gb != null) ga == gb else a.muscle == b.muscle
    }

    /**
     * Чем заменить [current]: та же основная группа, по порядку — с её историей ([withHistory]), с тем же
     * инвентарём, остальные (внутри — по названию). Не предлагаются само упражнение, уже стоящие в тренировке
     * ([exclude]), степпер и скрытые. [query] сужает список по названию; в группе ничего не нашлось — поиск
     * по всему каталогу (тот же порядок).
     */
    fun alternatives(
        current: CatalogExercise,
        catalog: Collection<CatalogExercise>,
        withHistory: Set<String>,
        exclude: Set<String>,
        query: String = "",
    ): List<CatalogExercise> {
        val pool = catalog.filter { it.id != current.id && it.id !in exclude && it.id !in ExercisePicker.HIDDEN }
        val words = CatalogSearch.normalize(query).split(Regex("[\\s,.«»()/-]+")).filter { it.isNotBlank() }
        fun matches(ex: CatalogExercise) = words.isEmpty() || CatalogSearch.normalize(ex.name).let { n -> words.all { it in n } }
        val equipment = current.details?.equipment
        val order = compareBy<CatalogExercise>(
            { if (it.id in withHistory) 0 else 1 },
            { if (equipment != null && it.details?.equipment == equipment) 0 else 1 },
            { CatalogSearch.normalize(it.name) },
        )
        val group = pool.filter { sameTarget(current, it) && matches(it) }
        if (group.isNotEmpty() || words.isEmpty()) return group.sortedWith(order)
        return pool.filter(::matches).sortedWith(order)
    }

    /**
     * Строка плана для [ex] вместо [old]: те же подходы, повторы (секунды) и отдых; вес пустой (его
     * подставляет рекомендация по истории нового упражнения). Повторы ↔ время — [DEFAULT_SECONDS] / [DEFAULT_REPS].
     */
    fun planItem(old: PlanItem, ex: CatalogExercise): PlanItem = when (ex.kind) {
        ExerciseKind.TIMED -> PlanItem(ex.id, old.sets, seconds = old.seconds ?: DEFAULT_SECONDS, restSec = old.restSec)
        else -> PlanItem(ex.id, old.sets, reps = old.reps ?: DEFAULT_REPS, restSec = old.restSec)
    }

    /** План тренировки с [item] на месте упражнения [index] (в [SessionPlan.all]); «как считаю» — у нового. */
    fun replaceInPlan(plan: SessionPlan, index: Int, item: PlanItem, why: String?): SessionPlan {
        val old = plan.all.getOrNull(index) ?: return plan
        val why2 = (plan.why - old.exerciseId).let { if (why != null) it + (item.exerciseId to why) else it }
        return if (index < plan.items.size) {
            plan.copy(items = plan.items.toMutableList().also { it[index] = item }, why = why2)
        } else {
            plan.copy(abs = plan.abs.toMutableList().also { it[index - plan.items.size] = item }, why = why2)
        }
    }

    /** «Заменить и в программе»: строка [oldId] программы становится [ex] (подходы и повторы — её, вес — [weight]). */
    fun replaceInProgram(program: GymProgram, oldId: String, ex: CatalogExercise, weight: Double?): GymProgram {
        fun swap(list: List<PlanItem>) = list.map { if (it.exerciseId == oldId) planItem(it, ex).copy(weight = weight) else it }
        return program.copy(items = swap(program.items), abs = swap(program.abs))
    }
}
