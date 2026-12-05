package com.olesya.intervalrun.ui.onboarding

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.olesya.intervalrun.data.AppDatabase
import com.olesya.intervalrun.data.GymRepository
import com.olesya.intervalrun.data.Repository
import com.olesya.intervalrun.domain.gym.ExerciseLibrary
import com.olesya.intervalrun.domain.gym.stepper.StepperText
import com.olesya.intervalrun.domain.onboarding.Pursuit
import com.olesya.intervalrun.domain.start.GymPlace
import com.olesya.intervalrun.domain.start.Level
import com.olesya.intervalrun.domain.start.gymStart
import com.olesya.intervalrun.ui.setup.SetupPrefs
import com.olesya.intervalrun.ui.setup.StepperPrefs
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** «Уровень и программа»: первый выбор на пустой базе и смена уровня позже, когда история уже есть. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProgramSetupTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private var clock = 1_000_000L
    private val dbs = mutableListOf<AppDatabase>()

    private fun db(name: String): AppDatabase {
        ctx.deleteDatabase(name)
        return Room.databaseBuilder(ctx, AppDatabase::class.java, name).allowMainThreadQueries()
            .addMigrations(*AppDatabase.MIGRATIONS).build().also { dbs += it }
    }

    @After
    fun close() = dbs.forEach { it.close() }

    private fun repo(db: AppDatabase) = Repository(
        db,
        runsPerWeek = { SetupPrefs.runsPerWeek(ctx) }, saveRunsPerWeek = { SetupPrefs.setRunsPerWeek(ctx, it) },
        runRestartAt = { SetupPrefs.runRestartAt(ctx) }, saveRunRestartAt = { SetupPrefs.setRunRestartAt(ctx, it) },
        seedOwner = false,
    ) { clock++ }

    private fun gymRepo(db: AppDatabase) = GymRepository(
        db, library = { ExerciseLibrary.parse(File("src/main/assets/exercise_library.json").readText()) }, seedOwner = false,
    ) { clock++ }

    private fun rows(db: AppDatabase, sql: String): Int =
        db.openHelper.readableDatabase.query(sql).use { it.moveToFirst(); it.getInt(0) }

    // ---- первый выбор ----

    @Test
    fun runLevelsBuildTheirFirstWeeks() = runBlocking {
        val r = repo(db("ps-run.db"))
        ProgramSetup.apply(ctx, Pursuit.RUN, LevelChoice(Level.INTERMEDIATE, runDays = 2), fresh = true, r, gymRepo(db("ps-run-g.db")))
        val q = r.queue().first().filter { it.doneWorkoutId == null }
        assertEquals(4.0, q[0].plan.easyTargetKm!!, 0.0)
        assertEquals(2, q.take(2).size)
        assertEquals(2, SetupPrefs.runsPerWeek(ctx))
        assertEquals(Level.INTERMEDIATE, ProgramPrefs.level(ctx, Pursuit.RUN))
    }

    @Test
    fun stepperKnownBaseAndDontKnow() = runBlocking {
        val g = gymRepo(db("ps-st.db"))
        ProgramSetup.apply(ctx, Pursuit.STEPPER, LevelChoice(Level.INTERMEDIATE, stepperBase = 7), fresh = true, repo(db("ps-st-r.db")), g)
        assertTrue(StepperText.stage(g.stepperProgressFlow().first()).contains("2"))
        assertEquals(7, g.stepperProgressFlow().first().baseLevel)
        assertFalse(StepperPrefs.trialFirst(ctx))

        val g2 = gymRepo(db("ps-st2.db"))
        ProgramSetup.apply(ctx, Pursuit.STEPPER, LevelChoice(Level.ADVANCED, stepperBase = null), fresh = true, repo(db("ps-st2-r.db")), g2)
        assertTrue("пробный блок первым", StepperPrefs.trialFirst(ctx))
        assertEquals(STEPPER_DEFAULT_BASE, g2.stepperProgressFlow().first().baseLevel)
    }

    // ---- смена уровня: история остаётся ----

    @Test
    fun restartRunKeepsHistoryAndRestartsTheProgram() = runBlocking {
        val d = db("ps-restart-run.db")
        val r = repo(d)
        assertTrue(r.installRunStart(Level.BEGINNER, 3))
        val id = r.startRun(null, null)
        r.finishRun(id, emptyList(), 2000.0, 900) // свободный бег ≥ 0,5 км — засчитан и сохранён
        assertEquals(1, rows(d, "SELECT COUNT(*) FROM workouts"))
        assertFalse("обычный выбор после первой тренировки уже не работает", r.installRunStart(Level.ADVANCED, 3))

        r.restartRunProgram(Level.ADVANCED, 4)
        assertEquals("история на месте", 1, rows(d, "SELECT COUNT(*) FROM workouts"))
        val pending = r.queue().first().filter { it.doneWorkoutId == null }
        assertEquals(4, SetupPrefs.runsPerWeek(ctx))
        assertTrue("очередь начинается с занятий нового уровня", pending.first().plan.easyTargetKm == 6.0)
        assertTrue(pending.none { it.plan.runWalkSession != null })

        // И обратно на начальный: программа с ходьбой снова с первого занятия, хотя старые тренировки в истории есть.
        r.restartRunProgram(Level.BEGINNER, 3)
        assertEquals(1, rows(d, "SELECT COUNT(*) FROM workouts"))
        assertEquals(listOf(1, 2, 3), r.queue().first().filter { it.doneWorkoutId == null }.map { it.plan.runWalkSession })
    }

    @Test
    fun restartGymAddsNewProgramsAndKeepsEditedOnesAndSessions() = runBlocking {
        val d = db("ps-restart-gym.db")
        val g = gymRepo(d)
        val first = gymStart(Level.BEGINNER, GymPlace.GYM, 2)
        assertTrue(g.installStartPrograms(first))
        val sessionId = g.startSession(first[0].id)
        // Человек поправил вторую программу (поставил вес): её при смене уровня трогать нельзя.
        d.openHelper.writableDatabase.execSQL(
            "UPDATE gym_program_items SET weight = 12.5 WHERE programId = ? AND position = 0", arrayOf<Any>(first[1].id),
        )
        // Своя программа вне стартового набора.
        val own = com.olesya.intervalrun.domain.gym.GymProgram("myprogram_own", "Моя", first[0].items.take(2), emptyList(), emptyList())
        assertEquals(1, g.restartGymPrograms(listOf(own), emptyList()))

        val next = gymStart(Level.INTERMEDIATE, GymPlace.GYM, 3)
        val added = g.restartGymPrograms(next, previous = first)
        assertEquals(next.size, added)
        val names = g.programs().first().map { it.id }
        assertTrue("неправленая прежняя убрана", first[0].id !in names)
        assertTrue("правленая осталась", first[1].id in names)
        assertTrue("своя осталась", "myprogram_own" in names)
        assertTrue(next.all { it.id in names })
        assertEquals("вес в правленой не потерян", 12.5, g.programs().first().first { it.id == first[1].id }.items[0].weight!!, 0.0)
        assertNotNull("прошлая тренировка и её план на месте", g.session(sessionId))
        assertEquals(1, rows(d, "SELECT COUNT(*) FROM gym_sessions"))
        // Повтор того же выбора ничего не дублирует: набор программ тот же.
        g.restartGymPrograms(next, previous = next)
        assertEquals(names.toSet(), g.programs().first().map { it.id }.toSet())
        assertEquals(names.size, g.programs().first().size)
    }

    @Test
    fun restartStepperKeepsBlocksAndRebasesThePlan() = runBlocking {
        val d = db("ps-restart-st.db")
        val g = gymRepo(d)
        assertTrue(g.installStepperStart(Level.BEGINNER, 6))
        val progress0 = g.stepperProgressFlow().first()
        assertEquals(6, progress0.baseLevel)
        val after = g.restartStepper(Level.ADVANCED, 9)
        assertEquals(9, after.baseLevel)
        assertEquals(after, g.stepperProgressFlow().first())
        assertEquals("неделя 4", StepperText.stage(after))
    }

    @Test
    fun applyThroughSettingsUsesTheRestartPath() = runBlocking {
        val d = db("ps-apply-restart.db")
        val r = repo(d)
        val g = gymRepo(d)
        ProgramSetup.apply(ctx, Pursuit.GYM, LevelChoice(Level.BEGINNER, gymPlace = GymPlace.NO_MACHINE, gymDays = 2), fresh = true, r, g)
        val sid = g.startSession(g.programs().first().first().id)
        g.finishSession(sid)
        // Первый выбор после тренировки уже не пишется, а смена из настроек — пишет.
        assertFalse(g.installStartPrograms(gymStart(Level.ADVANCED, GymPlace.GYM, 3)))
        ProgramSetup.apply(ctx, Pursuit.GYM, LevelChoice(Level.ADVANCED, gymPlace = GymPlace.GYM, gymDays = 3), fresh = false, r, g)
        assertEquals(Level.ADVANCED, ProgramPrefs.level(ctx, Pursuit.GYM))
        assertTrue(g.programs().first().any { it.name == "Спина и бицепс" })
        assertTrue("прежние неправленые убраны", g.programs().first().none { it.name == "Всё тело А" })
    }
}
