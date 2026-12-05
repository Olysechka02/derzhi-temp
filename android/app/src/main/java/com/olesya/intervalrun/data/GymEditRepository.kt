package com.olesya.intervalrun.data

import android.util.Log
import androidx.room.withTransaction
import com.olesya.intervalrun.domain.gym.CatalogExercise
import com.olesya.intervalrun.domain.gym.ChartSession
import com.olesya.intervalrun.domain.gym.GymProgram
import com.olesya.intervalrun.domain.gym.GymSeed
import com.olesya.intervalrun.domain.gym.GymSet
import com.olesya.intervalrun.domain.gym.PlanItem
import com.olesya.intervalrun.domain.gym.PlanSection
import com.olesya.intervalrun.domain.gym.ProgramEdit
import com.olesya.intervalrun.domain.gym.SessionPlan
import com.olesya.intervalrun.domain.gym.StretchItem
import com.olesya.intervalrun.domain.gym.TargetGroup
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

private const val TAG = "GymEditRepository"

/**
 * Правки раздела «Зал» (M3): редактор программ и каталога, порядок упражнений в идущей тренировке,
 * данные графика. Схема базы не меняется: всё ложится в существующие таблицы.
 */
class GymEditRepository(
    private val db: AppDatabase,
    private val gym: GymRepository,
) {
    private val dao = db.gymDao()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val stretchSer = ListSerializer(StretchItem.serializer())

    fun program(id: String): Flow<GymProgram?> = gym.programs().map { list -> list.firstOrNull { it.id == id } }

    /** Каталог: упражнения сида и свои, живой (меняется после «Создать» и смены шага). */
    fun catalog(): Flow<Map<String, CatalogExercise>> = dao.exercisesFlow().map { list ->
        GymSeed.catalog.associateBy { it.id } + list.mapNotNull { it.toCatalog() }.associateBy { it.id }
    }

    /** Записать программу целиком (порядок, подходы, повторы, вес, отдых). Название и растяжка не меняются. */
    suspend fun saveProgram(p: GymProgram) {
        db.withTransaction { writeItems(p) }
    }

    /** «Вернуть исходную»: программа как заложена при первом запуске. @return false — исходной нет. */
    suspend fun restoreProgram(id: String): Boolean {
        val original = ProgramEdit.original(id) ?: return false
        db.withTransaction {
            dao.updateProgram(id, original.name, json.encodeToString(stretchSer, original.stretch))
            dao.setProgramTarget(id, null)
            writeItems(original)
        }
        return true
    }

    /**
     * Новая (своя) программа с названием [name]: пустая, в конце списка, группа мышц — «Всё тело», пока не
     * выбрана другая. @return id новой программы; null — пустое название.
     */
    suspend fun createProgram(name: String, nowMs: Long = System.currentTimeMillis()): String? {
        val n = ProgramEdit.programName(name) ?: return null
        val id = "${ProgramEdit.CUSTOM_PROGRAM_PREFIX}$nowMs"
        db.withTransaction {
            dao.insertPrograms(listOf(GymProgramEntity(id, n, dao.maxProgramPosition() + 1, json.encodeToString(stretchSer, emptyList()))))
        }
        return id
    }

    /** Группы мышц программы (можно несколько; силуэт на карточке — по первой). */
    suspend fun setTargets(id: String, targets: List<TargetGroup>) = dao.setProgramTarget(id, TargetGroup.encode(targets))

    suspend fun setTarget(id: String, target: TargetGroup) = setTargets(id, listOf(target))

    /** Удалить свою программу (заложенные не удаляются). История её тренировок остаётся. @return true — удалена. */
    suspend fun deleteProgram(id: String): Boolean {
        if (!ProgramEdit.isCustomProgram(id)) return false
        db.withTransaction {
            dao.deleteProgramItems(id)
            dao.deleteProgram(id)
        }
        return true
    }

    private suspend fun writeItems(p: GymProgram) {
        dao.deleteProgramItems(p.id)
        dao.insertProgramItems(
            (p.items + p.abs).mapIndexed { i, it -> entity(p.id, SECTION_MAIN, i, it) },
        )
    }

    private fun entity(programId: String, section: String, position: Int, it: PlanItem) =
        GymProgramItemEntity(
            programId = programId, section = section, position = position, exerciseId = it.exerciseId,
            sets = it.sets, reps = it.reps, seconds = it.seconds, weight = it.weight, restSec = it.restSec,
        )

    /** Своё упражнение в каталог. */
    suspend fun addExercise(ex: CatalogExercise) {
        dao.insertExercise(ex.toEntity())
        gym.invalidateCatalog()
    }

    /** Шаг прибавки веса — у упражнения каталога, то есть во всех программах. */
    suspend fun setWeightStep(exerciseId: String, step: Double) {
        dao.setWeightStep(exerciseId, step)
        gym.invalidateCatalog()
    }

    /** Потолок веса (самая тяжёлая гантель и т. п.) — у упражнения во всех программах; null — без потолка. */
    suspend fun setMaxWeight(exerciseId: String, maxWeight: Double?) {
        dao.setMaxWeight(exerciseId, maxWeight)
        gym.invalidateCatalog()
    }

    /** Переставить упражнение в идущей тренировке (только в ней; программа не меняется). */
    suspend fun moveInSession(sessionId: Long, section: PlanSection, from: Int, to: Int) {
        db.withTransaction {
            val s = dao.session(sessionId)?.takeIf { !it.finished } ?: return@withTransaction
            val plan = decode(s.planJson) ?: return@withTransaction
            val moved = ProgramEdit.moveInSession(plan, section, from, to)
            if (moved != plan) dao.setActivePlan(sessionId, json.encodeToString(SessionPlan.serializer(), moved))
        }
    }

    /** Для графика: сохранённые и не удалённые тренировки из всех программ, где упражнение делалось. */
    suspend fun chartSessions(exerciseId: String): List<ChartSession> {
        val started = dao.savedSessions().associate { it.id to it.startedAtMs }
        return dao.savedSetsOfExercise(exerciseId)
            .groupBy { it.sessionId }
            .mapNotNull { (sid, sets) ->
                val at = started[sid] ?: return@mapNotNull null
                ChartSession(at, sets.map { GymSet(it.exerciseId, it.setIndex, it.weight, it.reps, it.seconds, it.atMs, it.comment, it.id) })
            }
    }

    /** Все тренировки зала в базе (любого статуса): id → время старта — для уборки фото удалённых. */
    suspend fun sessionStarts(): Map<Long, Long> = dao.allSessionStarts().associate { it.id to it.startedAtMs }

    private fun decode(text: String): SessionPlan? = try {
        json.decodeFromString(SessionPlan.serializer(), text).flattened()
    } catch (e: IllegalArgumentException) {
        Log.e(TAG, "bad session plan", e)
        null
    }

    private companion object {
        // Как в GymRepository.
        const val SECTION_MAIN = "MAIN"
    }
}
