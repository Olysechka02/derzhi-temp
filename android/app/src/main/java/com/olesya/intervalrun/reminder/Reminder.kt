package com.olesya.intervalrun.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.olesya.intervalrun.IntervalApp
import com.olesya.intervalrun.MainActivity
import com.olesya.intervalrun.R
import com.olesya.intervalrun.domain.gym.GymRules
import com.olesya.intervalrun.domain.model.shortLabel
import com.olesya.intervalrun.domain.reminder.Reminder
import com.olesya.intervalrun.domain.reminder.ReminderKind
import com.olesya.intervalrun.domain.reminder.Reminders
import com.olesya.intervalrun.domain.reminder.RunHint
import com.olesya.intervalrun.domain.reminder.TodayFacts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

private const val TAG = "Reminders"

/**
 * Ежедневные напоминания: неточный будильник AlarmManager, срабатывающий и в Doze (setAndAllowWhileIdle —
 * разрешение на точные будильники Android 14 не нужно; система может сдвинуть его на минуты). Переставляется после каждого срабатывания, перезагрузки, смены
 * времени и пояса, обновления приложения и правки настроек.
 */
object ReminderScheduler {
    const val ACTION_FIRE = "com.olesya.intervalrun.REMINDER"
    const val EXTRA_AT = "at"

    private fun intent(context: Context, atMs: Long?): PendingIntent {
        val i = Intent(context, ReminderReceiver::class.java).setAction(ACTION_FIRE)
        if (atMs != null) i.putExtra(EXTRA_AT, atMs)
        return PendingIntent.getBroadcast(context, 0, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    /** Поставить ближайшее напоминание (или снять, если выключены). @return когда сработает; null — не стоит. */
    fun schedule(context: Context, now: ZonedDateTime = ZonedDateTime.now()): ZonedDateTime? {
        val am = context.getSystemService(AlarmManager::class.java) ?: return null
        val next = Reminders.nextTrigger(now, ReminderPrefs.load(context))
        if (next == null) {
            am.cancel(intent(context, null))
            return null
        }
        val at = next.toInstant().toEpochMilli()
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent(context, at))
        return next
    }
}

/** Канал и само уведомление. */
object ReminderNotifier {
    const val CHANNEL = "reminders"
    private const val ID = 4201

    /** Вкладка главной, которую открывает тап: "gym" / "run" / "stepper". */
    const val EXTRA_OPEN_TAB = "open_tab"

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Напоминания", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Ежедневные напоминания о тренировке"
                },
            )
        }
    }

    fun canPost(context: Context): Boolean =
        (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun post(context: Context, r: Reminder) {
        ensureChannel(context)
        if (!canPost(context)) return
        val tab = when (r.kind) {
            ReminderKind.GYM -> "gym"
            ReminderKind.STEPPER -> "stepper"
            ReminderKind.RUN, ReminderKind.RUN_OR_STEPPER -> "run"
        }
        val open = Intent(context, MainActivity::class.java)
            .putExtra(EXTRA_OPEN_TAB, tab)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pi = PendingIntent.getActivity(context, 1, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_run_notification)
            .setContentTitle(r.title)
            .setContentText(r.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(r.text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(ID, n)
        } catch (e: SecurityException) {
            Log.w(TAG, "notification not allowed", e)
        }
    }
}

/** Что напомнить сейчас (данные из базы) и показать; без ограничений android — для тестов. */
object ReminderWork {
    /** Срабатывание позже этого — уже не «за пару часов до тренировки» (телефон был выключен): молчим. */
    const val MAX_LATE_MS = 3 * 60 * 60 * 1000L

    suspend fun facts(context: Context, now: ZonedDateTime): TodayFacts {
        val app = context.applicationContext as IntervalApp
        val dayStart = now.toLocalDate().atStartOfDay(now.zone).toInstant().toEpochMilli() - 1
        val programs = app.gymRepository.programs().first()
        val lastDone = app.gymRepository.lastDone().first()
        val todayId = GymRules.todayProgramOf(now.dayOfWeek, programs, lastDone)
        val next = app.repository.queue().first().firstOrNull { it.doneWorkoutId == null }?.plan
        return TodayFacts(
            gymDone = app.gymRepository.gymDoneSince(dayStart),
            runDone = app.repository.history().first().any { it.startedAtMs > dayStart },
            stepperDone = app.gymRepository.stepperDoneSince(dayStart),
            gymProgram = programs.firstOrNull { it.id == todayId }?.name,
            nextRun = next?.let { RunHint(it.type, it.shortLabel()) },
        )
    }

    /** Напоминание на [now] по настройкам или null (выключено, отдых, уже сделано, сильно опоздали). */
    suspend fun run(context: Context, now: ZonedDateTime, scheduledAtMs: Long?): Reminder? {
        val s = ReminderPrefs.load(context)
        if (!s.enabled) return null
        if (scheduledAtMs != null && now.toInstant().toEpochMilli() - scheduledAtMs > MAX_LATE_MS) return null
        val plan = s.plan(now.dayOfWeek)
        val kind = Reminders.kindOf(plan) ?: return null
        val r = Reminders.today(plan, now.dayOfWeek, facts(context, now), lastIndex = ReminderPrefs.lastIndex(context, kind)) ?: return null
        ReminderPrefs.setLastIndex(context, r.kind, r.index)
        ReminderNotifier.post(context, r)
        return r
    }
}

/** Перезагрузка, смена времени или пояса, обновление приложения — будильник ставится заново. */
class ReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_MY_PACKAGE_REPLACED ->
                ReminderScheduler.schedule(context.applicationContext)
        }
    }
}

/** Срабатывание напоминания (только свой будильник: приёмник не экспортирован). */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        when (intent.action) {
            ReminderScheduler.ACTION_FIRE -> {
                val pending = goAsync()
                val at = intent.getLongExtra(ReminderScheduler.EXTRA_AT, -1L).takeIf { it > 0 }
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        ReminderWork.run(app, ZonedDateTime.now(), at)
                    } catch (e: Exception) {
                        Log.e(TAG, "reminder failed", e)
                    } finally {
                        // Следующее — строго после этого срабатывания (окно могло сдвинуть его на минуты).
                        val after = maxOf(System.currentTimeMillis(), (at ?: 0L) + 1)
                        ReminderScheduler.schedule(app, ZonedDateTime.ofInstant(Instant.ofEpochMilli(after), ZoneId.systemDefault()))
                        pending.finish()
                    }
                }
            }
        }
    }
}
