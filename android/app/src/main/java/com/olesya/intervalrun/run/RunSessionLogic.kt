package com.olesya.intervalrun.run

import com.olesya.intervalrun.domain.gps.Fix
import com.olesya.intervalrun.domain.gps.SourceMerge
import com.olesya.intervalrun.domain.model.BlockKind
import com.olesya.intervalrun.domain.model.Segment
import com.olesya.intervalrun.domain.run.RunEvent
import com.olesya.intervalrun.domain.voice.Phrases
import java.util.Locale
import kotlin.random.Random

/** Что сделать сервису при смене состояния системной геолокации. */
enum class LocationAction { NONE, RESUBSCRIBE, ANNOUNCE_GPS_OFF }

/** Событие сигнала: что посчитать в диагностику и что сказать. */
enum class GpsSignal {
    NONE,

    /** Сигнал пропал: посчитать и сказать «потерян». */
    LOST,

    /** Сигнал пропал: посчитать, но молчать (геолокация выключена или «потерян» звучало недавно). */
    LOST_SILENT,

    /** Потеря уже посчитана, а сказать о ней стало можно только сейчас. */
    LOST_VOICE_ONLY,

    /** Сигнал вернулся и держится: сказать «вернулся». */
    BACK,
}

/**
 * Чистые решения сервиса записи (без android.*): когда сказать «Ищу спутники» и «Геолокация выключена»,
 * когда переподписаться на GPS, когда сбрасывать трек/снимок в базу и когда обновлять уведомление.
 *
 * Правки 6 (8–9): fused и сырой GPS слушаются оба всю тренировку ([admit] — какой поток сейчас главный);
 * переподписка — редкая, с нарастающей паузой (раньше — каждую минуту: 30 за пробежку, каждая рвала сессию
 * fused); «сигнал потерян / вернулся» — [gpsSignal].
 */
class RunSessionLogic(private val startMs: Long, announceSearchingGps: Boolean) {
    private var searchingPending = announceSearchingGps
    private var searchingSinceMs = startMs
    private var locationEnabled = true
    private var lastFixMs: Long? = null
    private var lastSubscribeMs = startMs
    private var lastFlushMs = startMs
    private var lastNotifyMs: Long? = null
    private var lastNotifyText: String? = null
    private var resumedMs = startMs
    private val merge = SourceMerge()
    /** Сколько переподписок подряд не помогло (принятая точка обнуляет). */
    private var resubscribeAttempt = 0
    /** Голос сказал «потерян» и ещё не сказал «вернулся». */
    private var lostSpoken = false
    private var lastLostSpokenMs: Long? = null
    private val recentAccepted = ArrayDeque<Long>()
    /** С какого момента сигнал не считается потерянным (null — потерян или точек ещё не было). */
    private var notLostSinceMs: Long? = null

    /** Принятых точек нет дольше 30 с (после первой принятой, не на паузе) — на экране «GPS потерян». */
    var gpsLost = false
        private set

    /** Снята пауза: на паузе точки не принимаются, поэтому сторожа отсчитывают тишину заново. */
    fun onResumed(nowMs: Long) {
        resumedMs = nowMs
        if (gpsLost) notLostSinceMs = nowMs
        gpsLost = false
        lastSubscribeMs = maxOf(lastSubscribeMs, nowMs)
    }

    /** Отдать ли точку фильтру: в трек идёт один, главный источник ([SourceMerge]). */
    fun admit(fix: Fix): SourceMerge.Admit = merge.admit(fix)

    /**
     * Пришла точка. Сторожа («Ищу спутники», переподписка, «GPS потерян») смотрят только на ПРИНЯТЫЕ фильтром:
     * раньше любая сырая точка (даже с точностью 80 м, которую фильтр выбросил) их глушила — и при нуле км
     * приложение молчало и не переподписывалось (правки 5, пункт 13). [fix] — сама точка: по принятым
     * [SourceMerge] решает, какой источник жив.
     */
    fun onFix(nowMs: Long, accepted: Boolean = true, fix: Fix? = null) {
        fix?.let { merge.onResult(it, accepted) }
        if (!accepted) return
        searchingPending = false
        lastFixMs = nowMs
        resubscribeAttempt = 0
        if (gpsLost || notLostSinceMs == null) notLostSinceMs = nowMs
        gpsLost = false
        recentAccepted.addLast(nowMs)
        while (recentAccepted.size > BACK_AFTER_FIXES) recentAccepted.removeFirst()
    }

    /**
     * Раз в секунду. Плашка на экране ([gpsLost]) идёт за сигналом сразу: принятых точек нет дольше 30 с — есть,
     * принята точка — нет. Голос — реже и без качелей (ревью правок 6, пункт 3: при одной точке раз в 31–60 с
     * «вернулся» / «потерян» звучали по кругу):
     * - «потерян» — не чаще раза в [LOST_VOICE_EVERY_MS] и не при выключенной геолокации (про неё уже сказано);
     * - «вернулся» — только после сказанного «потерян» и только когда сигнал держится:
     *   [BACK_AFTER_FIXES] принятые точки за [BACK_WINDOW_MS].
     * Каждая потеря считается в диагностику один раз, сказана она или нет.
     */
    fun gpsSignal(nowMs: Long, paused: Boolean): GpsSignal {
        val last = lastFixMs
        var counted = false
        if (last != null && !paused && !gpsLost && nowMs - maxOf(last, resumedMs) > LOST_AFTER_MS) {
            gpsLost = true
            counted = true
            recentAccepted.clear()
            notLostSinceMs = null
        }
        val spokenAgo = lastLostSpokenMs?.let { nowMs - it }
        if (gpsLost && !paused && !lostSpoken && locationEnabled && (spokenAgo == null || spokenAgo >= LOST_VOICE_EVERY_MS)) {
            lostSpoken = true
            lastLostSpokenMs = nowMs
            return if (counted) GpsSignal.LOST else GpsSignal.LOST_VOICE_ONLY
        }
        if (counted) return GpsSignal.LOST_SILENT
        if (lostSpoken && !gpsLost && !paused && recentAccepted.size >= BACK_AFTER_FIXES && recentAccepted.last() - recentAccepted.first() <= BACK_WINDOW_MS) {
            lostSpoken = false
            return GpsSignal.BACK
        }
        // Слабый возврат (точки редкие, «вернулся» не заслужен), но сигнал держится минуту — «потерян» забыт:
        // следующая настоящая потеря прозвучит снова (повторное ревью, пункт 5).
        if (lostSpoken && !gpsLost && notLostSinceMs?.let { nowMs - it >= LOST_FORGET_MS } == true) lostSpoken = false
        return GpsSignal.NONE
    }

    /**
     * Системная геолокация включена/выключена (broadcast или проверка при старте).
     * Выключили → один раз «Геолокация выключена» на каждое выключение; включили → свежая подписка
     * и «Ищу спутники» снова, если за 5 с не придёт фикс. Повтор того же состояния — NONE.
     */
    fun onLocationEnabled(enabled: Boolean, nowMs: Long): LocationAction {
        if (enabled == locationEnabled) return LocationAction.NONE
        locationEnabled = enabled
        if (!enabled) return LocationAction.ANNOUNCE_GPS_OFF
        searchingPending = true
        searchingSinceMs = nowMs
        lastSubscribeMs = nowMs
        resubscribeAttempt = 0
        // Сейчас прозвучит «Ищу спутники» — «сигнал потерян» поверх него не нужен; не найдётся за 2 минуты — скажем.
        lastLostSpokenMs = nowMs
        return LocationAction.RESUBSCRIBE
    }

    /** true ровно один раз: прошло ≥ 5 с от старта (или включения геолокации), фикса нет, не пауза, геолокация включена. */
    fun shouldAnnounceSearchingGps(nowMs: Long, paused: Boolean): Boolean {
        if (!searchingPending || paused || !locationEnabled || nowMs - searchingSinceMs < SEARCHING_AFTER_MS) return false
        searchingPending = false
        return true
    }

    /**
     * Сторож: геолокация включена, не пауза, а ПРИНЯТЫХ точек нет — переподписаться. Первый раз через минуту
     * тишины, дальше, если не помогло, через 2, 5 и по 10 минут ([RESUBSCRIBE_DELAYS_MS]); принятая точка
     * возвращает к минуте. Сам отмечает подписку. Пока точки принимаются, подписки не трогаются вовсе.
     */
    fun shouldResubscribe(nowMs: Long, paused: Boolean): Boolean {
        if (paused || !locationEnabled) return false
        val since = maxOf(lastFixMs ?: Long.MIN_VALUE, lastSubscribeMs)
        val delay = RESUBSCRIBE_DELAYS_MS[resubscribeAttempt.coerceAtMost(RESUBSCRIBE_DELAYS_MS.lastIndex)]
        if (nowMs - since < delay) return false
        lastSubscribeMs = nowMs
        resubscribeAttempt++
        return true
    }

    /** true раз в 10 с; сам отмечает сброс. */
    fun shouldFlush(nowMs: Long): Boolean {
        if (nowMs - lastFlushMs < FLUSH_EVERY_MS) return false
        lastFlushMs = nowMs
        return true
    }

    /** Внеплановый сброс (пауза, финиш) — следующий плановый через 10 с после него. */
    fun flushed(nowMs: Long) {
        lastFlushMs = nowMs
    }

    /** Не чаще раза в 5 с и только если текст изменился. */
    fun shouldUpdateNotification(nowMs: Long, text: String): Boolean {
        val last = lastNotifyMs
        if (text == lastNotifyText) return false
        if (last != null && nowMs - last < NOTIFY_EVERY_MS) return false
        lastNotifyMs = nowMs
        lastNotifyText = text
        return true
    }

    companion object {
        const val SEARCHING_AFTER_MS = 5_000L
        const val FLUSH_EVERY_MS = 10_000L
        const val NOTIFY_EVERY_MS = 5_000L
        const val LOST_AFTER_MS = 30_000L

        /** «Сигнал потерян» голосом — не чаще. */
        const val LOST_VOICE_EVERY_MS = 120_000L

        /** «Сигнал вернулся» — когда принято столько точек за [BACK_WINDOW_MS]. */
        const val BACK_AFTER_FIXES = 3
        const val BACK_WINDOW_MS = 10_000L

        /** Столько сигнал держится без «вернулся» — и сказанное «потерян» забывается. */
        const val LOST_FORGET_MS = 60_000L

        /** Паузы перед переподписками подряд: 1, 2, 5 минут, дальше по 10. */
        val RESUBSCRIBE_DELAYS_MS = listOf(60_000L, 120_000L, 300_000L, 600_000L)

        /** Клипы для пачки событий и признак, что среди них есть финиш. */
        fun clipsFor(events: List<RunEvent>, rnd: Random, beeps: Boolean = false): Pair<List<String>, Boolean> =
            events.flatMap { tone(it, beeps) + Phrases.forEvent(it, rnd) } to events.any { it == RunEvent.Finished }

        /**
         * «Звуковые сигналы» на беге: новый отрезок — один высокий сигнал перед фразой, чтобы момент смены темпа был
         * слышен точно; план пройден — два коротких. Первый отрезок начинается кнопкой «Старт» — без сигнала.
         */
        private fun tone(e: RunEvent, beeps: Boolean): List<String> = when {
            !beeps -> emptyList()
            e is RunEvent.SegmentStarted && e.segment.index > 0 -> listOf(Phrases.TONE_START)
            e == RunEvent.PlanDone -> listOf(Phrases.TONE_END)
            else -> emptyList()
        }
    }
}

/**
 * Текст уведомления: «Ускорение 1 из 2 · осталось 230 м · 0,45 км». Остаток отрезка — когда он известен
 * (по плану, не на паузе); сервис обновляет уведомление не чаще раза в 5 с.
 */
object RunNotificationText {
    private val ru = Locale.forLanguageTag("ru")

    fun of(
        segments: List<Segment>,
        currentIndex: Int,
        totalMeters: Double,
        paused: Boolean,
        finished: Boolean,
        remainingMeters: Int? = null,
        remainingSeconds: Int? = null,
    ): String {
        val km = String.format(ru, "%.2f км", totalMeters / 1000.0)
        val seg = segments.getOrNull(currentIndex)
        val name = when {
            finished -> "Готово"
            segments.isEmpty() -> "Без плана"
            // Отрезков больше нет, а «Стоп» не нажат — продолжение сверх плана.
            else -> seg?.let(::segmentName) ?: "План выполнен"
        }
        val left = if (finished || paused || seg == null) null else remaining(remainingMeters, remainingSeconds)
        return when {
            paused && !finished -> "Пауза · $name · $km"
            left != null -> "$name · осталось $left · $km"
            else -> "$name · $km"
        }
    }

    /** «230 м», «3,46 км», «1:05». */
    private fun remaining(meters: Int?, seconds: Int?): String? = when {
        meters != null && meters >= 1000 -> String.format(ru, "%.2f км", meters / 1000.0)
        meters != null -> "${meters.coerceAtLeast(0)} м"
        seconds != null -> "%d:%02d".format(seconds.coerceAtLeast(0) / 60, seconds.coerceAtLeast(0) % 60)
        else -> null
    }

    fun segmentName(s: Segment): String {
        val base = when (s.kind) {
            BlockKind.WARMUP -> "Разминка"
            BlockKind.FAST -> "Ускорение 80%"
            BlockKind.SPRINT -> "Ускорение 100%"
            BlockKind.EASY -> if (s.repIndex != null) "Бег" else "Спокойный бег"
            BlockKind.WALK -> "Ходьба"
            BlockKind.COOLDOWN -> "Заминка"
        }
        val rep = s.repIndex
        val total = s.repTotal
        return if (rep != null && total != null) "$base $rep из $total" else base
    }
}
