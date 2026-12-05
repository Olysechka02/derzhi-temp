package com.olesya.intervalrun.domain.gps

import kotlinx.serialization.Serializable

/**
 * «Диагностика GPS» одной тренировки (правки 5, пункт 13): сколько точек пришло, сколько принято и почему
 * отброшены остальные, откуда они, средняя заявленная точность, через сколько секунд от старта принята первая
 * точка и самый длинный провал между принятыми (включая хвост до «Стоп»). Секунды — время тренировки без пауз.
 * Живёт в снимке тренировки (переживает смерть процесса), после финиша — в файле при тренировке.
 *
 * Правки 6 (8–9): принятые по источникам, грубые (> 50 м) точки fused, пропущенные точки fused (сырой GPS был
 * жив — см. [SourceMerge]), времена переподписок, была ли точная геолокация и снята ли оптимизация батареи.
 */
@Serializable
data class GpsDiagnostics(
    val received: Int = 0,
    val accepted: Int = 0,
    val rejectedAccuracy: Int = 0,
    val rejectedOrder: Int = 0,
    val rejectedJump: Int = 0,
    val reanchors: Int = 0,
    val accuracySumM: Double = 0.0,
    val firstAcceptedSec: Int? = null,
    val lastAcceptedSec: Int? = null,
    val longestGapSec: Int = 0,
    /** Сколько точек пришло от каждого источника (включая пропущенные). */
    val providers: Map<String, Int> = emptyMap(),
    /** Старые записи (до правок 6): когда включился запасной GPS. Теперь сырой GPS слушается всю тренировку. */
    val fallbackStartedSec: Int? = null,
    /** Сколько раз переподписывались на геолокацию из-за отсутствия принятых точек. */
    val resubscribes: Int = 0,
    /** Сколько точек принято от каждого источника. */
    val acceptedBy: Map<String, Int> = emptyMap(),
    /** Точки fused с заявленной точностью хуже 50 м (сетевые, не спутниковые). */
    val coarseFused: Int = 0,
    /** Точки второго источника, не отданные фильтру: главный в этот момент был жив. */
    val skipped: Int = 0,
    /** Сколько раз менялся главный источник (fused ⇄ сырой GPS). */
    val sourceSwitches: Int = 0,
    /** Когда (сек тренировки) были переподписки. */
    val resubscribeSecs: List<Int> = emptyList(),
    /** Разрешена ли была точная геолокация; null — старая запись. */
    val fineLocation: Boolean? = null,
    /** Снята ли была оптимизация батареи для приложения; null — старая запись. */
    val batteryExempt: Boolean? = null,
    /** Сколько раз сигнал пропадал дольше 30 с (и об этом было сказано). */
    val lostCount: Int = 0,
) {
    val meanAccuracyM: Double? get() = if (received > 0) accuracySumM / received else null

    /** Точка пришла в [sec] секунд тренировки; [reject] — причина отказа или null (принята); [reanchored] — новая опора. */
    fun record(fix: Fix, sec: Int, reject: Reject?, reanchored: Boolean): GpsDiagnostics {
        val p = fix.provider ?: SourceMerge.PROVIDER_FUSED
        var d = arrived(fix).copy(reanchors = reanchors + if (reanchored) 1 else 0)
        d = when (reject) {
            Reject.ACCURACY -> d.copy(rejectedAccuracy = rejectedAccuracy + 1)
            Reject.ORDER -> d.copy(rejectedOrder = rejectedOrder + 1)
            Reject.JUMP -> d.copy(rejectedJump = rejectedJump + 1)
            null -> {
                val gap = lastAcceptedSec?.let { sec - it } ?: 0
                d.copy(
                    accepted = accepted + 1,
                    acceptedBy = acceptedBy + (p to (acceptedBy[p] ?: 0) + 1),
                    firstAcceptedSec = firstAcceptedSec ?: sec,
                    lastAcceptedSec = sec,
                    longestGapSec = maxOf(longestGapSec, gap),
                )
            }
        }
        return d
    }

    /** Точка пришла, но фильтру не отдана ([SourceMerge]). */
    fun skipped(fix: Fix): GpsDiagnostics = arrived(fix).copy(skipped = skipped + 1)

    fun resubscribed(sec: Int): GpsDiagnostics =
        copy(resubscribes = resubscribes + 1, resubscribeSecs = (resubscribeSecs + sec).takeLast(KEEP_TIMES))

    fun environment(fineLocation: Boolean, batteryExempt: Boolean): GpsDiagnostics =
        copy(fineLocation = fineLocation, batteryExempt = batteryExempt)

    private fun arrived(fix: Fix): GpsDiagnostics {
        val p = fix.provider ?: SourceMerge.PROVIDER_FUSED
        val coarse = p == SourceMerge.PROVIDER_FUSED && fix.accuracyM > COARSE_M
        return copy(
            received = received + 1,
            accuracySumM = accuracySumM + fix.accuracyM,
            providers = providers + (p to (providers[p] ?: 0) + 1),
            coarseFused = coarseFused + if (coarse) 1 else 0,
        )
    }

    /** Финиш в [sec]: хвост без принятых точек тоже провал. */
    fun closedAt(sec: Int): GpsDiagnostics {
        val tail = sec - (lastAcceptedSec ?: return this)
        return copy(longestGapSec = maxOf(longestGapSec, tail))
    }

    companion object {
        const val COARSE_M = 50f
        private const val KEEP_TIMES = 40
    }
}
