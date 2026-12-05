package com.olesya.intervalrun.domain.gym

import java.time.DayOfWeek
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** Правила раздела «Зал» (без android). */
object GymRules {
    const val GENERAL = "general"
    const val ARMS = "arms"
    const val OLD = "old"
    const val LEGS = "legs"

    /** Повторы без веса растут до этого числа, потом прибавляется подход. */
    const val MAX_REPS = 20

    /** Секунды растут до этого числа, потом прибавляется подход. */
    const val MAX_SECONDS = 90
    const val MAX_SETS = 5
    const val SECONDS_STEP = 5

    /** Упражнения без веса, где в программе 20 повторов и больше: прибавка и предел роста. */
    const val HIGH_REPS_STEP = 2
    const val HIGH_REPS_EXTRA = 20

    /**
     * Тренировка дня: пн — программа general, ср — arms или old (что делалось давнее),
     * пт — legs, в остальные дни — та, что дольше всего не делалась.
     * [lastDoneMs] — время последней сохранённой тренировки по id программы; нет ключа — ещё не делалась
     * (считается самой давней). Ничья — по порядку [programIds].
     */
    /** Кандидаты в тренировку дня: программы с упражнениями (пустая новая — никогда не «сегодня»). */
    fun todayCandidates(programs: List<GymProgram>): List<String> =
        programs.filter { it.items.isNotEmpty() || it.abs.isNotEmpty() }.map { it.id }

    /** Тренировка дня среди [programs] (только с упражнениями); null — таких нет. */
    fun todayProgramOf(day: DayOfWeek, programs: List<GymProgram>, lastDoneMs: Map<String, Long>): String? =
        todayCandidates(programs).takeIf { it.isNotEmpty() }?.let { todayProgram(day, it, lastDoneMs) }

    fun todayProgram(day: DayOfWeek, programIds: List<String>, lastDoneMs: Map<String, Long>): String {
        fun oldest(ids: List<String>) = ids.minBy { lastDoneMs[it] ?: Long.MIN_VALUE }
        return when (day) {
            DayOfWeek.MONDAY -> GENERAL
            DayOfWeek.WEDNESDAY -> oldest(listOf(ARMS, OLD))
            DayOfWeek.FRIDAY -> LEGS
            else -> oldest(programIds)
        }.takeIf { it in programIds } ?: oldest(programIds)
    }

    /** Подход засчитан, если повторов не меньше плана минус столько. */
    const val REPS_SLACK = 2

    /** Подход на время засчитан, если секунд не меньше плана минус столько. */
    const val SECONDS_SLACK = 5

    /** Подходы легче этой доли рабочего веса — разминка, в рекомендации не учитываются. */
    const val WARMUP_SHARE = 0.8

    /** Потолок веса: повторы растут до «план + столько», потом прибавляется подход. */
    const val CAP_EXTRA_REPS = 6

    private const val EPS = 1e-9

    /**
     * Подход засчитан (процент, «100%»): повторов ≥ план − 2, или вес × повторы ≥ плановые вес × повторы
     * (тяжелее, но меньше раз); на время — секунд ≥ план − 5.
     */
    fun isSetDone(plan: PlanItem, set: GymSet): Boolean {
        if (plan.seconds != null) {
            val sec = set.seconds ?: 0
            return sec > 0 && sec >= plan.seconds - SECONDS_SLACK
        }
        val reps = set.reps ?: 0
        if (reps <= 0) return false
        val planReps = plan.reps ?: 0
        if (reps >= planReps - REPS_SLACK) return true
        val pw = plan.weight ?: 0.0
        val w = set.weight ?: return false
        return pw > 0 && w * reps >= pw * planReps - EPS
    }

    /** Подход сделан полностью: повторов (секунд) не меньше плана — для роста повторов и секунд без веса. */
    fun isSetFull(plan: PlanItem, set: GymSet): Boolean = when {
        plan.seconds != null -> (set.seconds ?: 0) >= plan.seconds
        else -> (set.reps ?: 0) >= (plan.reps ?: 0)
    }

    /** Засчитанные подходы упражнения, не больше запланированных. */
    fun doneSetsOf(plan: PlanItem, sets: List<GymSet>): Int =
        sets.count { it.exerciseId == plan.exerciseId && isSetDone(plan, it) }.coerceAtMost(plan.sets)

    private fun allFull(a: ExerciseAttempt) =
        a.sets.count { it.exerciseId == a.plan.exerciseId && isSetFull(a.plan, it) } >= a.plan.sets

    private fun mine(a: ExerciseAttempt) = a.sets.filter { it.exerciseId == a.plan.exerciseId }

    /**
     * Рабочий вес тренировки: наибольший вес среди засчитанных подходов (лесенка 40 → 50 → 55 → 57,5 даёт
     * 57,5, а не разминочные 40); засчитанных нет — наибольший использованный; веса не вписаны — плановый.
     */
    fun workingWeight(a: ExerciseAttempt): Double? {
        val mine = mine(a)
        return mine.filter { isSetDone(a.plan, it) }.mapNotNull { it.weight }.maxOrNull()
            ?: mine.mapNotNull { it.weight }.maxOrNull()
            ?: a.plan.weight
    }

    /** Засчитанные рабочие подходы: разминочные (легче 80% рабочего веса) отброшены. */
    fun workingSets(a: ExerciseAttempt): List<GymSet> {
        val ww = workingWeight(a) ?: 0.0
        return mine(a).filter { isSetDone(a.plan, it) && (it.weight ?: ww) >= ww * WARMUP_SHARE - EPS }
    }

    /** Верхний рабочий подход: самый тяжёлый засчитанный (при равном весе — с большим числом повторов). */
    fun topSet(a: ExerciseAttempt): GymSet? =
        workingSets(a).maxWithOrNull(compareBy<GymSet>({ it.weight ?: 0.0 }, { it.reps ?: 0 }))

    private enum class Verdict { UP, SAME, LOW }

    /**
     * Итог тренировки для веса: засчитано рабочих ≥ план − 1 и верхний сделан на все плановые повторы → удачная
     * (верхний на 1–2 повтора короче — вес тот же);
     * засчитано меньше половины плана → «слабо»; иначе — тот же вес.
     */
    private fun verdict(a: ExerciseAttempt): Verdict {
        val credited = workingSets(a).size
        val top = topSet(a)
        return when {
            top != null && credited >= a.plan.sets - 1 && (top.reps ?: 0) >= (a.plan.reps ?: 0) -> Verdict.UP
            credited * 2 < a.plan.sets -> Verdict.LOW
            else -> Verdict.SAME
        }
    }

    /** Сколько удачных тренировок подряд нужно для + шага (и для +повтора / +подхода на потолке). */
    const val GOOD_STREAK = 2

    /**
     * Удачных подряд (свежие первыми) при рабочем весе [ww]: тренировка на другом весе или не удачная рвёт
     * серию (пропуски в [tried] уже отброшены — они серию не меняют). [scheme] — на потолке: ещё и та же
     * схема подходов × повторов, чтобы после +1 повтора серия началась заново.
     */
    private fun goodStreak(tried: List<ExerciseAttempt>, ww: Double, scheme: Pair<Int, Int?>?): Int =
        tried.takeWhile { a ->
            verdict(a) == Verdict.UP &&
                kotlin.math.abs((workingWeight(a) ?: Double.NaN) - ww) < 1e-6 &&
                (scheme == null || (a.plan.sets to a.plan.reps) == scheme)
        }.size

    /** Рекомендация на сегодня (без пояснения) — см. [explain]. */
    fun recommend(base: PlanItem, exercise: CatalogExercise, history: List<ExerciseAttempt>, programId: String = ""): PlanItem =
        explain(base, exercise, history, programId).item

    /**
     * Рекомендация на сегодня и строка «как считаю». [base] — строка сегодняшней программы [programId]:
     * подходы, повторы и секунды из неё; вес общий для упражнения каталога во всех программах. [history] —
     * прошлые тренировки упражнения, свежие первыми; учитываются только те, где был хотя бы один подход
     * (пропуск ничего не меняет).
     *
     * Вес — от рабочего веса прошлой тренировки ([workingWeight], разминка не в счёт). Удачная тренировка —
     * засчитано ≥ план − 1 рабочих подходов и верхний на все плановые повторы; + шаг — только после
     * [GOOD_STREAK] удачных подряд на этом рабочем весе (другой вес или неудачная рвут серию, пропуск — нет);
     * две тренировки подряд засчитано меньше половины → − шаг (не ниже 0; снова — на 4-й, 6-й… подряд); иначе
     * тот же. Потолок [CatalogExercise.maxWeight]: выше вес не идёт — +1 повтор до «программа + 6», потом +1
     * подход до 5, тоже после двух удачных подряд на той же схеме (набранное на потолке держится).
     * Без веса: +1 повтор до 20, потом +1 подход до 5 (в программе 20 и больше — +2 до «программа + 20»);
     * на время: +5 с до 90, потом +1 подход до 5 — только если все подходы полные.
     */
    fun explain(base: PlanItem, exercise: CatalogExercise, history: List<ExerciseAttempt>, programId: String = ""): Recommendation {
        val tried = history.filter { a -> a.sets.any { it.exerciseId == base.exerciseId } }
        return when (exercise.kind) {
            ExerciseKind.WEIGHTED -> weighted(base, exercise, tried, programId)
            ExerciseKind.BODYWEIGHT, ExerciseKind.TIMED -> Recommendation(noWeight(base, exercise, tried, programId))
        }
    }

    /** Любой рекомендованный вес — не выше потолка [CatalogExercise.maxWeight]. */
    private fun weighted(base: PlanItem, exercise: CatalogExercise, tried: List<ExerciseAttempt>, programId: String): Recommendation {
        val r = weightedRaw(base, exercise, tried, programId)
        val max = exercise.maxWeight ?: return r
        val w = r.item.weight ?: return r
        return if (w > max + EPS) r.copy(item = r.item.copy(weight = max)) else r
    }

    private fun weightedRaw(base: PlanItem, exercise: CatalogExercise, tried: List<ExerciseAttempt>, programId: String): Recommendation {
        val last = tried.firstOrNull() ?: return Recommendation(base)
        // Программа без веса (стартовая): пока веса нигде не вписаны, остаётся «подбери вес», а не «0 кг».
        val ww = workingWeight(last) ?: base.weight ?: return Recommendation(base)
        val step = exercise.weightStep
        val max = exercise.maxWeight
        val top = topSet(last)
        val lead = "Прошлый раз верхний рабочий подход " +
            (top?.let { "${formatWeight(it.weight ?: ww)} кг × ${it.reps ?: 0}" } ?: "${formatWeight(ww)} кг") +
            ", засчитано ${workingSets(last).size} из ${last.plan.sets}"
        // На потолке набранные в своей программе повторы и подходы держатся.
        val capped = max != null && ww >= max - EPS
        val prev = if (last.programId == programId) last.plan else base
        val held = if (capped) base.copy(sets = prev.sets, reps = prev.reps) else base
        val lowStreak = tried.takeWhile { verdict(it) == Verdict.LOW }.size
        val streak = if (verdict(last) == Verdict.UP) goodStreak(tried, ww, if (capped) last.plan.sets to last.plan.reps else null) else 0
        val ready = streak >= GOOD_STREAK
        // Удачная, но первая на этом весе — держим вес и говорим, сколько ещё.
        fun waitFor(what: String) = "1 из $GOOD_STREAK удачных — ещё одна, и $what"
        val got = "$GOOD_STREAK удачных подряд"
        return when {
            streak > 0 -> {
                val target = ww + step
                when {
                    max == null || target <= max + EPS -> if (ready) {
                        Recommendation(base.copy(weight = target), "$lead — $got, +${formatWeight(step)} кг")
                    } else {
                        Recommendation(base.copy(weight = ww), "$lead — ${waitFor("+${formatWeight(step)} кг")}")
                    }
                    !capped -> if (ready) {
                        Recommendation(base.copy(weight = max), "$lead — $got, до потолка ${formatWeight(max)} кг")
                    } else {
                        Recommendation(base.copy(weight = ww), "$lead — ${waitFor("до потолка ${formatWeight(max)} кг")}")
                    }
                    (prev.reps ?: 0) < (base.reps ?: 0) + CAP_EXTRA_REPS -> if (ready) {
                        Recommendation(
                            base.copy(weight = max, sets = prev.sets, reps = (prev.reps ?: 0) + 1),
                            "$lead — максимальный вес ${formatWeight(max)} кг, $got, +1 повтор",
                        )
                    } else {
                        Recommendation(held.copy(weight = max), "$lead — максимальный вес ${formatWeight(max)} кг, ${waitFor("+1 повтор")}")
                    }
                    prev.sets < MAX_SETS -> if (ready) {
                        Recommendation(
                            base.copy(weight = max, sets = prev.sets + 1, reps = prev.reps),
                            "$lead — максимальный вес ${formatWeight(max)} кг, $got, +1 подход",
                        )
                    } else {
                        Recommendation(held.copy(weight = max), "$lead — максимальный вес ${formatWeight(max)} кг, ${waitFor("+1 подход")}")
                    }
                    else -> Recommendation(held.copy(weight = max), "$lead — всё на максимуме, держим")
                }
            }
            lowStreak >= 2 && lowStreak % 2 == 0 -> Recommendation(
                base.copy(weight = (ww - step).coerceAtLeast(0.0)),
                "Два раза подряд засчитано меньше половины подходов — −${formatWeight(step)} кг",
            )
            else -> Recommendation(held.copy(weight = ww), "$lead — вес тот же")
        }
    }

    private fun noWeight(base: PlanItem, exercise: CatalogExercise, tried: List<ExerciseAttempt>, programId: String): PlanItem {
        val last = tried.firstOrNull { it.programId == programId } ?: return base
        val prev = last.plan.copy(exerciseId = base.exerciseId, weight = base.weight, restSec = base.restSec)
        if (!allFull(last)) return prev
        return if (exercise.kind == ExerciseKind.TIMED) {
            val sec = prev.seconds ?: 0
            when {
                sec < MAX_SECONDS -> prev.copy(seconds = (sec + SECONDS_STEP).coerceAtMost(MAX_SECONDS))
                else -> prev.copy(sets = (prev.sets + 1).coerceAtMost(MAX_SETS).coerceAtLeast(prev.sets))
            }
        } else {
            val reps = prev.reps ?: 0
            val baseReps = base.reps ?: 0
            when {
                baseReps >= MAX_REPS -> prev.copy(reps = (reps + HIGH_REPS_STEP).coerceAtMost(baseReps + HIGH_REPS_EXTRA).coerceAtLeast(reps))
                reps < MAX_REPS -> prev.copy(reps = reps + 1)
                else -> prev.copy(sets = (prev.sets + 1).coerceAtMost(MAX_SETS).coerceAtLeast(prev.sets))
            }
        }
    }

    /** Сделанные (засчитанные) подходы тренировки; растяжка не считается. Для счётчика «засчитано», не для процента. */
    fun doneSets(plan: SessionPlan, sets: List<GymSet>): Int = plan.all.sumOf { doneSetsOf(it, sets) }

    /** Подходы без старой отметки степпера (тренировки до правок 7) — для счётчиков «N подходов». */
    fun strengthSets(sets: List<GymSet>): List<GymSet> = sets.filter { it.exerciseId != STEPPER_ID }

    /**
     * Доля выполнения подхода 0..1 — только для процента (рост веса решает [isSetDone]): с весом — объём
     * min(1, вес × повторы / (план. вес × план. повторы)) — 57,5 × 8 против 57,5 × 10 = 0,8, тяжелее с меньшими
     * повторами и легче с большими тоже приводятся к объёму; без планового веса — повторы / план; на время —
     * секунды / план; 0 повторов (секунд) — 0.
     */
    fun setScore(plan: PlanItem, set: GymSet): Double {
        if (plan.seconds != null) {
            val sec = set.seconds ?: 0
            if (sec <= 0) return 0.0
            return if (plan.seconds <= 0) 1.0 else (sec.toDouble() / plan.seconds).coerceAtMost(1.0)
        }
        val reps = set.reps ?: 0
        if (reps <= 0) return 0.0
        val planReps = plan.reps ?: 0
        if (planReps <= 0) return 1.0
        val pw = plan.weight ?: 0.0
        val w = set.weight
        // Вес 0 или не вписан — как без веса (по повторам), а не «0% подхода».
        val ratio = if (pw > 0 && w != null && w > 0) w * reps / (pw * planReps) else reps.toDouble() / planReps
        return ratio.coerceIn(0.0, 1.0)
    }

    /** Сумма долей упражнения: лучшие подходы, не больше запланированных (лишние выше 100% не поднимают). */
    fun exerciseScore(plan: PlanItem, sets: List<GymSet>): Double =
        sets.filter { it.exerciseId == plan.exerciseId }.map { setScore(plan, it) }
            .sortedDescending().take(plan.sets).sum()

    /**
     * Доля выполнения 0..1: Σ долей подходов ([setScore]) / запланированные подходы. Разминка, заминка и
     * степпер (в старых тренировках) не входят.
     */
    fun completion(plan: SessionPlan, sets: List<GymSet>): Double {
        val planned = plan.plannedSets
        if (planned == 0) return 0.0
        val score = plan.all.sumOf { exerciseScore(it, sets) }
        return (score / planned).coerceIn(0.0, 1.0)
    }

    /** ≥ 50% — сохраняется сама; меньше — черновик. */
    fun autoSaved(completion: Double): Boolean = completion >= 0.5 - 1e-9

    fun percent(completion: Double): Int = (completion * 100).roundToInt()

    /** Все запланированные подходы упражнения записаны (строка списка гаснет). */
    fun itemLogged(plan: PlanItem, sets: List<GymSet>): Boolean = sets.count { it.exerciseId == plan.exerciseId } >= plan.sets

    /** Прогресс упражнения в списке: «—», «1/3», а когда все подходы записаны — процент по долям («90%», «100%»). */
    fun itemProgress(plan: PlanItem, sets: List<GymSet>): String {
        val mine = sets.filter { it.exerciseId == plan.exerciseId }
        return when {
            mine.isEmpty() -> "—"
            plan.sets > 0 && exerciseScore(plan, mine) >= plan.sets - 1e-9 -> "100%"
            mine.size >= plan.sets && plan.sets > 0 -> "${percent(exerciseScore(plan, mine) / plan.sets)}%"
            else -> "${mine.size}/${plan.sets}"
        }
    }

    /** Новые максимумы веса за [today] против всех прежних тренировок [before]; впервые сделанное — не рекорд. */
    fun records(today: List<GymSet>, before: List<GymSet>, catalog: (String) -> CatalogExercise?): List<GymRecord> =
        today.map { it.exerciseId }.distinct().mapNotNull { id ->
            if (catalog(id)?.kind != ExerciseKind.WEIGHTED) return@mapNotNull null
            val max = today.filter { it.exerciseId == id }.mapNotNull { it.weight }.maxOrNull() ?: return@mapNotNull null
            val prev = before.filter { it.exerciseId == id }.mapNotNull { it.weight }.maxOrNull() ?: return@mapNotNull null
            if (max > prev + 1e-9) GymRecord(id, max, prev) else null
        }

    /** «1×12×20 · 2×12×22,5»: одинаковые подряд идущие подходы сгруппированы; на время — «2×60 с». */
    fun formatSets(sets: List<GymSet>): String {
        val groups = mutableListOf<Pair<GymSet, Int>>()
        sets.sortedBy { it.index }.forEach { s ->
            val last = groups.lastOrNull()
            if (last != null && last.first.reps == s.reps && last.first.seconds == s.seconds && last.first.weight == s.weight) {
                groups[groups.size - 1] = last.first to last.second + 1
            } else {
                groups += s to 1
            }
        }
        return groups.joinToString(" · ") { (s, n) ->
            when {
                s.seconds != null -> "$n×${s.seconds} с"
                s.weight != null && s.weight > 0 -> "$n×${s.reps ?: 0}×${formatWeight(s.weight)}"
                else -> "$n×${s.reps ?: 0}"
            }
        }
    }

    /** 22,5 / 20 / 13,5. */
    fun formatWeight(kg: Double): String {
        val r = (kg * 100).roundToInt() / 100.0
        return if (r == floor(r)) r.toLong().toString() else String.format(Locale.US, "%.2f", r).trimEnd('0').replace('.', ',')
    }

    /** Ввод веса: запятая или точка; пусто/мусор — null. */
    fun parseWeight(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 && it < 1000 }

    /** «3 × 12 × 22,5 кг», «3 × 15», «2 × 60 с». */
    fun planText(item: PlanItem): String = when {
        item.seconds != null -> "${item.sets} × ${item.seconds} с"
        item.weight != null -> "${item.sets} × ${item.reps ?: 0} × ${formatWeight(item.weight)} кг"
        else -> "${item.sets} × ${item.reps ?: 0}"
    }

    /** «1 ч 31 мин», «45 мин», «2 ч». */
    fun formatDuration(seconds: Int): String {
        val m = seconds.coerceAtLeast(0) / 60
        val h = m / 60
        val rest = m % 60
        return when {
            h == 0 -> "$rest мин"
            rest == 0 -> "$h ч"
            else -> "$h ч $rest мин"
        }
    }

    /** Промежуток между подходами длиннее этого — не отдых (ушла, болтала, делала другое). */
    const val MAX_REST_GAP_MS = 10 * 60 * 1000L

    /** Промежуток между импортированными подходами (времени в файле нет; так пишет импорт) — такие тренировки без «между подходами». */
    const val IMPORT_SET_GAP_MS = 60_000L

    /** Разминка на итоге, мин — плановая длительность (часы разминки не сохраняются). */
    fun warmupMinutes(): Int = Warmup.TOTAL_SEC / 60

    /** Заминка на итоге, мин — сумма поз её чек-листа ([Cooldown.items]). */
    fun cooldownMinutes(stretch: List<StretchItem>): Int = (Cooldown.items(stretch).sumOf { it.seconds } / 60.0).roundToInt()

    /**
     * Среднее время между подходами, с: промежутки между записями подходов (включают и сам следующий подход —
     * чистый отдых не хранится; у подхода на время его секунды вычитаются);
     * промежутки длиннее [MAX_REST_GAP_MS] не в счёт,
     * разминка — до первого подхода, сама не попадает. null — промежутков нет или тренировка импортирована
     * (все ровно по [IMPORT_SET_GAP_MS]).
     */
    fun averageRestSec(sets: List<GymSet>): Int? {
        val ordered = strengthSets(sets).sortedBy { it.atMs }
        val raw = ordered.zipWithNext()
        if (raw.isNotEmpty() && raw.all { (a, b) -> b.atMs - a.atMs == IMPORT_SET_GAP_MS }) return null
        val gaps = raw.mapNotNull { (a, b) ->
            val gap = b.atMs - a.atMs - (b.seconds ?: 0) * 1000L
            if (gap < 0 || gap > MAX_REST_GAP_MS) null else gap
        }
        return if (gaps.isEmpty()) null else (gaps.average() / 1000).toInt()
    }

    /** Объём, кг: вес × повторы по упражнениям с весом. */
    fun volumeKg(sets: List<GymSet>, catalog: (String) -> CatalogExercise?): Double =
        sets.filter { catalog(it.exerciseId)?.kind == ExerciseKind.WEIGHTED }
            .sumOf { (it.weight ?: 0.0) * (it.reps ?: 0) }

    /** «6 200 кг» — поднято за тренировку: целые кг, тысячи и «кг» через неразрывный пробел (не переносится). */
    fun formatLifted(kg: Double): String {
        val digits = Math.round(kg.coerceAtLeast(0.0)).toString()
        val grouped = digits.reversed().chunked(3).joinToString(NBSP).reversed()
        return "$grouped${NBSP}кг"
    }

    private const val NBSP = " "

    /** Подпись плитки «поднято». */
    const val LIFTED_LABEL = "поднято за тренировку"

    /** Время одного подхода «с повторами», с — для оценки длительности. */
    private const val REPS_SET_SEC = 45

    /** Оценка длительности (без степпера), минут, кратно 5. */
    fun estimateMinutes(
        items: List<PlanItem>,
        abs: List<PlanItem>,
        stretch: List<StretchItem>,
        catalog: (String) -> CatalogExercise?,
    ): Int {
        val sec = (items + abs).sumOf { p ->
            val rest = p.restSec ?: catalog(p.exerciseId)?.restSec ?: CatalogExercise.DEFAULT_REST_SEC
            p.sets * ((p.seconds ?: REPS_SET_SEC) + rest)
        } + stretch.sumOf { it.seconds }
        return (ceil(sec / 60.0 / 5.0) * 5).toInt()
    }

    /** «~1 ч 10 мин». */
    fun estimateText(minutes: Int): String = "~" + formatDuration(minutes * 60)

    /** Когда было: по номерам дней ([lastEpochDay] null — ни разу). */
    fun since(lastEpochDay: Long?, todayEpochDay: Long): String {
        if (lastEpochDay == null) return "ещё не было"
        val d = (todayEpochDay - lastEpochDay).coerceAtLeast(0)
        return when {
            d == 0L -> "сегодня"
            d == 1L -> "вчера"
            d < 7 -> "$d ${daysWord(d.toInt())} назад"
            else -> "${d / 7} нед. назад"
        }
    }

    private fun daysWord(n: Int): String {
        val m100 = n % 100
        val m10 = n % 10
        return when {
            m100 in 11..14 -> "дней"
            m10 == 1 -> "день"
            m10 in 2..4 -> "дня"
            else -> "дней"
        }
    }

    /** «8 упражнений». */
    fun exercisesWord(n: Int): String {
        val m100 = n % 100
        val m10 = n % 10
        return when {
            m100 in 11..14 -> "упражнений"
            m10 == 1 -> "упражнение"
            m10 in 2..4 -> "упражнения"
            else -> "упражнений"
        }
    }
}
