package com.olesya.intervalrun.domain.gym

/**
 * Зона заминки: что потянуть (а не название позы) и одной строкой — как. Порядок — ноги сверху вниз,
 * потом корпус и руки (он же решает ничьи).
 */
enum class StretchArea(val title: String, val how: String, val seconds: Int) {
    GLUTES("Ягодицы", "Лёжа на спине положи щиколотку на колено другой ноги и подтяни обе к себе", 40),
    HAMSTRINGS("Задняя поверхность бедра", "Сидя вытяни ногу и тянись грудью к ней, спина ровная", 40),
    QUADS("Квадрицепс", "Стоя у опоры подтяни пятку к ягодице, колени рядом, таз не прогибай", 35),
    CALVES("Икры", "Упрись руками в стену, одну ногу отставь назад и прижми пятку к полу", 30),
    LATS("Широчайшие", "Возьмись за опору на уровне пояса, отведи таз назад и вытяни бока", 40),
    LOWER_BACK("Поясница", "Лёжа на спине подтяни колени к груди и мягко покачайся", 40),
    CHEST_SHOULDERS("Грудь и плечи", "Ладонь на стену на уровне плеча и развернись от руки, пока не потянет грудь", 40),
    ARMS("Руки", "Заведи локоть за голову и надави другой рукой; потом вытяни руку и потяни пальцы к себе", 35),
    ABS("Пресс", "Лёжа на животе приподними грудь на руках, таз остаётся на полу", 30),
}

/**
 * Строка чек-листа заминки: зона ([title]), как тянуть ([how]), сколько секунд и растяжки программы,
 * которые относятся к этой зоне ([poses]). [area] null — растяжка программы, которую не удалось отнести к зоне.
 */
data class StretchRow(val area: StretchArea?, val title: String, val how: String, val seconds: Int, val poses: List<String> = emptyList())

/**
 * Заминка по мышцам (правки 6): чек-лист строится из групп мышц упражнений ЭТОЙ тренировки (в том числе
 * заменённых — они уже в плане): 4–6 зон, самые нагруженные первыми. День ног — зоны ног и ягодиц, день рук —
 * грудь, плечи, руки, спина. Растяжки программы остаются, но стоят под своей зоной.
 */
object StretchAreas {
    const val MIN_ROWS = 4
    const val MAX_ROWS = 6

    /** Чем добирать до [MIN_ROWS], если упражнений мало. */
    private val FILL = listOf(StretchArea.LOWER_BACK, StretchArea.HAMSTRINGS, StretchArea.GLUTES, StretchArea.QUADS)

    /** Тренировка без упражнений (только степпер или пустая): работали ноги. */
    private val LEGS = listOf(StretchArea.QUADS, StretchArea.GLUTES, StretchArea.CALVES, StretchArea.HAMSTRINGS)

    /** Строка для растяжек программы, которые не удалось отнести к зоне. */
    const val MORE = "Ещё из программы"

    /** Зоны упражнения с долей нагрузки: сначала по группе библиотеки (точнее), иначе по группе мышц каталога. */
    internal fun areasOf(ex: CatalogExercise): List<Pair<StretchArea, Double>> = when (ex.details?.group) {
        "Ягодицы" -> listOf(StretchArea.GLUTES to 1.0, StretchArea.HAMSTRINGS to 0.5)
        "Ноги — квадрицепс" -> listOf(StretchArea.QUADS to 1.0, StretchArea.GLUTES to 0.5)
        "Ноги — задняя поверхность" -> listOf(StretchArea.HAMSTRINGS to 1.0, StretchArea.GLUTES to 0.25)
        "Икры" -> listOf(StretchArea.CALVES to 1.0)
        "Спина" -> listOf(StretchArea.LATS to 1.0, StretchArea.LOWER_BACK to 0.5)
        "Грудь", "Плечи" -> listOf(StretchArea.CHEST_SHOULDERS to 1.0)
        "Бицепс", "Трицепс", "Предплечья" -> listOf(StretchArea.ARMS to 1.0)
        // Пресс есть в каждой программе — он не должен вытеснять зоны, по которым день отличается.
        "Пресс" -> listOf(StretchArea.ABS to 0.5, StretchArea.LOWER_BACK to 0.25)
        else -> when (ex.muscle) {
            MuscleGroup.GLUTES -> listOf(StretchArea.GLUTES to 1.0, StretchArea.HAMSTRINGS to 0.5)
            MuscleGroup.LEGS -> listOf(StretchArea.QUADS to 0.6, StretchArea.HAMSTRINGS to 0.4, StretchArea.CALVES to 0.2)
            MuscleGroup.BACK -> listOf(StretchArea.LATS to 1.0, StretchArea.LOWER_BACK to 0.5)
            MuscleGroup.CHEST, MuscleGroup.SHOULDERS -> listOf(StretchArea.CHEST_SHOULDERS to 1.0)
            MuscleGroup.ARMS -> listOf(StretchArea.ARMS to 1.0)
            MuscleGroup.CORE -> listOf(StretchArea.ABS to 0.5, StretchArea.LOWER_BACK to 0.25)
        }
    }

    /**
     * К какой зоне относится растяжка программы (по названию); null — не распознана. Сравниваются слова
     * названия по началу слова: «бока» — это «бок», а «глубокий» и «круговые» — нет.
     */
    internal fun areaOfPose(name: String): StretchArea? {
        val words = Cooldown.key(name).split(Regex("[^a-zа-я0-9]+")).filter { it.isNotEmpty() }
        fun has(vararg starts: String) = starts.any { st -> words.any { it.startsWith(st) } }
        return when {
            has("задн") && has("бедр") -> StretchArea.HAMSTRINGS
            has("передн", "квадр") -> StretchArea.QUADS
            has("ягодиц", "четверк", "голуб") -> StretchArea.GLUTES
            has("икр", "голен") -> StretchArea.CALVES
            has("груд", "плеч") -> StretchArea.CHEST_SHOULDERS
            has("широч", "косы", "бок") -> StretchArea.LATS
            has("трицепс", "бицепс", "предплеч", "кист", "рук") -> StretchArea.ARMS
            has("поясниц", "ребенк", "кошк", "спин") -> StretchArea.LOWER_BACK
            has("пресс", "кобр", "живот") -> StretchArea.ABS
            else -> null
        }
    }

    /**
     * Чек-лист заминки тренировки по её плану; [catalog] — упражнение каталога по id. Не больше [MAX_ROWS] строк:
     * зоны растяжек программы входят в список первыми (растяжка стоит под своей зоной), остальное место — самым
     * нагруженным зонам; нераспознанные растяжки программы — одной строкой «Ещё из программы».
     */
    fun of(plan: SessionPlan, catalog: (String) -> CatalogExercise?): List<StretchRow> {
        val load = mutableMapOf<StretchArea, Double>()
        for (item in plan.all) {
            val ex = catalog(item.exerciseId) ?: continue
            areasOf(ex).forEach { (a, share) -> load[a] = (load[a] ?: 0.0) + share * item.sets.coerceAtLeast(1) }
        }
        val byLoad = compareByDescending<StretchArea> { load[it] ?: 0.0 }.thenBy { it.ordinal }
        val ranked: List<StretchArea> = if (load.isEmpty()) {
            LEGS
        } else {
            load.keys.sortedWith(byLoad)
        }
        val poses = plan.stretch.groupBy { areaOfPose(it.name) }
        val unknown = poses[null].orEmpty()
        val room = MAX_ROWS - if (unknown.isEmpty()) 0 else 1
        val chosen = poses.keys.filterNotNull().sortedWith(byLoad).take(room).toMutableList()
        for (a in ranked + FILL) {
            // Зоны по нагрузке — пока есть место; добор — только до минимума.
            val limit = if (a in ranked) room else minOf(room, MIN_ROWS)
            if (chosen.size >= limit) continue
            if (a !in chosen) chosen += a
        }
        val order = if (load.isEmpty()) compareBy<StretchArea> { (ranked + FILL).indexOf(it).let { i -> if (i < 0) Int.MAX_VALUE else i } } else byLoad
        val rows = chosen.sortedWith(order).map { a ->
            val mine = poses[a].orEmpty()
            StretchRow(a, a.title, a.how, maxOf(a.seconds, mine.maxOfOrNull { it.seconds } ?: 0), mine.map { it.name })
        }
        // Растяжки зон, которым не хватило места (больше шести зон у программы не бывает), — тоже в «Ещё».
        val rest = unknown + poses.filterKeys { it != null && it !in chosen }.values.flatten()
        if (rest.isEmpty()) return rows
        return rows + StretchRow(null, MORE, "Как в программе — спокойно, без боли", rest.sumOf { it.seconds }, rest.map { it.name })
    }
}
