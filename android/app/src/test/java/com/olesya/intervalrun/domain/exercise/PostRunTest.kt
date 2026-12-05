package com.olesya.intervalrun.domain.exercise

import com.olesya.intervalrun.domain.exercise.PostRunSection.AFTER
import com.olesya.intervalrun.domain.exercise.PostRunSection.CIRCUIT
import com.olesya.intervalrun.domain.exercise.PostRunSection.STRETCH
import com.olesya.intervalrun.domain.gym.CatalogExercise
import com.olesya.intervalrun.domain.gym.ExerciseDetails
import com.olesya.intervalrun.domain.gym.ExerciseKind
import com.olesya.intervalrun.domain.gym.MuscleGroup
import com.olesya.intervalrun.domain.model.ExerciseSet
import com.olesya.intervalrun.domain.voice.Phrases
import com.olesya.intervalrun.ui.exercises.Phase
import com.olesya.intervalrun.ui.exercises.buildSteps
import com.olesya.intervalrun.ui.exercises.circuitSetsDone
import com.olesya.intervalrun.ui.exercises.estimateMinutes
import com.olesya.intervalrun.ui.exercises.restBefore
import com.olesya.intervalrun.ui.run.PostRunFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Правки 6 (20): комплекс после бега — её: свой набор из библиотеки, пропуск, выключатели, «Вернуть стандартный». */
class PostRunTest {
    private val standard = Exercises.session(Exercises.initial(ExerciseSet.STRENGTH))

    private fun lib(id: String, name: String, equipment: String?, kind: ExerciseKind = ExerciseKind.BODYWEIGHT) = CatalogExercise(
        id, name, kind, 1.0, MuscleGroup.CORE,
        details = equipment?.let { ExerciseDetails("Пресс", emptyList(), it, listOf("Спина прямая.", "Не задерживай дыхание.")) },
    )

    private val crunch = lib("lib_crunch", "Скручивания", "Свой вес")
    private val plankLib = lib("lib_plank", "Планка на локтях", "Свой вес", ExerciseKind.TIMED)
    private val legPress = lib("lib_leg_press", "Жим ногами", "Тренажёр", ExerciseKind.WEIGHTED)

    private fun custom() = CustomSet(
        rounds = 3, restSec = 45,
        circuit = listOf(PostRun.fromCatalog(crunch), PostRun.fromCatalog(plankLib)),
        finishers = emptyList(),
    )

    @Test
    fun withoutSettingsTheStandardSetIsUntouched() {
        assertEquals(standard, PostRun.session(standard, PostRunSettings(), ExerciseSet.STRENGTH))
        assertNull(PostRun.session(null, PostRunSettings(), null))
    }

    @Test
    fun customSetFlowsThroughThePostRunFlow() {
        val settings = PostRunSettings().withCustom(ExerciseSet.STRENGTH, custom())
        val s = PostRun.session(standard, settings, ExerciseSet.STRENGTH)!!
        assertEquals(3, s.rounds)
        assertEquals(45, s.restSec)
        assertEquals(listOf("Скручивания", "Планка на локтях"), s.circuit.map { it.first.name })
        assertEquals(listOf(15, 30), s.circuit.map { it.second })
        assertTrue(s.finishers.isEmpty())
        // Растяжка остаётся стандартной.
        assertEquals(standard.stretch, s.stretch)
        val steps = buildSteps(s)
        assertEquals(3 * 2, steps.count { it.phase == Phase.CIRCUIT })
        assertTrue(steps.first { it.exercise.id == "lib_plank" }.timed)
        assertEquals(PostRunFlow.Step.EXERCISES, PostRunFlow.stepFor(s, exercisesDone = false))
        assertEquals(PostRunFlow.Step.SUMMARY, PostRunFlow.stepFor(s, exercisesDone = true))
        // Другой комплекс её набор не трогает.
        val knee = Exercises.session(Exercises.initial(ExerciseSet.KNEE))
        assertEquals(knee, PostRun.session(knee, settings, ExerciseSet.KNEE))
        // Плитка «упражнения» на главной считает подходы своего набора так же.
        assertEquals(4, circuitSetsDone(steps, reached = 5, skipped = setOf(1)))
    }

    @Test
    fun bothTogglesOffGoStraightToTheSummary() {
        val off = PostRunSettings(exercisesOn = false, stretchOn = false)
        assertNull(PostRun.session(standard, off, ExerciseSet.STRENGTH))
        assertEquals(PostRunFlow.Step.SUMMARY, PostRunFlow.stepFor(PostRun.session(standard, off, ExerciseSet.STRENGTH), exercisesDone = false))
    }

    @Test
    fun exercisesOffLeavesOnlyStretchingAndStretchOffLeavesOnlyExercises() {
        val onlyStretch = PostRun.session(standard, PostRunSettings(exercisesOn = false), ExerciseSet.STRENGTH)!!
        assertTrue(buildSteps(onlyStretch).all { it.phase == Phase.STRETCH })
        assertEquals(standard.stretch.size, buildSteps(onlyStretch).size)
        assertFalse(PostRun.hasExercises(onlyStretch))
        val noStretch = PostRun.session(standard, PostRunSettings(stretchOn = false), ExerciseSet.STRENGTH)!!
        assertTrue(buildSteps(noStretch).none { it.phase == Phase.STRETCH })
        assertTrue(PostRun.hasExercises(noStretch))
        assertEquals(PostRunFlow.Step.EXERCISES, PostRunFlow.stepFor(onlyStretch, exercisesDone = false))
    }

    @Test
    fun emptiedCustomSetWithStretchOffHasNothingToShow() {
        val empty = PostRunSettings(stretchOn = false).withCustom(ExerciseSet.STRENGTH, CustomSet(2, 60, emptyList(), emptyList()))
        assertNull(PostRun.session(standard, empty, ExerciseSet.STRENGTH))
    }

    @Test
    fun restoreDefaultBringsTheStandardSetBack() {
        val settings = PostRunSettings().withCustom(ExerciseSet.STRENGTH, custom())
        assertTrue(settings.isCustom(ExerciseSet.STRENGTH))
        val restored = settings.restored(ExerciseSet.STRENGTH)
        assertFalse(restored.isCustom(ExerciseSet.STRENGTH))
        assertEquals(standard, PostRun.session(standard, restored, ExerciseSet.STRENGTH))
    }

    @Test
    fun editorStartsFromTheCurrentStandardSet() {
        val c = PostRun.asCustom(standard)
        assertEquals(standard.rounds, c.rounds)
        assertEquals(60, c.restSec)
        assertEquals(standard.circuit.map { it.first.id }, c.circuit.map { it.id })
        assertEquals(standard.circuit.map { it.second }, c.circuit.map { it.reps })
        assertEquals(listOf("plank"), c.finishers.map { it.id })
        assertEquals(listOf(60), c.finishers.map { it.seconds })
        // Туда-обратно без правок — тот же комплекс, со стандартной озвучкой названий.
        val back = PostRun.session(standard, PostRunSettings().withCustom(ExerciseSet.STRENGTH, c), ExerciseSet.STRENGTH)!!
        assertEquals(standard.circuit, back.circuit)
        assertEquals(standard.finishers, back.finishers)
    }

    @Test
    fun editOperationsAddRemoveReorderAndClamp() {
        var c = PostRun.asCustom(standard)
        c = PostRun.add(c, crunch, CIRCUIT)
        assertEquals("lib_crunch", c.circuit.last().id)
        // Дважды одно упражнение в круг не добавляется.
        assertEquals(c, PostRun.add(c, crunch, CIRCUIT))
        c = PostRun.remove(c, "squat", CIRCUIT)
        assertFalse(c.circuit.any { it.id == "squat" })
        c = PostRun.remove(c, "plank", AFTER)
        assertTrue(c.finishers.isEmpty())
        c = PostRun.changeAmount(c, "lib_crunch", 500, CIRCUIT)
        assertEquals(PostRun.MAX_REPS, c.circuit.first { it.id == "lib_crunch" }.reps)
        c = PostRun.changeAmount(c, "lib_crunch", -500, CIRCUIT)
        assertEquals(1, c.circuit.first { it.id == "lib_crunch" }.reps)
        // Два нажатия «+» подряд — плюс два (правка от самого свежего состояния, а не от снимка экрана).
        c = PostRun.changeAmount(PostRun.changeAmount(c, "lib_crunch", 1, CIRCUIT), "lib_crunch", 1, CIRCUIT)
        assertEquals(3, c.circuit.first { it.id == "lib_crunch" }.reps)
        c = PostRun.toggleUnit(c, "lib_crunch", CIRCUIT)
        assertEquals(null, c.circuit.first { it.id == "lib_crunch" }.reps)
        assertEquals(30, c.circuit.first { it.id == "lib_crunch" }.seconds)
        c = PostRun.changeAmount(c, "lib_crunch", -5, CIRCUIT)
        assertEquals(25, c.circuit.first { it.id == "lib_crunch" }.seconds)
        assertEquals(PostRun.MAX_ROUNDS, PostRun.setRounds(c, 99).rounds)
        assertEquals(1, PostRun.setRounds(c, 0).rounds)
        assertEquals(0, PostRun.setRest(c, -5).restSec)
        assertEquals(PostRun.MAX_REST_SEC, PostRun.setRest(c, 999).restSec)
    }

    @Test
    fun dragMovesARowToItsNewPlaceInsideItsSection() {
        val c = PostRun.asCustom(standard)
        val ids = c.circuit.map { it.id }
        // Последнее — на первое место.
        assertEquals(listOf(ids[3], ids[0], ids[1], ids[2]), PostRun.moveTo(c, CIRCUIT, ids[3], 0).circuit.map { it.id })
        // Первое — в конец; место за краем списка прижимается к краю.
        assertEquals(listOf(ids[1], ids[2], ids[3], ids[0]), PostRun.moveTo(c, CIRCUIT, ids[0], 99).circuit.map { it.id })
        assertEquals(listOf(ids[1], ids[0], ids[2], ids[3]), PostRun.moveTo(c, CIRCUIT, ids[0], 1).circuit.map { it.id })
        // То же место, чужая секция или незнакомое упражнение — без изменений.
        assertEquals(c, PostRun.moveTo(c, CIRCUIT, ids[2], 2))
        assertEquals(c, PostRun.moveTo(c, AFTER, ids[2], 0))
        assertEquals(c, PostRun.moveTo(c, CIRCUIT, "nope", 0))
        // Растяжка переставляется так же, круги и «после кругов» при этом не трогаются.
        val s = c.stretch!!.map { it.id }
        val moved = PostRun.moveTo(c, STRETCH, s[2], 0)
        assertEquals(listOf(s[2], s[0], s[1]), moved.stretch!!.map { it.id })
        assertEquals(c.circuit, moved.circuit)
        assertEquals(c.finishers, moved.finishers)
    }

    @Test
    fun stretchIsTheThirdEditableSection() {
        val base = PostRun.editable(standard, PostRunSettings(), ExerciseSet.STRENGTH)
        assertEquals(standard.stretch.map { it.first.id }, base.stretch!!.map { it.id })
        // Старый сохранённый набор без растяжки открывается со стандартной растяжкой.
        val old = PostRunSettings().withCustom(ExerciseSet.STRENGTH, custom())
        assertEquals(standard.stretch.map { it.first.id }, PostRun.editable(standard, old, ExerciseSet.STRENGTH).stretch!!.map { it.id })
        var c = PostRun.add(base, plankLib, STRETCH)
        c = PostRun.remove(c, "stretch_quad", STRETCH)
        c = PostRun.changeAmount(c, "stretch_calf", 15, STRETCH)
        val s = PostRun.session(standard, PostRunSettings().withCustom(ExerciseSet.STRENGTH, c), ExerciseSet.STRENGTH)!!
        assertEquals(listOf("stretch_calf", "stretch_hamstring", "lib_plank"), s.stretch.map { it.first.id })
        assertEquals(listOf(45, 30, 30), s.stretch.map { it.second })
        // Порядок в блоке: круги → после кругов → растяжка, всегда.
        assertEquals(listOf(Phase.CIRCUIT, Phase.FINISHER, Phase.STRETCH), buildSteps(s).map { it.phase }.distinct())
    }

    @Test
    fun blockIsGroupedUnderThreeHeadersInOrder() {
        val groups = PostRun.groups(standard)
        assertEquals(listOf(CIRCUIT, AFTER, STRETCH), groups.map { it.section })
        assertEquals(
            listOf("1. Круги — повторяются 2 раза", "2. После кругов — один раз", "3. Растяжка — в конце"),
            groups.map { it.title },
        )
        assertEquals(standard.circuit, groups[0].rows)
        assertEquals(standard.finishers, groups[1].rows)
        assertEquals(standard.stretch, groups[2].rows)
        // Пустых заголовков нет, номера идут подряд.
        val onlyStretch = PostRun.session(standard, PostRunSettings(exercisesOn = false), ExerciseSet.STRENGTH)!!
        assertEquals(listOf("1. Растяжка — в конце"), PostRun.groups(onlyStretch).map { it.title })
        assertEquals("1. Круги — повторяются 1 раз", PostRun.sectionTitle(CIRCUIT, 1, 1))
        assertEquals("1. Круги — повторяются 5 раз", PostRun.sectionTitle(CIRCUIT, 1, 5))
        assertEquals("1. Круги — повторяются 4 раза", PostRun.sectionTitle(CIRCUIT, 1, 4))
    }

    @Test
    fun exercisesOnlyAfterTheCirclesStillCountForTheHomeTile() {
        // Ревью, пункт 5: свой набор только из «После кругов» ничего не писал в журнал, плитка показывала 0.
        val c = CustomSet(rounds = 1, restSec = 60, circuit = emptyList(), finishers = listOf(PostRun.fromCatalog(crunch), PostRun.fromCatalog(plankLib)))
        val s = PostRun.session(standard, PostRunSettings().withCustom(ExerciseSet.STRENGTH, c), ExerciseSet.STRENGTH)!!
        val steps = buildSteps(s)
        assertEquals(0, circuitSetsDone(steps, 0, emptySet()))
        assertEquals(1, circuitSetsDone(steps, 1, emptySet()))
        assertEquals(2, circuitSetsDone(steps, steps.size, emptySet()))
        assertEquals(1, circuitSetsDone(steps, steps.size, setOf(0)))
        // Растяжка в подходы не идёт.
        assertEquals(2, steps.count { it.phase != Phase.STRETCH })
    }

    @Test
    fun exercisesButtonIsOfferedOnlyWhenThereIsSomethingToDo() {
        assertTrue(PostRun.offers(PostRunSettings(), ExerciseSet.KNEE))
        assertFalse(PostRun.offers(PostRunSettings(exercisesOn = false, stretchOn = false), ExerciseSet.KNEE))
        assertTrue(PostRun.offers(PostRunSettings(exercisesOn = false), ExerciseSet.KNEE))
        // Ревью, замечание c: пустой свой набор при выключенной растяжке.
        val empty = PostRunSettings(stretchOn = false).withCustom(ExerciseSet.KNEE, CustomSet(2, 60, emptyList(), emptyList()))
        assertFalse(PostRun.offers(empty, ExerciseSet.KNEE))
        assertTrue(PostRun.offers(empty, ExerciseSet.STRENGTH))
    }

    @Test
    fun brokenAmountsFromStorageAreClampedOnRead() {
        // Ревью, замечание d: в JSON нет ни повторов, ни секунд — шаг на 0 секунд не получается.
        val s = PostRunSettings.decode(
            """{"custom":{"STRENGTH":{"rounds":99,"restSec":-4,"circuit":[{"id":"a","name":"А"},{"id":"b","name":"Б","reps":0},""" +
                """{"id":"c","name":"В","seconds":99999},{"id":"squat","name":"приседания","reps":-3}]}}}""",
        )
        val session = PostRun.session(standard, s, ExerciseSet.STRENGTH)!!
        assertEquals(listOf(30, 1, PostRun.MAX_SECONDS, 1), session.circuit.map { it.second })
        assertEquals(PostRun.MAX_ROUNDS, session.rounds)
        assertEquals(0, session.restSec)
        assertTrue(buildSteps(session).all { it.amount > 0 })
        assertEquals(30, session.circuit[0].first.baseSeconds)
        assertEquals(listOf(30, 1, PostRun.MAX_SECONDS, 1), PostRun.editable(standard, s, ExerciseSet.STRENGTH).circuit.map { it.amount })
    }

    @Test
    fun noMachineExercisesAreOfferedFirst() {
        assertTrue(PostRun.isNoMachine(crunch))
        assertFalse(PostRun.isNoMachine(legPress))
        assertFalse(PostRun.isNoMachine(lib("custom_x", "Своё", null)))
        val catalog = listOf(legPress, plankLib, crunch)
        assertEquals(listOf("Планка на локтях", "Скручивания", "Жим ногами"), PostRun.pick(catalog, "", noMachineOnly = false).map { it.name })
        assertEquals(listOf("Планка на локтях", "Скручивания"), PostRun.pick(catalog, "", noMachineOnly = true).map { it.name })
        assertEquals(listOf("Жим ногами"), PostRun.pick(catalog, "жим", noMachineOnly = false).map { it.name })
    }

    @Test
    fun libraryExerciseHasNoNameClipButStillSaysTheAmount() {
        val ex = PostRun.fromCatalog(crunch).toExercise()
        assertEquals("Спина прямая. Не задерживай дыхание.", ex.hint)
        val said = Phrases.exercise(ex, 15)
        assertTrue(said.none { it.startsWith("ex_") })
        assertTrue(said.contains("w_times_2"))
        // Стандартные упражнения называются по-прежнему.
        assertEquals("ex_squat", Phrases.exercise(standard.circuit[1].first, 15).first())
    }

    @Test
    fun customRestIsUsedBetweenCirclesAndInTheEstimate() {
        val settings = PostRunSettings(stretchOn = false).withCustom(ExerciseSet.STRENGTH, custom())
        val s = PostRun.session(standard, settings, ExerciseSet.STRENGTH)!!
        assertTrue(restBefore(buildSteps(s), 2))
        // 3 круга × (15 раз × 3 с + 10 с + 30 с + 10 с) + 2 отдыха по 45 с = 375 с ≈ 6 мин.
        assertEquals(6, estimateMinutes(s))
        val noRest = PostRun.session(standard, settings.withCustom(ExerciseSet.STRENGTH, custom().copy(restSec = 0)), ExerciseSet.STRENGTH)!!
        assertFalse(restBefore(buildSteps(noRest), 2, noRest.restSec))
    }

    @Test
    fun settingsSurviveJsonAndBrokenTextGivesDefaults() {
        val settings = PostRunSettings(exercisesOn = true, stretchOn = false).withCustom(ExerciseSet.KNEE, custom())
        assertEquals(settings, PostRunSettings.decode(settings.encode()))
        assertEquals(PostRunSettings(), PostRunSettings.decode(null))
        assertEquals(PostRunSettings(), PostRunSettings.decode("{broken"))
    }
}
