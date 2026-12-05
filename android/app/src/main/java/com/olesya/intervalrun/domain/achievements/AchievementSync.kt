package com.olesya.intervalrun.domain.achievements

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/** Заработанное достижение в базе: дата навсегда; [seen] — видела на экране «Достижения», [celebrated] — показан снекбар. */
data class StoredAchievement(val id: String, val earnedAtMs: Long, val seen: Boolean, val celebrated: Boolean)

sealed interface AchievementNotice {
    /** Получены только что (после тренировки или правки). */
    data class Earned(val list: List<AchievementState>) : AchievementNotice

    /** Первый запуск после обновления: история уже дала [count] достижений — одно сводное уведомление. */
    data class AlreadyHave(val count: Int) : AchievementNotice
}

data class SyncPlan(val insert: List<StoredAchievement>, val notice: AchievementNotice?)

/** Что записать в базу после пересчёта и о чём сказать. Заработанное никогда не отнимается. */
object AchievementSync {
    /**
     * [initialized] = false — первый пересчёт (после обновления): всё уже выполненное записывается с датой
     * из истории тихо (снекбара не будет), уведомление одно — «У тебя уже N достижений».
     */
    fun plan(stored: Collection<StoredAchievement>, evaluated: List<AchievementState>, initialized: Boolean, nowMs: Long): SyncPlan {
        val have = stored.map { it.id }.toSet()
        val fresh = evaluated.filter { it.earned && it.id !in have }
        if (fresh.isEmpty()) return SyncPlan(emptyList(), null)
        val insert = fresh.map {
            StoredAchievement(it.id, it.earnedAt?.toEpochMilli() ?: nowMs, seen = false, celebrated = !initialized)
        }
        val notice = if (initialized) AchievementNotice.Earned(fresh) else AchievementNotice.AlreadyHave(insert.size + stored.size)
        return SyncPlan(insert, notice)
    }

    /** Для экрана: однажды заработанное остаётся с прежней датой, даже если данных под ним уже нет. */
    fun merge(evaluated: List<AchievementState>, stored: Collection<StoredAchievement>): List<AchievementState> {
        val byId = stored.associateBy { it.id }
        return evaluated.map { s ->
            val st = byId[s.id] ?: return@map s
            s.copy(
                earned = true,
                earnedAt = Instant.ofEpochMilli(st.earnedAtMs),
                current = s.target ?: s.current,
            )
        }
    }
}

/** Цвет уровня карточки. */
enum class Tier { BRONZE, SILVER, GOLD }

/** Тексты достижений (уведомление, снекбар, прогресс, дата). */
object AchievementText {
    private val TIERS: Map<String, Tier> = mapOf(
        "first_step" to Tier.BRONZE, "week_perfect" to Tier.SILVER, "month_rhythm" to Tier.GOLD,
        "five_of_seven" to Tier.SILVER, "comeback" to Tier.BRONZE, "early_bird" to Tier.BRONZE,
        "new_weight" to Tier.BRONZE, "hat_trick" to Tier.SILVER, "faster" to Tier.SILVER,
        "ten_km" to Tier.GOLD, "interval_girl" to Tier.SILVER, "full_workout" to Tier.SILVER,
        "km_month" to Tier.SILVER, "half_marathon" to Tier.SILVER, "hundred_tons" to Tier.GOLD,
        "stepper_10h" to Tier.GOLD, "fifty_workouts" to Tier.GOLD,
        "stepper_plan" to Tier.SILVER, "even_pulse" to Tier.SILVER, "no_pain" to Tier.GOLD,
        "stretch_master" to Tier.SILVER, "photo_report" to Tier.BRONZE,
        "first_photo" to Tier.BRONZE, "pulse_5" to Tier.BRONZE, "pulse_20" to Tier.GOLD,
        "stepper_weeks" to Tier.SILVER, "stepper_10_blocks" to Tier.BRONZE,
        "two_months" to Tier.GOLD, "post_run_10" to Tier.SILVER,
    )

    fun tier(id: String): Tier = TIERS[id] ?: Tier.BRONZE

    private fun plural(n: Int, one: String, few: String, many: String): String {
        val m100 = n % 100
        val m10 = n % 10
        return when {
            m100 in 11..14 -> many
            m10 == 1 -> one
            m10 in 2..4 -> few
            else -> many
        }
    }

    /** Заголовок и текст уведомления. */
    fun notice(n: AchievementNotice): Pair<String, String> = when (n) {
        is AchievementNotice.AlreadyHave ->
            "Достижения" to "У тебя уже ${n.count} ${plural(n.count, "достижение", "достижения", "достижений")}"
        is AchievementNotice.Earned ->
            if (n.list.size == 1) {
                val a = n.list.single()
                "Новое достижение" to "«${a.title}» — ${a.description}"
            } else {
                "Новые достижения" to n.list.joinToString(", ") { "«${it.title}»" }
            }
    }

    fun snackbar(titles: List<String>): String =
        if (titles.size == 1) "🏆 Новое достижение: «${titles.single()}»"
        else "🏆 Новые достижения: " + titles.joinToString(", ") { "«$it»" }

    private fun num(x: Double): String {
        val r = (x * 10).roundToInt() / 10.0
        return if (r % 1.0 == 0.0) r.toInt().toString() else r.toString().replace('.', ',')
    }

    private fun minutes(m: Double): String {
        val total = m.toInt()
        val h = total / 60
        val mm = total % 60
        return when {
            h == 0 -> "$mm мин"
            mm == 0 -> "$h ч"
            else -> "$h ч $mm мин"
        }
    }

    /** «7 из 10», «32,4 из 50 км», «4 ч 10 мин из 10 ч». */
    fun progress(id: String, current: Double, target: Double): String {
        val t = target.roundToInt()
        return when (id) {
            "km_month", "half_marathon" -> "${num(current)} из ${num(target)} км"
            "hundred_tons" -> "${num(current / 1000.0)} из ${num(target / 1000.0)} т"
            "stepper_10h" -> "${minutes(current)} из ${minutes(target)}"
            "no_pain", "week_perfect" -> "${num(current)} из $t ${plural(t, "дня", "дней", "дней")}"
            "month_rhythm", "two_months", "stepper_weeks" -> "${num(current)} из $t ${plural(t, "недели", "недель", "недель")}"
            else -> "${num(current)} из $t"
        }
    }

    private val DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.forLanguageTag("ru"))

    /** «12 октября 2026». */
    fun date(at: Instant, zone: ZoneId): String = DATE.format(at.atZone(zone))
}
