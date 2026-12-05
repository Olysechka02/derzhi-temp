package com.olesya.intervalrun.domain.gym

/** Страница свайпа тренировки: разминка, упражнение (индекс в [SessionPlan.all]) или заминка. */
sealed interface GymPage {
    data object Warmup : GymPage
    data class Exercise(val planIndex: Int) : GymPage
    data object Cooldown : GymPage
}

/**
 * Один порядок для списка тренировки и свайпа по ней: разминка, упражнения (в старых планах — потом пресс),
 * заминка. Свайп и номер «N / M» идут ровно по строкам списка.
 */
object GymPages {
    /** «Индекс упражнения» разминки в маршруте экрана упражнения (gym/{id}/ex/-1). */
    const val WARMUP_INDEX = -1

    /** «Индекс упражнения» заминки в маршруте экрана упражнения (gym/{id}/ex/-2). */
    const val COOLDOWN_INDEX = -2

    fun of(plan: SessionPlan): List<GymPage> =
        listOf(GymPage.Warmup) +
            plan.items.indices.map { GymPage.Exercise(it) } +
            plan.abs.indices.map { GymPage.Exercise(plan.items.size + it) } +
            GymPage.Cooldown

    /** Страница упражнения [planIndex] (индекс в [SessionPlan.all]; [WARMUP_INDEX] — разминка, [COOLDOWN_INDEX] — заминка). */
    fun pageOf(plan: SessionPlan, planIndex: Int): Int = when (planIndex) {
        WARMUP_INDEX -> 0
        COOLDOWN_INDEX -> cooldownPage(plan)
        else -> of(plan).indexOf(GymPage.Exercise(planIndex)).takeIf { it >= 0 } ?: 0
    }

    /** Страница заминки — последняя. */
    fun cooldownPage(plan: SessionPlan): Int = of(plan).lastIndex
}

/**
 * Разминка перед каждой тренировкой зала: 5 минут — 3 мин суставная (чек-лист суставов) и 2 мин лёгкого
 * кардио. Отметка «Сделала» хранится у тренировки, в процент выполнения не входит.
 */
object Warmup {
    const val JOINTS_SEC = 180
    const val CARDIO_SEC = 120
    const val TOTAL_SEC = JOINTS_SEC + CARDIO_SEC

    val JOINTS = listOf("Шея", "Плечи", "Таз", "Колени", "Голеностоп")

    const val JOINTS_HINT = "3 мин: круговые движения в каждом суставе, сверху вниз"
    const val CARDIO_HINT = "2 мин: лёгкое кардио, например быстрая ходьба"

    /** Что делать на [elapsedSec] секунде разминки. */
    fun phase(elapsedSec: Int): String = if (elapsedSec < JOINTS_SEC) "Суставная разминка" else "Лёгкое кардио"

    /** Сколько осталось, с (0..[TOTAL_SEC]). */
    fun remaining(elapsedSec: Int): Int = (TOTAL_SEC - elapsedSec).coerceIn(0, TOTAL_SEC)
}

/**
 * Заминка в конце каждой тренировки зала: ~5 минут растяжки (чек-лист) с таймером. Растяжки программы —
 * первыми, дальше стандартные позы (без повторов), пока не наберётся 5 минут. Отметка «Сделала» хранится у
 * тренировки (stretchDone), в процент выполнения не входит.
 */
object Cooldown {
    const val TOTAL_SEC = 300

    /** Стандартная заминка: спокойное дыхание и растяжка всего тела, по 30–60 с. */
    val DEFAULTS = listOf(
        StretchItem("Спокойная ходьба и дыхание", 60),
        StretchItem("Поза ребёнка", 30),
        StretchItem("Задняя поверхность бедра", 30),
        StretchItem("Передняя поверхность бедра", 30),
        StretchItem("Ягодицы — «четвёрка» лёжа", 30),
        StretchItem("Грудные мышцы у стены", 30),
        StretchItem("Плечи", 30),
        StretchItem("Косые мышцы и спина", 30),
        StretchItem("Икры у стены", 30),
    )

    /** Ключ для сравнения названий поз: без регистра, «ё» = «е», без лишних пробелов. */
    fun key(name: String): String = name.lowercase().replace('ё', 'е').trim().replace(Regex("\\s+"), " ")

    /** Чек-лист заминки: растяжки программы, затем стандартные позы, которых ещё нет, — до [TOTAL_SEC]. */
    fun items(programStretch: List<StretchItem>): List<StretchItem> {
        val out = mutableListOf<StretchItem>()
        val seen = mutableSetOf<String>()
        programStretch.forEach { if (seen.add(key(it.name))) out += it }
        for (d in DEFAULTS) {
            if (out.sumOf { it.seconds } >= TOTAL_SEC) break
            if (seen.add(key(d.name))) out += d
        }
        return out
    }
}

/**
 * Часы разминки (и заминки): [startedMs] > 0 — идут с этого момента, [accumulatedMs] — набежало до паузы,
 * [totalSec] — длительность. Живут вне экрана (WarmupTimer / CooldownTimer), чтобы уход со страницы не
 * останавливал отсчёт и сигнал в конце.
 */
data class WarmupClock(val startedMs: Long = 0L, val accumulatedMs: Long = 0L, val totalSec: Int = Warmup.TOTAL_SEC) {
    val running: Boolean get() = startedMs > 0

    fun elapsedMs(nowMs: Long): Long = accumulatedMs + if (running) (nowMs - startedMs).coerceAtLeast(0) else 0L

    fun elapsedSec(nowMs: Long): Int = (elapsedMs(nowMs) / 1000).toInt()

    /** Сколько до конца, мс (0 — всё). */
    fun remainingMs(nowMs: Long): Long = (totalSec * 1000L - elapsedMs(nowMs)).coerceAtLeast(0)

    /** Сколько осталось, с (0..[totalSec]). */
    fun remainingSec(nowMs: Long): Int = (totalSec - elapsedSec(nowMs)).coerceIn(0, totalSec)

    fun start(nowMs: Long): WarmupClock = if (running) this else copy(startedMs = nowMs)

    fun stop(nowMs: Long): WarmupClock = if (!running) this else WarmupClock(0L, elapsedMs(nowMs), totalSec)

    /** Дошли до конца: стоят на 5:00. */
    fun finished(): WarmupClock = WarmupClock(0L, totalSec * 1000L, totalSec)
}
