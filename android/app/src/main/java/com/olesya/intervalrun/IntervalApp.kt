package com.olesya.intervalrun

import android.app.Application
import androidx.room.Room
import com.olesya.intervalrun.achievements.AchievementPrefs
import com.olesya.intervalrun.data.AchievementRepository
import com.olesya.intervalrun.data.AppDatabase
import com.olesya.intervalrun.reminder.ReminderPrefs
import com.olesya.intervalrun.ui.gym.GymPhotos
import com.olesya.intervalrun.data.ExerciseLibraryAssets
import com.olesya.intervalrun.data.GymEditRepository
import com.olesya.intervalrun.data.GymRepository
import com.olesya.intervalrun.data.PhotoRepository
import com.olesya.intervalrun.data.Repository
import com.olesya.intervalrun.domain.voice.VoiceQueue
import com.olesya.intervalrun.domain.hr.PulseOutcome
import com.olesya.intervalrun.gym.StepperRun
import com.olesya.intervalrun.hr.HrMonitor
import com.olesya.intervalrun.hr.HrWorkouts
import com.olesya.intervalrun.run.AndroidAudioOut
import com.olesya.intervalrun.run.GpsDiagStore
import com.olesya.intervalrun.ui.summary.ShareImage
import com.olesya.intervalrun.reminder.ReminderNotifier
import com.olesya.intervalrun.reminder.ReminderScheduler

class IntervalApp : Application() {
    val db: AppDatabase by lazy {
        Room.databaseBuilder(this, AppDatabase::class.java, "interval.db")
            .addMigrations(*AppDatabase.MIGRATIONS)
            .build()
    }

    val repository: Repository by lazy {
        Repository(
            db,
            deletePhoto = { ShareImage.deleteOwnPhoto(this, it) },
            deleteGpsDiag = { GpsDiagStore.delete(this, it) },
            runsPerWeek = { com.olesya.intervalrun.ui.setup.SetupPrefs.runsPerWeek(this) },
            saveRunsPerWeek = { com.olesya.intervalrun.ui.setup.SetupPrefs.setRunsPerWeek(this, it) },
            runRestartAt = { com.olesya.intervalrun.ui.setup.SetupPrefs.runRestartAt(this) },
            saveRunRestartAt = { com.olesya.intervalrun.ui.setup.SetupPrefs.setRunRestartAt(this, it) },
        )
    }

    val photoRepository: PhotoRepository by lazy { PhotoRepository(db) }

    val gymRepository: GymRepository by lazy {
        GymRepository(
            db, library = { ExerciseLibraryAssets.load(this) }, endGymPulse = { HrWorkouts.gymEnded(it) },
            pausedMsBefore = { id, until -> com.olesya.intervalrun.gym.GymPause.beforeMs(this, id, until) },
        )
    }

    /** Достижения: пересчёт по сохранённым тренировкам, заработанное — в базе навсегда. */
    val achievementRepository: AchievementRepository by lazy {
        AchievementRepository(
            db, repository, gymRepository,
            schedule = { ReminderPrefs.load(this).days },
            initialized = { AchievementPrefs.initialized(this) },
            markInitialized = { AchievementPrefs.markInitialized(this) },
            gymPhoto = { id, start -> GymPhotos.has(this, id, start) },
        )
    }

    /** Редактор программ, порядок в тренировке, график (зал, M3). */
    val gymEditRepository: GymEditRepository by lazy { GymEditRepository(db, gymRepository) }

    override fun onCreate() {
        super.onCreate()
        HrMonitor.init(this)
        com.olesya.intervalrun.ui.setup.AddressPrefs.apply(this) // обращение (род) для текстов домена
        com.olesya.intervalrun.ui.setup.StepperPrefs.apply(this) // пороги пульса степпера: по возрасту или ручные
        StepperRun.saver = { a, end, actual ->
            // Пульс с часов за блок: ≥ 50% времени — вопрос о пульсе уже отвечен, иначе — подсказка в поле.
            val pulse = HrWorkouts.stepperEnded(a.startedAtMs, end)
            gymRepository.saveStepperBlock(a.runner.plan, a.startedAtMs, end, actual, pulse as? PulseOutcome.Auto)
                .also { HrWorkouts.remember(it, pulse) }
        }
        // Напоминания: канал и будильник (после установки, «остановить» или обновления — снова на месте).
        ReminderNotifier.ensureChannel(this)
        ReminderScheduler.schedule(this)
    }

    /** Голос для экранов итога и упражнений (во время бега звучит голос сервиса). */
    val voice: VoiceQueue by lazy {
        val out = AndroidAudioOut(applicationContext)
        VoiceQueue(out).also { out.onFocusLost = it::onFocusLost }
    }
}
