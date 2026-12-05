package com.olesya.intervalrun.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.olesya.intervalrun.domain.start.Level
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Режим «для всех» (seedOwner = false): на пустой базе ни программ, ни очереди, ни состояния степпера — до входа с нуля. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OpenSeedPolicyTest {
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val opened = mutableListOf<AppDatabase>()

    private fun open(name: String): AppDatabase {
        ctx.deleteDatabase(name)
        return Room.databaseBuilder(ctx, AppDatabase::class.java, name)
            .allowMainThreadQueries().addMigrations(*AppDatabase.MIGRATIONS).build().also { opened += it }
    }

    @After
    fun close() {
        opened.forEach { it.close() }
    }

    private fun count(db: AppDatabase, table: String): Int =
        db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM `$table`").use { it.moveToFirst(); it.getInt(0) }

    @Test
    fun emptyBaseStaysEmptyAfterStartupSeeding() = runBlocking {
        val db = open("open-empty.db")
        val repo = Repository(db, seedOwner = false)
        val gym = GymRepository(db, seedOwner = false)
        repo.ensureSeeded()
        gym.ensureSeeded()
        assertTrue(gym.programs().first().isEmpty())
        assertTrue(repo.queue().first().isEmpty())
        assertEquals(0, count(db, "gym_program_items"))
        assertEquals(0, count(db, "stepper_state"))
        assertEquals(0, count(db, "stepper_blocks"))
        assertEquals(0, count(db, "workouts"))
        // Каталог упражнений общий: он нужен программам, которые человек соберёт на входе.
        assertTrue(count(db, "gym_exercises") > 0)
    }

    @Test
    fun startupSeedingIsRepeatableAndKeepsWhatOnboardingInstalled() = runBlocking {
        val db = open("open-after.db")
        val repo = Repository(db, seedOwner = false)
        val gym = GymRepository(db, seedOwner = false)
        repo.ensureSeeded()
        gym.ensureSeeded()
        assertTrue(repo.installRunStart(Level.BEGINNER, 3))
        assertTrue(gym.installStepperStart(Level.INTERMEDIATE, 7))
        val queue = repo.queue().first()
        val progress = gym.stepperProgressFlow().first()
        repo.ensureSeeded()
        gym.ensureSeeded()
        assertEquals(queue, repo.queue().first())
        assertEquals(progress, gym.stepperProgressFlow().first())
        assertTrue(gym.programs().first().isEmpty())
    }
}
