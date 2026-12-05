package com.olesya.intervalrun.domain.gym

import com.olesya.intervalrun.domain.plan.moveAmongMovable

/** Часть программы: силовая часть или пресс. */
enum class PlanSection { MAIN, ABS }

/** Правки программ и плана тренировки (без android). */
object ProgramEdit {
    const val MAX_SETS = 10
    const val MAX_REPS = 200
    const val MIN_SECONDS = 5
    const val MAX_SECONDS = 600
    const val MAX_REST = 600
    const val MAX_STEP = 50.0

    fun section(p: GymProgram, s: PlanSection): List<PlanItem> = if (s == PlanSection.MAIN) p.items else p.abs

    fun withSection(p: GymProgram, s: PlanSection, list: List<PlanItem>): GymProgram =
        if (s == PlanSection.MAIN) p.copy(items = list) else p.copy(abs = list)

    /** Переставить строку [from] на место [to] внутри части. */
    fun move(p: GymProgram, s: PlanSection, from: Int, to: Int): GymProgram =
        withSection(p, s, moveAmongMovable(section(p, s), from, to) { true })

    fun remove(p: GymProgram, s: PlanSection, index: Int): GymProgram {
        val list = section(p, s)
        if (index !in list.indices) return p
        return withSection(p, s, list.filterIndexed { i, _ -> i != index })
    }

    /** Вставить строку на место [index] (за пределами — в конец или начало). */
    fun insert(p: GymProgram, s: PlanSection, index: Int, item: PlanItem): GymProgram {
        val list = section(p, s).toMutableList()
        list.add(index.coerceIn(0, list.size), item)
        return withSection(p, s, list)
    }

    fun replace(p: GymProgram, s: PlanSection, index: Int, item: PlanItem): GymProgram {
        val list = section(p, s)
        if (index !in list.indices) return p
        return withSection(p, s, list.mapIndexed { i, e -> if (i == index) item else e })
    }

    /** Новая строка для упражнения из каталога: с весом 3×12×0, без веса 3×12, на время 3×30 с. */
    fun newItem(ex: CatalogExercise): PlanItem = when (ex.kind) {
        ExerciseKind.WEIGHTED -> PlanItem(ex.id, 3, reps = 12, weight = 0.0)
        ExerciseKind.BODYWEIGHT -> PlanItem(ex.id, 3, reps = 12)
        ExerciseKind.TIMED -> PlanItem(ex.id, 3, seconds = 30)
    }

    /** Исходная программа (как заложена при первом запуске); null — программы не было в сиде. */
    fun original(programId: String): GymProgram? = GymSeed.program(programId)

    /** Переставить упражнение в плане сегодняшней тренировки (только эта тренировка). */
    fun moveInSession(plan: SessionPlan, s: PlanSection, from: Int, to: Int): SessionPlan = when (s) {
        PlanSection.MAIN -> plan.copy(items = moveAmongMovable(plan.items, from, to) { true })
        PlanSection.ABS -> plan.copy(abs = moveAmongMovable(plan.abs, from, to) { true })
    }

    /**
     * Строка из полей редактора. [amount] — повторы (секунды для упражнений на время); [weight] — только
     * для упражнений с весом; [rest] пусто — отдых из каталога. Неверное значение — null.
     */
    fun edited(item: PlanItem, kind: ExerciseKind, sets: String, amount: String, weight: String, rest: String): PlanItem? {
        val n = sets.trim().toIntOrNull()?.takeIf { it in 1..MAX_SETS } ?: return null
        val a = amount.trim().toIntOrNull() ?: return null
        val restSec = if (rest.isBlank()) null else rest.trim().toIntOrNull()?.takeIf { it in 0..MAX_REST } ?: return null
        return when (kind) {
            ExerciseKind.TIMED -> {
                if (a !in MIN_SECONDS..MAX_SECONDS) return null
                item.copy(sets = n, reps = null, seconds = a, weight = null, restSec = restSec)
            }
            ExerciseKind.BODYWEIGHT -> {
                if (a !in 1..MAX_REPS) return null
                item.copy(sets = n, reps = a, seconds = null, weight = null, restSec = restSec)
            }
            ExerciseKind.WEIGHTED -> {
                if (a !in 1..MAX_REPS) return null
                val w = if (weight.isBlank()) 0.0 else GymRules.parseWeight(weight) ?: return null
                item.copy(sets = n, reps = a, seconds = null, weight = w, restSec = restSec)
            }
        }
    }

    /** Шаг прибавки веса: больше 0 и не больше 50 кг. */
    fun parseStep(text: String): Double? = GymRules.parseWeight(text)?.takeIf { it > 0 && it <= MAX_STEP }

    /** Своё упражнение: картинка — иконка группы мышц. Пустое название — null. */
    fun customExercise(name: String, kind: ExerciseKind, step: Double, muscle: MuscleGroup, nowMs: Long): CatalogExercise? {
        val n = name.trim().replace(Regex("\\s+"), " ")
        if (n.isEmpty()) return null
        return CatalogExercise("$CUSTOM_PREFIX$nowMs", n, kind, step, muscle)
    }

    const val CUSTOM_PREFIX = "custom_"

    /** Id своих программ (созданных через «＋ Новая»). */
    const val CUSTOM_PROGRAM_PREFIX = "myprogram_"

    fun isCustomProgram(id: String): Boolean = id.startsWith(CUSTOM_PROGRAM_PREFIX)

    const val MAX_PROGRAM_NAME = 40

    /** Название новой программы: пробелы схлопнуты, не длиннее 40 знаков; пустое — null. */
    fun programName(text: String): String? =
        text.trim().replace(Regex("\\s+"), " ").take(MAX_PROGRAM_NAME).trim().ifEmpty { null }

    fun isCustom(id: String): Boolean = id.startsWith(CUSTOM_PREFIX)
}

/** Поиск по каталогу по-русски: без учёта регистра и «ё», все слова запроса должны встретиться. */
object CatalogSearch {
    fun normalize(s: String): String = s.lowercase().replace('ё', 'е')

    fun search(catalog: Collection<CatalogExercise>, query: String): List<CatalogExercise> {
        val words = normalize(query).split(Regex("[\\s,.«»()/-]+")).filter { it.isNotBlank() }
        val found = catalog.filter { ex ->
            val name = normalize(ex.name)
            words.all { it in name }
        }
        val first = words.firstOrNull()
        return found.sortedWith(
            compareBy<CatalogExercise> { if (first != null && normalize(it.name).startsWith(first)) 0 else 1 }
                .thenBy { normalize(it.name) },
        )
    }
}
