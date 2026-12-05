package com.olesya.intervalrun.domain.gps

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Точка GPS. [tMs] — «настенное» время (Location.time, пишется в трек); [rtMs] — монотонное время
 * (Location.elapsedRealtimeNanos / 1e6): по нему фильтр сравнивает точки. У точек разных источников
 * (GPS / сеть / fused) настенные часы могут расходиться на секунды и минуты, монотонные — нет.
 * [provider] — откуда точка («fused», «gps»), только для диагностики.
 */
data class Fix(
    val tMs: Long,
    val lat: Double,
    val lon: Double,
    val accuracyM: Float,
    val rtMs: Long? = null,
    val provider: String? = null,
)

/** [deltaM] is the distance increment between consecutive smoothed positions. */
data class Accepted(val fix: Fix, val deltaM: Double)

/** Почему точка не принята. */
enum class Reject { ACCURACY, ORDER, JUMP }

/** Счётчики фильтра с последнего [GpsFilter.reset] (для «Диагностики GPS»). */
data class FilterStats(
    val received: Int = 0,
    val accepted: Int = 0,
    val rejectedAccuracy: Int = 0,
    val rejectedOrder: Int = 0,
    val rejectedJump: Int = 0,
    val reanchors: Int = 0,
)

/**
 * Фильтр точек (описание.md «GPS»): точность, скачки быстрее 25 км/ч, лёгкое сглаживание по 3 точкам.
 *
 * Правки 5 (13/13b — «не трекает при Mi Fitness», «ловит со второго-третьего километра»):
 * - время — монотонное ([Fix.rtMs]), если оно есть: точка с «будущим» настенным временем больше не
 *   блокирует все следующие (раньше `dt <= 0` отбрасывал всё до конца тренировки);
 * - без монотонного времени 5 точек подряд «из прошлого» — новая опора на свежую точку;
 * - точность: порог идёт за сглаженной точностью принятых точек (+10 м), но не ниже 30 м — одна хорошая точка
 *   не сужает его резко (ревью: после 12 м порог 25 м, и просадка до 27–34 м выбрасывала всё);
 *   ничего не принято — порог растёт на 10 м: на старте с 30-й секунды, посреди бега уже с 8-й, дальше каждые 8 с
 *   (до 50 м) — раньше, чем сработает разрыв > 30 с;
 * - разрыв > 30 с: если по прямой правдоподобно для бега (≤ 4,5 м/с) и закрывающая точка точнее 30 м, метры по
 *   прямой засчитываются, иначе — новая опора без метров;
 * - плохой первый фикс: 3 точки подряд «слишком далеко» от опоры, но согласованные между собой — новая опора
 *   на них, а не отказ навсегда.
 */
class GpsFilter(
    /** Нижняя граница порога точности (и порог на старте). */
    private val gateFloorM: Float = 30f,
    private val maxLooseAccuracyM: Float = 50f,
    private val maxSpeedKmh: Double = 25.0,
    private val maxGapMs: Long = 30_000,
    /** Разрыв засчитывается по прямой, если скорость по ней не больше этой (м/с)… */
    private val maxGapSpeedMps: Double = 4.5,
    /** …и закрывающая точка не хуже этой точности (иначе «телепорт» плохой точки дал бы метры). */
    private val maxGapCreditAccuracyM: Float = 30f,
) {
    private val buffer = ArrayDeque<Fix>()
    private var lastRaw: Fix? = null
    private var smoothed: Pair<Double, Double>? = null
    private var gate = gateFloorM
    /** Сглаженная точность принятых точек (null — ещё не было). */
    private var accSmoothed: Float? = null
    private var firstSeenT: Long? = null
    private var lastAcceptedT: Long? = null
    private var orderStreak = 0
    private var jumpCandidate: Fix? = null
    private var jumpStreak = 0

    var stats = FilterStats()
        private set

    /** Причина последнего отказа (null — последняя точка принята или точек ещё не было). */
    var lastReject: Reject? = null
        private set

    /** Сглаженная скорость по принятым точкам, м/с (null — ещё не было трёх точек подряд). */
    private var speedMps: Double? = null

    /**
     * [sourceSwitch] — точка другого источника, сменяющего главный ([SourceMerge.Admit.SWITCH]): если она принята,
     * ставится новая опора, а сдвиг между источниками (десяток метров) в дистанцию не идёт — засчитывается только
     * путь за время между точками по недавней скорости (стояла — ноль), и не больше расстояния по прямой.
     */
    fun offer(fix: Fix, sourceSwitch: Boolean = false): Accepted? {
        stats = stats.copy(received = stats.received + 1)
        val t = fix.time()
        val first = firstSeenT ?: t.also { firstSeenT = it }
        val waited = t - (lastAcceptedT ?: first)
        val eff = min(maxLooseAccuracyM, gate + loosening(waited, started = lastAcceptedT != null))
        if (fix.accuracyM > eff) return reject(Reject.ACCURACY)
        val prev = lastRaw
        if (prev == null) return accept(fix, base = true, eff)
        val dtMs = t - prev.time()
        if (dtMs > maxGapMs) {
            // Провал: по прямой правдоподобно — метры засчитываются (иначе вся просадка терялась бы).
            val straight = haversineM(prev.lat, prev.lon, fix.lat, fix.lon)
            val plausible = straight / (dtMs / 1000.0) <= maxGapSpeedMps && fix.accuracyM <= maxGapCreditAccuracyM
            val credit = if (plausible) straight else 0.0
            buffer.clear()
            return accept(fix, base = true, eff, credit)
        }
        if (dtMs <= 0) {
            orderStreak++
            // Без монотонного времени опора могла прийти «из будущего» (часы источника впереди) — не ждём её вечно.
            if (fix.rtMs == null && orderStreak >= ORDER_REANCHOR) return reanchor(fix, eff)
            return reject(Reject.ORDER)
        }
        if (sourceSwitch) {
            // Метры за промежуток между точками двух источников (повторное ревью, пункт 1): по прямой, но без сдвига
            // между источниками (до [SWITCH_OFFSET_M]) — либо по недавней скорости, если она даёт больше; не больше
            // расстояния по прямой и не быстрее [maxGapSpeedMps]. Только «по скорости» терялось 20–90 м на смену:
            // скорость неизвестна первые точки после старта и паузы и отстаёт в начале ускорения.
            val straight = haversineM(prev.lat, prev.lon, fix.lat, fix.lon)
            val dt = dtMs / 1000.0
            val byPace = (speedMps ?: 0.0) * dt
            val credit = min(min(straight, max(byPace, straight - SWITCH_OFFSET_M)), maxGapSpeedMps * dt).coerceAtLeast(0.0)
            buffer.clear()
            return accept(fix, base = true, eff, credit = credit)
        }
        val speedKmh = haversineM(prev.lat, prev.lon, fix.lat, fix.lon) / (dtMs / 1000.0) * 3.6
        if (speedKmh > maxSpeedKmh) {
            val cand = jumpCandidate
            jumpStreak = if (cand != null && consistent(cand, fix)) jumpStreak + 1 else 1
            jumpCandidate = fix
            if (jumpStreak >= JUMP_REANCHOR) return reanchor(fix, eff)
            return reject(Reject.JUMP, keepJump = true)
        }
        return accept(fix, base = false, eff)
    }

    fun reset() {
        buffer.clear()
        lastRaw = null
        smoothed = null
        gate = gateFloorM
        accSmoothed = null
        speedMps = null
        firstSeenT = null
        lastAcceptedT = null
        orderStreak = 0
        jumpCandidate = null
        jumpStreak = 0
        lastReject = null
    }

    private fun Fix.time() = rtMs ?: tMs

    /**
     * Ничего не принято [waitedMs]: +10 м с 30-й секунды на старте ([started] = false) или с 8-й посреди бега,
     * и ещё +10 м каждые 8 с.
     */
    private fun loosening(waitedMs: Long, started: Boolean): Float {
        val after = if (started) LOOSEN_AFTER_MID_MS else LOOSEN_AFTER_START_MS
        return if (waitedMs < after) 0f else LOOSEN_STEP_M * (1 + (waitedMs - after) / LOOSEN_EVERY_MS)
    }

    private fun consistent(a: Fix, b: Fix): Boolean {
        val dt = b.time() - a.time()
        if (dt <= 0 || dt > maxGapMs) return false
        return haversineM(a.lat, a.lon, b.lat, b.lon) / (dt / 1000.0) * 3.6 <= maxSpeedKmh
    }

    private fun reject(reason: Reject, keepJump: Boolean = false): Accepted? {
        if (!keepJump) {
            jumpCandidate = null
            jumpStreak = 0
        }
        if (reason != Reject.ORDER) orderStreak = 0
        stats = when (reason) {
            Reject.ACCURACY -> stats.copy(rejectedAccuracy = stats.rejectedAccuracy + 1)
            Reject.ORDER -> stats.copy(rejectedOrder = stats.rejectedOrder + 1)
            Reject.JUMP -> stats.copy(rejectedJump = stats.rejectedJump + 1)
        }
        lastReject = reason
        return null
    }

    private fun reanchor(fix: Fix, eff: Float): Accepted {
        buffer.clear()
        smoothed = null
        stats = stats.copy(reanchors = stats.reanchors + 1)
        return accept(fix, base = true, eff)
    }

    /** [credit] — метры новой опоры (провал, засчитанный по прямой). */
    private fun accept(fix: Fix, base: Boolean, eff: Float, credit: Double = 0.0): Accepted {
        // Скорость — только по «установившимся» шагам (окно сглаживания уже полное): первые шаги после опоры занижены.
        val steady = !base && buffer.size == 3
        val stepMs = lastRaw?.let { fix.time() - it.time() } ?: 0L
        buffer.addLast(fix)
        while (buffer.size > 3) buffer.removeFirst()
        val now = Pair(buffer.map { it.lat }.average(), buffer.map { it.lon }.average())
        val before = smoothed
        val delta = if (base || before == null) credit
        else haversineM(before.first, before.second, now.first, now.second)
        if (steady && stepMs > 0) {
            val v = delta / (stepMs / 1000.0)
            speedMps = speedMps?.let { it + SPEED_ALPHA * (v - it) } ?: v
        }
        smoothed = now
        lastRaw = fix
        lastAcceptedT = fix.time()
        val acc = accSmoothed?.let { it + ACC_ALPHA * (fix.accuracyM - it) } ?: fix.accuracyM
        accSmoothed = acc
        gate = max(gateFloorM, min(maxLooseAccuracyM, acc + GATE_MARGIN_M))
        orderStreak = 0
        jumpCandidate = null
        jumpStreak = 0
        lastReject = null
        stats = stats.copy(accepted = stats.accepted + 1)
        return Accepted(fix, delta)
    }

    companion object {
        private const val LOOSEN_AFTER_START_MS = 30_000L
        private const val LOOSEN_AFTER_MID_MS = 8_000L
        private const val LOOSEN_EVERY_MS = 8_000L
        /** Вес новой точки в сглаженной точности. */
        private const val ACC_ALPHA = 0.2f
        private const val SPEED_ALPHA = 0.3

        /** Насколько могут расходиться оценки положения двух источников: эти метры при смене источника не путь. */
        private const val SWITCH_OFFSET_M = 15.0
        private const val LOOSEN_STEP_M = 10f
        private const val GATE_MARGIN_M = 10f
        private const val ORDER_REANCHOR = 5
        private const val JUMP_REANCHOR = 3
    }
}

fun haversineM(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Double {
    val r = 6_371_000.0
    val p1 = Math.toRadians(aLat)
    val p2 = Math.toRadians(bLat)
    val dp = p2 - p1
    val dl = Math.toRadians(bLon - aLon)
    val h = sin(dp / 2) * sin(dp / 2) + cos(p1) * cos(p2) * sin(dl / 2) * sin(dl / 2)
    return 2 * r * asin(sqrt(h))
}
