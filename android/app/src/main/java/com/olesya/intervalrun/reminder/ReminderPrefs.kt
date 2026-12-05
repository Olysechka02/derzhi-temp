package com.olesya.intervalrun.reminder

import android.content.Context
import com.olesya.intervalrun.domain.reminder.DayPlan
import com.olesya.intervalrun.domain.reminder.ReminderKind
import com.olesya.intervalrun.domain.reminder.ReminderSettings
import java.time.DayOfWeek

/** Настройки напоминаний и номер последнего текста каждого вида (чтобы не повторять подряд). */
object ReminderPrefs {
    private const val FILE = "reminders"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_HOUR = "hour"
    private const val KEY_MINUTE = "minute"
    private const val KEY_ASKED = "permission_asked"
    private fun dayKey(d: DayOfWeek) = "day_${d.name}"
    private fun lastKey(k: ReminderKind) = "last_${k.name}"

    private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun load(context: Context): ReminderSettings {
        val p = prefs(context)
        val d = ReminderSettings()
        return ReminderSettings(
            enabled = p.getBoolean(KEY_ENABLED, d.enabled),
            hour = p.getInt(KEY_HOUR, d.hour).coerceIn(0, 23),
            minute = p.getInt(KEY_MINUTE, d.minute).coerceIn(0, 59),
            days = DayOfWeek.entries.associateWith { day ->
                DayPlan.entries.firstOrNull { it.name == p.getString(dayKey(day), null) } ?: d.plan(day)
            },
        )
    }

    fun save(context: Context, s: ReminderSettings) {
        prefs(context).edit().apply {
            putBoolean(KEY_ENABLED, s.enabled)
            putInt(KEY_HOUR, s.hour)
            putInt(KEY_MINUTE, s.minute)
            DayOfWeek.entries.forEach { putString(dayKey(it), s.plan(it).name) }
        }.apply()
    }

    /** Дни ещё ни разу не сохранялись — действует неделя по умолчанию. */
    fun daysUntouched(context: Context): Boolean = DayOfWeek.entries.none { prefs(context).contains(dayKey(it)) }

    /** Разрешение на уведомления уже спрашивали (один раз с главной или с экрана напоминаний). */
    fun permissionAsked(context: Context): Boolean = prefs(context).getBoolean(KEY_ASKED, false)

    fun setPermissionAsked(context: Context) {
        prefs(context).edit().putBoolean(KEY_ASKED, true).apply()
    }

    fun lastIndex(context: Context, kind: ReminderKind): Int? =
        prefs(context).getInt(lastKey(kind), -1).takeIf { it >= 0 }

    fun setLastIndex(context: Context, kind: ReminderKind, index: Int) {
        prefs(context).edit().putInt(lastKey(kind), index).apply()
    }
}
