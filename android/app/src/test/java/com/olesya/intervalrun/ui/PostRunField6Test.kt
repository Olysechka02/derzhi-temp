package com.olesya.intervalrun.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.geometry.Offset
import androidx.test.core.app.ApplicationProvider
import com.olesya.intervalrun.IntervalApp
import com.olesya.intervalrun.domain.plan.QueueItem
import com.olesya.intervalrun.domain.exercise.CustomSet
import com.olesya.intervalrun.domain.exercise.Exercises
import com.olesya.intervalrun.domain.exercise.PostRun
import com.olesya.intervalrun.domain.exercise.PostRunSection
import com.olesya.intervalrun.domain.exercise.PostRunSettings
import com.olesya.intervalrun.domain.gps.LocationAccess
import com.olesya.intervalrun.domain.gps.PreRun
import com.olesya.intervalrun.domain.gps.PreRunCheck
import com.olesya.intervalrun.domain.gym.CatalogExercise
import com.olesya.intervalrun.domain.gym.ExerciseDetails
import com.olesya.intervalrun.domain.gym.ExerciseKind
import com.olesya.intervalrun.domain.gym.MuscleGroup
import com.olesya.intervalrun.domain.model.ExerciseSet
import com.olesya.intervalrun.domain.model.easyPlan
import com.olesya.intervalrun.domain.model.intervalPlan
import com.olesya.intervalrun.domain.model.segments
import com.olesya.intervalrun.domain.run.SegmentResult
import com.olesya.intervalrun.run.RunController
import com.olesya.intervalrun.ui.exercises.EX_DONE_TAG
import com.olesya.intervalrun.ui.exercises.POST_RUN_EDIT_TAG
import com.olesya.intervalrun.ui.exercises.POST_RUN_INTRO_LIST_TAG
import com.olesya.intervalrun.ui.exercises.POST_RUN_INTRO_TAG
import com.olesya.intervalrun.ui.exercises.POST_RUN_LIST_TAG
import com.olesya.intervalrun.ui.exercises.POST_RUN_RESTORE_TAG
import com.olesya.intervalrun.ui.exercises.POST_RUN_ROUNDS_TAG
import com.olesya.intervalrun.ui.exercises.POST_RUN_SKIP_ALL_TAG
import com.olesya.intervalrun.ui.exercises.POST_RUN_START_TAG
import com.olesya.intervalrun.ui.exercises.PostRunEditorScreen
import com.olesya.intervalrun.ui.exercises.PostRunIntro
import com.olesya.intervalrun.ui.exercises.PostRunStore
import com.olesya.intervalrun.ui.exercises.postRunAddTag
import com.olesya.intervalrun.ui.exercises.postRunHandleTag
import com.olesya.intervalrun.ui.exercises.postRunHeaderTag
import com.olesya.intervalrun.ui.exercises.postRunOffTag
import com.olesya.intervalrun.ui.exercises.postRunPickTag
import com.olesya.intervalrun.ui.exercises.postRunPlusTag
import com.olesya.intervalrun.ui.exercises.postRunRemoveTag
import com.olesya.intervalrun.ui.exercises.postRunRowTag
import com.olesya.intervalrun.ui.exercises.postRunThumbTag
import com.olesya.intervalrun.ui.plan.EDIT_POST_RUN_TAG
import com.olesya.intervalrun.ui.plan.EditWorkoutScreen
import com.olesya.intervalrun.ui.plan.PlanScreen
import com.olesya.intervalrun.ui.plan.exercisesTag
import com.olesya.intervalrun.ui.plan.planEditTag
import com.olesya.intervalrun.ui.run.PRE_RUN_BATTERY_TAG
import com.olesya.intervalrun.ui.run.PRE_RUN_COARSE_TAG
import com.olesya.intervalrun.ui.run.PRE_RUN_LATER_TAG
import com.olesya.intervalrun.ui.run.PRE_RUN_START_TAG
import com.olesya.intervalrun.ui.run.PostRunFlow
import com.olesya.intervalrun.ui.run.PreRunDialog
import com.olesya.intervalrun.ui.setup.SetupPrefs
import com.olesya.intervalrun.ui.summary.SAVE_TAG
import com.olesya.intervalrun.ui.theme.IntervalTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Правки 6: (20) блок после бега — её: первый экран с «Пропустить всё» и карандашом, свой набор из трёх частей,
 * выключатели, «Вернуть стандартный», вход из плана; (8–9) подсказки перед стартом пробежки.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h900dp-xhdpi")
class PostRunField6Test {
    @get:Rule
    val rule = createComposeRule()

    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val app get() = ctx as IntervalApp

    @Before
    fun setUp() {
        SetupPrefs.markDone(ctx)
        com.olesya.intervalrun.ui.onboarding.OnboardingPrefs.markDone(ctx) // вход с нуля пройден: тест про другое
        RunController.onRunFinished(-1L)
    }

    @After
    fun tearDown() {
        RunController.onRunFinished(-1L)
    }

    private fun finishedEasy(): Long = runBlocking {
        val repo = app.repository
        repo.ensureSeeded()
        val plan = easyPlan(6.0)
        val id = repo.startRun(null, plan)
        val results = plan.segments().map { s ->
            SegmentResult(s, (s.amount as? com.olesya.intervalrun.domain.model.Amount.Meters)?.m?.toDouble() ?: 0.0, 600)
        }
        repo.finishRun(id, results, results.sumOf { it.meters }, results.sumOf { it.seconds })
        id
    }

    private fun waitTag(tag: String) =
        rule.waitUntil(10_000) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

    private fun scrollTo(tag: String) = rule.onNodeWithTag(POST_RUN_LIST_TAG).performScrollToNode(hasTestTag(tag))

    private fun lib(id: String, name: String, equipment: String, kind: ExerciseKind = ExerciseKind.BODYWEIGHT, image: String? = null) =
        CatalogExercise(
            id, name, kind, 1.0, MuscleGroup.CORE, imageId = image,
            details = ExerciseDetails("Пресс", emptyList(), equipment, listOf("Спина прямая.")),
        )

    @Test
    fun skipAllOnTheFirstScreenGoesStraightToTheSummary() {
        val id = finishedEasy()
        rule.setContent { IntervalTheme { AppNavHost() } }
        waitTag(POST_RUN_SKIP_ALL_TAG)
        // Ничего не началось: экрана упражнения ещё нет.
        assertTrue(rule.onAllNodesWithTag(EX_DONE_TAG).fetchSemanticsNodes().isEmpty())
        rule.onNodeWithTag(POST_RUN_SKIP_ALL_TAG).performClick()
        waitTag(SAVE_TAG)
        assertTrue(PostRunFlow.exercisesDone(ctx, id))
    }

    @Test
    fun bothTogglesOffOpenTheSummaryWithoutTheBlock() {
        PostRunStore.save(ctx, PostRunSettings(exercisesOn = false, stretchOn = false))
        val id = finishedEasy()
        rule.setContent { IntervalTheme { AppNavHost() } }
        waitTag(SAVE_TAG)
        assertTrue(rule.onAllNodesWithTag(POST_RUN_INTRO_TAG).fetchSemanticsNodes().isEmpty())
        rule.waitUntil(10_000) { !runBlocking { app.repository.isSummaryPending(id) } }
    }

    @Test
    fun exercisesOffLeavesOnlyStretchingAfterTheRun() {
        PostRunStore.save(ctx, PostRunSettings(exercisesOn = false))
        finishedEasy()
        rule.setContent { IntervalTheme { AppNavHost() } }
        waitTag(POST_RUN_START_TAG)
        rule.onNodeWithTag(POST_RUN_START_TAG).performClick()
        waitTag(EX_DONE_TAG)
        rule.onNodeWithTag("ex_round").assertTextEquals("Растяжка")
    }

    @Test
    fun customSetIsShownAfterTheRunAndThePencilOpensTheEditorWhereItCanBeRestored() {
        val set = easyPlan(6.0).exercises!!
        val custom = CustomSet(rounds = 2, restSec = 30, circuit = listOf(PostRun.fromCatalog(lib("lib_crunch", "Скручивания", "Свой вес"))))
        PostRunStore.save(ctx, PostRunSettings().withCustom(set, custom))
        finishedEasy()
        rule.setContent { IntervalTheme { AppNavHost() } }
        waitTag(POST_RUN_EDIT_TAG)
        rule.onNodeWithText("Скручивания").assertExists()
        rule.onNodeWithTag(POST_RUN_EDIT_TAG).performClick()
        waitTag(POST_RUN_LIST_TAG)
        scrollTo(postRunRowTag("lib_crunch"))
        scrollTo(POST_RUN_RESTORE_TAG)
        rule.onNodeWithTag(POST_RUN_RESTORE_TAG).performClick()
        rule.waitForIdle()
        assertFalse(PostRunStore.load(ctx).isCustom(set))
        scrollTo(POST_RUN_RESTORE_TAG)
        rule.onNodeWithTag(POST_RUN_RESTORE_TAG).assertIsNotEnabled()
        assertTrue(rule.onAllNodesWithTag(postRunRowTag("lib_crunch")).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun firstScreenGroupsRowsUnderThreeHeadersAndShowsLibraryThumbnails() {
        val standard = Exercises.session(Exercises.initial(ExerciseSet.STRENGTH))
        val pictured = lib("lib_crunch", "Скручивания", "Свой вес", image = "lib_crunch")
        val plain = lib("lib_plain", "Без картинки", "Свой вес")
        val custom = PostRun.add(PostRun.add(PostRun.asCustom(standard), pictured, PostRunSection.CIRCUIT), plain, PostRunSection.CIRCUIT)
        val session = PostRun.session(standard, PostRunSettings().withCustom(ExerciseSet.STRENGTH, custom), ExerciseSet.STRENGTH)!!
        rule.setContent {
            IntervalTheme {
                PostRunIntro(session, "Круговая", {}, {}, onEdit = {}, catalog = listOf(pictured, plain).associateBy { it.id })
            }
        }
        rule.onNodeWithTag(postRunHeaderTag(PostRunSection.CIRCUIT)).assertTextEquals("1. Круги — повторяются 2 раза")
        fun intro(tag: String) = rule.onNodeWithTag(POST_RUN_INTRO_LIST_TAG).performScrollToNode(hasTestTag(tag))
        // Картинка — только у упражнения, у которого она есть в библиотеке.
        intro(postRunThumbTag("lib_crunch"))
        rule.onNodeWithTag(postRunThumbTag("lib_crunch")).assertExists()
        assertTrue(rule.onAllNodesWithTag(postRunThumbTag("squat")).fetchSemanticsNodes().isEmpty())
        intro(postRunHeaderTag(PostRunSection.AFTER)) // «Без картинки» — последняя в круге, к этому месту она уже на экране
        assertTrue(rule.onAllNodesWithTag(postRunThumbTag("lib_plain")).fetchSemanticsNodes().isEmpty())
        rule.onNodeWithText("Без картинки").assertExists()
        intro(postRunHeaderTag(PostRunSection.AFTER))
        rule.onNodeWithTag(postRunHeaderTag(PostRunSection.AFTER)).assertTextEquals("2. После кругов — один раз")
        intro(postRunHeaderTag(PostRunSection.STRETCH))
        rule.onNodeWithTag(postRunHeaderTag(PostRunSection.STRETCH)).assertTextEquals("3. Растяжка — в конце")
        // Прежних хвостов в строках нет — порядок виден из заголовков.
        assertTrue(rule.onAllNodesWithText("после кругов", substring = true, ignoreCase = false).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun editorHasThreeSectionsAddsFromTheLibraryRemovesAndChangesNumbers() {
        val standard = Exercises.session(Exercises.initial(ExerciseSet.STRENGTH))
        val catalog = listOf(lib("lib_crunch", "Скручивания", "Свой вес"), lib("lib_leg_press", "Жим ногами", "Тренажёр", ExerciseKind.WEIGHTED))
        var settings by mutableStateOf(PostRunSettings())
        rule.setContent {
            IntervalTheme {
                PostRunEditorScreen(ExerciseSet.STRENGTH, {}, standard, settings, catalog, onChange = { settings = it(settings) }, onBack = {}, toggles = {})
            }
        }
        fun rows(section: PostRunSection) = settings.custom.getValue(ExerciseSet.STRENGTH.name).rows(section)

        rule.onNodeWithTag(postRunHeaderTag(PostRunSection.CIRCUIT)).assertTextEquals("1. Круги — повторяются ${standard.rounds} раза")
        rule.onNodeWithTag(POST_RUN_ROUNDS_TAG).assertTextEquals("${standard.rounds}")
        rule.onNodeWithTag("${POST_RUN_ROUNDS_TAG}_plus").performClick()
        rule.onNodeWithTag(POST_RUN_ROUNDS_TAG).assertTextEquals("${standard.rounds + 1}")
        assertTrue(settings.isCustom(ExerciseSet.STRENGTH))

        // Перестановка — ручкой слева; кнопок «вверх / вниз» больше нет.
        rule.onNodeWithTag(postRunHandleTag("knee_pushup")).assertExists()
        assertTrue(rule.onAllNodesWithText("↑").fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodesWithText("↓").fetchSemanticsNodes().isEmpty())

        scrollTo(postRunAddTag(PostRunSection.CIRCUIT))
        rule.onNodeWithTag(postRunAddTag(PostRunSection.CIRCUIT)).assertTextEquals("+ Добавить упражнение").performClick()
        // По умолчанию — только без тренажёра: «Жим ногами» не предлагается.
        rule.onNodeWithTag(postRunPickTag("lib_crunch")).assertExists()
        assertTrue(rule.onAllNodesWithTag(postRunPickTag("lib_leg_press")).fetchSemanticsNodes().isEmpty())
        rule.onNodeWithTag(postRunPickTag("lib_crunch")).performClick()
        rule.waitForIdle()
        assertEquals("lib_crunch", rows(PostRunSection.CIRCUIT).last().id)

        scrollTo(postRunPlusTag("lib_crunch"))
        rule.onNodeWithTag(postRunPlusTag("lib_crunch")).performClick()
        rule.onNodeWithTag(postRunPlusTag("lib_crunch")).performClick()
        scrollTo(postRunRemoveTag("squat"))
        rule.onNodeWithTag(postRunRemoveTag("squat")).performClick()
        rule.waitForIdle()
        assertEquals(17, rows(PostRunSection.CIRCUIT).first { it.id == "lib_crunch" }.reps)
        assertFalse(rows(PostRunSection.CIRCUIT).any { it.id == "squat" })

        // Третья часть — растяжка: свои строки и своё «+ Добавить упражнение».
        scrollTo(postRunHeaderTag(PostRunSection.AFTER))
        rule.onNodeWithTag(postRunHeaderTag(PostRunSection.AFTER)).assertTextEquals("2. После кругов — один раз")
        scrollTo(postRunHeaderTag(PostRunSection.STRETCH))
        rule.onNodeWithTag(postRunHeaderTag(PostRunSection.STRETCH)).assertTextEquals("3. Растяжка — в конце")
        scrollTo(postRunRemoveTag("stretch_quad"))
        rule.onNodeWithTag(postRunRemoveTag("stretch_quad")).performClick()
        scrollTo(postRunAddTag(PostRunSection.STRETCH))
        rule.onNodeWithTag(postRunAddTag(PostRunSection.STRETCH)).assertTextEquals("+ Добавить упражнение").performClick()
        rule.onNodeWithTag(postRunPickTag("lib_crunch")).performClick()
        rule.waitForIdle()
        assertEquals(listOf("stretch_calf", "stretch_hamstring", "lib_crunch"), rows(PostRunSection.STRETCH).map { it.id })

        // Её набор уходит в блок после бега как есть.
        val s = PostRun.session(standard, settings, ExerciseSet.STRENGTH)!!
        assertEquals(rows(PostRunSection.CIRCUIT).map { it.id }, s.circuit.map { it.first.id })
        assertEquals(listOf("stretch_calf", "stretch_hamstring", "lib_crunch"), s.stretch.map { it.first.id })
        assertEquals(standard.rounds + 1, s.rounds)
    }

    /** Зажать ручку строки [id] и протащить на [rows] высот строки (минус — вверх), отпустить. */
    private fun dragHandle(id: String, rows: Float) {
        val rowHeight = rule.onNodeWithTag(postRunRowTag(id)).fetchSemanticsNode().size.height
        val node = rule.onNodeWithTag(postRunHandleTag(id))
        val step = rowHeight * rows / 24f
        // Событие за событием: после каждого обмена строк список должен успеть переложиться, иначе следующий обмен
        // не начнётся (в одном блоке жеста раскладка между событиями не обновляется).
        node.performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(1_000) // долгое нажатие
        repeat(24) {
            node.performTouchInput { moveBy(Offset(0f, step)) }
            rule.mainClock.advanceTimeBy(32)
            rule.waitForIdle()
        }
        node.performTouchInput { up() }
        rule.waitForIdle()
    }

    @Test
    fun draggingTheHandleReordersInsideItsSectionOnly() {
        val standard = Exercises.session(Exercises.initial(ExerciseSet.STRENGTH))
        var settings by mutableStateOf(PostRunSettings())
        rule.setContent {
            IntervalTheme {
                PostRunEditorScreen(ExerciseSet.STRENGTH, {}, standard, settings, emptyList(), onChange = { settings = it(settings) }, onBack = {}, toggles = {})
            }
        }
        fun ids(section: PostRunSection) = PostRun.editable(standard, settings, ExerciseSet.STRENGTH).rows(section).map { it.id }
        assertEquals(listOf("knee_pushup", "squat", "bench_dip", "jump_squat"), ids(PostRunSection.CIRCUIT))

        // Первое упражнение круга — на одну строку вниз.
        dragHandle("knee_pushup", 1.2f)
        assertEquals(listOf("squat", "knee_pushup", "bench_dip", "jump_squat"), ids(PostRunSection.CIRCUIT))
        // И ещё на две — в конец круга.
        dragHandle("knee_pushup", 2.2f)
        assertEquals(listOf("squat", "bench_dip", "jump_squat", "knee_pushup"), ids(PostRunSection.CIRCUIT))
        // Обратно вверх на одну.
        dragHandle("knee_pushup", -1.2f)
        assertEquals(listOf("squat", "bench_dip", "knee_pushup", "jump_squat"), ids(PostRunSection.CIRCUIT))

        // Из своей части строка не уходит: последнюю в круге тянем далеко вниз, через «После кругов» в растяжку.
        val circuit = ids(PostRunSection.CIRCUIT)
        scrollTo(postRunHandleTag("jump_squat"))
        dragHandle("jump_squat", 5f)
        assertEquals(circuit, ids(PostRunSection.CIRCUIT))
        assertEquals(listOf("plank"), ids(PostRunSection.AFTER))
        assertEquals(standard.stretch.map { it.first.id }, ids(PostRunSection.STRETCH))
        // И планку из «После кругов» — вверх, в круги.
        scrollTo(postRunHandleTag("plank"))
        dragHandle("plank", -3f)
        assertEquals(circuit, ids(PostRunSection.CIRCUIT))
        assertEquals(listOf("plank"), ids(PostRunSection.AFTER))
    }

    @Test
    fun switchedOffPartsShowANoteInsteadOfRows() {
        val standard = Exercises.session(Exercises.initial(ExerciseSet.STRENGTH))
        rule.setContent {
            IntervalTheme {
                PostRunEditorScreen(
                    ExerciseSet.STRENGTH, {}, standard, PostRunSettings(stretchOn = false), emptyList(), onChange = {}, onBack = {}, toggles = {},
                )
            }
        }
        scrollTo(postRunOffTag(PostRunSection.STRETCH))
        rule.onNodeWithTag(postRunOffTag(PostRunSection.STRETCH)).assertTextEquals("Растяжка после бега выключена — включи выше, чтобы она была.")
        assertTrue(rule.onAllNodesWithTag(postRunRowTag("stretch_quad")).fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodesWithTag(postRunAddTag(PostRunSection.STRETCH)).fetchSemanticsNodes().isEmpty())
        // Круги при этом на месте.
        scrollTo(postRunRowTag("squat"))
    }

    @Test
    fun storeAppliesEachEditToTheLatestState() {
        // Ревью, замечание b: две правки от одного старого снимка — обе должны остаться.
        val standard = Exercises.session(Exercises.initial(ExerciseSet.STRENGTH))
        fun plusOne(s: PostRunSettings) =
            s.withCustom(ExerciseSet.STRENGTH, PostRun.changeAmount(PostRun.editable(standard, s, ExerciseSet.STRENGTH), "squat", 1, PostRunSection.CIRCUIT))
        PostRunStore.update(ctx, ::plusOne)
        PostRunStore.update(ctx, ::plusOne)
        PostRunStore.update(ctx) { it.copy(stretchOn = false) }
        val saved = PostRunStore.load(ctx)
        assertEquals(17, saved.custom.getValue("STRENGTH").circuit.first { it.id == "squat" }.reps)
        assertFalse(saved.stretchOn)
    }

    @Test
    fun planListPencilOpensThatWorkoutAndItsEditorLeadsToThePostRunBlock() {
        val items = listOf(
            QueueItem(1, easyPlan(5.0), manual = false, doneWorkoutId = 100),
            QueueItem(2, intervalPlan(4, 400, 400), manual = false, doneWorkoutId = null),
            QueueItem(3, easyPlan(6.4), manual = true, doneWorkoutId = null),
        )
        val opened = mutableListOf<Long>()
        var screen by mutableStateOf(0)
        var postRun: ExerciseSet? = null
        rule.setContent {
            IntervalTheme {
                if (screen == 0) {
                    PlanScreen(items, mapOf(100L to 1_700_000_000_000), {}, { opened += it }, {}, {}, activeItemId = 2)
                } else {
                    EditWorkoutScreen(items[2].plan, isNew = false, onSave = {}, onBack = {}, onPostRun = { postRun = it })
                }
            }
        }
        // Карандаш — у невыполненной тренировки; у выполненной и у идущей его нет.
        assertTrue(rule.onAllNodesWithTag(planEditTag(1)).fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodesWithTag(planEditTag(2)).fetchSemanticsNodes().isEmpty())
        rule.onNodeWithTag(planEditTag(3)).performClick()
        assertEquals(listOf(3L), opened)

        rule.runOnIdle { screen = 1 }
        rule.onNodeWithTag(EDIT_POST_RUN_TAG).assertTextEquals("Упражнения после бега").performClick()
        assertEquals(items[2].plan.exercises, postRun)
        // «Нет» упражнений после — и вести некуда.
        rule.onNodeWithTag(exercisesTag(null)).performClick()
        assertTrue(rule.onAllNodesWithTag(EDIT_POST_RUN_TAG).fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun preRunCheckBlocksCoarseOnlyAndHintsAboutBatteryOnce() {
        assertEquals(PreRun.COARSE_ONLY, PreRunCheck.decide(LocationAccess.COARSE_ONLY, batteryExempt = true, batteryHintShown = true))
        assertEquals(PreRun.NO_PERMISSION, PreRunCheck.decide(LocationAccess.NONE, batteryExempt = true, batteryHintShown = true))
        assertEquals(PreRun.BATTERY_HINT, PreRunCheck.decide(LocationAccess.FINE, batteryExempt = false, batteryHintShown = false))
        assertEquals(PreRun.OK, PreRunCheck.decide(LocationAccess.FINE, batteryExempt = false, batteryHintShown = true))
        assertEquals(PreRun.OK, PreRunCheck.decide(LocationAccess.FINE, batteryExempt = true, batteryHintShown = false))
    }

    @Test
    fun coarseDialogHasNoStartAndBatteryHintStartsEvenOnLater() {
        var kind by mutableStateOf<PreRun?>(PreRun.COARSE_ONLY)
        var started = 0
        var closed = 0
        rule.setContent { IntervalTheme { PreRunDialog(kind, onClose = { closed++; kind = null }, onStart = { started++; kind = null }) } }
        rule.onNodeWithTag(PRE_RUN_COARSE_TAG).assertExists()
        rule.onNodeWithText("Открыть настройки").assertExists()
        assertTrue(rule.onAllNodesWithTag(PRE_RUN_START_TAG).fetchSemanticsNodes().isEmpty())
        assertTrue(rule.onAllNodesWithText("Начать тренировку").fetchSemanticsNodes().isEmpty())
        rule.onNodeWithText("Отмена").performClick()
        assertEquals(0, started)
        assertEquals(1, closed)

        rule.runOnIdle { kind = PreRun.BATTERY_HINT }
        rule.onNodeWithTag(PRE_RUN_BATTERY_TAG).assertExists()
        rule.onNodeWithText("Контроль активности: «Нет ограничений»").assertExists()
        rule.onNodeWithTag(PRE_RUN_START_TAG).performClick()
        assertEquals(1, started)
        // Ревью, пункт 4: «Позже» тоже начинает тренировку, а не отменяет старт.
        rule.runOnIdle { kind = PreRun.BATTERY_HINT }
        rule.onNodeWithTag(PRE_RUN_LATER_TAG).performClick()
        assertEquals(2, started)
        assertEquals(1, closed)
    }
}
