package com.olesya.intervalrun.ui.gym

import android.content.ActivityNotFoundException
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.olesya.intervalrun.IntervalApp
import com.olesya.intervalrun.data.GymEditRepository
import com.olesya.intervalrun.data.GymSummary
import com.olesya.intervalrun.domain.gym.CatalogExercise
import com.olesya.intervalrun.domain.gym.ChartSeries
import com.olesya.intervalrun.domain.gym.GymChart
import com.olesya.intervalrun.domain.gym.GymSeed
import com.olesya.intervalrun.domain.gym.PlanSection
import com.olesya.intervalrun.domain.gym.ProgramEdit
import com.olesya.intervalrun.ui.summary.ShareImage
import com.olesya.intervalrun.ui.theme.GhostButton
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.ZoneId

private const val TAG = "GymM3"

const val GYM_PHOTO_TAG = "gym_photo"
const val GYM_PHOTO_THUMB_TAG = "gym_photo_thumb"
const val GYM_SHARE_TAG = "gym_share"

/** Маршруты M3: график упражнения и редактор программ. */
object GymM3Routes {
    const val PROGRAMS = "gymprograms"
    const val PROGRAM = "gymprograms/{programId}"
    const val CHART = "gymchart/{exerciseId}"
    const val PREVIEW = "gympreview/{programId}"
    const val EXERCISE = "gymexercise/{programId}/{exerciseId}"

    /** Экран техники упражнения без правки программы: из тренировки и с итога (назад — туда же). */
    const val INFO = "gymexinfo/{exerciseId}"

    fun program(id: String) = "gymprograms/${Uri.encode(id)}"
    fun chart(exerciseId: String) = "gymchart/${Uri.encode(exerciseId)}"
    fun preview(programId: String) = "gympreview/${Uri.encode(programId)}"
    fun exercise(programId: String, exerciseId: String) = "gymexercise/${Uri.encode(programId)}/${Uri.encode(exerciseId)}"
    fun info(exerciseId: String) = "gymexinfo/${Uri.encode(exerciseId)}"
}

/** Загруженное значение, которое само может быть null. */
private class PreviewLoaded<T>(val value: T)

/** Ключ «открыть правку строки упражнения» в редакторе программы (с карточки упражнения). */
private const val EDIT_EXERCISE_KEY = "gym_edit_exercise"

private fun editRepo(context: Context): GymEditRepository = (context.applicationContext as IntervalApp).gymEditRepository

/**
 * Экраны M3 в навигации приложения. [scope] — долгоживущий (навхоста): запись не обрывается уходом с экрана.
 * [openSession] — открыть начатую тренировку (с экрана «перед стартом», убрав его из стека).
 */
fun NavGraphBuilder.gymM3Routes(nav: NavHostController, scope: CoroutineScope, openSession: (Long) -> Unit = {}) {
    composable(GymM3Routes.PREVIEW, listOf(navArgument("programId") { type = NavType.StringType })) { entry ->
        val pid = entry.arguments?.getString("programId") ?: return@composable
        val context = LocalContext.current
        val gym = remember { (context.applicationContext as IntervalApp).gymRepository }
        // Внешний null — ещё грузится; PreviewLoaded(null) — программы нет.
        val plan by produceState<PreviewLoaded<com.olesya.intervalrun.domain.gym.SessionPlan?>?>(null, pid) { value = PreviewLoaded(gym.previewPlan(pid)) }
        val catalog by produceState(GymSeed.catalog.associateBy { it.id }) { value = gym.catalog() }
        var starting by remember { mutableStateOf(false) }
        val loaded = plan ?: return@composable
        val p = loaded.value
        if (p == null) {
            GymPreviewMissing(onBack = { nav.popBackStack() })
            return@composable
        }
        GymPreviewScreen(
            plan = p,
            catalog = catalog,
            onBack = { nav.popBackStack() },
            starting = starting,
            onStart = {
                if (!starting) {
                    starting = true
                    scope.launch {
                        try {
                            // Идёт другая тренировка — закрывается только здесь, по правилу 50% (черновик не сохраняется).
                            val id = gym.startReplacingActive(pid)
                            com.olesya.intervalrun.gym.GymTimer.skip()
                            com.olesya.intervalrun.gym.WarmupTimer.reset()
                            com.olesya.intervalrun.gym.CooldownTimer.reset()
                            openSession(id)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Log.e(TAG, "start from preview failed", e)
                            Toast.makeText(context, "Не получилось начать тренировку", Toast.LENGTH_SHORT).show()
                            starting = false
                        }
                    }
                }
            },
        )
    }
    composable(
        GymM3Routes.EXERCISE,
        listOf(navArgument("programId") { type = NavType.StringType }, navArgument("exerciseId") { type = NavType.StringType }),
    ) { entry ->
        val pid = entry.arguments?.getString("programId") ?: return@composable
        val exId = entry.arguments?.getString("exerciseId") ?: return@composable
        val context = LocalContext.current
        val repo = remember { editRepo(context) }
        val gym = remember { (context.applicationContext as IntervalApp).gymRepository }
        val catalog by remember { repo.catalog() }.collectAsState(initial = GymSeed.catalog.associateBy { it.id })
        val history by produceState<List<com.olesya.intervalrun.data.ExerciseDay>?>(null, exId) { value = gym.exerciseHistory(exId, -1) }
        val technique by produceState<com.olesya.intervalrun.domain.gym.ExerciseTechnique?>(null, exId) { value = TechniqueAssets.of(context, exId) }
        GymExerciseDetailScreen(
            exercise = catalog[exId] ?: GymSeed.exercise(exId),
            exerciseId = exId,
            history = history,
            technique = technique,
            onBack = { nav.popBackStack() },
            onEdit = {
                // Назад в редактор программы — он откроет правку этой строки.
                nav.previousBackStackEntry?.savedStateHandle?.set(EDIT_EXERCISE_KEY, exId)
                nav.popBackStack()
            },
            onChart = { nav.navigate(GymM3Routes.chart(exId)) },
        )
    }
    composable(GymM3Routes.INFO, listOf(navArgument("exerciseId") { type = NavType.StringType })) { entry ->
        val exId = entry.arguments?.getString("exerciseId") ?: return@composable
        val context = LocalContext.current
        val repo = remember { editRepo(context) }
        val gym = remember { (context.applicationContext as IntervalApp).gymRepository }
        val catalog by remember { repo.catalog() }.collectAsState(initial = GymSeed.catalog.associateBy { it.id })
        val history by produceState<List<com.olesya.intervalrun.data.ExerciseDay>?>(null, exId) { value = gym.exerciseHistory(exId, -1) }
        val technique by produceState<com.olesya.intervalrun.domain.gym.ExerciseTechnique?>(null, exId) { value = TechniqueAssets.of(context, exId) }
        GymExerciseDetailScreen(
            exercise = catalog[exId] ?: GymSeed.exercise(exId),
            exerciseId = exId,
            history = history,
            technique = technique,
            onBack = { nav.popBackStack() },
            onEdit = null,
            onChart = { nav.navigate(GymM3Routes.chart(exId)) },
        )
    }
    composable(GymM3Routes.PROGRAMS) {
        val context = LocalContext.current
        val repo = remember { editRepo(context) }
        val gym = remember { (context.applicationContext as IntervalApp).gymRepository }
        val programs by remember { gym.programs() }.collectAsState(initial = emptyList())
        val catalog by remember { repo.catalog() }.collectAsState(initial = GymSeed.catalog.associateBy { it.id })
        GymProgramsScreen(
            programs = programs,
            catalog = catalog,
            onBack = { nav.popBackStack() },
            onOpen = { nav.navigate(GymM3Routes.program(it)) },
            onCreate = { name ->
                scope.launch { repo.createProgram(name)?.let { nav.navigate(GymM3Routes.program(it)) } }
            },
        )
    }
    composable(GymM3Routes.PROGRAM, listOf(navArgument("programId") { type = NavType.StringType })) { entry ->
        val id = entry.arguments?.getString("programId") ?: return@composable
        val context = LocalContext.current
        val repo = remember { editRepo(context) }
        val program by remember(id) { repo.program(id) }.collectAsState(initial = null)
        val catalog by remember { repo.catalog() }.collectAsState(initial = GymSeed.catalog.associateBy { it.id })
        // Правки записываются строго по очереди: последняя всегда побеждает.
        val writes = remember { Mutex() }
        val gym = remember { (context.applicationContext as IntervalApp).gymRepository }
        // Возврат с карточки упражнения по «Изменить в программе»: открыть правку его строки.
        val editRequest by entry.savedStateHandle.getStateFlow<String?>(EDIT_EXERCISE_KEY, null).collectAsState()
        val p = program ?: return@composable
        GymProgramEditScreen(
            editExerciseId = editRequest,
            onEditHandled = { entry.savedStateHandle[EDIT_EXERCISE_KEY] = null },
            onOpenExercise = { exId -> nav.navigate(GymM3Routes.exercise(id, exId)) },
            onMaxWeight = { exId, max -> scope.launch { writes.withLock { repo.setMaxWeight(exId, max) } } },
            program = p,
            catalogIn = catalog,
            onBack = { nav.popBackStack() },
            onChange = { changed -> scope.launch { writes.withLock { repo.saveProgram(changed) } } },
            onRestore = { scope.launch { writes.withLock { repo.restoreProgram(id) } } },
            onCreateExercise = { ex -> scope.launch { writes.withLock { repo.addExercise(ex) } } },
            onWeightStep = { exId, step -> scope.launch { writes.withLock { repo.setWeightStep(exId, step) } } },
            onTargets = { t -> scope.launch { writes.withLock { repo.setTargets(id, t) } } },
            onDelete = if (ProgramEdit.isCustomProgram(id)) {
                {
                    nav.popBackStack()
                    scope.launch { writes.withLock { repo.deleteProgram(id) } }
                }
            } else {
                null
            },
        )
    }
    composable(GymM3Routes.CHART, listOf(navArgument("exerciseId") { type = NavType.StringType })) { entry ->
        val exId = entry.arguments?.getString("exerciseId") ?: return@composable
        val context = LocalContext.current
        val repo = remember { editRepo(context) }
        // null — каталог из базы ещё не пришёл (своё упражнение есть только там): «Загружаю…», а не «пока нет».
        val catalog by remember { repo.catalog() }.collectAsState(initial = null)
        val ex = catalog?.get(exId)
        val series by produceState<List<ChartSeries>?>(null, exId, ex, catalog == null) {
            value = when {
                catalog == null -> null
                ex == null -> emptyList()
                else -> GymChart.series(ex, repo.chartSessions(exId))
            }
        }
        GymChartScreen(exerciseName = ex?.name ?: GymSeed.exercise(exId)?.name ?: "", series = series, onBack = { nav.popBackStack() })
    }
}

/** Перестановка упражнений в идущей тренировке [sessionId] (только в ней). */
@Composable
fun rememberSessionMove(sessionId: Long, scope: CoroutineScope): (PlanSection, Int, Int) -> Unit {
    val context = LocalContext.current
    val repo = remember { editRepo(context) }
    return remember(sessionId) { { section, from, to -> scope.launch { repo.moveInSession(sessionId, section, from, to) } } }
}

/** Уборка при запуске: фото тренировок зала, которых больше нет в базе. */
suspend fun pruneGymPhotos(context: Context) {
    val existing = editRepo(context).sessionStarts()
    withContext(Dispatchers.IO) { GymPhotos.prune(context, existing) }
}
