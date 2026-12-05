package com.olesya.intervalrun.ui.gym

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import com.olesya.intervalrun.data.GymRepository
import com.olesya.intervalrun.data.GymSession
import com.olesya.intervalrun.data.GymSummary
import com.olesya.intervalrun.domain.gym.CatalogExercise
import com.olesya.intervalrun.domain.gym.GymSet
import com.olesya.intervalrun.domain.gym.TimedCue
import com.olesya.intervalrun.domain.voice.Phrases
import com.olesya.intervalrun.domain.voice.VoiceQueue
import com.olesya.intervalrun.gym.GymTimer
import com.olesya.intervalrun.gym.WarmupTimer
import com.olesya.intervalrun.gym.Haptics
import com.olesya.intervalrun.gym.StepperRun
import com.olesya.intervalrun.domain.gym.stepper.StepperBlock
import com.olesya.intervalrun.domain.gym.stepper.StepperText
import com.olesya.intervalrun.domain.gym.stepper.planFor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.olesya.intervalrun.domain.gym.GymFlow
import com.olesya.intervalrun.domain.gym.GymPage
import com.olesya.intervalrun.domain.gym.GymPages
import com.olesya.intervalrun.domain.gym.GymRules

/** Текущее время, обновляемое каждые [periodMs] (для таймеров на экране). */
@Composable
fun rememberNow(periodMs: Long = 250L): State<Long> = produceState(System.currentTimeMillis(), periodMs) {
    while (true) {
        value = System.currentTimeMillis()
        delay(periodMs)
    }
}

/** Значение потока, отличающее «ещё не загружено» (null) от загруженного null. */
private class Loaded<T>(val value: T)

@Composable
private fun rememberSession(repo: GymRepository, id: Long): Loaded<GymSession?>? {
    val s by remember(id) { repo.sessionFlow(id).map { Loaded(it) } }.collectAsState(initial = null)
    return s
}

@Composable
private fun rememberCatalog(repo: GymRepository): Map<String, CatalogExercise> {
    val c by produceState(emptyMap<String, CatalogExercise>()) { value = repo.catalog() }
    return c
}

/** Экран тренировки, привязанный к базе и таймеру. [scope] — долгоживущий (навхоста): запись не обрывается уходом с экрана. */
@Composable
fun GymWorkoutRoute(
    id: Long,
    repo: GymRepository,
    scope: CoroutineScope,
    onBack: () -> Unit,
    onOpen: (Int) -> Unit,
    onSummary: () -> Unit,
    /** «Завершить» в списке — экран растяжки, затем вопрос «Завершить тренировку?». */
    onStretch: () -> Unit,
    /** Экран техники упражнения (id каталога); null — без перехода. */
    onInfo: ((String) -> Unit)? = null,
    /** «Степпер» на полоске паузы: блок степпера посреди тренировки; null — кнопки нет. */
    onStepper: (() -> Unit)? = null,
) {
    val loaded = rememberSession(repo, id) ?: return
    val session = loaded.value
    val pauseContext = androidx.compose.ui.platform.LocalContext.current
    val pauseState by remember { com.olesya.intervalrun.gym.GymPause.state(pauseContext) }.collectAsState()
    LaunchedEffect(session == null, session?.finished) {
        when {
            session == null -> onBack()
            // Завершена не отсюда (устаревший экран в стеке) — сразу к итогу.
            session.finished -> onSummary()
        }
    }
    if (session == null || session.finished) return
    com.olesya.intervalrun.ui.hr.GymHrEffect(session)
    val sets by remember(id) { repo.setsFlow(id) }.collectAsState(initial = emptyList())
    val rest by GymTimer.state.collectAsState()
    val now by rememberNow()
    val catalog = rememberCatalog(repo)
    var swapIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    swapIndex?.let { i ->
        ExerciseSwapHost(id, i, session.plan, sets, catalog, repo, scope, onDismiss = { swapIndex = null })
    }
    val photoSnackbar = remember { androidx.compose.material3.SnackbarHostState() }
    val takePhoto = com.olesya.intervalrun.photo.rememberPhotoCapture(com.olesya.intervalrun.data.PhotoKind.GYM, id) {
        photoSnackbar.showSnackbar(it, duration = androidx.compose.material3.SnackbarDuration.Short)
    }
    GymWorkoutScreen(
        onPhoto = takePhoto,
        snackbar = photoSnackbar,
        session = session,
        sets = sets,
        catalog = catalog,
        nowMs = now,
        rest = rest,
        onBack = onBack,
        onOpen = onOpen,
        onFinish = onStretch,
        onRestAdd = GymTimer::add,
        onRestSkip = GymTimer::skip,
        onMove = rememberSessionMove(id, scope),
        onSwap = { swapIndex = it },
        onInfo = onInfo,
        pauses = pauseState?.takeIf { it.sessionId == id },
        onPause = { com.olesya.intervalrun.gym.GymPause.pause(pauseContext, id) },
        onResume = { com.olesya.intervalrun.gym.GymPause.resume(pauseContext, id) },
        onStepper = onStepper,
    )
}

/**
 * Упражнения тренировки листаются свайпом (пейджер по порядку тренировки, кнопки «‹ / ›» тоже листают).
 * После последнего запланированного подхода — само дальше ([GymFlow]): следующее упражнение,
 * растяжка (всё записано) или список; отдых при этом идёт.
 */
@Composable
fun GymExerciseRoute(
    id: Long,
    index: Int,
    repo: GymRepository,
    scope: CoroutineScope,
    context: Context,
    onBack: () -> Unit,
    /** Подход удалён — показать «Вернуть». */
    onSetDeleted: (GymSet) -> Unit,
    /** Голос для отсчёта упражнения на время (с приглушением музыки). */
    voice: VoiceQueue,
    /** «График ›» упражнения (id каталога). */
    onChart: ((String) -> Unit)? = null,
    /** «Завершить» на странице заминки — тренировка закрыта, к итогу. */
    onSummary: () -> Unit = {},
    /** Экран техники упражнения (id каталога); null — без перехода. */
    onInfo: ((String) -> Unit)? = null,
) {
    val loaded = rememberSession(repo, id) ?: return
    val session = loaded.value
    val all = session?.plan?.all.orEmpty()
    LaunchedEffect(session == null || all.isEmpty()) { if (session == null || all.isEmpty()) onBack() }
    if (session == null || all.isEmpty()) return
    // Открыто упражнение (или разминка, заминка) — тренировка продолжается: пауза снимается сама.
    LaunchedEffect(id) { com.olesya.intervalrun.gym.GymPause.resume(context, id) }
    com.olesya.intervalrun.ui.hr.GymHrEffect(session)
    val sets by remember(id) { repo.setsFlow(id) }.collectAsState(initial = emptyList())
    val catalog = rememberCatalog(repo)
    val rest by GymTimer.state.collectAsState()
    val warmup by WarmupTimer.state.collectAsState()
    val cooldown by com.olesya.intervalrun.gym.CooldownTimer.state.collectAsState()
    val now by rememberNow()
    // Страницы — ровно строки списка тренировки ([GymPages]).
    val pages = GymPages.of(session.plan)
    val start = if (index == GymPages.WARMUP_INDEX || index == GymPages.COOLDOWN_INDEX) index else index.coerceIn(0, all.lastIndex)
    val pager = rememberPagerState(initialPage = GymPages.pageOf(session.plan, start)) { pages.size }
    val ui = rememberCoroutineScope()
    var swapIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    swapIndex?.let { i ->
        ExerciseSwapHost(id, i, session.plan, sets, catalog, repo, scope, onDismiss = { swapIndex = null })
    }
    // Отдых между подходами — только на страницах упражнений: на разминке и заминке он гасится
    // вместе с голосом («Через десять секунд следующий подход» на заминке — правки 6).
    LaunchedEffect(pager.settledPage) {
        pages.getOrNull(pager.settledPage)?.let { if (!GymFlow.restAllowedOn(it)) GymTimer.skip() }
    }
    HorizontalPager(
        pager, Modifier.fillMaxSize().testTag(GYM_EX_PAGER_TAG),
        key = { p ->
            when (val pg = pages.getOrNull(p)) {
                is GymPage.Exercise -> "${all.getOrNull(pg.planIndex)?.exerciseId}:${pg.planIndex}"
                GymPage.Warmup -> "warmup"
                GymPage.Cooldown -> "cooldown"
                null -> "none"
            }
        },
    ) { pageNo ->
        val pg = pages[pageNo]
        if (pg == GymPage.Warmup) {
            GymWarmupScreen(
                title = "${pageNo + 1} / ${pages.size}",
                done = session.warmupDone,
                nowMs = now,
                onBack = onBack,
                onDone = { done ->
                    scope.launch {
                        repo.setWarmup(id, done)
                        if (done) WarmupTimer.elapsedSecOf(id, System.currentTimeMillis())?.let { repo.recordPhaseSec(id, warmup = true, sec = it) }
                    }
                },
                onNext = if (pages.size > 1) ({ ui.launch { pager.animateScrollToPage(1) } }) else null,
                clock = WarmupTimer.clockOf(warmup, id),
                // Отсчёт — в scope навхоста: ушла со страницы — на нуле всё равно вибрация и сигнал.
                onStart = {
                    WarmupTimer.start(scope, id, System.currentTimeMillis()) {
                        Haptics.vibrate(context, 350L)
                        if (com.olesya.intervalrun.voice.SoundPrefs.beeps(context)) voice.say(listOf(Phrases.TONE_END))
                        scope.launch { repo.recordPhaseSec(id, warmup = true, sec = com.olesya.intervalrun.domain.gym.Warmup.TOTAL_SEC) }
                    }
                },
                onStop = {
                    val t = System.currentTimeMillis()
                    WarmupTimer.stop(id, t)
                    WarmupTimer.elapsedSecOf(id, t)?.let { scope.launch { repo.recordPhaseSec(id, warmup = true, sec = it) } }
                },
            )
            return@HorizontalPager
        }
        if (pg == GymPage.Cooldown) {
            var finishing by remember { mutableStateOf(false) }
            GymCooldownScreen(
                title = "${pageNo + 1} / ${pages.size}",
                programName = session.programName,
                // Зоны мышц этой тренировки (с заменёнными упражнениями — они уже в плане).
                items = com.olesya.intervalrun.domain.gym.StretchAreas.of(session.plan) { catalog[it] ?: com.olesya.intervalrun.domain.gym.GymSeed.exercise(it) },
                done = session.stretchDone,
                nowMs = now,
                onBack = onBack,
                onMark = { done -> scope.launch { markCooldown(repo, id, done) } },
                onFinish = {
                    if (!finishing) {
                        finishing = true
                        scope.launch {
                            // Один путь завершения для всех экранов: finishGym.
                            if (finishGym(repo, id)) onSummary() else finishing = false
                        }
                    }
                },
                onNotYet = onBack,
                clock = com.olesya.intervalrun.gym.CooldownTimer.clockOf(cooldown, id),
                onStart = { startCooldownTimer(scope, id, context, voice, repo) },
                onStop = { stopCooldownTimer(scope, id, repo) },
            )
            return@HorizontalPager
        }
        if (pg !is GymPage.Exercise) return@HorizontalPager
        val page = pg.planIndex
        val item = all[page]
        // История — вся, подгружается страницами по «Показать ещё» (берём на одну больше: есть ли ещё).
        var historyLimit by rememberSaveable(item.exerciseId) { mutableIntStateOf(HISTORY_PAGE) }
        val loadedHistory by produceState(emptyList<com.olesya.intervalrun.data.ExerciseDay>(), id, item.exerciseId, historyLimit) {
            value = repo.exerciseHistory(item.exerciseId, id, limit = historyLimit + 1)
        }
        val history = loadedHistory.take(historyLimit)
        GymExerciseScreen(
            session = session,
            index = page,
            sets = sets,
            catalog = catalog,
            history = history,
            rest = rest,
            nowMs = now,
            onBack = onBack,
            onPrev = if (pageNo > 0) ({ ui.launch { pager.animateScrollToPage(pageNo - 1) } }) else null,
            onNext = if (pageNo < pages.lastIndex) ({ ui.launch { pager.animateScrollToPage(pageNo + 1) } }) else null,
            position = pageNo,
            pageCount = pages.size,
            onAdd = { input, comment ->
                val restSec = item.restSec ?: catalog[item.exerciseId]?.restSec ?: CatalogExercise.DEFAULT_REST_SEC
                val before = sets.count { it.exerciseId == item.exerciseId }
                scope.launch { repo.addSet(id, item.exerciseId, input.weight, input.reps, input.seconds, comment) }
                val withNew = sets + GymSet(item.exerciseId, before, input.weight, input.reps, input.seconds, System.currentTimeMillis())
                val lastPlanned = GymFlow.isLastPlannedSet(item, before)
                // После последнего подхода тренировки отдыха нет: «следующего подхода» не будет.
                if (!session.finished) {
                    if (GymFlow.restAfterSet(session.plan, page, withNew, lastPlanned)) GymTimer.start(context, restSec) else GymTimer.skip()
                }
                if (lastPlanned) {
                    ui.launch {
                        // Короткая пауза — видно, что подход записан; ушла с упражнения сама — не уводим.
                        delay(AUTO_NEXT_DELAY_MS)
                        if (pager.currentPage != pageNo) return@launch
                        when (val next = GymFlow.afterLastSet(session.plan, page, withNew)) {
                            is GymFlow.Next.Exercise -> pager.animateScrollToPage(GymPages.pageOf(session.plan, next.index))
                            // Всё записано — заминка, последняя страница свайпа.
                            GymFlow.Next.Stretch -> pager.animateScrollToPage(GymPages.cooldownPage(session.plan))
                            GymFlow.Next.List -> onBack()
                        }
                    }
                }
            },
            onUpdate = { set, input, comment -> scope.launch { repo.updateSet(set.id, input.weight, input.reps, input.seconds, comment) } },
            onDelete = { set ->
                scope.launch { repo.deleteSet(set.id) }
                onSetDeleted(set)
            },
            onRestStart = { GymTimer.start(context, it) },
            onRestAdd = GymTimer::add,
            onRestSkip = GymTimer::skip,
            onTimedCue = { cue ->
                when (cue) {
                    TimedCue.TICK -> Haptics.vibrate(context, 40L)
                    TimedCue.DONE -> {
                        Haptics.vibrate(context, 350L)
                        voice.say(Phrases.timedDone(com.olesya.intervalrun.voice.SoundPrefs.beeps(context)))
                    }
                }
            },
            onChart = onChart?.let { open -> { open(item.exerciseId) } },
            onMoreHistory = if (loadedHistory.size > historyLimit) ({ historyLimit += HISTORY_PAGE }) else null,
            onSwap = { swapIndex = page },
            onInfo = onInfo?.let { open -> { open(item.exerciseId) } },
        )
    }
}

const val GYM_EX_PAGER_TAG = "gym_ex_pager"

/** Сколько прошлых тренировок в истории упражнения показывать за раз. */
const val HISTORY_PAGE = 10

/** Пауза перед переходом к следующему после последнего подхода. */
private const val AUTO_NEXT_DELAY_MS = 600L

@Composable
fun GymSummaryRoute(
    id: Long,
    fromHistory: Boolean,
    repo: GymRepository,
    scope: CoroutineScope,
    onLeave: () -> Unit,
    /** После «Сохранить», до ухода с итога (пересчёт достижений). */
    afterSave: suspend () -> Unit = {},
    /** Тап по упражнению — экран техники (id каталога). */
    onOpenExercise: ((String) -> Unit)? = null,
    /** Строка «Укажи вес в настройках» ведёт сюда. */
    onOpenSettings: () -> Unit = {},
    /** «Новая ачивка: …» ведёт на экран достижений к ней (id). */
    onOpenAchievement: (String) -> Unit = {},
) {
    var version by remember { mutableIntStateOf(0) }
    val loaded by produceState<Loaded<GymSummary?>?>(null, id, version) { value = Loaded(repo.summary(id)) }
    val l = loaded ?: return
    val summary = l.value
    LaunchedEffect(summary == null) { if (summary == null) onLeave() }
    if (summary == null) return
    var kept by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val catalog = rememberCatalog(repo)
    val snackbar = remember { androidx.compose.material3.SnackbarHostState() }
    val app = context.applicationContext as? com.olesya.intervalrun.IntervalApp
    val photos = com.olesya.intervalrun.photo.rememberPhotos(com.olesya.intervalrun.data.PhotoKind.GYM, id)
    val addPhoto = com.olesya.intervalrun.photo.rememberPhotoCapture(com.olesya.intervalrun.data.PhotoKind.GYM, id) { snackbar.showSnackbar(it) }
    val profile = remember { com.olesya.intervalrun.ui.setup.ProfilePrefs.load(context) }
    val routeScope = rememberCoroutineScope()
    val earned by remember(summary.session.startedAtMs) {
        app?.achievementRepository?.earnedAtFlow(summary.session.startedAtMs) ?: kotlinx.coroutines.flow.flowOf(emptyList())
    }.collectAsState(initial = emptyList())
    GymSummaryScreen(
        summary = summary,
        catalog = catalog,
        fromHistory = fromHistory,
        onSave = { repo.keepSession(id); kept = true; afterSave() },
        onLeave = {
            // Черновик без «Сохранить» удаляется при уходе с итога (как у бега) — вместе с фото.
            if (!summary.session.saved && !kept) {
                GymPhotos.delete(context, id, summary.session.startedAtMs)
                photos.forEach { p -> com.olesya.intervalrun.ui.summary.ShareImage.deleteOwnPhoto(context, p.uri) }
                scope.launch {
                    repo.discardSession(id)
                    app?.photoRepository?.prune(com.olesya.intervalrun.data.PhotoKind.GYM, app.gymEditRepository.sessionStarts().keys)
                }
            }
            onLeave()
        },
        photos = photos,
        onAddPhoto = addPhoto,
        onDeletePhoto = { p ->
            routeScope.launch {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    app?.photoRepository?.remove(p.id)?.let { runCatching { com.olesya.intervalrun.ui.summary.ShareImage.deleteOwnPhoto(context, it) } }
                }
                app?.achievementRepository?.poke()
            }
        },
        onShare = { bmp -> com.olesya.intervalrun.ui.summary.deliverShare(context, bmp, "gym") { snackbar.showSnackbar(it) } },
        profile = profile,
        onOpenSettings = onOpenSettings,
        achievements = earned.map { it.title },
        onOpenAchievement = { earned.firstOrNull()?.let { onOpenAchievement(it.id) } },
        snackbar = snackbar,
        onOpenExercise = onOpenExercise,
        onSessionPulse = { avg, max -> scope.launch { repo.setSessionPulse(id, avg, max); version++ } },
    )
}

/** Блок степпера — отдельная активность со своей вкладки. Идёт другой блок — показывается он. */
@Composable
fun StepperRoute(
    repo: GymRepository,
    context: Context,
    onBack: () -> Unit,
    /** «Изменить программу» (экран программы степпера); null — без кнопки. */
    onProgram: (() -> Unit)? = null,
    /** Первая тренировка — пробный блок (на входе нажато «Не знаю»): вместо плана недели идёт проба на 10 минут. */
    trialFirst: Boolean = false,
) {
    val active by StepperRun.active.collectAsState()
    val saving by StepperRun.saving.collectAsState()
    val progress by remember { repo.stepperProgressFlow() }.collectAsState(initial = null)
    val now by rememberNow()
    val weekScope = rememberCoroutineScope()
    val a = active
    val state = progress
    if (a == null && state == null) return
    val plan = a?.runner?.plan ?: if (trialFirst) com.olesya.intervalrun.domain.gym.stepper.StepperTrial.plan else planFor(state!!)
    val snapshot = a?.runner?.snapshot(now)
    LaunchedEffect(snapshot?.remainingSec == 0) {
        if (snapshot?.remainingSec == 0) {
            // Сервис не запустился — заканчиваем блок с экрана.
            delay(2_000)
            StepperRun.finishIfOver()
        }
    }
    // Фото блока крепятся к времени его старта: самого блока в базе, пока он идёт, ещё нет.
    val photoSnackbar = remember { androidx.compose.material3.SnackbarHostState() }
    val takePhoto = com.olesya.intervalrun.photo.rememberPhotoCapture(com.olesya.intervalrun.data.PhotoKind.STEPPER, a?.startedAtMs) {
        photoSnackbar.showSnackbar(it, duration = androidx.compose.material3.SnackbarDuration.Short)
    }
    StepperScreen(
        onPhoto = takePhoto,
        snackbar = photoSnackbar,
        plan = plan,
        stage = state?.let { StepperText.stage(it) } ?: "",
        snapshot = snapshot,
        onBack = onBack,
        onStart = { StepperRun.start(context, plan) },
        // Блок записывается — второго не начать.
        startEnabled = !saving && StepperRun.canStart(),
        onPause = StepperRun::pause,
        onResume = StepperRun::resume,
        onFinish = StepperRun::finish,
        progress = state,
        onSetWeek = { week -> weekScope.launch { repo.setStepperWeek(week) } },
        onJump = { StepperRun.jumpTo(it) },
        onProgram = onProgram,
    )
}

/** «Степпер готов» (или просмотр из истории, [readOnly]). */
@Composable
fun StepperAfterRoute(
    blockId: Long,
    readOnly: Boolean,
    repo: GymRepository,
    scope: CoroutineScope,
    onLeave: (StepperBlock?) -> Unit,
    /** После ответа, до ухода (пересчёт достижений: минуты, план степпера). */
    afterSave: suspend () -> Unit = {},
    /** Строка «Укажи вес в настройках» ведёт сюда. */
    onOpenSettings: () -> Unit = {},
    /** «Новая ачивка: …» ведёт на экран достижений к ней (id). */
    onOpenAchievement: (String) -> Unit = {},
) {
    var version by remember { mutableIntStateOf(0) }
    val loaded by produceState<Loaded<StepperBlock?>?>(null, blockId, version) { value = Loaded(repo.stepperBlock(blockId)) }
    val state by remember { repo.stepperProgressFlow() }.collectAsState(initial = null)
    LaunchedEffect(blockId) { StepperRun.consumeDone(blockId) }
    val l = loaded ?: return
    val block = l.value
    LaunchedEffect(block == null) { if (block == null) onLeave(null) }
    val st = state
    if (block == null || st == null) return
    var answering by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val app = context.applicationContext as? com.olesya.intervalrun.IntervalApp
    val snackbar = remember { androidx.compose.material3.SnackbarHostState() }
    val photos = com.olesya.intervalrun.photo.rememberPhotos(com.olesya.intervalrun.data.PhotoKind.STEPPER, block.startedAtMs)
    val addPhoto = com.olesya.intervalrun.photo.rememberPhotoCapture(com.olesya.intervalrun.data.PhotoKind.STEPPER, block.startedAtMs) { snackbar.showSnackbar(it) }
    val profile = remember { com.olesya.intervalrun.ui.setup.ProfilePrefs.load(context) }
    val earned by remember(block.startedAtMs) {
        app?.achievementRepository?.earnedAtFlow(block.startedAtMs) ?: kotlinx.coroutines.flow.flowOf(emptyList())
    }.collectAsState(initial = emptyList())
    StepperAfterScreen(
        block = block,
        state = st,
        readOnly = readOnly,
        photos = photos,
        onAddPhoto = addPhoto,
        onDeletePhoto = { p ->
            scope.launch {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    app?.photoRepository?.remove(p.id)?.let { runCatching { com.olesya.intervalrun.ui.summary.ShareImage.deleteOwnPhoto(context, it) } }
                }
                app?.achievementRepository?.poke()
            }
        },
        onShare = { bmp -> com.olesya.intervalrun.ui.summary.deliverShare(context, bmp, "stepper") { snackbar.showSnackbar(it) } },
        profile = profile,
        onOpenSettings = onOpenSettings,
        achievements = earned.map { it.title },
        onOpenAchievement = { earned.firstOrNull()?.let { onOpenAchievement(it.id) } },
        snackbar = snackbar,
        onAnswer = { feel, pulse, unknown ->
            if (!answering) {
                answering = true
                scope.launch {
                    repo.answerStepper(block.id, feel, pulse, unknown)
                    afterSave()
                    onLeave(block)
                }
            }
        },
        onLeave = { onLeave(block) },
        // Пульс прошедшего блока — из истории: план степпера пересчитывается по записям.
        onEditPulse = if (block.skipped) null else ({ avg, max ->
            scope.launch {
                showPulseEdit(context, repo.setStepperPulse(block.id, avg, max))
                afterSave()
                version++
            }
        }),
        // «Без пульса» — только пока блок ждёт пульс: закрывает вопрос, чипы «Внести пульс» пропадают.
        onNoPulse = if (block.skipped || !block.pulseMissing) null else ({
            scope.launch {
                repo.setStepperPulse(block.id, null, null)
                version++
            }
        }),
        pulseNote = rememberPulseNote(repo, block.id),
        suggestedPulse = com.olesya.intervalrun.hr.HrWorkouts.stepperSuggestion(block.id),
    )
}

/** Строка окна пульса: двигает ли этот блок план (блоки старше записей прогрессии — нет). */
@Composable
private fun rememberPulseNote(repo: GymRepository, blockId: Long): String? {
    val note by produceState<String?>(null, blockId) { value = StepperText.pulseNote(repo.pulseMovesPlan(blockId)) }
    return note
}

/** После сохранения пульса — что стало с планом: «Неделя 5 → 6» / «Неделя не изменилась»; старый блок — только запись. */
private suspend fun showPulseEdit(context: Context, edit: com.olesya.intervalrun.data.PulseEdit) {
    val text = if (edit.counted) StepperText.planChange(edit.before, edit.after) else "Запись обновлена. На текущую неделю старые блоки не влияют"
    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
        android.widget.Toast.makeText(context, text, android.widget.Toast.LENGTH_LONG).show()
    }
}
