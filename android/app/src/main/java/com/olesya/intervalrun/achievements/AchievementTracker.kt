package com.olesya.intervalrun.achievements

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.olesya.intervalrun.IntervalApp
import com.olesya.intervalrun.MainActivity
import com.olesya.intervalrun.R
import com.olesya.intervalrun.domain.achievements.AchievementNotice
import com.olesya.intervalrun.domain.achievements.AchievementText
import com.olesya.intervalrun.reminder.ReminderNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

private const val TAG = "Achievements"

/**
 * Пересчёт достижений после каждой правки тренировок (сохранение, правка, удаление, ответ степпера, фото):
 * слушает базу всё время жизни процесса, начиная с первого открытия приложения. Первый проход — тихий.
 */
object AchievementTracker {
    private val started = AtomicBoolean(false)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Правки за это время сливаются в один пересчёт. */
    private const val DEBOUNCE_MS = 600L

    @OptIn(FlowPreview::class)
    fun start(context: Context) {
        if (!started.compareAndSet(false, true)) return
        val app = context.applicationContext as IntervalApp
        AchievementNotifier.ensureChannel(app)
        scope.launch {
            // Сбой потока (база, декодирование) не должен навсегда выключить достижения: подписка поднимается снова.
            while (isActive) {
                try {
                    app.achievementRepository.changes().debounce(DEBOUNCE_MS).collect {
                        try {
                            app.achievementRepository.refresh()?.let { AchievementNotifier.post(app, it) }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.e(TAG, "achievements refresh failed", e)
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "achievements flow failed, resubscribing", e)
                }
                delay(RETRY_MS)
            }
        }
    }

    private const val RETRY_MS = 5_000L

    /**
     * Сразу после «Сохранить» (итог бега, зала, ответ степпера): пересчёт до ухода с экрана, уведомление;
     * если есть непоказанное — праздник на экране, куда она попадёт ([celebrateNext]).
     */
    suspend fun refreshNow(context: Context) {
        val app = context.applicationContext as IntervalApp
        try {
            withContext(Dispatchers.IO) { app.achievementRepository.refresh() }?.let { AchievementNotifier.post(app, it) }
            if (app.achievementRepository.uncelebrated().first().isNotEmpty()) celebrateNext.value = true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "achievements refresh after save failed", e)
        }
    }

    /** Праздничный снекбар показать на ближайшем экране (главная, упражнения, история, список зала), один раз. */
    val celebrateNext = MutableStateFlow(false)
}

/** Тап по уведомлению «Достижения»: экран достижений (AppNavHost). */
object AchievementsRequest {
    val request = MutableStateFlow(false)
}

/** Канал «Достижения» и уведомление. */
object AchievementNotifier {
    const val CHANNEL = "achievements"
    private const val ID = 4301
    const val EXTRA_OPEN = "open_achievements"

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Достижения", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Новые достижения"
                    setSound(null, null)
                },
            )
        }
    }

    fun post(context: Context, notice: AchievementNotice) {
        ensureChannel(context)
        if (!ReminderNotifier.canPost(context)) return
        val (title, text) = AchievementText.notice(notice)
        val open = Intent(context, MainActivity::class.java)
            .putExtra(EXTRA_OPEN, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pi = PendingIntent.getActivity(context, 2, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_run_notification)
            .setContentTitle("🏆 $title")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setSilent(true)
            .build()
        try {
            // Свой id у каждого: два достижения подряд не затирают друг друга.
            NotificationManagerCompat.from(context).notify(ID + (System.currentTimeMillis() / 1000 % 10_000).toInt(), n)
        } catch (e: SecurityException) {
            Log.w(TAG, "notification not allowed", e)
        }
    }
}

/** Был ли уже первый (тихий) пересчёт истории. */
object AchievementPrefs {
    private const val FILE = "achievements"
    private const val KEY_INIT = "history_evaluated"

    private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun initialized(context: Context): Boolean = prefs(context).getBoolean(KEY_INIT, false)

    fun markInitialized(context: Context) {
        prefs(context).edit().putBoolean(KEY_INIT, true).apply()
    }
}
