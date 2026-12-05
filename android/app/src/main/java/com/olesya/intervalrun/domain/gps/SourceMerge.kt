package com.olesya.intervalrun.domain.gps

/**
 * Слияние двух потоков точек одной тренировки (правки 6, пункты 8–9): fused (Play Services) и «сырой» GPS
 * LocationManager идут параллельно всю тренировку, но в трек в каждый момент идёт один — главный.
 *
 * Главный источник «липкий» (ревью правок 6, пункты 1–2):
 * - главным становится тот, чью точку фильтр ПРИНЯЛ первой ([onResult]); пока ничего не принято, фильтру
 *   предлагаются оба. «Жив» источник только принятыми точками: точка, которую фильтр отбросил (например, GPS
 *   31–50 м при пороге 30), источник не продлевает;
 * - точки второго источника пропускаются ([Admit.SKIP]), пока главный жив. Одинокая точка сырого GPS не глушит
 *   fused и не вставляется в его дорожку: раньше трек прыгал между двумя оценками положения, и расхождение
 *   источников (≈15 м) набегало в дистанцию;
 * - смена главного ([Admit.SWITCH]) — если главный молчит (нет принятых) дольше [silenceMs]; если он «слабый» —
 *   за последние [silenceMs] у него меньше [aliveFixes] принятых точек, а у второго точек пришло не меньше
 *   (повторное ревью, пункт 2: главный, принятый раз в 5 с, закрывал здоровый источник 1 Гц на всю пробежку;
 *   первые [silenceMs] после смены новому главному даётся фора — иначе два здоровых источника качались бы на
 *   старте); или если второй заметно точнее (на [betterByM] и больше) [switchAfter] точек подряд. Главным второй
 *   становится, когда его точку принял фильтр; фильтр при смене ставит новую опору.
 *
 * Время — монотонное ([Fix.rtMs]), а не порядок прихода.
 */
class SourceMerge(
    private val silenceMs: Long = 6_000,
    private val switchAfter: Int = 3,
    private val betterByM: Float = 10f,
    /** Точки «подряд» — не реже этого. */
    private val streakGapMs: Long = 2_500,
    /** Столько принятых точек за [silenceMs] нужно главному, чтобы считаться живым. */
    private val aliveFixes: Int = 3,
) {
    enum class Admit {
        /** Точка главного источника (или главного ещё нет). */
        PASS,

        /** Точка второго источника, претендующего стать главным: фильтру — с новой опорой. */
        SWITCH,

        /** Не отдавать фильтру. */
        SKIP,
    }

    private var active: String? = null
    private var leadSinceT = 0L
    private val lastAcceptedT = HashMap<String, Long>()
    private val lastAcceptedAcc = HashMap<String, Float>()
    /** Времена последних принятых и пришедших точек по источникам (окно [silenceMs]). */
    private val acceptedTimes = HashMap<String, ArrayDeque<Long>>()
    private val arrivedTimes = HashMap<String, ArrayDeque<Long>>()
    private var streak = 0
    private var streakLastT = 0L

    private fun Fix.source() = provider ?: PROVIDER_FUSED
    private fun Fix.time() = rtMs ?: tMs

    private fun HashMap<String, ArrayDeque<Long>>.note(source: String, t: Long) {
        val q = getOrPut(source) { ArrayDeque() }
        q.addLast(t)
        while (q.size > KEEP) q.removeFirst()
    }

    private fun HashMap<String, ArrayDeque<Long>>.inWindow(source: String, t: Long): Int =
        this[source]?.count { it > t - silenceMs && it <= t } ?: 0

    fun admit(fix: Fix): Admit {
        val p = fix.source()
        val t = fix.time()
        arrivedTimes.note(p, t)
        val a = active ?: return Admit.PASS
        if (p == a) return Admit.PASS
        val activeT = lastAcceptedT[a] ?: return Admit.PASS
        if (t - activeT > silenceMs) return Admit.SWITCH
        if (t <= activeT) return Admit.SKIP
        val weakLead = t - leadSinceT >= silenceMs && acceptedTimes.inWindow(a, t) < aliveFixes
        if (weakLead && arrivedTimes.inWindow(p, t) >= aliveFixes) return Admit.SWITCH
        val activeAcc = lastAcceptedAcc[a] ?: return Admit.SKIP
        if (fix.accuracyM + betterByM <= activeAcc) {
            streak = if (streak > 0 && t - streakLastT in 1..streakGapMs) streak + 1 else 1
            streakLastT = t
            if (streak >= switchAfter) return Admit.SWITCH
        } else {
            streak = 0
        }
        return Admit.SKIP
    }

    /** Что фильтр сделал с точкой, отданной ему после [admit]. */
    fun onResult(fix: Fix, accepted: Boolean) {
        if (!accepted) return
        val p = fix.source()
        val t = fix.time()
        lastAcceptedT[p] = maxOf(lastAcceptedT[p] ?: t, t)
        lastAcceptedAcc[p] = fix.accuracyM
        acceptedTimes.note(p, t)
        if (p != active) {
            active = p
            leadSinceT = t
            streak = 0
        }
    }

    companion object {
        const val PROVIDER_FUSED = "fused"
        const val PROVIDER_GPS = "gps"
        private const val KEEP = 16
    }
}

/**
 * Какая геолокация разрешена. «Только примерная» (Android 12+: «Точное местоположение» выключено) даёт точки
 * с точностью в сотни метров — дистанцию по ним не посчитать, поэтому старт блокируется подсказкой.
 */
enum class LocationAccess {
    FINE, COARSE_ONLY, NONE;

    companion object {
        fun of(fine: Boolean, coarse: Boolean): LocationAccess = when {
            fine -> FINE
            coarse -> COARSE_ONLY
            else -> NONE
        }
    }
}
