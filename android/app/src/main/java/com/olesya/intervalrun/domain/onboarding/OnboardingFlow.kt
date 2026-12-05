package com.olesya.intervalrun.domain.onboarding

import com.olesya.intervalrun.domain.address.Address
import com.olesya.intervalrun.domain.calories.Calories
import com.olesya.intervalrun.domain.calories.Sex
import com.olesya.intervalrun.domain.gym.stepper.MAX_BASE_LEVEL
import com.olesya.intervalrun.domain.gym.stepper.StepperText
import com.olesya.intervalrun.domain.gym.stepper.stepperStart
import com.olesya.intervalrun.domain.model.estimatedMinutes
import com.olesya.intervalrun.domain.model.shortLabel
import com.olesya.intervalrun.domain.model.typeTitle
import com.olesya.intervalrun.domain.start.GymPlace
import com.olesya.intervalrun.domain.start.Level
import com.olesya.intervalrun.domain.start.gymStart
import com.olesya.intervalrun.domain.start.runStart
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate

/** Чем человек занимается: три отдельные вкладки приложения. */
enum class Pursuit(val title: String) { RUN("Бег"), GYM("Зал"), STEPPER("Степпер") }

/** Шесть экранов входа с нуля. Экран «Уровень» повторяется по разу на каждую выбранную тренировку. */
enum class Step(val title: String) {
    HELLO("Привет"),
    PURSUITS("Чем занимаешься"),
    LEVEL("Уровень"),
    ABOUT("О тебе"),
    IMPORTANT("Важное"),
    DONE("Готово"),
}

/** Конкретный экран: шаг и, для уровня, о какой тренировке он. */
data class Page(val step: Step, val pursuit: Pursuit? = null) {
    val key: String get() = if (pursuit == null) step.name else "${step.name}:${pursuit.name}"

    companion object {
        fun parse(key: String?): Page? {
            val parts = key?.split(':') ?: return null
            val step = Step.entries.firstOrNull { it.name == parts[0] } ?: return null
            val pursuit = parts.getOrNull(1)?.let { n -> Pursuit.entries.firstOrNull { it.name == n } }
            return Page(step, pursuit)
        }
    }
}

/**
 * Ответы человека на входе и экран, на котором он остановился. Целиком сохраняется в настройках телефона после
 * каждого изменения: если процесс убили посреди входа, он продолжится с того же экрана с теми же ответами.
 */
@Serializable
data class OnboardingDraft(
    val page: String = Step.HELLO.name,
    val pursuits: Set<Pursuit> = emptySet(),
    val runLevel: Level? = null,
    val runDays: Int = 3,
    val gymLevel: Level? = null,
    val gymPlace: GymPlace? = null,
    val gymDays: Int = 3,
    val stepperLevel: Level? = null,
    /** Комфортный уровень сопротивления числом (текст поля); пусто — не введён. */
    val stepperBase: String = "",
    /** «Не знаю»: первая тренировка степпера пробная. */
    val stepperUnknown: Boolean = false,
    val weight: String = "",
    val birth: String = "",
    val sex: Sex? = null,
    val address: Address? = null,
    val understood: Boolean = false,
) {
    val currentPage: Page get() = Page.parse(page) ?: Page(Step.HELLO)

    fun stepperBaseLevel(): Int? = stepperBase.trim().toIntOrNull()?.takeIf { it in 1..MAX_BASE_LEVEL }

    fun level(p: Pursuit): Level? = when (p) {
        Pursuit.RUN -> runLevel
        Pursuit.GYM -> gymLevel
        Pursuit.STEPPER -> stepperLevel
    }
}

/** Текст для карточки уровня: для кого и что будет на первой тренировке. */
data class LevelCard(val level: Level, val title: String, val forWhom: String, val first: String)

/** Строка «программы на первую неделю» на последнем экране. */
data class WeekLine(val title: String, val detail: String)

/** Правила входа с нуля: порядок экранов, что нужно для «Дальше», тексты уровней и план первой недели. Без android. */
object OnboardingFlow {
    const val STEPS = 6

    fun levelTitle(l: Level): String = when (l) {
        Level.BEGINNER -> "Начальный"
        Level.INTERMEDIATE -> "Средний"
        Level.ADVANCED -> "Продвинутый"
    }

    /** Экраны по порядку для выбранного набора тренировок (бег, зал, степпер — в этом порядке). */
    fun pages(pursuits: Set<Pursuit>): List<Page> = buildList {
        add(Page(Step.HELLO))
        add(Page(Step.PURSUITS))
        Pursuit.entries.filter { it in pursuits }.forEach { add(Page(Step.LEVEL, it)) }
        add(Page(Step.ABOUT))
        add(Page(Step.IMPORTANT))
        add(Page(Step.DONE))
    }

    /** Текущая страница в актуальном списке; если тренировку сняли и её экрана больше нет — «Чем занимаешься». */
    fun current(d: OnboardingDraft): Page = d.currentPage.takeIf { it in pages(d.pursuits) } ?: Page(Step.PURSUITS)

    /** Номер шага для индикатора (1..[STEPS]) и подпись; на экранах уровня — «Уровень · бег». */
    fun progress(d: OnboardingDraft): Pair<Int, String> {
        val p = current(d)
        val n = p.step.ordinal + 1
        val label = if (p.pursuit != null && d.pursuits.size > 1) "${p.step.title} · ${p.pursuit.title.lowercase()}" else p.step.title
        return n to label
    }

    private fun weightOk(d: OnboardingDraft) = d.weight.isBlank() || Calories.parseWeight(d.weight) != null
    private fun birthOk(d: OnboardingDraft, today: LocalDate) = d.birth.isBlank() || Calories.parseBirth(d.birth, today) != null

    /** Можно ли идти «Дальше» с текущего экрана. */
    fun canAdvance(d: OnboardingDraft, today: LocalDate = LocalDate.now()): Boolean {
        val p = current(d)
        return when (p.step) {
            Step.HELLO -> true
            Step.PURSUITS -> d.pursuits.isNotEmpty()
            Step.LEVEL -> when (p.pursuit) {
                Pursuit.RUN -> d.runLevel != null
                Pursuit.GYM -> d.gymLevel != null && d.gymPlace != null
                Pursuit.STEPPER -> d.stepperLevel != null && (d.stepperUnknown || d.stepperBaseLevel() != null)
                null -> false
            }
            Step.ABOUT -> d.address != null && weightOk(d) && birthOk(d, today)
            Step.IMPORTANT -> d.understood
            Step.DONE -> false
        }
    }

    /** Следующий экран; если «Дальше» пока нельзя — тот же. */
    fun next(d: OnboardingDraft, today: LocalDate = LocalDate.now()): OnboardingDraft {
        if (!canAdvance(d, today)) return d
        val pages = pages(d.pursuits)
        val i = pages.indexOf(current(d))
        return d.copy(page = pages.getOrElse(i + 1) { pages.last() }.key)
    }

    /** Предыдущий экран; ответы остаются. */
    fun back(d: OnboardingDraft): OnboardingDraft {
        val pages = pages(d.pursuits)
        val i = pages.indexOf(current(d))
        return d.copy(page = pages.getOrElse(i - 1) { pages.first() }.key)
    }

    // ---------------- Тексты ----------------

    /** Три карточки уровня для тренировки: для кого и что будет на первой тренировке. */
    fun cards(p: Pursuit): List<LevelCard> = when (p) {
        Pursuit.RUN -> listOf(
            LevelCard(
                Level.BEGINNER, "Начальный", "Не бегаю или бегаю меньше 15 минут подряд",
                "Бег с ходьбой: минута бега, две минуты ходьбы, восемь повторов. Три раза в неделю, за 8 недель дойдёшь до 30 минут бега подряд.",
            ),
            LevelCard(
                Level.INTERMEDIATE, "Средний", "Бегу 30 минут без остановки",
                "Спокойный бег 4 км. Дальше интервалы 6 × 200 м и лёгкая тренировка.",
            ),
            LevelCard(
                Level.ADVANCED, "Продвинутый", "Бегаю 5 км и больше, интервалы знакомы",
                "Спокойный бег 6 км. Дальше интервалы 400 м и лёгкая тренировка.",
            ),
        )
        Pursuit.GYM -> listOf(
            LevelCard(
                Level.BEGINNER, "Начальный", "Зал для меня в новинку или перерыв был долгим",
                "Тренировка на всё тело: 6 простых упражнений, 2–3 подхода по 12 повторов.",
            ),
            LevelCard(
                Level.INTERMEDIATE, "Средний", "Тренируюсь регулярно, технику знаю",
                "Верх и низ по очереди: по 7 упражнений, 3 подхода.",
            ),
            LevelCard(
                Level.ADVANCED, "Продвинутый", "Занимаюсь давно и знаю свои рабочие веса",
                "Тренировки по группам мышц: 7–8 упражнений, 3–4 подхода.",
            ),
        )
        Pursuit.STEPPER -> listOf(
            LevelCard(
                Level.BEGINNER, "Начальный", "Степпера не было или перерыв был долгим",
                "Неделя 1: ровный темп, 20 минут.",
            ),
            LevelCard(
                Level.INTERMEDIATE, "Средний", "Хожу на степпере регулярно, ускорения знакомы",
                "Неделя 2: ровный темп и первые ускорения.",
            ),
            LevelCard(
                Level.ADVANCED, "Продвинутый", "Степпер у меня основная кардионагрузка",
                "Неделя 4: ускорения чаще и длиннее.",
            ),
        )
    }

    const val RUN_DAYS_QUESTION = "Сколько раз в неделю бегаешь"
    const val GYM_DAYS_QUESTION = "Сколько раз в неделю занимаешься"
    const val GYM_PLACE_QUESTION = "Где занимаешься"
    const val GYM_PLACE_MACHINES = "Зал с тренажёрами"
    const val GYM_PLACE_HOME = "Дома или на улице, без тренажёров"
    const val STEPPER_QUESTION = "На каком уровне сопротивления ты можешь идти 10 минут и разговаривать?"
    const val STEPPER_UNKNOWN = "Не знаю"
    const val STEPPER_UNKNOWN_HINT = "Первой тренировкой будет пробный блок на 10 минут: старт с самого лёгкого уровня, каждые 2 минуты голос скажет «прибавь уровень». Нажми «Хватит», когда говорить на ходу станет трудно."

    const val HELLO_TITLE = "Держи темп"
    val HELLO_LINES = listOf(
        "Приложение ведёт тренировки голосом: бег с интервалами, зал и степпер.",
        "Ответь на несколько вопросов, и первая тренировка будет готова.",
        "Данные хранятся только на твоём телефоне.",
    )

    const val WHY_WEIGHT = "Нужен для калорий на итоге тренировки. Без веса калории не считаются."
    const val WHY_BIRTH = "Нужна для порогов пульса на степпере. Без неё пороги 150 и 155."
    const val WHY_SEX = "Нужен для формулы калорий. Без него формула берётся усреднённой."
    const val WHY_ADDRESS = "Как приложение будет писать и говорить о тебе: «пробежала» или «пробежал». Голос выбирается отдельно, в настройках «Звук»."
    const val ABOUT_SKIP = "Вес, дату рождения и пол можно пропустить. Обращение выбрать нужно."
    const val ADDRESS_FEMININE = "В женском роде"
    const val ADDRESS_MASCULINE = "В мужском роде"

    const val IMPORTANT_TEXT = "Приложение не заменяет врача. Если есть проблемы с сердцем, суставами или давлением, сначала сходи к врачу. " +
        "Самочувствие важнее плана: если болит, кружится голова или трудно дышать, остановись."
    const val IMPORTANT_CHECK = "Понятно"

    const val DONE_TITLE = "Готово"
    const val DONE_INTRO = "Программа на первую неделю."
    const val DONE_NOTE = "Разрешения на геолокацию и уведомления приложение попросит перед первой пробежкой."
    const val DONE_BUTTON = "На главную"

    // ---------------- Программа первой недели ----------------

    /** Первая неделя списком: по строке на тренировку или программу выбранных активностей. */
    fun firstWeek(d: OnboardingDraft): List<WeekLine> = buildList {
        if (Pursuit.RUN in d.pursuits) d.runLevel?.let { level ->
            val days = if (level == Level.BEGINNER) 3 else d.runDays
            runStart(level, days).forEach { plan ->
                add(WeekLine("Бег · ${plan.typeTitle()}", "${plan.shortLabel()}, около ${plan.estimatedMinutes()} мин"))
            }
        }
        if (Pursuit.GYM in d.pursuits) {
            val level = d.gymLevel
            val place = d.gymPlace
            if (level != null && place != null) {
                val programs = gymStart(level, place, d.gymDays)
                programs.forEach { p -> add(WeekLine("Зал · ${p.name}", "${p.items.size} упражнений, вес впишешь на первой тренировке")) }
                add(WeekLine("Зал · в неделю", "${gymDaysText(d.gymDays)}, программы идут по очереди"))
            }
        }
        if (Pursuit.STEPPER in d.pursuits) d.stepperLevel?.let { level ->
            val base = d.stepperBaseLevel()
            if (d.stepperUnknown || base == null) {
                add(WeekLine("Степпер · пробный блок", "10 минут, подберёшь свой уровень"))
            } else {
                add(WeekLine("Степпер", StepperText.describe(stepperStart(level, base))))
            }
        }
    }

    fun gymDaysText(days: Int): String = when (days) {
        2 -> "2 тренировки"
        3 -> "3 тренировки"
        else -> "4 тренировки"
    }

    // ---------------- Сохранение черновика ----------------

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun encode(d: OnboardingDraft): String = json.encodeToString(d)

    /** Черновик из текста; битый или пустой — null (вход начнётся с первого экрана). */
    fun decode(text: String?): OnboardingDraft? =
        text?.takeIf { it.isNotBlank() }?.let { runCatching { json.decodeFromString<OnboardingDraft>(it) }.getOrNull() }
}
