package com.olesya.intervalrun.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.olesya.intervalrun.IntervalApp
import com.olesya.intervalrun.achievements.AchievementTracker
import com.olesya.intervalrun.achievements.AchievementsRequest
import com.olesya.intervalrun.domain.achievements.AchievementText
import com.olesya.intervalrun.ui.achievements.AchievementsRoute
import kotlinx.coroutines.flow.combine
import com.olesya.intervalrun.domain.exercise.Exercises
import com.olesya.intervalrun.domain.model.ExerciseSet
import com.olesya.intervalrun.domain.model.segments
import com.olesya.intervalrun.run.RunController
import com.olesya.intervalrun.domain.model.WorkoutType
import com.olesya.intervalrun.domain.plan.QueueItem
import com.olesya.intervalrun.ui.history.HistoryScreen
import com.olesya.intervalrun.ui.home.HomeScreen
import com.olesya.intervalrun.ui.home.weekStats
import com.olesya.intervalrun.ui.plan.EditWorkoutScreen
import com.olesya.intervalrun.ui.plan.PlanScreen
import com.olesya.intervalrun.ui.plan.applyEdit
import com.olesya.intervalrun.ui.plan.defaultPlan
import com.olesya.intervalrun.ui.plan.insertAfterId
import com.olesya.intervalrun.ui.exercises.ExercisesRoute
import com.olesya.intervalrun.ui.exercises.PostRunEditorRoute
import com.olesya.intervalrun.ui.exercises.PostRunStore
import com.olesya.intervalrun.ui.exercises.postRunSession
import com.olesya.intervalrun.ui.exercises.rememberPostRunSettings
import com.olesya.intervalrun.domain.exercise.PostRun
import com.olesya.intervalrun.ui.run.RunScreen
import com.olesya.intervalrun.ui.run.RunPreviewScreen
import com.olesya.intervalrun.ui.run.PostRunFlow
import com.olesya.intervalrun.ui.run.PreRunDialog
import com.olesya.intervalrun.domain.gps.PreRun
import com.olesya.intervalrun.domain.gps.PreRunCheck
import com.olesya.intervalrun.run.LocationSource
import com.olesya.intervalrun.ui.run.GpsWarmup
import com.olesya.intervalrun.domain.exercise.ExerciseSession
import com.olesya.intervalrun.ui.home.ExerciseLog
import com.olesya.intervalrun.ui.home.label
import com.olesya.intervalrun.ui.home.runWeekTiles
import com.olesya.intervalrun.ui.summary.SummaryRoute
import com.olesya.intervalrun.ui.setup.SetupPrefs
import com.olesya.intervalrun.ui.setup.SetupScreen
import com.olesya.intervalrun.ui.setup.RemindersRoute
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.material3.SnackbarDuration
import com.olesya.intervalrun.domain.gym.CatalogExercise
import com.olesya.intervalrun.domain.gym.GymRules
import com.olesya.intervalrun.gym.GymTimer
import com.olesya.intervalrun.ui.gym.ActiveGym
import com.olesya.intervalrun.ui.gym.GymExerciseRoute
import kotlinx.coroutines.flow.flowOf
import com.olesya.intervalrun.ui.gym.GymFormat
import com.olesya.intervalrun.ui.gym.GymHomeContent
import com.olesya.intervalrun.ui.gym.GymM3Routes
import com.olesya.intervalrun.ui.gym.gymM3Routes
import com.olesya.intervalrun.ui.gym.pruneGymPhotos
import com.olesya.intervalrun.ui.gym.GymSummaryRoute
import com.olesya.intervalrun.ui.gym.GymWorkoutRoute
import com.olesya.intervalrun.ui.gym.GymStretchRoute
import com.olesya.intervalrun.ui.gym.ActiveGymBanner
import com.olesya.intervalrun.ui.gym.rememberNow
import com.olesya.intervalrun.ui.history.HistoryPrefs
import com.olesya.intervalrun.domain.gym.stepper.StepperBlock
import com.olesya.intervalrun.ui.gym.StepperAfterRoute
import com.olesya.intervalrun.ui.gym.StepperRoute
import com.olesya.intervalrun.gym.StepperRun
import com.olesya.intervalrun.domain.gym.stepper.StepperText
import com.olesya.intervalrun.domain.gym.stepper.planFor
import androidx.compose.runtime.mutableIntStateOf
import com.olesya.intervalrun.ui.history.HistoryDates
import com.olesya.intervalrun.ui.home.HomePrefs
import com.olesya.intervalrun.ui.home.HomeTabs
import com.olesya.intervalrun.ui.home.stepperWeekTiles
import com.olesya.intervalrun.ui.gym.StepperHomeContent
import com.olesya.intervalrun.ui.home.HomeTabRequest
import com.olesya.intervalrun.reminder.ReminderPrefs
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.olesya.intervalrun.ui.home.WEEK_MS
import com.olesya.intervalrun.ui.home.WeekSession
import com.olesya.intervalrun.ui.home.WeekStepper
import com.olesya.intervalrun.ui.home.gymWeekStats
import com.olesya.intervalrun.ui.home.gymWeekTiles
import com.olesya.intervalrun.ui.gym.NewProgramDialog
import java.time.LocalDate
import java.time.ZoneId

object Routes {
    const val HOME = "home"
    const val RUN = "run"
    const val RUN_PREVIEW = "run/preview/{itemId}"
    const val SUMMARY = "summary/{runId}?fromHistory={fromHistory}"
    const val EXERCISES = "exercises/{runId}?set={set}&toSummary={toSummary}"
    const val PLAN = "plan"
    const val PLAN_EDIT = "plan/edit/{id}?type={type}"
    const val HISTORY = "history"
    const val SETUP = "setup"
    const val ONBOARDING = "onboarding"
    const val GYM = "gym/{sessionId}"
    const val GYM_EX = "gym/{sessionId}/ex/{index}"
    const val GYM_SUMMARY = "gym/{sessionId}/summary?fromHistory={fromHistory}"
    const val GYM_STRETCH = "gym/{sessionId}/stretch"
    const val STEPPER_SOLO = "stepper/solo"
    const val STEPPER_AFTER = "stepper/{blockId}/after?view={view}"
    const val STEPPER_PROGRAM = "stepper/program?own={own}"
    const val REMINDERS = "reminders"
    const val HEART_RATE = "heart_rate"
    const val POST_RUN_EDIT = "postrun/edit?set={set}"
    fun postRunEdit(set: ExerciseSet) = "postrun/edit?set=${set.name}"
    const val ACHIEVEMENTS = "achievements?focus={focus}"
    /** Экран достижений; [focus] — id достижения, к которому прокрутить и подсветить. */
    fun achievements(focus: String? = null) = if (focus == null) "achievements" else "achievements?focus=$focus"

    fun runPreview(itemId: Long) = "run/preview/$itemId"
    fun summary(runId: Long, fromHistory: Boolean = false) = "summary/$runId?fromHistory=$fromHistory"
    /** [toSummary] — комплекс сразу после бега: после него итог этой тренировки (иначе — главная). */
    fun exercises(runId: Long, set: ExerciseSet, toSummary: Boolean = false) = "exercises/$runId?set=${set.name}&toSummary=$toSummary"
    fun planEdit(id: Long) = "plan/edit/$id"
    fun planNew(type: WorkoutType) = "plan/edit/-1?type=${type.name}"
    fun gym(sessionId: Long) = "gym/$sessionId"
    fun gymEx(sessionId: Long, index: Int) = "gym/$sessionId/ex/$index"
    fun gymSummary(sessionId: Long, fromHistory: Boolean = false) = "gym/$sessionId/summary?fromHistory=$fromHistory"
    fun gymStretch(sessionId: Long) = "gym/$sessionId/stretch"
    /** [own] — открыть экран сразу на разделе «Свой блок». */
    fun stepperProgram(own: Boolean = false) = "stepper/program?own=$own"
    fun stepperAfter(blockId: Long, view: Boolean = false) = "stepper/$blockId/after?view=$view"
}

@Composable
fun AppNavHost() {
    val context = LocalContext.current
    val nav = rememberNavController()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val repository = remember { (context.applicationContext as IntervalApp).repository }
    val voice = remember { (context.applicationContext as IntervalApp).voice }
    val gymRepo = remember { (context.applicationContext as IntervalApp).gymRepository }
    val gymEditRepo = remember { (context.applicationContext as IntervalApp).gymEditRepository }
    val achievementRepo = remember { (context.applicationContext as IntervalApp).achievementRepository }
    // Вход с нуля — только там, где база не заложена владельцем (сборка «для всех») и вход ещё не пройден.
    val start = remember {
        when {
            com.olesya.intervalrun.ui.onboarding.OnboardingPrefs.needed(context) -> Routes.ONBOARDING
            SetupPrefs.isDone(context) -> Routes.HOME
            else -> Routes.SETUP
        }
    }

    LaunchedEffect(Unit) { repository.ensureSeeded() }
    LaunchedEffect(Unit) { gymRepo.ensureSeeded() }
    LaunchedEffect(Unit) {
        pruneGymPhotos(context)
        com.olesya.intervalrun.photo.maintainPhotos(context.applicationContext as IntervalApp)
    }

    // Блок степпера записан (конец плана — в том числе при погашенном экране — или «Завершить»): экран ответа.
    LaunchedEffect(Unit) {
        StepperRun.done.collect { d ->
            if (d == null) return@collect
            val route = nav.currentDestination?.route
            // Экран ответа уже открыт — второй не нужен.
            if (route == Routes.STEPPER_AFTER) return@collect
            nav.navigate(Routes.stepperAfter(d.blockId)) {
                if (route == Routes.STEPPER_SOLO) popUpTo(Routes.STEPPER_SOLO) { inclusive = true }
            }
        }
    }
    // Тап по уведомлению степпера, когда приложение живо и открыто на другом экране.
    var handledOpen by rememberSaveable { mutableIntStateOf(StepperRun.openRequests.value) }
    LaunchedEffect(Unit) {
        StepperRun.openRequests.collect { n ->
            if (n == handledOpen) return@collect
            handledOpen = n
            if (StepperRun.active.value == null) return@collect
            nav.navigate(Routes.STEPPER_SOLO) { launchSingleTop = true }
        }
    }
    // Пробный блок «Не знаю» закончился («Хватит» или все пять уровней): уровень перед последним — базовый.
    LaunchedEffect(Unit) {
        StepperRun.trialResult.collect { r ->
            if (r == null) return@collect
            gymRepo.setStepperBaseLevel(r.baseLevel)
            com.olesya.intervalrun.ui.setup.StepperPrefs.setTrialFirst(context, false)
            StepperRun.consumeTrial()
            if (!nav.popBackStack(Routes.STEPPER_PROGRAM, inclusive = false)) {
                nav.navigate(Routes.stepperProgram()) { launchSingleTop = true }
            }
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar("Базовый уровень: ${r.baseLevel}. Поправить можно в «Программе степпера».")
        }
    }
    // Запись блока не удалась — блок держится в памяти, «Повторить» записывает его снова.
    LaunchedEffect(Unit) {
        StepperRun.saveFailed.collect { failed ->
            if (!failed) return@collect
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar("Не удалось записать степпер", actionLabel = "Повторить", duration = SnackbarDuration.Indefinite)
            if (result == SnackbarResult.ActionPerformed) StepperRun.retrySave()
        }
    }
    // Степпер начат посреди тренировки зала — зал встаёт на паузу сам: время блока в длительность зала не идёт.
    LaunchedEffect(Unit) {
        var seen: Long? = null
        StepperRun.active.collect { a ->
            val started = a?.startedAtMs
            if (started == null || started == seen) return@collect
            seen = started
            gymRepo.activeSession().first()?.let { com.olesya.intervalrun.gym.GymPause.pause(context, it.id, started) }
        }
    }

    // Степпер идёт, а активность пересоздана (открыли из уведомления) — сразу на его экран.
    var stepperOpened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (stepperOpened) return@LaunchedEffect
        stepperOpened = true
        if (StepperRun.active.value == null) return@LaunchedEffect
        nav.navigate(Routes.STEPPER_SOLO) { launchSingleTop = true }
    }

    // Правки 6: блок степпера записан, а вопрос о пульсе остался без ответа (приложение убили или перезапустили) —
    // после запуска возвращаемся к этому вопросу. Старше 6 часов — только «Внести пульс» в истории и на главной.
    var pulseQuestionChecked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (pulseQuestionChecked || start != Routes.HOME) return@LaunchedEffect
        pulseQuestionChecked = true
        val pending = gymRepo.pendingStepperQuestion() ?: return@LaunchedEffect
        if (StepperRun.active.value != null || nav.currentDestination?.route == Routes.STEPPER_AFTER) return@LaunchedEffect
        nav.navigate(Routes.stepperAfter(pending.id)) { launchSingleTop = true }
    }

    // Напоминания включены по умолчанию: один раз после обновления спрашиваем разрешение на уведомления
    // (Android 13+), с главной; отказ — без перехода в настройки (там кнопка на экране «Напоминания»).
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (start != Routes.HOME || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return@LaunchedEffect
        if (!ReminderPrefs.load(context).enabled || ReminderPrefs.permissionAsked(context)) return@LaunchedEffect
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return@LaunchedEffect
        ReminderPrefs.setPermissionAsked(context)
        notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    // Тап по напоминанию: на главную (кроме экранов идущей тренировки и итогов — их не прерываем).
    LaunchedEffect(Unit) {
        HomeTabRequest.request.collect { tab ->
            if (tab == null) return@collect
            val route = nav.currentDestination?.route
            when {
                route == Routes.HOME -> Unit // вкладку переключит сама главная
                route in REMINDER_KEEPS_ROUTE -> HomeTabRequest.request.value = null
                else -> {
                    HomeTabRequest.request.value = null
                    backHome(nav)
                }
            }
        }
    }

    // Тап по уведомлению «Достижения»: экран достижений (идущую тренировку не прерываем).
    LaunchedEffect(Unit) {
        AchievementsRequest.request.collect { open ->
            if (!open) return@collect
            AchievementsRequest.request.value = false
            if (nav.currentDestination?.route !in ACHIEVEMENTS_KEEPS_ROUTE) {
                nav.navigate(Routes.achievements()) { launchSingleTop = true }
            }
        }
    }

    // Новое достижение — праздничный снекбар на ближайшем итоге (бег, зал, степпер; не из истории).
    LaunchedEffect(Unit) {
        combine(nav.currentBackStackEntryFlow, achievementRepo.uncelebrated(), AchievementTracker.celebrateNext) { entry, list, next ->
            Triple(entry, list, next)
        }
            .collect { (entry, list, next) ->
                if (list.isEmpty()) return@collect
                val route = entry.destination.route
                // Сразу после «Сохранить» — на экране, куда она ушла с итога; иначе — на ближайшем свежем итоге.
                if (!isFreshSummary(route, entry.arguments) && !(next && route in CELEBRATE_AFTER_SAVE_ROUTE)) return@collect
                AchievementTracker.celebrateNext.value = false
                achievementRepo.markCelebrated(list.map { it.id })
                scope.launch {
                    snackbar.currentSnackbarData?.dismiss()
                    val result = snackbar.showSnackbar(
                        AchievementText.snackbar(list.map { it.title }), actionLabel = "Смотреть",
                        withDismissAction = true, duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) nav.navigate(Routes.achievements()) { launchSingleTop = true }
                }
            }
    }

    // Тренировка восстановлена при запуске приложения (или уже идёт) — сразу на экран бега.
    var runOpened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (runOpened) return@LaunchedEffect
        RunController.state.first { it != null && !it.finished }
        runOpened = true
        if (nav.currentDestination?.route != Routes.RUN) nav.navigate(Routes.RUN) { launchSingleTop = true }
    }

    // Тренировка записана («Стоп» на экране бега или дописанная при восстановлении после смерти процесса) —
    // поток после бега: комплекс упражнений из плана (с растяжкой), затем итог (правки 5, пункт 10), где бы ни
    // было приложение. Открывается только тренировка, итог которой ещё не показывался (метка в базе), поэтому
    // старая не откроется повторно, а законченная без приложения (активность убита) — откроется при запуске.
    var handledFinishId by rememberSaveable { mutableStateOf(-1L) }
    fun navigatePostRun(id: Long, set: ExerciseSet?, block: ExerciseSession?) {
        val route = nav.currentDestination?.route
        val onIt = (route == Routes.SUMMARY || route == Routes.EXERCISES) &&
            nav.currentBackStackEntry?.arguments?.getLong("runId") == id
        if (onIt) return
        val target = when (PostRunFlow.stepFor(block, PostRunFlow.exercisesDone(context, id))) {
            PostRunFlow.Step.EXERCISES -> Routes.exercises(id, set!!, toSummary = true)
            PostRunFlow.Step.SUMMARY -> Routes.summary(id)
        }
        val runInStack = runCatching { nav.getBackStackEntry(Routes.RUN) }.isSuccess
        nav.navigate(target) {
            if (runInStack) popUpTo(Routes.RUN) { inclusive = true }
        }
    }

    suspend fun openPostRunIfUnseen(id: Long) {
        if (id == handledFinishId) return
        handledFinishId = id // до первой приостановки: второй источник того же id сюда уже не пройдёт
        if (!repository.isSummaryPending(id)) return
        val set = repository.runPlan(id)?.exercises
        // Навигация — строго на главном потоке, после запросов к базе.
        // Блок с её настройками (правки 6): выключено всё — сразу итог.
        val block = postRunSession(repository, set, PostRunStore.load(context))
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) { navigatePostRun(id, set, block) }
    }

    // Тренировка закончена, пока приложения не было (или активность пересоздана с нуля), — её итог Олеся ещё
    // не видела: при запуске открываем поток после бега, чтобы она сделала упражнения и сама решила, сохранять ли.
    var unseenChecked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (unseenChecked) return@LaunchedEffect
        unseenChecked = true
        val id = repository.unseenFinishedId() ?: return@LaunchedEffect
        openPostRunIfUnseen(id)
    }
    LaunchedEffect(Unit) {
        RunController.lastFinishedRunId.collect { id ->
            if (id != null) openPostRunIfUnseen(id)
        }
    }

    // Ожидающее «Вернуть» (id удалённой тренировки и срок) переживает поворот и смену темы:
    // после пересоздания снекбар показывается снова на оставшееся время, по истечении — окончательное удаление.
    var undoRunId by rememberSaveable { mutableLongStateOf(-1L) }
    // Что ждёт «Вернуть»: UNDO_RUN, UNDO_GYM или UNDO_STEPPER (у бега, зала и степпера независимые id).
    var undoGym by rememberSaveable { mutableIntStateOf(UNDO_RUN) }
    var undoDeadlineMs by rememberSaveable { mutableLongStateOf(0L) }
    suspend fun restore(id: Long, kind: Int) = when (kind) {
        UNDO_GYM -> gymRepo.restoreSession(id)
        UNDO_STEPPER -> gymRepo.restoreStepperBlock(id)
        else -> repository.restoreRun(id)
    }
    suspend fun purge(id: Long, kind: Int) = when (kind) {
        UNDO_GYM -> gymRepo.purgeDeleted(id)
        UNDO_STEPPER -> gymRepo.purgeStepperBlock(id)
        else -> repository.purgeDeleted(id)
    }
    // Удалена запись истории [id] вида [kind]: снекбар «Вернуть»; вытесненная прежняя удаляется окончательно.
    suspend fun onDeleted(id: Long, kind: Int) {
        val previous = undoRunId
        val previousKind = undoGym
        undoDeadlineMs = System.currentTimeMillis() + UNDO_WINDOW_MS
        undoRunId = id
        undoGym = kind
        if (previous >= 0 && (previous != id || previousKind != kind)) purge(previous, previousKind)
    }
    LaunchedEffect(undoRunId, undoGym) {
        val id = undoRunId
        val gym = undoGym
        if (id < 0) return@LaunchedEffect
        val left = undoDeadlineMs - System.currentTimeMillis()
        snackbar.currentSnackbarData?.dismiss()
        val result = if (left <= 0) {
            null
        } else {
            withTimeoutOrNull(left) {
                snackbar.showSnackbar("Тренировка удалена", actionLabel = "Вернуть", duration = SnackbarDuration.Indefinite)
            }
        }
        if (result == SnackbarResult.ActionPerformed) restore(id, gym) else purge(id, gym)
        if (undoRunId == id && undoGym == gym) undoRunId = -1L
    }

    // Старт, отложенный до включения геолокации: повторяется, когда её включили через системный диалог.
    var pendingStart by remember { mutableStateOf<(() -> Unit)?>(null) }
    val enableLocation = rememberLocationEnabler {
        val retry = pendingStart
        pendingStart = null
        retry?.invoke()
    }

    fun startNow(queueItemId: Long?) {
        when (RunController.start(context, queueItemId)) {
            RunController.StartResult.STARTED -> {
                // Старт из предпросмотра: предпросмотр уходит из стека, «Назад» с бега — на главную.
                val fromPreview = runCatching { nav.getBackStackEntry(Routes.RUN_PREVIEW) }.isSuccess
                nav.navigate(Routes.RUN) {
                    launchSingleTop = true
                    if (fromPreview) popUpTo(Routes.RUN_PREVIEW) { inclusive = true }
                }
            }
            RunController.StartResult.LOCATION_OFF -> scope.launch {
                snackbar.currentSnackbarData?.dismiss()
                val result = snackbar.showSnackbar("Включи геолокацию", actionLabel = "Включить", withDismissAction = true)
                if (result == SnackbarResult.ActionPerformed) {
                    pendingStart = { startNow(queueItemId) }
                    enableLocation()
                }
            }
            RunController.StartResult.FAILED -> {
                val message = RunController.error.value ?: "Не удалось начать тренировку"
                RunController.clearError()
                scope.launch {
                    val result = snackbar.showSnackbar(message, actionLabel = "Настройки", withDismissAction = true)
                    if (result == SnackbarResult.ActionPerformed) nav.navigate(Routes.SETUP) { launchSingleTop = true }
                }
            }
        }
    }

    // Проверка перед стартом (правки 6): «только примерная геолокация» блокирует старт подсказкой; подсказка про
    // батарею / контроль активности HyperOS — один раз, старт не блокирует. −1 в preRunItem — «без плана».
    var preRun by rememberSaveable { mutableStateOf<PreRun?>(null) }
    var preRunItem by rememberSaveable { mutableLongStateOf(-1L) }
    fun tryStart(queueItemId: Long?) {
        val check = PreRunCheck.decide(
            LocationSource.locationAccess(context), LocationSource.batteryExempt(context), SetupPrefs.batteryHintShown(context),
        )
        if (check == PreRun.COARSE_ONLY || check == PreRun.BATTERY_HINT) {
            if (check == PreRun.BATTERY_HINT) SetupPrefs.markBatteryHintShown(context)
            preRunItem = queueItemId ?: -1L
            preRun = check
        } else {
            startNow(queueItemId)
        }
    }
    PreRunDialog(preRun, onClose = { preRun = null }, onStart = { preRun = null; startNow(preRunItem.takeIf { it >= 0 }) })

    // Экран не гаснет, пока приложение открыто (кроме экрана бега) — настройка «Не гасить экран».
    KeepScreenAwake(nav)
    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
        NavHost(nav, startDestination = start) {
            gymM3Routes(nav, scope, openSession = { id ->
                nav.navigate(Routes.gym(id)) { popUpTo(GymM3Routes.PREVIEW) { inclusive = true } }
            })
            composable(Routes.HOME) {
                val runState by RunController.state.collectAsState()
                val achievementsBadge by remember { achievementRepo.unseenCount() }.collectAsState(initial = 0)
                val queue by repository.queue().collectAsState(initial = emptyList())
                val activeItemId by remember { repository.activeQueueItemId() }.collectAsState(initial = null)
                val history by repository.history().collectAsState(initial = emptyList())
                val week = remember(history) { weekStats(history, System.currentTimeMillis()) }
                // Плитки «Бег» за 7 дней: км, время бега, подходы круговой (журнал упражнений).
                val logVersion by ExerciseLog.version.collectAsState()
                val runTiles = remember(history, logVersion) { runWeekTiles(history, ExerciseLog.load(context), System.currentTimeMillis()) }
                val pending = queue.filter { it.doneWorkoutId == null }
                val postRun = rememberPostRunSettings()
                // Карточка обещает комплекс, только если он и правда будет (свой набор, выключатели — правки 6).
                val rounds by produceState<Map<ExerciseSet, Int>>(emptyMap(), pending.map { it.plan.exercises }, postRun) {
                    value = ExerciseSet.entries.mapNotNull { set ->
                        postRunSession(repository, set, postRun)?.takeIf(PostRun::hasExercises)?.let { set to it.rounds }
                    }.toMap()
                }
                // Вкладки главной: набор — из настроек («Мои тренировки»), выбранная — из прошлого раза.
                val enabledTabs = remember { HomePrefs.enabledTabs(context) }
                var homeTab by remember { mutableStateOf(HomePrefs.tab(context)) }
                LaunchedEffect(Unit) {
                    HomeTabRequest.request.collect { tab ->
                        if (tab != null) {
                            homeTab = HomeTabs.resolve(tab, enabledTabs)
                            HomeTabRequest.request.value = null
                        }
                    }
                }
                val programs by remember { gymRepo.programs() }.collectAsState(initial = emptyList())
                val lastDone by remember { gymRepo.lastDone() }.collectAsState(initial = emptyMap())
                val activeGym by remember { gymRepo.activeSession() }.collectAsState(initial = null)
                val activeGymId = activeGym?.id
                val activeSets by remember(activeGymId) {
                    if (activeGymId == null) flowOf(emptyList()) else gymRepo.setsFlow(activeGymId)
                }.collectAsState(initial = emptyList())
                // Забытая (старше 6 ч) тренировка закрывается сама по правилу 50%.
                LaunchedEffect(Unit) { gymRepo.closeStale() }
                // Сводка «за 7 дней» (и прошлые 7 для сравнения); окно пересобирается со сменой дня.
                val weekInput by remember(LocalDate.now()) {
                    gymRepo.weekInput(System.currentTimeMillis() - 2 * WEEK_MS - DAY_SLACK_MS)
                }.collectAsState(initial = emptyList<WeekSession>() to emptyList<WeekStepper>())
                var askNewProgram by rememberSaveable { mutableStateOf(false) }
                val stepperProgress by remember { gymRepo.stepperProgressFlow() }.collectAsState(initial = null)
                val pulseMissing by remember { gymRepo.stepperWithoutPulse() }.collectAsState(initial = null)
                val stepperBlocks by remember { gymRepo.stepperHistory() }.collectAsState(initial = emptyList())
                val stepperRunning by StepperRun.active.collectAsState()
                val catalog by produceState(emptyMap<String, CatalogExercise>(), programs) { value = gymRepo.catalog() }
                val zone = remember { ZoneId.systemDefault() }
                val today = LocalDate.now(zone)
                // Пустая (только что созданная) программа тренировкой дня не бывает.
                val todayId = GymRules.todayProgramOf(today.dayOfWeek, programs, lastDone)
                // Тикает раз в 15 с: «идёт 34 мин» у идущей тренировки зала.
                val tick by rememberNow(15_000L)
                val nowMs = tick
                val gymPauses by remember { com.olesya.intervalrun.gym.GymPause.state(context) }.collectAsState()
                val activeCard = activeGym?.let { a ->
                    // «идёт 34 мин» — без времени пауз: начало отсчёта сдвигается на их сумму.
                    val paused = gymPauses?.takeIf { it.sessionId == a.id }?.beforeMs(nowMs) ?: 0L
                    ActiveGym(a.plan.programId, a.programName, GymRules.strengthSets(activeSets).size, GymFormat.time(a.startedAtMs, zone), a.startedAtMs + paused)
                }
                val continueGym = { activeGymId?.let { nav.navigate(Routes.gym(it)) { launchSingleTop = true } }; Unit }
                HomeScreen(
                    runTabTop = activeCard?.let { a -> { ActiveGymBanner(a, nowMs, onContinue = continueGym) } },
                    items = pending,
                    exerciseRounds = { rounds[it] },
                    // «Начать» и тап по карточке — предпросмотр; GPS и запись — только из него.
                    onStart = { nav.navigate(Routes.runPreview(it)) { launchSingleTop = true } },
                    runTiles = runTiles,
                    onSkipLight = { id -> scope.launch { repository.skipLight(id) } },
                    onFreeRun = { tryStart(null) },
                    onHistory = { nav.navigate(Routes.HISTORY) },
                    onPlan = { nav.navigate(Routes.PLAN) },
                    onSettings = { nav.navigate(Routes.SETUP) { launchSingleTop = true } },
                    activeRun = runState?.let { !it.finished } == true,
                    activeItemId = activeItemId,
                    onReturnToRun = { nav.navigate(Routes.RUN) { launchSingleTop = true } },
                    weekStats = week,
                    tab = homeTab,
                    enabledTabs = enabledTabs,
                    onSelectTab = { homeTab = it; HomePrefs.setTab(context, it) },
                    gymTiles = gymWeekTiles(gymWeekStats(weekInput.first, weekInput.second, nowMs)),
                    stepperTiles = stepperWeekTiles(weekInput.first, weekInput.second, nowMs),
                    onStepperProgram = { nav.navigate(Routes.stepperProgram()) { launchSingleTop = true } },
                    onStepperOwn = { nav.navigate(Routes.stepperProgram(own = true)) { launchSingleTop = true } },
                    stepperTab = {
                        StepperHomeContent(
                            progress = stepperProgress,
                            blocks = stepperBlocks,
                            running = stepperRunning != null,
                            trialFirst = remember { com.olesya.intervalrun.ui.setup.StepperPrefs.trialFirst(context) },
                            onStart = { nav.navigate(Routes.STEPPER_SOLO) { launchSingleTop = true } },
                            onProgram = { nav.navigate(Routes.stepperProgram()) { launchSingleTop = true } },
                            onOpenBlock = { id -> nav.navigate(Routes.stepperAfter(id, view = true)) { launchSingleTop = true } },
                            pulseMissing = pulseMissing?.let { b -> "Степпер ${GymFormat.dayHeader(b.startedAtMs, zone)} — пульс не внесён" },
                            onEnterPulse = {
                                pulseMissing?.let { b -> nav.navigate(Routes.stepperAfter(b.id, view = true)) { launchSingleTop = true } }
                            },
                            onAllHistory = { nav.navigate(Routes.HISTORY) },
                            zone = zone,
                        )
                    },
                    onGymNew = { askNewProgram = true },
                    onGymPrograms = { nav.navigate(GymM3Routes.PROGRAMS) { launchSingleTop = true } },
                    onAchievements = { nav.navigate(Routes.achievements()) { launchSingleTop = true } },
                    achievementsBadge = achievementsBadge,
                    gymTab = {
                        GymHomeContent(
                            programs = programs,
                            todayId = todayId,
                            weekdayName = GymFormat.weekday(today.dayOfWeek),
                            since = { id ->
                                GymRules.since(lastDone[id]?.let { HistoryDates.localDate(it, zone).toEpochDay() }, today.toEpochDay())
                            },
                            catalog = catalog,
                            active = activeCard,
                            nowMs = nowMs,
                            // «Начать» — сначала экран «перед стартом»; тренировку начинает его «Начать тренировку».
                            onStart = { pid -> nav.navigate(GymM3Routes.preview(pid)) { launchSingleTop = true } },
                            onContinue = continueGym,
                            // «Завершить» на главной — тот же путь, что из списка: растяжка, затем «Завершить тренировку?».
                            onFinishActive = {
                                activeGymId?.let { id ->
                                    nav.navigate(Routes.gymStretch(id)) { launchSingleTop = true }
                                }
                            },
                            onDeleteActive = {
                                activeGymId?.let { id ->
                                    scope.launch {
                                        gymRepo.discardActive(id)
                                        GymTimer.skip()
                                    }
                                }
                            },
                            onEditProgram = { nav.navigate(GymM3Routes.program(it)) { launchSingleTop = true } },
                            // Смена программы — только экран «перед стартом»: текущая закрывается (правило 50%) лишь по
                            // «Начать тренировку» там; «Назад» с превью её не теряет.
                            onSwitch = { pid -> nav.navigate(GymM3Routes.preview(pid)) { launchSingleTop = true } },
                        )
                    },
                )
                if (askNewProgram) {
                    NewProgramDialog(
                        onDismiss = { askNewProgram = false },
                        onCreate = { name ->
                            askNewProgram = false
                            scope.launch { gymEditRepo.createProgram(name)?.let { nav.navigate(GymM3Routes.program(it)) } }
                        },
                    )
                }
            }
            composable(Routes.GYM, listOf(navArgument("sessionId") { type = NavType.LongType })) { entry ->
                val id = entry.arguments?.getLong("sessionId") ?: return@composable
                GymWorkoutRoute(
                    id = id,
                    repo = gymRepo,
                    scope = scope,
                    onBack = { backHome(nav) },
                    onOpen = { nav.navigate(Routes.gymEx(id, it)) },
                    onSummary = { nav.navigate(Routes.gymSummary(id)) { popUpTo(Routes.GYM) { inclusive = true } } },
                    // «Завершить» в списке — страница заминки (последняя в свайпе), с неё — «Завершить тренировку?».
                    onStretch = { nav.navigate(Routes.gymEx(id, com.olesya.intervalrun.domain.gym.GymPages.COOLDOWN_INDEX)) { launchSingleTop = true } },
                    onInfo = { nav.navigate(GymM3Routes.info(it)) { launchSingleTop = true } },
                    onStepper = if (com.olesya.intervalrun.ui.home.HomeTab.STEPPER in com.olesya.intervalrun.ui.home.HomePrefs.enabledTabs(context)) {
                        { nav.navigate(Routes.STEPPER_SOLO) { launchSingleTop = true } }
                    } else {
                        null
                    },
                )
            }
            composable(Routes.GYM_STRETCH, listOf(navArgument("sessionId") { type = NavType.LongType })) { entry ->
                val id = entry.arguments?.getLong("sessionId") ?: return@composable
                GymStretchRoute(
                    id = id, repo = gymRepo, scope = scope, voice = voice,
                    onList = {
                        if (!nav.popBackStack(Routes.GYM, inclusive = false)) {
                            nav.navigate(Routes.gym(id)) { popUpTo(Routes.GYM_STRETCH) { inclusive = true } }
                        }
                    },
                    onSummary = {
                        nav.navigate(Routes.gymSummary(id)) {
                            popUpTo(Routes.GYM) { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                )
            }
            composable(Routes.ONBOARDING) {
                com.olesya.intervalrun.ui.onboarding.OnboardingRoute(
                    onFinished = { nav.navigate(Routes.HOME) { popUpTo(Routes.ONBOARDING) { inclusive = true } } },
                )
            }
            composable(Routes.STEPPER_SOLO) {
                StepperRoute(
                    repo = gymRepo, context = context, onBack = { backHome(nav) },
                    trialFirst = remember { com.olesya.intervalrun.ui.setup.StepperPrefs.trialFirst(context) },
                    onProgram = { nav.navigate(Routes.stepperProgram()) { launchSingleTop = true } },
                )
            }
            composable(
                Routes.STEPPER_PROGRAM,
                listOf(navArgument("own") { type = NavType.BoolType; defaultValue = false }),
            ) { entry ->
                com.olesya.intervalrun.ui.gym.StepperProgramRoute(
                    repo = gymRepo, onBack = { nav.popBackStack() },
                    scrollToOwn = entry.arguments?.getBoolean("own") ?: false,
                    // «Подобрать уровень»: пробный блок «Не знаю» на экране «Только степпер»; уже идущий блок — просто открывается.
                    onFindLevel = {
                        StepperRun.start(context, com.olesya.intervalrun.domain.gym.stepper.StepperTrial.plan)
                        nav.navigate(Routes.STEPPER_SOLO) { launchSingleTop = true }
                    },
                )
            }
            composable(
                Routes.STEPPER_AFTER,
                listOf(
                    navArgument("blockId") { type = NavType.LongType },
                    navArgument("view") { type = NavType.BoolType; defaultValue = false },
                ),
            ) { entry ->
                val blockId = entry.arguments?.getLong("blockId") ?: return@composable
                val view = entry.arguments?.getBoolean("view") ?: false
                StepperAfterRoute(
                    blockId = blockId,
                    readOnly = view,
                    repo = gymRepo,
                    scope = scope,
                    onOpenSettings = { nav.navigate(Routes.SETUP) { launchSingleTop = true } },
                    onOpenAchievement = { nav.navigate(Routes.achievements(it)) { launchSingleTop = true } },
                    afterSave = { AchievementTracker.refreshNow(context) },
                    onLeave = {
                        if (view) {
                            if (!nav.popBackStack()) backHome(nav)
                        } else {
                            backHome(nav)
                            // Блок был посреди тренировки зала (она на паузе) — сразу обратно к ней.
                            com.olesya.intervalrun.gym.GymPause.pausedSession(context)?.let { paused ->
                                scope.launch {
                                    if (gymRepo.activeSession().first()?.id == paused) nav.navigate(Routes.gym(paused)) { launchSingleTop = true }
                                }
                            }
                        }
                    },
                )
            }
            composable(
                Routes.GYM_EX,
                listOf(navArgument("sessionId") { type = NavType.LongType }, navArgument("index") { type = NavType.IntType }),
            ) { entry ->
                val id = entry.arguments?.getLong("sessionId") ?: return@composable
                val index = entry.arguments?.getInt("index") ?: 0
                GymExerciseRoute(
                    id = id,
                    index = index,
                    repo = gymRepo,
                    scope = scope,
                    context = context,
                    onBack = { if (!nav.popBackStack()) nav.navigate(Routes.gym(id)) },
                    onSetDeleted = { set ->
                        // scope навхоста: «Вернуть» работает, даже если Олеся ушла с экрана упражнения.
                        scope.launch {
                            snackbar.currentSnackbarData?.dismiss()
                            val result = withTimeoutOrNull(UNDO_WINDOW_MS) {
                                snackbar.showSnackbar("Подход удалён", actionLabel = "Вернуть", duration = SnackbarDuration.Indefinite)
                            }
                            if (result == SnackbarResult.ActionPerformed) gymRepo.restoreSet(id, set)
                        }
                    },
                    voice = voice,
                    onChart = { nav.navigate(GymM3Routes.chart(it)) },
                    onSummary = {
                        nav.navigate(Routes.gymSummary(id)) {
                            popUpTo(Routes.GYM) { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                    // Техника — поверх свайпа: «Назад» возвращает на ту же страницу.
                    onInfo = { nav.navigate(GymM3Routes.info(it)) { launchSingleTop = true } },
                )
            }
            composable(
                Routes.GYM_SUMMARY,
                listOf(
                    navArgument("sessionId") { type = NavType.LongType },
                    navArgument("fromHistory") { type = NavType.BoolType; defaultValue = false },
                ),
            ) { entry ->
                val id = entry.arguments?.getLong("sessionId") ?: return@composable
                val fromHistory = entry.arguments?.getBoolean("fromHistory") ?: false
                GymSummaryRoute(
                    id = id,
                    fromHistory = fromHistory,
                    repo = gymRepo,
                    scope = scope,
                    onLeave = { if (fromHistory) { if (!nav.popBackStack()) backHome(nav) } else backHome(nav) },
                    afterSave = { AchievementTracker.refreshNow(context) },
                    onOpenExercise = { nav.navigate(GymM3Routes.info(it)) { launchSingleTop = true } },
                    onOpenSettings = { nav.navigate(Routes.SETUP) { launchSingleTop = true } },
                    onOpenAchievement = { nav.navigate(Routes.achievements(it)) { launchSingleTop = true } },
                )
            }
            composable(Routes.SETUP) {
                SetupScreen(
                    onDone = {
                        SetupPrefs.markDone(context)
                        if (!nav.popBackStack(Routes.HOME, inclusive = false)) {
                            nav.navigate(Routes.HOME) { popUpTo(Routes.SETUP) { inclusive = true } }
                        }
                    },
                    onDebugRunStarted = { nav.navigate(Routes.RUN) { launchSingleTop = true } },
                    // Первый запуск (настройка — стартовый экран, назад некуда): кнопки «Назад» нет.
                    onBack = if (nav.previousBackStackEntry != null) ({ nav.popBackStack() }) else null,
                    onReminders = { nav.navigate(Routes.REMINDERS) { launchSingleTop = true } },
                    onPostRun = { nav.navigate(Routes.postRunEdit(ExerciseSet.STRENGTH)) { launchSingleTop = true } },
                    onHeartRate = { nav.navigate(Routes.HEART_RATE) { launchSingleTop = true } },
                )
            }
            composable(Routes.HEART_RATE) {
                com.olesya.intervalrun.ui.setup.HrSettingsRoute(onBack = { if (!nav.popBackStack()) backHome(nav) })
            }
            composable(
                Routes.ACHIEVEMENTS,
                listOf(navArgument("focus") { type = NavType.StringType; nullable = true; defaultValue = null }),
            ) { entry ->
                AchievementsRoute(
                    achievementRepo,
                    onBack = { if (!nav.popBackStack()) backHome(nav) },
                    focus = entry.arguments?.getString("focus"),
                )
            }
            composable(
                Routes.POST_RUN_EDIT,
                listOf(navArgument("set") { type = NavType.StringType; defaultValue = ExerciseSet.STRENGTH.name }),
            ) { entry ->
                val set = ExerciseSet.entries.firstOrNull { it.name == entry.arguments?.getString("set") } ?: ExerciseSet.STRENGTH
                PostRunEditorRoute(set, repository, gymRepo, onBack = { if (!nav.popBackStack()) backHome(nav) })
            }
            composable(Routes.REMINDERS) {
                RemindersRoute(onBack = { if (!nav.popBackStack()) backHome(nav) })
            }
            composable(Routes.RUN_PREVIEW, listOf(navArgument("itemId") { type = NavType.LongType })) { entry ->
                val itemId = entry.arguments?.getLong("itemId") ?: return@composable
                val queue by remember { repository.queue() }.collectAsState(initial = null)
                val item = queue?.firstOrNull { it.id == itemId && it.doneWorkoutId == null }
                if (queue != null && item == null) {
                    LaunchedEffect(Unit) { if (!nav.popBackStack()) backHome(nav) }
                    return@composable
                }
                if (item == null) return@composable
                // GPS прогревается уже на предпросмотре: к «Начать тренировку» первая точка обычно готова (13b).
                GpsWarmup()
                val set = item.plan.exercises
                val postRun = rememberPostRunSettings()
                val session by produceState<ExerciseSession?>(null, set, postRun) {
                    value = postRunSession(repository, set, postRun)
                }
                RunPreviewScreen(
                    plan = item.plan,
                    exercises = session,
                    setLabel = set?.label(),
                    onBack = { if (!nav.popBackStack()) backHome(nav) },
                    onStart = { tryStart(itemId) },
                )
            }
            composable(Routes.RUN) {
                val state by RunController.state.collectAsState()
                val plan by RunController.plan.collectAsState()
                val error by RunController.error.collectAsState()
                val runSet = plan?.exercises
                val postRun = rememberPostRunSettings()
                val runSession by produceState<ExerciseSession?>(null, runSet, postRun) {
                    value = postRunSession(repository, runSet, postRun)
                }
                val runPhotoSnackbar = remember { SnackbarHostState() }
                val activeRunId by RunController.activeRunId.collectAsState()
                val takeRunPhoto = com.olesya.intervalrun.photo.rememberPhotoCapture(com.olesya.intervalrun.data.PhotoKind.RUN, activeRunId) {
                    runPhotoSnackbar.showSnackbar(it, duration = SnackbarDuration.Short)
                }
                RunScreen(
                    onPhoto = takeRunPhoto,
                    snackbar = runPhotoSnackbar,
                    plan = plan,
                    exercises = runSession,
                    setLabel = runSet?.label(),
                    state = state,
                    segments = remember(plan) { plan?.segments().orEmpty() },
                    planType = plan?.type,
                    error = error,
                    onPause = RunController::pause,
                    onResume = RunController::resume,
                    onFinish = { if (RunController.finish() == null) backHome(nav) },
                    onHome = {
                        RunController.clearError()
                        backHome(nav)
                    },
                )
            }
            composable(
                Routes.SUMMARY,
                listOf(
                    navArgument("runId") { type = NavType.LongType },
                    navArgument("fromHistory") { type = NavType.BoolType; defaultValue = false },
                ),
            ) { entry ->
                val runId = entry.arguments?.getLong("runId") ?: return@composable
                val fromHistory = entry.arguments?.getBoolean("fromHistory") ?: false
                SummaryRoute(
                    runId = runId,
                    fromHistory = fromHistory,
                    repository = repository,
                    voice = voice,
                    onHome = { backHome(nav) },
                    onBack = { if (!nav.popBackStack()) backHome(nav) },
                    // Только «по кнопке» (лёгкая, без плана): комплекс из плана уже был до итога.
                    onExercises = { set ->
                        nav.navigate(Routes.exercises(runId, set)) {
                            popUpTo(Routes.SUMMARY) { inclusive = true }
                        }
                    },
                    // scope навхоста живёт дольше экрана итога — удаление не оборвётся при уходе.
                    onDiscard = { scope.launch { repository.discardRun(runId) } },
                    afterSave = { AchievementTracker.refreshNow(context) },
                    onOpenSettings = { nav.navigate(Routes.SETUP) { launchSingleTop = true } },
                    onOpenAchievement = { nav.navigate(Routes.achievements(it)) { launchSingleTop = true } },
                )
            }
            composable(
                Routes.EXERCISES,
                listOf(
                    navArgument("runId") { type = NavType.LongType },
                    navArgument("set") { type = NavType.StringType; defaultValue = ExerciseSet.STRENGTH.name },
                    navArgument("toSummary") { type = NavType.BoolType; defaultValue = false },
                ),
            ) { entry ->
                val set = ExerciseSet.entries.firstOrNull { it.name == entry.arguments?.getString("set") } ?: ExerciseSet.STRENGTH
                val runId = entry.arguments?.getLong("runId") ?: -1L
                val toSummary = entry.arguments?.getBoolean("toSummary") ?: false
                ExercisesRoute(
                    set, repository, voice,
                    onEdit = { nav.navigate(Routes.postRunEdit(set)) { launchSingleTop = true } },
                    toSummary = toSummary,
                    onEnded = { if (toSummary) PostRunFlow.markExercisesDone(context, runId) },
                    onLeave = {
                        if (toSummary) {
                            PostRunFlow.markExercisesDone(context, runId)
                            nav.navigate(Routes.summary(runId)) { popUpTo(Routes.EXERCISES) { inclusive = true } }
                        } else {
                            backHome(nav)
                        }
                    },
                )
            }
            composable(Routes.PLAN) {
                val queue by repository.queue().collectAsState(initial = emptyList())
                val history by repository.history().collectAsState(initial = emptyList())
                val activeItemId by remember { repository.activeQueueItemId() }.collectAsState(initial = null)
                PlanScreen(
                    items = queue,
                    activeItemId = activeItemId,
                    doneStartedAtMs = remember(history) { history.associate { it.id to it.startedAtMs } },
                    onBack = { nav.popBackStack() },
                    onOpenPending = { nav.navigate(Routes.planEdit(it)) },
                    onOpenDone = { nav.navigate(Routes.summary(it, fromHistory = true)) },
                    onAdd = { nav.navigate(Routes.planNew(it)) },
                    onMove = { id, to -> scope.launch { repository.movePending(id, to) } },
                )
            }
            composable(
                Routes.PLAN_EDIT,
                listOf(
                    navArgument("id") { type = NavType.LongType },
                    navArgument("type") { type = NavType.StringType; defaultValue = WorkoutType.EASY.name },
                ),
            ) { entry ->
                val id = entry.arguments?.getLong("id") ?: -1L
                val newType = WorkoutType.entries.firstOrNull { it.name == entry.arguments?.getString("type") } ?: WorkoutType.EASY
                // Исходный элемент берём один раз: после сохранения очередь пересоберётся, а редактор уже закроется.
                val loaded by produceState<Pair<Boolean, QueueItem?>>(false to null, id) {
                    // Элемент, на котором идёт тренировка, не редактируется (null → экран закроется).
                    val editable = id >= 0 && repository.activeQueueItemId().first() != id
                    value = true to if (editable) repository.queue().first().firstOrNull { it.id == id && it.doneWorkoutId == null } else null
                }
                if (!loaded.first) return@composable
                val item = loaded.second
                if (id >= 0 && item == null) {
                    LaunchedEffect(Unit) { nav.popBackStack() }
                    return@composable
                }
                EditWorkoutScreen(
                    initial = item?.plan ?: defaultPlan(newType),
                    isNew = item == null,
                    onPostRun = { set -> nav.navigate(Routes.postRunEdit(set)) { launchSingleTop = true } },
                    onBack = { nav.popBackStack() },
                    onSave = { plan ->
                        scope.launch {
                            if (item != null) {
                                repository.editQueueItem(applyEdit(item, plan))
                            } else {
                                repository.addQueueItem(plan, insertAfterId(repository.queue().first()))
                            }
                            nav.popBackStack()
                        }
                    },
                )
            }
            composable(Routes.HISTORY) {
                val history by repository.history().collectAsState(initial = emptyList())
                val gymHistory by remember { gymRepo.history() }.collectAsState(initial = emptyList())
                val stepperHistory by remember { gymRepo.stepperHistory() }.collectAsState(initial = emptyList())
                HistoryScreen(
                    initialFilter = remember { HistoryPrefs.filter(context) },
                    onFilterChange = { HistoryPrefs.setFilter(context, it) },
                    runs = history,
                    gym = gymHistory,
                    onOpenGym = { nav.navigate(Routes.gymSummary(it, fromHistory = true)) },
                    onDeleteGym = { id ->
                        scope.launch { if (gymRepo.deleteSession(id)) onDeleted(id, UNDO_GYM) }
                    },
                    stepper = stepperHistory,
                    onOpenStepper = { nav.navigate(Routes.stepperAfter(it, view = true)) },
                    onDeleteStepper = { id ->
                        scope.launch { if (gymRepo.deleteStepperBlock(id)) onDeleted(id, UNDO_STEPPER) }
                    },
                    onBack = { nav.popBackStack() },
                    onOpenRun = { nav.navigate(Routes.summary(it, fromHistory = true)) },
                    // scope навхоста: «Вернуть» работает, даже если Олеся уже ушла из истории.
                    onDelete = { id ->
                        scope.launch { if (repository.deleteRun(id)) onDeleted(id, UNDO_RUN) }
                    },
                )
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(16.dp))
    }
}

/** Экраны, с которых тап по напоминанию не уводит: идущая тренировка, итоги, правки. Вкладка запомнится. */
private val REMINDER_KEEPS_ROUTE = setOf(
    Routes.RUN, Routes.SUMMARY, Routes.EXERCISES, Routes.PLAN_EDIT, Routes.GYM, Routes.GYM_EX, Routes.GYM_SUMMARY,
    Routes.GYM_STRETCH, Routes.STEPPER_SOLO, Routes.STEPPER_AFTER, Routes.STEPPER_PROGRAM, Routes.SETUP, GymM3Routes.PROGRAM,
    GymM3Routes.INFO,
)

/** Экраны, с которых тап по уведомлению «Достижения» не уводит: идущая тренировка. */
private val ACHIEVEMENTS_KEEPS_ROUTE = setOf(
    Routes.RUN, Routes.GYM, Routes.GYM_EX, Routes.GYM_STRETCH, Routes.STEPPER_SOLO, Routes.ACHIEVEMENTS,
    GymM3Routes.INFO,
)

/** Куда уводит «Сохранить» с итога / ответ степпера: здесь празднуем сразу. */
private val CELEBRATE_AFTER_SAVE_ROUTE = setOf(Routes.HOME, Routes.EXERCISES, Routes.HISTORY, Routes.GYM, Routes.PLAN)

/** Итог только что законченной тренировки (не открытый из истории): здесь празднуем новое достижение. */
internal fun isFreshSummary(route: String?, args: android.os.Bundle?): Boolean = when (route) {
    Routes.SUMMARY, Routes.GYM_SUMMARY -> args?.getBoolean("fromHistory", false) != true
    Routes.STEPPER_AFTER -> args?.getBoolean("view", false) != true
    else -> false
}

/** Запас окна сводки зала: данные берутся чуть раньше 14 дней, чтобы тикающее «сейчас» не обрезало край. */
private const val DAY_SLACK_MS = 24L * 60 * 60 * 1000

/** Сколько живёт снекбар «Тренировка удалена» с «Вернуть». */
private const val UNDO_WINDOW_MS = 5_000L

private const val UNDO_RUN = 0
private const val UNDO_GYM = 1
private const val UNDO_STEPPER = 2

private fun backHome(nav: NavHostController) {
    if (!nav.popBackStack(Routes.HOME, inclusive = false)) nav.navigate(Routes.HOME)
}
