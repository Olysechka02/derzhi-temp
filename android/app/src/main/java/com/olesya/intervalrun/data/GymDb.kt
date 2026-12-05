package com.olesya.intervalrun.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import com.olesya.intervalrun.domain.gym.CatalogExercise
import com.olesya.intervalrun.domain.gym.ExerciseDetails
import com.olesya.intervalrun.domain.gym.ExerciseKind
import com.olesya.intervalrun.domain.gym.MuscleGroup
import kotlinx.coroutines.flow.Flow

/** Упражнение каталога зала. kind / muscle — имена enum ExerciseKind / MuscleGroup. */
@Entity(tableName = "gym_exercises")
data class GymExerciseEntity(
    @PrimaryKey val id: String,
    val name: String,
    val kind: String,
    val weightStep: Double,
    val restSec: Int,
    val muscle: String,
    /** Картинка упражнения (assets/exercises/<imageId>_0/1.jpg); null — иконка группы мышц. */
    val imageId: String? = null,
    /** Из библиотеки (миграция 10 → 11): группа мышц, вспомогательные (через 
), инвентарь, подсказки (через 
). */
    val libGroup: String? = null,
    val secondary: String? = null,
    val equipment: String? = null,
    val cues: String? = null,
    /** Потолок веса, кг (миграция 12 → 13); null — без потолка. */
    val maxWeight: Double? = null,
)

/** Программа зала; растяжка — JSON-список StretchItem; target — имена TargetGroup через запятую (null — по умолчанию). */
@Entity(tableName = "gym_programs")
data class GymProgramEntity(
    @PrimaryKey val id: String,
    val name: String,
    val position: Int,
    val stretchJson: String,
    val target: String? = null,
)

/** Строка программы. section: MAIN — силовая часть, ABS — пресс. */
@Entity(tableName = "gym_program_items", indices = [Index("programId")])
data class GymProgramItemEntity(
    @PrimaryKey(autoGenerate = true) val rowId: Long = 0,
    val programId: String,
    val section: String,
    val position: Int,
    val exerciseId: String,
    val sets: Int,
    val reps: Int?,
    val seconds: Int?,
    val weight: Double?,
    val restSec: Int?,
)

/**
 * Тренировка зала. planJson — SessionPlan (снимок программы с рекомендациями на старте).
 * finished = 0 — идёт; saved = 0 у завершённой — черновик (<50%), не в истории;
 * deleted — удалена из истории, ждёт «Вернуть» или окончательного стирания.
 */
@Entity(tableName = "gym_sessions")
data class GymSessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val programId: String,
    val startedAtMs: Long,
    val endedAtMs: Long?,
    val planJson: String,
    val finished: Boolean,
    val saved: Boolean,
    val deleted: Boolean,
    /** Растяжка отмечена «Сделала» (в процент не входит). SQL-умолчание 0 — для строк до миграции 7 → 8. */
    @ColumnInfo(defaultValue = "0") val stretchDone: Boolean = false,
    /** Разминка отмечена «Сделала» (в процент не входит). Миграция 12 → 13. */
    @ColumnInfo(defaultValue = "0") val warmupDone: Boolean = false,
    /** Сколько секунд шёл таймер разминки (null — не запускала). Миграция 13 → 14. */
    val warmupSec: Int? = null,
    /** Сколько секунд шёл таймер заминки (null — не запускала). Миграция 13 → 14. */
    val cooldownSec: Int? = null,
    /** Средний и максимальный пульс тренировки (вносится на итоге или из истории). Миграция 14 → 15. */
    val avgPulse: Int? = null,
    val maxPulse: Int? = null,
)

/** Подход; пишется сразу после «+», чтобы не потеряться при смерти приложения. */
@Entity(tableName = "gym_sets", indices = [Index("sessionId"), Index("exerciseId")])
data class GymSetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val exerciseId: String,
    val setIndex: Int,
    val weight: Double?,
    val reps: Int?,
    val seconds: Int?,
    val atMs: Long,
    val comment: String?,
)

/** Глобальное состояние прогрессии степпера (одна строка, id = 1): JSON StepperProgress. */
@Entity(tableName = "stepper_state")
data class StepperStateEntity(
    @PrimaryKey val id: Int,
    val json: String,
)

/**
 * Блок степпера. sessionId null — «Только степпер». planJson — StepperPlan, actualJson — секунды по отрезкам.
 * feel — имя Feel; answered = 0 — ушла, не ответив; deleted — удалён из истории, ждёт «Вернуть».
 */
@Entity(tableName = "stepper_blocks", indices = [Index("sessionId")])
data class StepperBlockEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long?,
    val startedAtMs: Long,
    val endedAtMs: Long,
    val planJson: String,
    val actualJson: String,
    val feel: String?,
    val avgPulse: Int?,
    val pulseUnknown: Boolean,
    val skipped: Boolean,
    val answered: Boolean,
    val deleted: Boolean,
    /** Максимальный пульс блока (необязательный). Миграция 14 → 15. */
    val maxPulse: Int? = null,
)

data class ProgramLastDone(val programId: String, val lastMs: Long)

data class GymSessionStart(val id: Long, val startedAtMs: Long)

@Dao
interface GymDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertExercises(list: List<GymExerciseEntity>)

    @Query("SELECT * FROM gym_exercises")
    suspend fun exercises(): List<GymExerciseEntity>

    /** Картинка проставляется только там, где её ещё нет: правки не перезаписываются. */
    @Query("UPDATE gym_exercises SET imageId = :imageId WHERE id = :id AND imageId IS NULL")
    suspend fun fillImage(id: String, imageId: String)

    /** Сменить картинку, только если стоит прежняя по умолчанию [old] (свою не трогаем). */
    @Query("UPDATE gym_exercises SET imageId = :newImage WHERE id = :id AND imageId = :oldImage")
    suspend fun replaceDefaultImage(id: String, oldImage: String, newImage: String)

    /** Описание из библиотеки — только там, где его ещё нет. */
    @Query(
        "UPDATE gym_exercises SET libGroup = :group, secondary = :secondary, equipment = :equipment, cues = :cues " +
            "WHERE id = :id AND libGroup IS NULL",
    )
    suspend fun fillDetails(id: String, group: String, secondary: String, equipment: String, cues: String)

    @Query("SELECT COUNT(*) FROM gym_programs")
    suspend fun programCount(): Int

    @Insert
    suspend fun insertPrograms(list: List<GymProgramEntity>)

    @Insert
    suspend fun insertProgramItems(list: List<GymProgramItemEntity>)

    @Query("SELECT * FROM gym_programs ORDER BY position")
    fun programsFlow(): Flow<List<GymProgramEntity>>

    @Query("SELECT * FROM gym_programs ORDER BY position")
    suspend fun programs(): List<GymProgramEntity>

    @Query("SELECT * FROM gym_program_items ORDER BY programId, section DESC, position")
    fun programItemsFlow(): Flow<List<GymProgramItemEntity>>

    /** Правки 7: степпер больше не часть программы зала. */
    @Query("DELETE FROM gym_program_items WHERE section = 'STEPPER'")
    suspend fun deleteStepperProgramRows(): Int

    @Query("SELECT * FROM gym_program_items WHERE section = 'ABS' ORDER BY programId, position")
    suspend fun absProgramRows(): List<GymProgramItemEntity>

    @Query("SELECT COALESCE(MAX(position) + 1, 0) FROM gym_program_items WHERE programId = :programId AND section = 'MAIN'")
    suspend fun mainItemCount(programId: String): Int

    @Query("UPDATE gym_program_items SET section = 'MAIN', position = :position WHERE rowId = :rowId")
    suspend fun moveRowToMain(rowId: Long, position: Int)

    @Query("SELECT * FROM gym_program_items WHERE programId = :programId ORDER BY position")
    suspend fun programItems(programId: String): List<GymProgramItemEntity>

    @Insert
    suspend fun insertSession(s: GymSessionEntity): Long

    @Query("SELECT * FROM gym_sessions WHERE id = :id")
    suspend fun session(id: Long): GymSessionEntity?

    @Query("SELECT * FROM gym_sessions WHERE id = :id")
    fun sessionFlow(id: Long): Flow<GymSessionEntity?>

    @Query("SELECT * FROM gym_sessions WHERE finished = 0 ORDER BY id DESC LIMIT 1")
    suspend fun activeSession(): GymSessionEntity?

    @Query("SELECT id FROM gym_sessions WHERE finished = 0 ORDER BY id DESC LIMIT 1")
    fun activeSessionIdFlow(): Flow<Long?>

    @Query("SELECT * FROM gym_sessions WHERE finished = 0 ORDER BY id DESC LIMIT 1")
    fun activeSessionFlow(): Flow<GymSessionEntity?>

    @Query("SELECT MAX(atMs) FROM gym_sets WHERE sessionId = :sessionId")
    suspend fun lastSetAt(sessionId: Long): Long?

    @Query("DELETE FROM gym_sessions WHERE id = :id AND finished = 0")
    suspend fun deleteUnfinished(id: Long): Int

    @Query("UPDATE gym_sessions SET finished = 1, endedAtMs = :endedAtMs, saved = :saved WHERE id = :id AND finished = 0")
    suspend fun finishSession(id: Long, endedAtMs: Long, saved: Boolean)

    @Query("UPDATE gym_sessions SET saved = 1 WHERE id = :id AND finished = 1")
    suspend fun markSaved(id: Long)

    @Query("SELECT * FROM gym_sessions WHERE finished = 1 AND saved = 1 AND deleted = 0 ORDER BY startedAtMs DESC, id DESC")
    fun savedSessionsFlow(): Flow<List<GymSessionEntity>>

    @Query("SELECT * FROM gym_sessions WHERE finished = 1 AND saved = 1 AND deleted = 0 ORDER BY startedAtMs DESC, id DESC")
    suspend fun savedSessions(): List<GymSessionEntity>

    @Query(
        "SELECT programId, MAX(startedAtMs) AS lastMs FROM gym_sessions " +
            "WHERE finished = 1 AND saved = 1 AND deleted = 0 GROUP BY programId",
    )
    fun lastDoneFlow(): Flow<List<ProgramLastDone>>

    @Query("SELECT id FROM gym_sessions WHERE finished = 1 AND saved = 0")
    suspend fun draftIds(): List<Long>

    @Query("SELECT id FROM gym_sessions WHERE id = :id AND finished = 1 AND saved = 0")
    suspend fun draftId(id: Long): Long?

    @Query("UPDATE gym_sessions SET deleted = :deleted WHERE id = :id")
    suspend fun setDeleted(id: Long, deleted: Boolean)

    @Query("SELECT id FROM gym_sessions WHERE deleted = 1")
    suspend fun deletedIds(): List<Long>

    @Query("DELETE FROM gym_sets WHERE sessionId IN (:ids)")
    suspend fun deleteSetsOf(ids: List<Long>)

    @Query("DELETE FROM gym_sessions WHERE id IN (:ids)")
    suspend fun deleteSessions(ids: List<Long>)

    @Insert
    suspend fun insertSet(s: GymSetEntity): Long

    @Query("UPDATE gym_sets SET weight = :weight, reps = :reps, seconds = :seconds, comment = :comment WHERE id = :id")
    suspend fun updateSet(id: Long, weight: Double?, reps: Int?, seconds: Int?, comment: String?)

    @Query("DELETE FROM gym_sets WHERE id = :id")
    suspend fun deleteSet(id: Long)

    @Query("SELECT * FROM gym_sets WHERE sessionId = :sessionId ORDER BY atMs, id")
    fun setsFlow(sessionId: Long): Flow<List<GymSetEntity>>

    @Query("SELECT * FROM gym_sets WHERE sessionId = :sessionId ORDER BY atMs, id")
    suspend fun sets(sessionId: Long): List<GymSetEntity>

    @Query("SELECT * FROM gym_sets WHERE sessionId IN (:ids) ORDER BY sessionId, atMs, id")
    suspend fun setsOf(ids: List<Long>): List<GymSetEntity>

    @Query("SELECT * FROM gym_sets WHERE sessionId IN (SELECT id FROM gym_sessions WHERE finished = 1 AND saved = 1 AND deleted = 0)")
    fun savedSetsFlow(): Flow<List<GymSetEntity>>

    @Query("SELECT MAX(setIndex) FROM gym_sets WHERE sessionId = :sessionId AND exerciseId = :exerciseId")
    suspend fun maxSetIndex(sessionId: Long, exerciseId: String): Int?

    @Query("SELECT * FROM stepper_state WHERE id = 1")
    suspend fun stepperState(): StepperStateEntity?

    /** Строка состояния степпера: 1 — текущая прогрессия, 2 — её записи для пересчёта (StepperLedger). */
    @Query("SELECT * FROM stepper_state WHERE id = :id")
    suspend fun stepperStateRow(id: Int): StepperStateEntity?

    @Query("SELECT COALESCE(MAX(id), 0) FROM stepper_blocks")
    suspend fun maxStepperBlockId(): Long

    /** Пульс блока из истории: блок считается отвеченным, «не знаю» — только без среднего пульса. */
    @Query("UPDATE stepper_blocks SET avgPulse = :avg, maxPulse = :max, pulseUnknown = :unknown, answered = 1 WHERE id = :id")
    suspend fun setStepperPulse(id: Long, avg: Int?, max: Int?, unknown: Boolean)

    @Query("UPDATE gym_sessions SET avgPulse = :avg, maxPulse = :max WHERE id = :id")
    suspend fun setSessionPulse(id: Long, avg: Int?, max: Int?)

    /** Последний сделанный блок без ответа (вопрос о пульсе ещё висит); блоки удалённых тренировок не в счёт. */
    @Query(
        "SELECT * FROM stepper_blocks WHERE answered = 0 AND skipped = 0 AND deleted = 0 AND " +
            "(sessionId IS NULL OR sessionId IN (SELECT id FROM gym_sessions WHERE deleted = 0)) ORDER BY id DESC LIMIT 1",
    )
    suspend fun lastUnansweredStepperBlock(): StepperBlockEntity?

    @Query("SELECT * FROM stepper_state WHERE id = 1")
    fun stepperStateFlow(): Flow<StepperStateEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun putStepperState(s: StepperStateEntity)

    @Insert
    suspend fun insertStepperBlock(b: StepperBlockEntity): Long

    @Query("SELECT * FROM stepper_blocks WHERE id = :id")
    suspend fun stepperBlock(id: Long): StepperBlockEntity?

    @Query("SELECT * FROM stepper_blocks WHERE sessionId = :sessionId ORDER BY id")
    fun stepperBlocksOfFlow(sessionId: Long): Flow<List<StepperBlockEntity>>

    @Query("SELECT * FROM stepper_blocks WHERE sessionId = :sessionId ORDER BY id")
    suspend fun stepperBlocksOf(sessionId: Long): List<StepperBlockEntity>

    @Query("SELECT * FROM stepper_blocks WHERE sessionId IN (:ids) ORDER BY id")
    suspend fun stepperBlocksOfSessions(ids: List<Long>): List<StepperBlockEntity>

    @Query("SELECT * FROM stepper_blocks WHERE sessionId IN (:ids) ORDER BY id")
    fun stepperBlocksOfSessionsFlow(ids: List<Long>): Flow<List<StepperBlockEntity>>

    /** Все сделанные блоки степпера (и «Только степпер», и из тренировок): история вкладки «Степпер». */
    @Query("SELECT * FROM stepper_blocks WHERE skipped = 0 AND deleted = 0 ORDER BY startedAtMs DESC, id DESC")
    fun allStepperBlocksFlow(): Flow<List<StepperBlockEntity>>

    @Query("SELECT * FROM stepper_blocks WHERE deleted = 0 AND (sessionId IS NULL OR sessionId IN (SELECT id FROM gym_sessions WHERE finished = 1 AND saved = 1 AND deleted = 0)) ORDER BY startedAtMs, id")
    suspend fun exportableStepperBlocks(): List<StepperBlockEntity>

    @Query("SELECT * FROM stepper_blocks WHERE deleted = 0 AND (sessionId IS NULL OR sessionId IN (SELECT id FROM gym_sessions WHERE finished = 1 AND saved = 1 AND deleted = 0)) ORDER BY startedAtMs, id")
    fun exportableStepperBlocksFlow(): Flow<List<StepperBlockEntity>>

    @Query("UPDATE stepper_blocks SET feel = :feel, avgPulse = :avgPulse, pulseUnknown = :pulseUnknown, answered = 1 WHERE id = :id AND answered = 0")
    suspend fun answerStepperBlock(id: Long, feel: String?, avgPulse: Int?, pulseUnknown: Boolean): Int

    @Query("UPDATE stepper_blocks SET deleted = :deleted WHERE id = :id")
    suspend fun setStepperDeleted(id: Long, deleted: Boolean)

    @Query("DELETE FROM stepper_blocks WHERE id = :id AND deleted = 1")
    suspend fun purgeStepperBlock(id: Long)

    @Query("DELETE FROM stepper_blocks WHERE deleted = 1")
    suspend fun purgeDeletedStepperBlocks()

    /** Тренировка зала убрана: её старые блоки степпера остаются отдельными тренировками степпера. */
    @Query("UPDATE stepper_blocks SET sessionId = NULL WHERE sessionId IN (:ids)")
    suspend fun detachStepperBlocksOf(ids: List<Long>)

    /** Подходы упражнения во всех сохранённых тренировках. */
    @Query(
        "SELECT * FROM gym_sets WHERE exerciseId = :exerciseId AND sessionId IN " +
            "(SELECT id FROM gym_sessions WHERE finished = 1 AND saved = 1 AND deleted = 0) ORDER BY atMs, id",
    )
    suspend fun savedSetsOfExercise(exerciseId: String): List<GymSetEntity>

    /** Упражнения, у которых есть подходы в сохранённых тренировках (замена упражнения: «с историей» — выше). */
    @Query(
        "SELECT DISTINCT exerciseId FROM gym_sets WHERE sessionId IN " +
            "(SELECT id FROM gym_sessions WHERE finished = 1 AND saved = 1 AND deleted = 0)",
    )
    suspend fun savedExerciseIds(): List<String>

    // ---------- M3: редактор программ, порядок в тренировке, график, фото ----------

    @Query("SELECT * FROM gym_exercises")
    fun exercisesFlow(): Flow<List<GymExerciseEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertExercise(e: GymExerciseEntity)

    @Query("UPDATE gym_exercises SET weightStep = :step WHERE id = :id")
    suspend fun setWeightStep(id: String, step: Double)

    @Query("DELETE FROM gym_program_items WHERE programId = :programId")
    suspend fun deleteProgramItems(programId: String)

    @Query("UPDATE gym_programs SET name = :name, stretchJson = :stretchJson WHERE id = :id")
    suspend fun updateProgram(id: String, name: String, stretchJson: String)

    @Query("UPDATE gym_sessions SET planJson = :planJson WHERE id = :id AND finished = 0")
    suspend fun setActivePlan(id: Long, planJson: String): Int

    @Query("UPDATE gym_exercises SET maxWeight = :maxWeight WHERE id = :id")
    suspend fun setMaxWeight(id: String, maxWeight: Double?)

    @Query("UPDATE gym_sessions SET warmupDone = :done WHERE id = :id")
    suspend fun setWarmupDone(id: Long, done: Boolean)

    @Query("UPDATE gym_sessions SET stretchDone = :done WHERE id = :id")
    suspend fun setStretchDone(id: Long, done: Boolean)

    /** Время таймера разминки: больше записанного — перезаписывается («Заново» не уменьшает). */
    @Query("UPDATE gym_sessions SET warmupSec = :sec WHERE id = :id AND (warmupSec IS NULL OR warmupSec < :sec)")
    suspend fun recordWarmupSec(id: Long, sec: Int)

    @Query("UPDATE gym_sessions SET cooldownSec = :sec WHERE id = :id AND (cooldownSec IS NULL OR cooldownSec < :sec)")
    suspend fun recordCooldownSec(id: Long, sec: Int)

    /** Начала сохранённых тренировок с подходами упражнения — для импорта без дублей. */
    @Query(
        "SELECT DISTINCT s.startedAtMs FROM gym_sessions s JOIN gym_sets t ON t.sessionId = s.id " +
            "WHERE s.finished = 1 AND s.saved = 1 AND s.deleted = 0 AND t.exerciseId = :exerciseId",
    )
    suspend fun savedStartsWithExercise(exerciseId: String): List<Long>

    @Insert
    suspend fun insertSets(list: List<GymSetEntity>)

    @Query("SELECT id, startedAtMs FROM gym_sessions")
    suspend fun allSessionStarts(): List<GymSessionStart>

    @Query("SELECT startedAtMs FROM stepper_blocks")
    suspend fun allBlockStarts(): List<Long>

    // ---------- Главная «Зал»: своя программа, группа мышц, сводка за 7 дней ----------

    @Query("SELECT COALESCE(MAX(position), -1) FROM gym_programs")
    suspend fun maxProgramPosition(): Int

    /** [target] — имена TargetGroup через запятую (одно имя — как раньше); null — по умолчанию. */
    @Query("UPDATE gym_programs SET target = :target WHERE id = :id")
    suspend fun setProgramTarget(id: String, target: String?)

    @Query("DELETE FROM gym_programs WHERE id = :id")
    suspend fun deleteProgram(id: String)

    /** Тренировки зала с начала [sinceMs] (любого статуса — сводка сама отбирает сохранённые). */
    @Query("SELECT * FROM gym_sessions WHERE startedAtMs > :sinceMs")
    fun sessionsSinceFlow(sinceMs: Long): Flow<List<GymSessionEntity>>

    @Query("SELECT * FROM gym_sets WHERE sessionId IN (SELECT id FROM gym_sessions WHERE startedAtMs > :sinceMs AND finished = 1 AND saved = 1 AND deleted = 0)")
    fun savedSetsSinceFlow(sinceMs: Long): Flow<List<GymSetEntity>>

    @Query("SELECT * FROM stepper_blocks WHERE startedAtMs > :sinceMs")
    fun stepperBlocksSinceFlow(sinceMs: Long): Flow<List<StepperBlockEntity>>

    @Query("SELECT * FROM stepper_blocks WHERE startedAtMs > :sinceMs")
    suspend fun stepperBlocksSince(sinceMs: Long): List<StepperBlockEntity>
}

/** Списки описания хранятся строками через перевод строки. */
private fun joinLines(list: List<String>): String = list.joinToString("\n")

private fun splitLines(text: String?): List<String> = text?.split("\n")?.filter { it.isNotBlank() }.orEmpty()

/** Описание из библиотеки; null — его нет (своё упражнение). */
internal fun GymExerciseEntity.details(): ExerciseDetails? =
    libGroup?.let { ExerciseDetails(it, splitLines(secondary), equipment.orEmpty(), splitLines(cues)) }

/** Строка каталога в домен; неизвестный вид — null, неизвестная группа — пресс (иконка). */
internal fun GymExerciseEntity.toCatalog(): CatalogExercise? {
    val k = ExerciseKind.entries.firstOrNull { it.name == kind } ?: return null
    val m = MuscleGroup.entries.firstOrNull { it.name == muscle } ?: MuscleGroup.CORE
    return CatalogExercise(id, name, k, weightStep, m, restSec, imageId, details(), maxWeight)
}

internal fun CatalogExercise.toEntity(): GymExerciseEntity = GymExerciseEntity(
    id, name, kind.name, weightStep, restSec, muscle.name, imageId,
    libGroup = details?.group,
    secondary = details?.let { joinLines(it.secondary) },
    equipment = details?.equipment,
    cues = details?.let { joinLines(it.cues) },
    maxWeight = maxWeight,
)

internal suspend fun GymDao.fillDetails(id: String, d: ExerciseDetails) =
    fillDetails(id, d.group, joinLines(d.secondary), d.equipment, joinLines(d.cues))
