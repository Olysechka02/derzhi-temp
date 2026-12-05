package com.olesya.intervalrun.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "queue_items")
data class QueueItemEntity(
    @PrimaryKey val id: Long,
    val position: Int,
    val planJson: String,
    val manual: Boolean,
    val doneWorkoutId: Long?,
)

@Entity(tableName = "workouts")
data class WorkoutEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val startedAtMs: Long,
    val type: String,
    val planJson: String?,
    val queueItemId: Long?,
    val meters: Double,
    val seconds: Int,
    val resultsJson: String,
    val counted: Boolean,
    val knee: Int?,
    val kneeFromKm: Int?,
    val pulseAvg: Int?,
    val pulseMax: Int?,
    val photoUri: String?,
    val finished: Boolean,
    val snapshotJson: String?,
    /**
     * false — черновик: незасчитанная (<80%) тренировка, которую Олеся ещё не сохранила на итоге.
     * Черновик не виден в истории, не влияет на прогрессию и не закрывает элемент очереди.
     * SQL-умолчание 1 — только для строк, записанных до миграции; новые записи задают значение явно.
     */
    @ColumnInfo(defaultValue = "1") val saved: Boolean,
    /**
     * Итог этой тренировки уже открывался. Черновик с false дописан, пока приложения не было на экране
     * (сервис закончил план сам): при запуске его итог открывается, а уборка его не трогает.
     */
    @ColumnInfo(defaultValue = "1") val summaryShown: Boolean,
    /**
     * Удалена из истории, но ещё можно «Вернуть»: не видна нигде (история, прогрессия, экспорт).
     * Строка, трек и фото стираются окончательно после снекбара или при следующем запуске.
     */
    @ColumnInfo(defaultValue = "0") val deleted: Boolean = false,
)

@Entity(tableName = "fixes", indices = [Index("runId")])
data class FixEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
    val runId: Long,
    val tMs: Long,
    val lat: Double,
    val lon: Double,
    val accuracyM: Float,
)

@Entity(tableName = "exercise_progress")
data class ExerciseProgressEntity(
    @PrimaryKey val `set`: String,
    val json: String,
)

@Dao
interface AppDao {
    @Query("SELECT * FROM queue_items ORDER BY position")
    fun queueFlow(): Flow<List<QueueItemEntity>>

    @Query("SELECT * FROM queue_items ORDER BY position")
    suspend fun queueList(): List<QueueItemEntity>

    @Query("SELECT COUNT(*) FROM queue_items")
    suspend fun queueCount(): Int

    @Query("SELECT COUNT(*) FROM workouts")
    suspend fun workoutCount(): Int

    @Query("SELECT id FROM workouts")
    suspend fun allWorkoutIds(): List<Long>

    @Query("DELETE FROM queue_items")
    suspend fun clearQueue()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertQueue(items: List<QueueItemEntity>)

    @Transaction
    suspend fun replaceQueue(items: List<QueueItemEntity>) {
        clearQueue()
        insertQueue(items)
    }

    @Insert
    suspend fun insertWorkout(w: WorkoutEntity): Long

    @Query("SELECT * FROM workouts WHERE id = :id")
    suspend fun workout(id: Long): WorkoutEntity?

    @Query("SELECT * FROM workouts WHERE finished = 0 ORDER BY id DESC LIMIT 1")
    suspend fun activeWorkout(): WorkoutEntity?

    /** Элемент очереди, на котором идёт незавершённая тренировка (null — нет такой). */
    @Query("SELECT queueItemId FROM workouts WHERE finished = 0 ORDER BY id DESC LIMIT 1")
    fun activeQueueItemIdFlow(): Flow<Long?>

    /** Наибольший id элемента очереди, на который когда-либо ссылалась тренировка. */
    @Query("SELECT MAX(queueItemId) FROM workouts")
    suspend fun maxWorkoutQueueItemId(): Long?

    @Query("UPDATE workouts SET finished = 1, snapshotJson = NULL, counted = 0 WHERE id = :id")
    suspend fun markAbandoned(id: Long)

    @Query("SELECT * FROM workouts WHERE finished = 1 AND saved = 1 AND deleted = 0 ORDER BY startedAtMs DESC, id DESC")
    fun finishedFlow(): Flow<List<WorkoutEntity>>

    @Query("SELECT * FROM workouts WHERE finished = 1 AND saved = 1 AND deleted = 0 ORDER BY startedAtMs DESC, id DESC")
    suspend fun finishedList(): List<WorkoutEntity>

    @Query("UPDATE workouts SET saved = 1 WHERE id = :id AND finished = 1")
    suspend fun markSaved(id: Long)

    @Query("DELETE FROM fixes WHERE runId IN (SELECT id FROM workouts WHERE id = :id AND finished = 1 AND saved = 0)")
    suspend fun deleteProvisionalFixes(id: Long)

    /** @return сколько строк удалено (0 — тренировка сохранена или её нет). */
    @Query("DELETE FROM workouts WHERE id = :id AND finished = 1 AND saved = 0")
    suspend fun deleteProvisional(id: Long): Int

    /**
     * Черновики на удаление: старше [cutoffMs] (любые, кроме текущей незавершённой [activeId])
     * и, если [shownFinished], завершённые черновики, итог которых уже показывался (ушла, не сохранив).
     */
    @Query(
        "SELECT id FROM workouts WHERE saved = 0 AND id != :activeId AND " +
            "(startedAtMs < :cutoffMs OR (:shownFinished AND finished = 1 AND summaryShown = 1))",
    )
    suspend fun provisionalToClean(cutoffMs: Long, activeId: Long, shownFinished: Boolean): List<Long>

    @Query("UPDATE workouts SET summaryShown = 1 WHERE id = :id")
    suspend fun markSummaryShown(id: Long)

    /** Самая свежая завершённая тренировка (засчитанная или черновик), итог которой ещё не показывался. */
    @Query(
        "SELECT id FROM workouts WHERE finished = 1 AND deleted = 0 AND summaryShown = 0 AND startedAtMs >= :sinceMs " +
            "ORDER BY startedAtMs DESC, id DESC LIMIT 1",
    )
    suspend fun unseenFinishedId(sinceMs: Long): Long?

    @Query("SELECT COUNT(*) FROM workouts WHERE id = :id AND finished = 1 AND deleted = 0 AND summaryShown = 0")
    suspend fun summaryPendingCount(id: Long): Int

    @Query("DELETE FROM fixes WHERE runId IN (:ids)")
    suspend fun deleteFixesOf(ids: List<Long>)

    @Query("DELETE FROM workouts WHERE id IN (:ids)")
    suspend fun deleteWorkouts(ids: List<Long>)

    @Query("UPDATE workouts SET deleted = :deleted WHERE id = :id")
    suspend fun setDeleted(id: Long, deleted: Boolean)

    @Query("SELECT id FROM workouts WHERE deleted = 1")
    suspend fun deletedIds(): List<Long>

    @Query("UPDATE queue_items SET doneWorkoutId = NULL WHERE doneWorkoutId = :workoutId")
    suspend fun unlinkQueueItems(workoutId: Long)

    @Query("SELECT * FROM queue_items WHERE id = :id")
    suspend fun queueItem(id: Long): QueueItemEntity?

    @Query("UPDATE queue_items SET planJson = :planJson, doneWorkoutId = :workoutId WHERE id = :id AND doneWorkoutId IS NULL")
    suspend fun relinkQueueItem(id: Long, planJson: String, workoutId: Long)

    @Query("UPDATE workouts SET snapshotJson = :json WHERE id = :id")
    suspend fun setSnapshot(id: Long, json: String)

    @Query(
        "UPDATE workouts SET finished = 1, snapshotJson = NULL, meters = :meters, seconds = :seconds, " +
            "resultsJson = :resultsJson, counted = :counted, saved = :saved WHERE id = :id",
    )
    suspend fun markFinished(id: Long, meters: Double, seconds: Int, resultsJson: String, counted: Boolean, saved: Boolean)

    @Query("UPDATE queue_items SET doneWorkoutId = :workoutId WHERE id = :queueItemId")
    suspend fun linkQueueItem(queueItemId: Long, workoutId: Long)

    @Query(
        "UPDATE workouts SET knee = :knee, kneeFromKm = :kneeFromKm, pulseAvg = :pulseAvg, " +
            "pulseMax = :pulseMax, photoUri = :photoUri WHERE id = :id",
    )
    suspend fun setAfterRun(id: Long, knee: Int?, kneeFromKm: Int?, pulseAvg: Int?, pulseMax: Int?, photoUri: String?)

    @Query("UPDATE workouts SET pulseAvg = :pulseAvg, pulseMax = :pulseMax WHERE id = :id")
    suspend fun setRunPulse(id: Long, pulseAvg: Int?, pulseMax: Int?)

    @Query("UPDATE queue_items SET planJson = :planJson, manual = 1 WHERE id = :id")
    suspend fun setQueuePlan(id: Long, planJson: String)

    @Insert
    suspend fun insertFixes(fixes: List<FixEntity>)

    @Query("SELECT * FROM fixes WHERE runId = :runId ORDER BY tMs")
    suspend fun fixes(runId: Long): List<FixEntity>

    @Query("SELECT * FROM exercise_progress WHERE `set` = :set")
    suspend fun progress(set: String): ExerciseProgressEntity?

    @Query("SELECT * FROM exercise_progress")
    suspend fun allProgress(): List<ExerciseProgressEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putProgress(p: ExerciseProgressEntity)
}

@Database(
    entities = [
        QueueItemEntity::class, WorkoutEntity::class, FixEntity::class, ExerciseProgressEntity::class,
        GymExerciseEntity::class, GymProgramEntity::class, GymProgramItemEntity::class, GymSessionEntity::class, GymSetEntity::class,
        StepperStateEntity::class, StepperBlockEntity::class, AchievementEntity::class, PhotoEntity::class,
    ],
    version = AppDatabase.VERSION,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): AppDao
    abstract fun gymDao(): GymDao
    abstract fun achievementDao(): AchievementDao
    abstract fun photoDao(): PhotoDao

    companion object {
        const val VERSION = 16

        /** 1 → 2: флаг saved; все тренировки, записанные до правила сохранения, остаются в истории. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `workouts` ADD COLUMN `saved` INTEGER NOT NULL DEFAULT 1")
            }
        }

        /** 2 → 3: флаг summaryShown; у всех прежних тренировок итог считается уже показанным. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `workouts` ADD COLUMN `summaryShown` INTEGER NOT NULL DEFAULT 1")
            }
        }

        /** 3 → 4: флаг deleted (удалена, ждёт окончательного стирания); все прежние тренировки на месте. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `workouts` ADD COLUMN `deleted` INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** 4 → 5: раздел «Зал» — новые таблицы; беговые данные не трогаются. Программы закладываются при запуске. */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `gym_exercises` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `kind` TEXT NOT NULL, `weightStep` REAL NOT NULL, `restSec` INTEGER NOT NULL, `muscle` TEXT NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `gym_programs` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `position` INTEGER NOT NULL, `stretchJson` TEXT NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `gym_program_items` (`rowId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `programId` TEXT NOT NULL, `section` TEXT NOT NULL, `position` INTEGER NOT NULL, `exerciseId` TEXT NOT NULL, `sets` INTEGER NOT NULL, `reps` INTEGER, `seconds` INTEGER, `weight` REAL, `restSec` INTEGER)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_gym_program_items_programId` ON `gym_program_items` (`programId`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `gym_sessions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `programId` TEXT NOT NULL, `startedAtMs` INTEGER NOT NULL, `endedAtMs` INTEGER, `planJson` TEXT NOT NULL, `finished` INTEGER NOT NULL, `saved` INTEGER NOT NULL, `deleted` INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `gym_sets` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sessionId` INTEGER NOT NULL, `exerciseId` TEXT NOT NULL, `setIndex` INTEGER NOT NULL, `weight` REAL, `reps` INTEGER, `seconds` INTEGER, `atMs` INTEGER NOT NULL, `comment` TEXT)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_gym_sets_sessionId` ON `gym_sets` (`sessionId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_gym_sets_exerciseId` ON `gym_sets` (`exerciseId`)")
            }
        }

        /**
         * 5 → 6: степпер — состояние прогрессии и блоки; в каждую уже заложенную программу без степпера
         * добавляется строка степпера (между силовой частью и прессом). Остальные правки программ не трогаются.
         */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `stepper_state` (`id` INTEGER NOT NULL, `json` TEXT NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `stepper_blocks` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `sessionId` INTEGER, `startedAtMs` INTEGER NOT NULL, `endedAtMs` INTEGER NOT NULL, `planJson` TEXT NOT NULL, `actualJson` TEXT NOT NULL, `feel` TEXT, `avgPulse` INTEGER, `pulseUnknown` INTEGER NOT NULL, `skipped` INTEGER NOT NULL, `answered` INTEGER NOT NULL, `deleted` INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_stepper_blocks_sessionId` ON `stepper_blocks` (`sessionId`)")
                db.execSQL(
                    "INSERT INTO `gym_program_items` (`programId`, `section`, `position`, `exerciseId`, `sets`) " +
                        "SELECT `id`, 'STEPPER', 0, 'stepper', 1 FROM `gym_programs` WHERE `id` NOT IN " +
                        "(SELECT `programId` FROM `gym_program_items` WHERE `section` = 'STEPPER')",
                )
            }
        }

        /** 6 → 7: картинка упражнения каталога; сами id проставляет GymRepository.ensureSeeded (только пустые). */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `gym_exercises` ADD COLUMN `imageId` TEXT")
            }
        }

        /** 7 → 8: отметка растяжки у тренировки зала; у прежних тренировок — не отмечена. */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `gym_sessions` ADD COLUMN `stretchDone` INTEGER NOT NULL DEFAULT 0")
            }
        }

        /**
         * 8 → 9: «4 круга оптимально для роста мышц» — в программах владельца 4 подхода там, где их было 4 в прежнем
         * приложении. Меняется только число подходов и только у строк, которые всё ещё равны старому сиду
         * (подходы, повторы, вес, без секунд и своего отдыха): правки пользователя не трогаются.
         * Сами строки старого сида — в [PersonalMigrations] (только сборка personal; в open там пусто: такая база
         * всегда создаётся сразу на последней версии и до этой миграции не доходит).
         */
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                PersonalMigrations.seedSetsToFour(db)
            }
        }

        /** 9 → 10: группа мышц программы (силуэт на карточке); у прежних программ — по умолчанию (NULL). */
        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `gym_programs` ADD COLUMN `target` TEXT")
            }
        }

        /**
         * 10 → 11: библиотека упражнений — у каталога группа мышц, вспомогательные, инвентарь и подсказки
         * по технике (NULL у прежних строк; заполняет GymRepository.ensureSeeded, только пустые).
         */
        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                listOf("libGroup", "secondary", "equipment", "cues").forEach {
                    db.execSQL("ALTER TABLE `gym_exercises` ADD COLUMN `$it` TEXT")
                }
            }
        }

        /** 11 → 12: заработанные достижения — новая пустая таблица; остальное не трогается (история посчитается при запуске). */
        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `achievements` (`id` TEXT NOT NULL, `earnedAtMs` INTEGER NOT NULL, `seen` INTEGER NOT NULL, `celebrated` INTEGER NOT NULL, PRIMARY KEY(`id`))")
            }
        }

        /** 13 → 14 (правки 5, зал): сколько шли таймеры разминки и заминки; у прежних тренировок — NULL (нет данных). */
        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `gym_sessions` ADD COLUMN `warmupSec` INTEGER")
                db.execSQL("ALTER TABLE `gym_sessions` ADD COLUMN `cooldownSec` INTEGER")
            }
        }

        /**
         * 14 → 15 (правки 6, зал): пульс тренировки зала (средний и максимальный) и максимальный пульс блока
         * степпера — вносятся из истории; у прежних записей — NULL.
         */
        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `gym_sessions` ADD COLUMN `avgPulse` INTEGER")
                db.execSQL("ALTER TABLE `gym_sessions` ADD COLUMN `maxPulse` INTEGER")
                db.execSQL("ALTER TABLE `stepper_blocks` ADD COLUMN `maxPulse` INTEGER")
            }
        }

        /**
         * 15 → 16 (правки 6, фото): таблица фото (бег, зал, блок степпера — по несколько на тренировку).
         * Прежнее фото каждой тренировки бега переезжает в неё; фото зала (файлы) подхватывается при запуске.
         */
        val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `photos` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `kind` TEXT NOT NULL, `ownerId` INTEGER NOT NULL, `uri` TEXT NOT NULL, `atMs` INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_photos_kind_ownerId` ON `photos` (`kind`, `ownerId`)")
                db.execSQL(
                    "INSERT INTO `photos` (`kind`, `ownerId`, `uri`, `atMs`) " +
                        "SELECT 'run', `id`, `photoUri`, `startedAtMs` FROM `workouts` WHERE `photoUri` IS NOT NULL",
                )
            }
        }

        val MIGRATIONS: Array<Migration> = arrayOf(
            MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8,
            MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, GymMigration13.migration(), MIGRATION_13_14,
            MIGRATION_14_15, MIGRATION_15_16,
        )
    }
}
