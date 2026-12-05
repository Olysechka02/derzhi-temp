package com.olesya.intervalrun

import android.content.Intent
import android.os.Bundle
import com.olesya.intervalrun.achievements.AchievementNotifier
import com.olesya.intervalrun.achievements.AchievementTracker
import com.olesya.intervalrun.achievements.AchievementsRequest
import com.olesya.intervalrun.gym.StepperRun
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.olesya.intervalrun.run.RunController
import com.olesya.intervalrun.ui.AppNavHost
import com.olesya.intervalrun.ui.theme.IntervalTheme
import com.olesya.intervalrun.reminder.ReminderNotifier
import com.olesya.intervalrun.ui.home.HomeTab
import com.olesya.intervalrun.ui.home.HomeTabRequest

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        RunController.cleanupProvisional(this, freshStart = savedInstanceState == null)
        AchievementTracker.start(this)
        if (savedInstanceState == null) {
            handleStepperIntent(intent)
            handleReminderIntent(intent)
            handleAchievementsIntent(intent)
        }
        setContent {
            IntervalTheme {
                AppNavHost()
            }
        }
    }

    // Тап по уведомлению степпера, когда приложение уже открыто на другом экране.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleStepperIntent(intent)
        handleReminderIntent(intent)
        handleAchievementsIntent(intent)
    }

    // Тап по уведомлению «Достижения» — экран достижений.
    private fun handleAchievementsIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(AchievementNotifier.EXTRA_OPEN, false) != true) return
        intent.removeExtra(AchievementNotifier.EXTRA_OPEN)
        AchievementsRequest.request.value = true
    }

    // Тап по напоминанию: главная на нужной вкладке («Зал» / «Бег» / «Степпер»).
    private fun handleReminderIntent(intent: Intent?) {
        val tab = intent?.getStringExtra(ReminderNotifier.EXTRA_OPEN_TAB) ?: return
        intent.removeExtra(ReminderNotifier.EXTRA_OPEN_TAB)
        HomeTabRequest.open(
            this,
            when (tab) {
                "gym" -> HomeTab.GYM
                "stepper" -> HomeTab.STEPPER
                else -> HomeTab.RUN
            },
        )
    }

    private fun handleStepperIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(StepperRun.EXTRA_OPEN_STEPPER, false) == true) {
            intent.removeExtra(StepperRun.EXTRA_OPEN_STEPPER)
            StepperRun.requestOpen()
        }
    }

    override fun onStart() {
        super.onStart()
        // Процесс убит посреди тренировки, а система не перезапустила сервис — поднимаем его из базы.
        RunController.restoreIfNeeded(this)
    }
}
