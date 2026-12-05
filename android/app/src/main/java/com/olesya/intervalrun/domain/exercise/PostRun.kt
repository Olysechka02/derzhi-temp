package com.olesya.intervalrun.domain.exercise

import com.olesya.intervalrun.domain.gym.CatalogExercise
import com.olesya.intervalrun.domain.gym.ExerciseKind
import com.olesya.intervalrun.domain.gym.ExercisePicker
import com.olesya.intervalrun.domain.gym.noMachine
import com.olesya.intervalrun.domain.model.ExerciseSet
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Упражнение своего набора: либо [reps], либо [seconds]. [id] — id стандартного упражнения или каталога зала.
 * Числа из хранилища читаются только через [amount] / [toExercise] — там они прижимаются к границам: в JSON может
 * не оказаться ни повторов, ни секунд, и шаг «на 0 секунд» закончился бы, не начавшись.
 */
@Serializable
data class CustomExercise(
    val id: String,
    val name: String,
    val hint: String = "",
    val reps: Int? = null,
    val seconds: Int? = null,
    val perSide: Boolean = false,
) {
    /** На повторы (иначе — на время). */
    val counted: Boolean get() = reps != null

    val amount: Int
        get() = if (reps != null) reps.coerceIn(1, PostRun.MAX_REPS)
        else (seconds ?: PostRun.DEFAULT_SECONDS).coerceIn(PostRun.MIN_SECONDS, PostRun.MAX_SECONDS)

    /**
     * Стандартное упражнение остаётся собой (название озвучивается своим клипом); библиотечное — без клипа названия,
     * голос говорит только «пятнадцать раз» / время.
     */
    fun toExercise(): Exercise {
        val std = Exercises.byId(id)
        return if (std != null) {
            std.copy(
                baseReps = if (counted) std.baseReps ?: amount else null,
                baseSeconds = if (counted) null else std.baseSeconds ?: amount,
            )
        } else {
            Exercise(id, name, hint, baseReps = if (counted) amount else null, baseSeconds = if (counted) null else amount, perSide = perSide, voiced = false)
        }
    }
}

/** Части блока после бега — всегда в этом порядке. */
enum class PostRunSection { CIRCUIT, AFTER, STRETCH }

/**
 * Свой набор вместо стандартного комплекса: [circuit] по кругу [rounds] раз с отдыхом [restSec], потом [finishers]
 * один раз, в конце [stretch] (null — стандартная растяжка: так сохранены наборы до появления её правки).
 */
@Serializable
data class CustomSet(
    val rounds: Int,
    val restSec: Int = 60,
    val circuit: List<CustomExercise> = emptyList(),
    val finishers: List<CustomExercise> = emptyList(),
    val stretch: List<CustomExercise>? = null,
) {
    fun rows(section: PostRunSection): List<CustomExercise> = when (section) {
        PostRunSection.CIRCUIT -> circuit
        PostRunSection.AFTER -> finishers
        PostRunSection.STRETCH -> stretch.orEmpty()
    }
}

/**
 * Настройки блока после бега (правки 6, пункт 20): выключатели «Упражнения после бега» и «Растяжка после бега»
 * и свои наборы вместо стандартных комплексов (ключ — имя [ExerciseSet]). Хранятся JSON-строкой в настройках
 * приложения — без миграции базы.
 */
@Serializable
data class PostRunSettings(
    val exercisesOn: Boolean = true,
    val stretchOn: Boolean = true,
    val custom: Map<String, CustomSet> = emptyMap(),
) {
    fun isCustom(set: ExerciseSet): Boolean = set.name in custom

    fun withCustom(set: ExerciseSet, c: CustomSet): PostRunSettings = copy(custom = custom + (set.name to c))

    /** «Вернуть стандартный». */
    fun restored(set: ExerciseSet): PostRunSettings = copy(custom = custom - set.name)

    fun encode(): String = json.encodeToString(serializer(), this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun decode(text: String?): PostRunSettings =
            text?.let { runCatching { json.decodeFromString(serializer(), it) }.getOrNull() } ?: PostRunSettings()
    }
}

/** Группа строк блока под своим заголовком («1. Круги — повторяются 2 раза»). */
data class PostRunGroup(val section: PostRunSection, val title: String, val rows: List<Pair<Exercise, Int>>)

object PostRun {
    const val MAX_ROUNDS = 6
    const val MAX_REPS = 100
    const val MIN_SECONDS = 5
    const val MAX_SECONDS = 600
    const val MAX_REST_SEC = 300
    const val DEFAULT_REPS = 15
    const val DEFAULT_SECONDS = 30

    /**
     * ЕДИНСТВЕННОЕ место, где решается «это упражнение без тренажёра» (их редактор предлагает первыми).
     * Сейчас маркер — инвентарь «Свой вес» из библиотеки упражнений; когда в каталоге зала появится тег
     * оборудования, перевесить нужно только эту функцию.
     */
    fun isNoMachine(ex: CatalogExercise): Boolean = ex.noMachine

    private const val STRETCH_GROUP = "Растяжка"

    /** Выбор упражнения в редакторе: поиск как в зале, сначала упражнения без тренажёра. */
    fun pick(
        catalog: Collection<CatalogExercise>,
        query: String,
        noMachineOnly: Boolean,
        /** Для части «Растяжка»: сначала упражнения группы «Растяжка». */
        stretchFirst: Boolean = false,
    ): List<CatalogExercise> =
        ExercisePicker.filter(catalog, query)
            .filter { !noMachineOnly || isNoMachine(it) }
            // Сортировка устойчивая: внутри групп остаётся порядок поиска.
            .sortedWith(compareBy({ if (stretchFirst && it.details?.group == STRETCH_GROUP) 0 else 1 }, { if (isNoMachine(it)) 0 else 1 }))

    /** Упражнение каталога зала → строка своего набора: на время — 30 с, остальные — 15 раз. */
    fun fromCatalog(ex: CatalogExercise): CustomExercise {
        val timed = ex.kind == ExerciseKind.TIMED
        return CustomExercise(
            id = ex.id,
            name = ex.name,
            hint = ex.details?.cues.orEmpty().take(2).joinToString(" "),
            reps = if (timed) null else DEFAULT_REPS,
            seconds = if (timed) DEFAULT_SECONDS else null,
        )
    }

    private fun row(p: Pair<Exercise, Int>): CustomExercise {
        val (ex, amount) = p
        return CustomExercise(
            ex.id, ex.name, ex.hint,
            reps = if (ex.baseReps != null) amount else null,
            seconds = if (ex.baseReps != null) null else amount,
            perSide = ex.perSide,
        )
    }

    /** Стандартный комплекс как он есть сейчас (с её прогрессом) — с него начинается правка. */
    fun asCustom(s: ExerciseSession): CustomSet =
        CustomSet(s.rounds.coerceIn(1, MAX_ROUNDS), s.restSec, s.circuit.map(::row), s.finishers.map(::row), s.stretch.map(::row))

    /** Набор, который правит редактор: свой, если есть, иначе стандартный как он есть; растяжка — всегда списком. */
    fun editable(standard: ExerciseSession, settings: PostRunSettings, set: ExerciseSet): CustomSet {
        val c = settings.custom[set.name] ?: return asCustom(standard)
        // Одно упражнение дважды в одной части из хранилища не берём: строки редактора различаются по id.
        fun List<CustomExercise>.unique() = distinctBy { it.id }
        return c.copy(circuit = c.circuit.unique(), finishers = c.finishers.unique(), stretch = (c.stretch ?: standard.stretch.map(::row)).unique())
    }

    /**
     * Что делать после бега: стандартный комплекс [standard] плана (null — у плана комплекса нет) с её правками.
     * Свой набор заменяет круги, «после кругов» и растяжку; выключатели убирают упражнения и/или растяжку.
     * null — показывать нечего: после бега сразу итог, а карточки и предпросмотр ничего не обещают.
     */
    fun session(standard: ExerciseSession?, settings: PostRunSettings, set: ExerciseSet?): ExerciseSession? {
        if (standard == null || set == null) return null
        val c = settings.custom[set.name]
        val base = if (c == null) standard else standard.copy(
            rounds = c.rounds.coerceIn(1, MAX_ROUNDS),
            restSec = c.restSec.coerceIn(0, MAX_REST_SEC),
            circuit = c.circuit.map { it.toExercise() to it.amount },
            finishers = c.finishers.map { it.toExercise() to it.amount },
            stretch = c.stretch?.map { it.toExercise() to it.amount } ?: standard.stretch,
            custom = true,
        )
        val shown = base.copy(
            circuit = if (settings.exercisesOn) base.circuit else emptyList(),
            finishers = if (settings.exercisesOn) base.finishers else emptyList(),
            stretch = if (settings.stretchOn) base.stretch else emptyList(),
        )
        val s = if (shown.circuit.isEmpty()) shown.copy(rounds = 0) else shown
        return s.takeIf { it.circuit.isNotEmpty() || it.finishers.isNotEmpty() || it.stretch.isNotEmpty() }
    }

    /** В блоке есть упражнения (круги или «после кругов»), а не одна растяжка. */
    fun hasExercises(s: ExerciseSession): Boolean = s.circuit.isNotEmpty() || s.finishers.isNotEmpty()

    /**
     * Есть ли что предложить кнопкой «Упражнения» (итог лёгкой и «без плана»): зависит только от её настроек —
     * в стандартном комплексе всегда есть и круги, и растяжка.
     */
    fun offers(settings: PostRunSettings, set: ExerciseSet): Boolean =
        session(Exercises.session(Exercises.initial(set)), settings, set) != null

    // --- три части блока под заголовками ---

    private fun timesWord(n: Int): String {
        val m100 = n % 100
        val m10 = n % 10
        return if (m100 !in 11..14 && m10 in 2..4) "раза" else "раз"
    }

    /** Заголовок части с подсказкой порядка: [number] — какая по счёту на экране. */
    fun sectionTitle(section: PostRunSection, number: Int, rounds: Int): String = when (section) {
        PostRunSection.CIRCUIT -> "$number. Круги — повторяются $rounds ${timesWord(rounds)}"
        PostRunSection.AFTER -> "$number. После кругов — один раз"
        PostRunSection.STRETCH -> "$number. Растяжка — в конце"
    }

    /** Блок по частям в порядке выполнения; пустых частей нет, номера идут подряд. */
    fun groups(s: ExerciseSession): List<PostRunGroup> =
        listOf(PostRunSection.CIRCUIT to s.circuit, PostRunSection.AFTER to s.finishers, PostRunSection.STRETCH to s.stretch)
            .filter { it.second.isNotEmpty() }
            .mapIndexed { i, (section, rows) -> PostRunGroup(section, sectionTitle(section, i + 1, s.rounds), rows) }

    // --- правки набора ---

    private fun CustomSet.edit(section: PostRunSection, f: (List<CustomExercise>) -> List<CustomExercise>): CustomSet = when (section) {
        PostRunSection.CIRCUIT -> copy(circuit = f(circuit))
        PostRunSection.AFTER -> copy(finishers = f(finishers))
        PostRunSection.STRETCH -> copy(stretch = f(stretch.orEmpty()))
    }

    fun add(c: CustomSet, ex: CatalogExercise, section: PostRunSection): CustomSet =
        c.edit(section) { list -> if (list.any { it.id == ex.id }) list else list + fromCatalog(ex) }

    fun remove(c: CustomSet, id: String, section: PostRunSection): CustomSet = c.edit(section) { list -> list.filter { it.id != id } }

    /** Перетаскивание: упражнение [id] встаёт на место [toIndex] в своей части (за краем — прижимается к краю). */
    fun moveTo(c: CustomSet, section: PostRunSection, id: String, toIndex: Int): CustomSet {
        val list = c.rows(section)
        val from = list.indexOfFirst { it.id == id }
        if (from < 0) return c
        val to = toIndex.coerceIn(0, list.lastIndex)
        if (from == to) return c
        return c.edit(section) { it.toMutableList().apply { add(to, removeAt(from)) } }
    }

    /** «−» / «+»: на [delta] от того, что в наборе сейчас (не от числа, которое было на экране). */
    fun changeAmount(c: CustomSet, id: String, delta: Int, section: PostRunSection): CustomSet = c.edit(section) { list ->
        list.map { e ->
            when {
                e.id != id -> e
                e.counted -> e.copy(reps = (e.amount.toLong() + delta).coerceIn(1L, MAX_REPS.toLong()).toInt(), seconds = null)
                else -> e.copy(seconds = (e.amount.toLong() + delta).coerceIn(MIN_SECONDS.toLong(), MAX_SECONDS.toLong()).toInt())
            }
        }
    }

    /** «раз» ⇄ «секунд». */
    fun toggleUnit(c: CustomSet, id: String, section: PostRunSection): CustomSet = c.edit(section) { list ->
        list.map { e ->
            when {
                e.id != id -> e
                e.counted -> e.copy(reps = null, seconds = DEFAULT_SECONDS)
                else -> e.copy(reps = DEFAULT_REPS, seconds = null)
            }
        }
    }

    fun setRounds(c: CustomSet, rounds: Int): CustomSet = c.copy(rounds = rounds.coerceIn(1, MAX_ROUNDS))

    fun setRest(c: CustomSet, restSec: Int): CustomSet = c.copy(restSec = restSec.coerceIn(0, MAX_REST_SEC))
}
