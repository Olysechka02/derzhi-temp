package com.olesya.intervalrun.gym

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Паузы одной тренировки зала: закрытые отрезки [closed] (начало, конец) и идущая с [openSinceMs] (null — не на паузе).
 * На паузе идёт что-то другое (блок степпера посреди тренировки): это время не входит в «идёт 34 мин» и в длительность.
 */
data class GymPauses(
    val sessionId: Long,
    val closed: List<Pair<Long, Long>> = emptyList(),
    val openSinceMs: Long? = null,
) {
    val paused: Boolean get() = openSinceMs != null

    /** Новая пауза не начинается раньше конца прошлой (время не считается дважды). */
    fun pause(nowMs: Long): GymPauses =
        if (paused) this else copy(openSinceMs = maxOf(nowMs, closed.maxOfOrNull { it.second } ?: nowMs))

    fun resume(nowMs: Long): GymPauses {
        val since = openSinceMs ?: return this
        return copy(closed = if (nowMs > since) closed + (since to nowMs) else closed, openSinceMs = null)
    }

    /** Сколько идёт текущая пауза, мс; не на паузе — 0. */
    fun currentMs(nowMs: Long): Long = openSinceMs?.let { (nowMs - it).coerceAtLeast(0) } ?: 0

    /** Сколько времени тренировки до момента [untilMs] ушло на паузы, мс (идущая пауза считается до [untilMs]). */
    fun beforeMs(untilMs: Long): Long =
        closed.sumOf { (start, end) -> (minOf(end, untilMs) - start).coerceAtLeast(0) } +
            (openSinceMs?.let { (untilMs - it).coerceAtLeast(0) } ?: 0)

    fun encode(): String = closed.joinToString(";") { "${it.first}-${it.second}" }

    companion object {
        fun decodeClosed(text: String?): List<Pair<Long, Long>> = text.orEmpty().split(';').mapNotNull { part ->
            val (a, b) = part.split('-').takeIf { it.size == 2 } ?: return@mapNotNull null
            val start = a.toLongOrNull() ?: return@mapNotNull null
            val end = b.toLongOrNull() ?: return@mapNotNull null
            if (end > start) start to end else null
        }
    }
}

/**
 * Пауза идущей тренировки зала. Хранится в настройках, а не в базе: тренировка одна, а после её завершения
 * паузы нужны только один раз — вычесть их из длительности ([beforeMs] зовёт GymRepository.finishSession).
 * Пауза снимается кнопкой «Продолжить» или сама, когда открыто упражнение.
 */
object GymPause {
    private const val PREFS = "gym_pause"
    private const val KEY_SESSION = "session"
    private const val KEY_CLOSED = "closed"
    private const val KEY_OPEN = "open"

    private val _state = MutableStateFlow<GymPauses?>(null)
    private var loaded = false

    /** Паузы последней тренировки, у которой они были (другой тренировки они не касаются — см. [of]). */
    fun state(context: Context): StateFlow<GymPauses?> {
        load(context)
        return _state
    }

    fun of(context: Context, sessionId: Long): GymPauses? {
        load(context)
        return _state.value?.takeIf { it.sessionId == sessionId }
    }

    /** Идёт ли пауза какой-нибудь тренировки: её id, иначе null. */
    fun pausedSession(context: Context): Long? {
        load(context)
        return _state.value?.takeIf { it.paused }?.sessionId
    }

    fun pause(context: Context, sessionId: Long, nowMs: Long = System.currentTimeMillis()) {
        val cur = of(context, sessionId) ?: GymPauses(sessionId)
        if (cur.paused) return
        GymTimer.skip() // отдых между подходами на паузе не идёт
        save(context, cur.pause(nowMs))
    }

    fun resume(context: Context, sessionId: Long, nowMs: Long = System.currentTimeMillis()) {
        val cur = of(context, sessionId) ?: return
        if (cur.paused) save(context, cur.resume(nowMs))
    }

    /** Сколько времени тренировки [sessionId] до [untilMs] ушло на паузы, мс. */
    fun beforeMs(context: Context, sessionId: Long, untilMs: Long): Long = of(context, sessionId)?.beforeMs(untilMs) ?: 0

    private fun load(context: Context) {
        if (loaded) return
        val p = prefs(context)
        val id = p.getLong(KEY_SESSION, -1L)
        _state.value = if (id < 0) {
            null
        } else {
            GymPauses(id, GymPauses.decodeClosed(p.getString(KEY_CLOSED, null)), p.getLong(KEY_OPEN, -1L).takeIf { it >= 0 })
        }
        loaded = true
    }

    private fun save(context: Context, s: GymPauses) {
        _state.value = s
        loaded = true
        prefs(context).edit()
            .putLong(KEY_SESSION, s.sessionId)
            .putString(KEY_CLOSED, s.encode())
            .putLong(KEY_OPEN, s.openSinceMs ?: -1L)
            .apply()
    }

    /** Для тестов: забыть прочитанное. */
    internal fun reset(context: Context) {
        prefs(context).edit().clear().apply()
        _state.value = null
        loaded = false
    }

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
