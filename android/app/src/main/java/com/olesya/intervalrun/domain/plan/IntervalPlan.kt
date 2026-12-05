package com.olesya.intervalrun.domain.plan

import com.olesya.intervalrun.domain.model.Amount
import com.olesya.intervalrun.domain.model.BlockKind
import com.olesya.intervalrun.domain.model.ExerciseSet
import com.olesya.intervalrun.domain.model.PlanItem
import com.olesya.intervalrun.domain.model.WorkoutPlan
import com.olesya.intervalrun.domain.model.WorkoutType
import com.olesya.intervalrun.domain.model.segments
import com.olesya.intervalrun.domain.result.DoneWorkout
import com.olesya.intervalrun.domain.run.SegmentResult
import kotlin.math.roundToInt

/**
 * План интервалов (правки 5, 11.11.2026) — вместо лесенки правок 4. Занятия 1–9 — недели 6–8 её старого
 * приложения (по скринам), дальше — продолжение: фаза «Длиннее 80 %» (недели 9–11), фаза «Темп» (недели 12–15,
 * затем по кругу, темповые отрезки +1 мин за круг до потолка). Каждое занятие: 5 мин ходьбы → блоки → 5 мин ходьбы.
 * Внутри блоков: Бег ([BlockKind.EASY]), Ускорение 80 % ([BlockKind.FAST]), Ускорение 100 % ([BlockKind.SPRINT]).
 * Занятие n — «Неделя (n−1)/3+1 · День (n−1)%3+1» (счёт с первой недели; у неё в старом приложении план начинался с «Недели 6»,
 * внутри фазы считаются прежние номера — [phaseWeek]).
 */
object IntervalPlan {
    const val WALK_SEC = 300
    const val CONTROL_METERS = 5000
    private const val KNEE_BAD = 5
    /**
     * «Не сдулась» проверяется только у занятий с ускорениями 80 % от 2 мин (длинные 80 %, темп): у коротких
     * (30 с–1:30 — №1–9, №7/№9 в продолжении) GPS-шум больше реальной разницы.
     */
    const val FADE_MIN_FAST_SEC = 120
    private const val FADE_LIMIT_PCT = 10.0
    /** Основная часть (без ходьбы) — не длиннее 44 мин: колено болит после ~5 км. */
    private const val MAIN_CAP_MIN = 44
    /** Потолок темпа за занятие: 2×15 (или 3×10) мин. */
    private const val TEMPO_CAP_MIN = 30

    const val NOTE = "80% — быстро, но с запасом; 100% — в полную силу. В начале и в конце — по 5 минут ходьбы."
    const val CONTROL_NOTE = "Контрольная: 5 км в темпе 80% — ровно, без рывка на старте. Сравню с прошлой контрольной."

    /** «r2.5 p0.5 m1» → блоки: r — бег, p — 80 %, m — 100 %; число — минуты. */
    private fun blocks(spec: String): List<PlanItem.Block> = spec.trim().split(Regex("\\s+")).map { t ->
        val kind = when (t[0]) {
            'r' -> BlockKind.EASY
            'p' -> BlockKind.FAST
            'm' -> BlockKind.SPRINT
            else -> error("неизвестный отрезок $t")
        }
        PlanItem.Block(kind, Amount.Seconds((t.substring(1).toDouble() * 60).roundToInt()))
    }

    private fun rep(times: Int, spec: String) = PlanItem.Repeat(times, blocks(spec))

    /** Занятия 1–9 = её старые «Неделя 6 День 1» … «Неделя 8 День 3» (теперь недели 1–3). */
    private val BASE: List<List<PlanItem.Repeat>> = listOf(
        listOf(rep(3, "r2.5 p0.5 r3 m0.5 r3 p0.5 r3 m0.5")),
        listOf(
            rep(1, "r2 p1 r2 m1 r2.5 p0.5"),
            rep(2, "r2.5 m0.5 r2.5 p1 r2.5 m1 r2.5 p0.5"),
            rep(1, "r2.5 m0.5 r2.5 p0.5"),
        ),
        // Два последних блока на скрине подписаны «2 раза», но сумма в шапке сходится только по одному разу.
        listOf(
            rep(1, "r2 p1 r2 m1"),
            rep(2, "r2 p0.5 r2 m0.5"),
            rep(1, "r2.5 p1 r2.5 m1 r2 p0.5 r2 m0.5"),
            rep(1, "r2.5 p0.5 r2.5 m0.5"),
            rep(1, "r2.5 p0.5 r2.5 m0.5"),
        ),
        listOf(
            rep(2, "r2 p1 r2.5 m0.5"),
            rep(1, "r2 p1 r2 m0.5"),
            rep(2, "r1.5 p1 r2.5 m0.5"),
            rep(1, "r2 p0.5 r2.5 m0.5 r2.5 p0.5 r2.5 m0.5"),
        ),
        listOf(
            rep(2, "r1.5 p1 r2.5 m0.5"),
            rep(1, "r2 p0.5"),
            rep(2, "r2.5 m0.5 r1.5 p1"),
            rep(1, "r2 m0.5 r1.5 p1 r2 m0.5 r2 p0.5"),
            rep(1, "r2 m0.5 r2.5 p0.5"),
        ),
        listOf(
            rep(1, "r1.5 p1"),
            rep(2, "r1.5 m1 r2.5 p0.5 r2.5 m0.5 r1 p1"),
            rep(1, "r1.5 m1 r2.5 p0.5 r2.5 m0.5 r1.5 p1"),
            rep(1, "r1.5 m1 r2.5 p0.5"),
        ),
        listOf(rep(8, "r1.5 p1 r1.5 m1")),
        listOf(rep(4, "r1.25 p1.25 r1.25 m1.25 r1.5 p1.25 r1.5 m1.25")),
        listOf(rep(4, "r1.25 p1.5 r1.25 m1.5 r1.25 p1.25 r1.25 m1.25")),
    )

    /** Фаза «Длиннее 80 %», недели 9–11: День 1 (упор на 80 %) и День 2 (смесь); День 3 — занятие 9. */
    private val P2_D1 = listOf(rep(7, "r1.5 p2 r1.25 m1"), rep(6, "r1.5 p2.5 r1.25 m1"), rep(6, "r1.5 p3 r1.25 m1"))
    private val P2_D2 = listOf(rep(7, "r1.25 p1.5 r1.25 m1.5"), rep(7, "r1.25 p2 r1.25 m1.5"), rep(6, "r1.25 p2.5 r1.25 m1.5"))

    /** Неделя для подписей: с первой. */
    fun weekOf(n: Int): Int = 1 + (n.coerceAtLeast(1) - 1) / 3

    /** Номер недели в старой нумерации (6 + …): по нему заданы фазы 9–11 и «Темп» 12–15. */
    private fun phaseWeek(n: Int): Int = 5 + weekOf(n)
    fun dayOf(n: Int): Int = (n.coerceAtLeast(1) - 1) % 3 + 1

    fun weekDayLabel(n: Int): String = "Неделя ${weekOf(n)} · День ${dayOf(n)}"

    /** Круг фазы «Темп» (0 — недели 12–15) и неделя внутри круга (12..15); null — до фазы «Темп». */
    private fun tempoCycle(n: Int): Pair<Int, Int>? {
        val w = phaseWeek(n)
        if (w < 12) return null
        return (w - 12) / 4 to 12 + (w - 12) % 4
    }

    fun phaseName(n: Int): String {
        if (n <= 9) return "Основа"
        val t = tempoCycle(n) ?: return "Длиннее 80 %"
        return if (t.first == 0) "Темп" else "Темп · круг ${t.first + 1}"
    }

    fun isControl(plan: WorkoutPlan?): Boolean {
        val n = plan?.intervalSession ?: return false
        return dayOf(n) == 1 && tempoCycle(n)?.second == 15
    }

    fun session(n0: Int): WorkoutPlan {
        val n = n0.coerceAtLeast(1)
        val control = dayOf(n) == 1 && tempoCycle(n)?.second == 15
        return WorkoutPlan(
            type = WorkoutType.INTERVAL,
            items = listOf(PlanItem.Block(BlockKind.WALK, Amount.Seconds(WALK_SEC))) + mainPart(n) +
                PlanItem.Block(BlockKind.WALK, Amount.Seconds(WALK_SEC)),
            exercises = ExerciseSet.STRENGTH,
            note = if (control) CONTROL_NOTE else NOTE,
            intervalSession = n,
        )
    }

    private fun mainPart(n: Int): List<PlanItem> {
        if (n <= 9) return BASE[n - 1]
        val day = dayOf(n)
        if (day == 3) return BASE[8]
        val t = tempoCycle(n)
        if (t == null) {
            val i = phaseWeek(n) - 9
            return listOf(if (day == 1) P2_D1[i] else P2_D2[i])
        }
        val (cycle, week) = t
        return when {
            day == 2 && week == 15 -> BASE[6]
            day == 2 -> listOf(P2_D2[2])
            week == 15 -> listOf(PlanItem.Repeat(1, listOf(PlanItem.Block(BlockKind.FAST, Amount.Meters(CONTROL_METERS)))))
            else -> tempo(week, cycle)
        }
    }

    /**
     * Темп: «r4 · N×[pT rR] · 4×[r1 m0.5]». Каждый круг T +1 мин, пока темпа ≤ 30 мин за занятие (2×15, 3×10)
     * и основная часть ≤ 44 мин; не влезает — разминочный бег 4 → 2 мин. На потолке круг повторяется без роста.
     */
    private fun tempo(week: Int, cycle: Int): List<PlanItem> {
        val (reps, base, rest) = when (week) {
            12 -> Triple(3, 6, 2)
            13 -> Triple(3, 8, 2)
            else -> Triple(2, 12, 3)
        }
        val finish = 6 // 4×[r1 m0.5]
        var p = base + cycle
        while (reps * p > TEMPO_CAP_MIN) p--
        var lead = 4
        if (lead + reps * (p + rest) + finish > MAIN_CAP_MIN) lead = 2
        while (lead + reps * (p + rest) + finish > MAIN_CAP_MIN) p--
        return listOf(rep(1, "r$lead"), rep(reps, "p$p r$rest"), rep(4, "r1 m0.5"))
    }

    // --- Как в её старом приложении: «3 раза: 2:30 бег · 0:30 80% · …» ---

    private fun timesWord(n: Int): String {
        val m100 = n % 100
        val m10 = n % 10
        return if (m100 !in 11..14 && m10 in 2..4) "раза" else "раз"
    }

    private fun amountText(a: Amount): String = when (a) {
        is Amount.Seconds -> "%d:%02d".format(a.s / 60, a.s % 60)
        is Amount.Meters -> if (a.m % 1000 == 0) "${a.m / 1000} км" else "${a.m} м"
    }

    fun kindWord(kind: BlockKind): String = when (kind) {
        BlockKind.EASY -> "бег"
        BlockKind.FAST -> "80%"
        BlockKind.SPRINT -> "100%"
        BlockKind.WALK -> "ходьба"
        BlockKind.WARMUP -> "разминка"
        BlockKind.COOLDOWN -> "заминка"
    }

    private fun blockText(b: PlanItem.Block) = "${amountText(b.amount)} ${kindWord(b.kind)}"

    fun blockLines(plan: WorkoutPlan): List<String> = plan.items.map { item ->
        when (item) {
            is PlanItem.Block -> blockText(item)
            is PlanItem.Repeat -> "${item.times} ${timesWord(item.times)}: " + item.items.joinToString(" · ", transform = ::blockText)
        }
    }

    // --- Решение после занятия ---

    enum class RepeatReason { NOT_COUNTED, KNEE, FADE }

    sealed interface Verdict {
        /** Номер следующего занятия. */
        val next: Int

        data class Advance(override val next: Int) : Verdict
        data class Repeat(val session: Int, val reason: RepeatReason, val fadePercent: Int? = null) : Verdict {
            override val next: Int get() = session
        }
        data class StepBack(override val next: Int) : Verdict
    }

    /**
     * Насколько последняя треть ускорений 80 % медленнее первой (в %, по суммарному темпу); null — меньше двух
     * ускорений с дистанцией (контрольная — один отрезок). Треть — не меньше одного отрезка.
     */
    fun fadePercent(results: List<SegmentResult>): Double? {
        val fast = results.filter { it.segment.kind == BlockKind.FAST && it.meters > 0 }.sortedBy { it.segment.index }
        if (fast.size < 2) return null
        val k = maxOf(1, fast.size / 3)
        fun pace(rs: List<SegmentResult>) = rs.sumOf { it.seconds } / rs.sumOf { it.meters }
        return (pace(fast.takeLast(k)) / pace(fast.take(k)) - 1) * 100
    }

    /**
     * Что дальше после занятия [target] (его колено — то, что отмечено на итоге; [history] — вся история, [target]
     * в ней или нет). Колено — максимум от этого занятия до следующего интервального (как ProgressionEngine.kneeFor).
     * Колено ≥ 5 → повтор; ≥ 5 два раза подряд → шаг назад (не ниже 1), после шага счёт заново.
     * Не засчитана (< 80 %) → повтор. Есть ускорения 80 % от 2 мин и «сдулась» (> 10 %) → повтор. Иначе — следующее.
     * null — [target] не из плана.
     */
    fun decide(target: DoneWorkout, history: List<DoneWorkout>): Verdict? {
        val n = target.plan?.intervalSession ?: return null
        val all = (history.filter { it.id != target.id } + target).sortedBy { it.startedAtMs }
        val sessions = all.filter { it.type == WorkoutType.INTERVAL && it.plan?.intervalSession != null }
        fun kneeAfter(w: DoneWorkout): Int {
            val until = sessions.firstOrNull { it.startedAtMs > w.startedAtMs }?.startedAtMs ?: Long.MAX_VALUE
            val others = all.filter { it.id != w.id && it.startedAtMs > w.startedAtMs && it.startedAtMs < until }
            return maxOf(w.knee ?: 0, others.maxOfOrNull { it.knee ?: 0 } ?: 0)
        }
        if (kneeAfter(target) >= KNEE_BAD) {
            val upTo = sessions.takeWhile { it.id != target.id } + target
            val streak = upTo.asReversed().takeWhile { kneeAfter(it) >= KNEE_BAD }.size
            return if (streak % 2 == 0) Verdict.StepBack(maxOf(1, n - 1)) else Verdict.Repeat(n, RepeatReason.KNEE)
        }
        if (!target.counted) return Verdict.Repeat(n, RepeatReason.NOT_COUNTED)
        val longFast = target.plan?.segments()?.any { s ->
            s.kind == BlockKind.FAST && (s.amount as? Amount.Seconds)?.s?.let { it >= FADE_MIN_FAST_SEC } == true
        } == true
        if (longFast) {
            val fade = fadePercent(target.results)
            if (fade != null && fade > FADE_LIMIT_PCT + 1e-6) return Verdict.Repeat(n, RepeatReason.FADE, fade.roundToInt())
        }
        return Verdict.Advance(n + 1)
    }

    fun verdictText(v: Verdict): String = when (v) {
        is Verdict.Advance -> "Дальше: ${weekDayLabel(v.next)}"
        is Verdict.StepBack -> "Шаг назад: колено 5 и больше два раза подряд → ${weekDayLabel(v.next)}"
        is Verdict.Repeat -> when (v.reason) {
            RepeatReason.NOT_COUNTED -> "Повторим: пройдено меньше 80 %"
            RepeatReason.KNEE -> "Повторим: колено 5 и больше — без усложнения"
            RepeatReason.FADE -> "Повторим: к концу ускорения просели на ${v.fadePercent} %"
        }
    }

    /** «Основа пройдена!» (бывшая «Неделя 8 пройдена!») — один раз: занятие 9 засчитано с переходом дальше. */
    fun baseDone(target: DoneWorkout, history: List<DoneWorkout>): Boolean {
        if (target.plan?.intervalSession != 9) return false
        if (decide(target, history) !is Verdict.Advance) return false
        return history.none {
            it.id != target.id && it.startedAtMs < target.startedAtMs && (it.plan?.intervalSession ?: 0) >= 10
        }
    }

    /** Темп контрольной (сек/км) и разница с прошлой засчитанной контрольной (отрицательная — быстрее). */
    data class ControlResult(val paceSecPerKm: Int, val deltaSec: Int?)

    private fun fastPace(w: DoneWorkout): Int? {
        val fast = w.results.filter { it.segment.kind == BlockKind.FAST && it.meters > 0 }
        if (fast.isEmpty()) return null
        return (fast.sumOf { it.seconds } * 1000.0 / fast.sumOf { it.meters }).roundToInt()
    }

    fun control(target: DoneWorkout, history: List<DoneWorkout>): ControlResult? {
        if (!isControl(target.plan)) return null
        val pace = fastPace(target) ?: return null
        val prev = history
            .filter { it.id != target.id && it.startedAtMs < target.startedAtMs && it.counted && isControl(it.plan) }
            .maxByOrNull { it.startedAtMs }
            ?.let(::fastPace)
        return ControlResult(pace, prev?.let { pace - it })
    }
}
