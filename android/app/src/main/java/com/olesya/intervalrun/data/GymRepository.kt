package com.olesya.intervalrun.data

import android.util.Log
import androidx.room.withTransaction
import com.olesya.intervalrun.domain.achievements.AchievementFacts
import com.olesya.intervalrun.domain.gym.CatalogExercise
import com.olesya.intervalrun.domain.gym.ExerciseAttempt
import com.olesya.intervalrun.domain.gym.ExerciseKind
import com.olesya.intervalrun.domain.gym.ExerciseLibrary
import com.olesya.intervalrun.domain.gym.ExerciseSwap
import com.olesya.intervalrun.domain.gym.ExercisePicker
import com.olesya.intervalrun.domain.gym.LibraryEntry
import com.olesya.intervalrun.domain.gym.GymProgram
import com.olesya.intervalrun.domain.gym.GymRecord
import com.olesya.intervalrun.domain.gym.GymNext
import com.olesya.intervalrun.domain.gym.GymRules
import com.olesya.intervalrun.domain.gym.NextChange
import com.olesya.intervalrun.domain.gym.GymSeed
import com.olesya.intervalrun.domain.gym.PlieSplit
import com.olesya.intervalrun.domain.gym.GymSet
import com.olesya.intervalrun.domain.gym.PlanItem
import com.olesya.intervalrun.domain.gym.SessionPlan
import com.olesya.intervalrun.domain.gym.STEPPER_ID
import com.olesya.intervalrun.domain.gym.StretchItem
import com.olesya.intervalrun.domain.gym.stepper.Feel
import com.olesya.intervalrun.domain.gym.stepper.MAX_BASE_LEVEL
import com.olesya.intervalrun.domain.gym.stepper.PulseLimits
import com.olesya.intervalrun.domain.gym.stepper.stepperStart
import com.olesya.intervalrun.domain.start.Level
import com.olesya.intervalrun.domain.hr.PulseOutcome
import com.olesya.intervalrun.domain.gym.stepper.StepperBlock
import com.olesya.intervalrun.domain.gym.stepper.StepperPlan
import com.olesya.intervalrun.domain.gym.stepper.ManualStepper
import com.olesya.intervalrun.domain.gym.stepper.StepperEntry
import com.olesya.intervalrun.domain.gym.stepper.StepperLedger
import com.olesya.intervalrun.domain.gym.stepper.StepperProgress
import com.olesya.intervalrun.domain.gym.stepper.resetToAuto
import com.olesya.intervalrun.domain.gym.stepper.withManual
import com.olesya.intervalrun.domain.gym.stepper.isComplete
import com.olesya.intervalrun.domain.gym.stepper.planFor
import com.olesya.intervalrun.domain.gym.stepper.setWeek
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.olesya.intervalrun.domain.gym.TargetGroup
import com.olesya.intervalrun.ui.home.WeekSession
import com.olesya.intervalrun.ui.home.WeekStepper
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

private const val TAG = "GymRepository"

/** Тренировка зала для экранов (план, время, статус). */
data class GymSession(
    val id: Long,
    val plan: SessionPlan,
    val startedAtMs: Long,
    val endedAtMs: Long?,
    val finished: Boolean,
    val saved: Boolean,
    /** Растяжка отмечена «Сделала» (в процент не входит). */
    val stretchDone: Boolean = false,
    /** Разминка отмечена «Сделала» (в процент не входит). */
    val warmupDone: Boolean = false,
    /** Сколько шёл таймер разминки, с; null — не запускала (или тренировка до правок 5). */
    val warmupSec: Int? = null,
    /** Сколько шёл таймер заминки, с; null — не запускала. */
    val cooldownSec: Int? = null,
    /** Средний и максимальный пульс тренировки; null — не вносила. */
    val avgPulse: Int? = null,
    val maxPulse: Int? = null,
) {
    val programName: String get() = plan.programName
}

/** Строка истории зала. */
data class GymHistoryItem(
    val id: Long,
    val programName: String,
    val startedAtMs: Long,
    val durationSec: Int,
    val completion: Double,
    /** Программа (цвет точки в истории — её оттенок). */
    val programId: String = "",
)

/**
 * Прошлая тренировка упражнения для «Истории выполнения». История общая для упражнения каталога во всех
 * программах; [programName] — в какой программе оно делалось (подпись блока даты).
 */
data class ExerciseDay(val sessionId: Long, val startedAtMs: Long, val sets: List<GymSet>, val programName: String = "")

/** Всё для итога тренировки зала. */
data class GymSummary(
    val session: GymSession,
    val sets: List<GymSet>,
    val completion: Double,
    val records: List<GymRecord>,
    val volumeKg: Double,
    /** Одна строка «что дальше» (главное изменение на следующий раз); null — не посчитана. */
    val next: String? = null,
    /** Сравнение с прошлой такой же тренировкой (та же программа, раньше); null — прошлой нет. */
    val compare: GymCompare? = null,
)

/** Разница с прошлой такой же тренировкой: поднято, кг (+ больше) и время, сек (+ дольше; null — не посчитать). */
data class GymCompare(val volumeDeltaKg: Double, val durationDeltaSec: Int?)

/**
 * Итог правки пульса блока степпера: состояние плана до и после; [counted] — блок участвует в плане
 * (false — блок старше записей прогрессии или пропуск: изменилась только запись).
 */
data class PulseEdit(val before: StepperProgress, val after: StepperProgress, val counted: Boolean)

/**
 * Данные раздела «Зал». Программы закладываются один раз (пока их нет), каталог дополняется только
 * новыми упражнениями — правки Олеси никогда не переписываются.
 */
class GymRepository(
    private val db: AppDatabase,
    /** Библиотека упражнений (в приложении — из assets/exercise_library.json); пусто — только сид. */
    private val library: suspend () -> List<LibraryEntry> = { emptyList() },
    /**
     * Тренировка зала закончилась (завершена или убрана): пульс с часов за неё ([PulseOutcome.Auto] —
     * был ≥ 50% времени). В приложении — HrWorkouts; по умолчанию часов нет.
     */
    private val endGymPulse: suspend (Long) -> PulseOutcome = { PulseOutcome.None },
    /** Пороги пульса степпера для НОВЫХ блоков (по возрасту или вручную); записанные блоки хранят свои. */
    private val pulseLimits: () -> PulseLimits = { PulseLimits.current },
    /** Закладывать ли программы владельца на пустой базе ([SeedPolicy]); false — только каталог, программ и степпера нет. */
    private val seedOwner: Boolean = SeedPolicy.seedOwner,
    /** Сколько времени тренировки (id) до момента (мс) ушло на паузы, мс: вычитается из длительности. В приложении — GymPause. */
    private val pausedMsBefore: (Long, Long) -> Long = { _, _ -> 0L },
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val dao = db.gymDao()
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val stretchSer = ListSerializer(StretchItem.serializer())
    private val intsSer = ListSerializer(Int.serializer())

    @Volatile
    private var catalogCache: Map<String, CatalogExercise>? = null

    suspend fun ensureSeeded() {
        val lib = loadLibrarySeed()
        db.withTransaction {
            fillCatalog(lib)
            if (seedOwner && dao.programCount() == 0) {
                dao.insertPrograms(
                    GymSeed.programs.mapIndexed { i, p -> GymProgramEntity(p.id, p.name, i, json.encodeToString(stretchSer, p.stretch)) },
                )
                dao.insertProgramItems(
                    GymSeed.programs.flatMap { p -> (p.items + p.abs).mapIndexed { i, it -> it.toEntity(p.id, SECTION_MAIN, i) } },
                )
            }
            normalizePrograms()
        }
        catalogCache = null
        // Записи степпера заводятся при запуске, но только у владельца или там, где они уже есть: чистая база
        // «для всех» остаётся без состояния степпера до входа с нуля.
        if (seedOwner || db.withTransaction { dao.stepperStateRow(LEDGER_ROW) != null }) db.withTransaction { ledger() }
    }

    /**
     * Правки 7, при каждом запуске (идемпотентно, удаляет только строки степпера): степпер больше не часть
     * программы зала — его строки убираются; «Пресс» — не отдельная часть: его строки становятся обычными
     * упражнениями в конце списка (те же подходы, повторы, вес, отдых). Подходы и история не затрагиваются.
     * @return сколько строк программ изменено.
     */
    internal suspend fun normalizePrograms(): Int = db.withTransaction {
        var changed = dao.deleteStepperProgramRows()
        val next = mutableMapOf<String, Int>()
        for (row in dao.absProgramRows()) {
            val pos = next.getOrPut(row.programId) { dao.mainItemCount(row.programId) }
            dao.moveRowToMain(row.rowId, pos)
            next[row.programId] = pos + 1
            changed++
        }
        changed
    }

    private suspend fun loadLibrarySeed() = ExerciseLibrary.seed(
        try {
            library()
        } catch (e: Exception) {
            Log.e(TAG, "exercise library not loaded", e)
            emptyList()
        },
    )

    /**
     * Только недостающие строки каталога: свои упражнения, шаг веса и прочие правки не переписываются. Что уже
     * заложено — не трогаем вовсе: обычный запуск ничего не пишет (и не держит базу на записи), а новые
     * упражнения библиотеки (правки 6 — без тренажёров) доезжают до уже стоящего приложения.
     */
    private suspend fun fillCatalog(lib: com.olesya.intervalrun.domain.gym.LibrarySeed) {
        val have = dao.exercises().associateBy { it.id }
        val missing = (GymSeed.catalog.map { it.toEntity() } + lib.newExercises.map { it.toEntity() }).filter { it.id !in have }
        if (missing.isNotEmpty()) dao.insertExercises(missing)
        val added = missing.map { it.id }.toSet()
        GymSeed.catalog.forEach { e ->
            e.imageId?.let { if (e.id in added || have[e.id]?.imageId == null) dao.fillImage(e.id, it) }
        }
        GymSeed.replacedImages.forEach { (id, old, new) -> if (have[id]?.imageId == old) dao.replaceDefaultImage(id, old, new) }
        lib.details.forEach { (id, d) -> if (id in added || (have[id] != null && have[id]?.libGroup == null)) dao.fillDetails(id, d) }
    }

    /**
     * Программы зала выбранного уровня ([com.olesya.intervalrun.domain.start.gymStart]): каталог закладывается, а
     * программы заменяются на переданные. Только пока нет ни одной тренировки зала; иначе ничего не трогает.
     * Привычный [ensureSeeded] остаётся прежним (кладёт четыре программы Олеси, пока программ нет).
     * @return true — программы установлены.
     */
    suspend fun installStartPrograms(programs: List<GymProgram>): Boolean {
        val lib = loadLibrarySeed()
        val ok = db.withTransaction {
            if (dao.allSessionStarts().isNotEmpty()) return@withTransaction false
            fillCatalog(lib)
            dao.programs().forEach { dao.deleteProgramItems(it.id); dao.deleteProgram(it.id) }
            dao.insertPrograms(
                programs.mapIndexed { i, p ->
                    GymProgramEntity(p.id, p.name, i, json.encodeToString(stretchSer, p.stretch), TargetGroup.encode(p.targets))
                },
            )
            dao.insertProgramItems(
                programs.flatMap { p -> (p.items + p.abs).mapIndexed { i, it -> it.toEntity(p.id, SECTION_MAIN, i) } },
            )
            true
        }
        catalogCache = null
        if (ok) db.withTransaction { ledger() }
        return ok
    }

    /**
     * Смена уровня зала («Уровень и программа» в настройках), история остаётся. Новые программы [programs] добавляются
     * в конец списка; прежние стартовые программы из [previous] (то, что приложение собрало само при прошлом выборе)
     * убираются, только если человек их не правил: правленая программа остаётся на месте и новая с тем же id не
     * затирает её. Программы, которых нет в [previous] (свои, Олесины), не трогаются вообще. Тренировки, подходы и
     * записанные планы тренировок не меняются.
     * @return сколько программ добавлено.
     */
    suspend fun restartGymPrograms(programs: List<GymProgram>, previous: List<GymProgram>): Int {
        val lib = loadLibrarySeed()
        val added = db.withTransaction {
            fillCatalog(lib)
            val oldById = previous.associateBy { it.id }
            val rows = dao.programs()
            rows.forEach { row ->
                val old = oldById[row.id] ?: return@forEach
                val now = row.toDomain(dao.programItems(row.id))
                if (sameProgram(now, old)) {
                    dao.deleteProgramItems(row.id)
                    dao.deleteProgram(row.id)
                }
            }
            val left = dao.programs()
            val taken = left.map { it.id }.toSet()
            val fresh = programs.filter { it.id !in taken }
            val start = (left.maxOfOrNull { it.position } ?: -1) + 1
            dao.insertPrograms(
                fresh.mapIndexed { i, p ->
                    GymProgramEntity(p.id, p.name, start + i, json.encodeToString(stretchSer, p.stretch), TargetGroup.encode(p.targets))
                },
            )
            dao.insertProgramItems(
                fresh.flatMap { p -> (p.items + p.abs).mapIndexed { i, it -> it.toEntity(p.id, SECTION_MAIN, i) } },
            )
            fresh.size
        }
        catalogCache = null
        return added
    }

    /** Программа не правилась: то же название, цель и упражнения с теми же подходами, повторами, весом и отдыхом. */
    private fun sameProgram(a: GymProgram, b: GymProgram): Boolean =
        a.name == b.name && a.targets == b.targets && (a.items + a.abs) == (b.items + b.abs)

    /**
     * Степпер заново с выбранного уровня ([stepperStart]) на любой базе, в том числе с блоками: записи прогрессии
     * начинаются с этой недели и базового уровня, записанные блоки остаются в истории и план больше не двигают.
     */
    suspend fun restartStepper(level: Level, baseLevel: Int): StepperProgress = db.withTransaction {
        putLedger(StepperLedger(stepperStart(level, baseLevel), dao.maxStepperBlockId()))
    }

    /** Каталог поменялся в редакторе (своё упражнение, шаг веса) — перечитать при следующем [catalog]. */
    fun invalidateCatalog() {
        catalogCache = null
    }

    /** Каталог по id (после [ensureSeeded]; упражнения сида есть всегда). */
    suspend fun catalog(): Map<String, CatalogExercise> {
        catalogCache?.let { return it }
        val fromDb = dao.exercises().mapNotNull { it.toCatalog() }.associateBy { it.id }
        val merged = GymSeed.catalog.associateBy { it.id } + fromDb
        if (fromDb.isNotEmpty()) catalogCache = merged
        return merged
    }

    fun programs(): Flow<List<GymProgram>> = combine(dao.programsFlow(), dao.programItemsFlow()) { programs, items ->
        val byProgram = items.groupBy { it.programId }
        programs.map { it.toDomain(byProgram[it.id].orEmpty()) }
    }

    /** Когда последний раз сохранялась каждая программа. */
    fun lastDone(): Flow<Map<String, Long>> = dao.lastDoneFlow().map { list -> list.associate { it.programId to it.lastMs } }

    fun activeSessionId(): Flow<Long?> = dao.activeSessionIdFlow()

    /** Незавершённая тренировка (для главной: «Продолжить / Завершить / Удалить»). */
    fun activeSession(): Flow<GymSession?> = dao.activeSessionFlow().map { it?.toDomain() }

    /**
     * Начать тренировку по программе. Уже идёт другая — возвращается она (одна тренировка зала за раз).
     * План — программа с рекомендацией по каждому упражнению из прошлых сохранённых тренировок.
     */
    suspend fun startSession(programId: String): Long = db.withTransaction {
        dao.activeSession()?.let { return@withTransaction it.id }
        val plan = buildPlan(programId) ?: error("no program $programId")
        dao.insertSession(
            GymSessionEntity(
                programId = plan.programId, startedAtMs = now(), endedAtMs = null,
                planJson = json.encodeToString(SessionPlan.serializer(), plan),
                finished = false, saved = false, deleted = false,
            ),
        )
    }

    /**
     * «Начать тренировку» на экране «перед стартом»: идущая тренировка (если есть) закрывается по правилу 50%
     * (черновик удаляется), начинается новая по [programId]. До этой кнопки ничего не закрывается.
     */
    suspend fun startReplacingActive(programId: String): Long {
        val cur = dao.activeSession()
        if (cur != null && !finishSession(cur.id)) discardSession(cur.id)
        return startSession(programId)
    }

    /** Двигает ли пульс этого блока план степпера: нет — если блок сделан до начала записей прогрессии. */
    suspend fun pulseMovesPlan(blockId: Long): Boolean = db.withTransaction {
        val e = dao.stepperBlock(blockId) ?: return@withTransaction false
        val l = ledger()
        !e.skipped && blockId > l.afterBlockId && (l.has(blockId) || !e.answered)
    }

    /** План тренировки по программе (с рекомендациями) — для экрана «перед стартом»; null — программы нет. */
    suspend fun previewPlan(programId: String): SessionPlan? = buildPlan(programId)

    private suspend fun buildPlan(programId: String): SessionPlan? {
        val programEntity = dao.programs().firstOrNull { it.id == programId } ?: return null
        val program = programEntity.toDomain(dao.programItems(programId))
        val catalog = catalog()
        val history = loadHistory()
        val why = mutableMapOf<String, String>()
        fun rec(item: PlanItem): PlanItem {
            val ex = catalog[item.exerciseId] ?: return item
            val r = GymRules.explain(item, ex, history.attempts(item.exerciseId), program.id)
            r.why?.let { why[item.exerciseId] = it }
            return r.item
        }
        val items = program.items.map(::rec)
        return SessionPlan(program.id, program.name, items, emptyList(), program.stretch, why = why.toMap(), phases = true)
    }

    /** Сохранённые тренировки с планами и подходами — для рекомендаций (свежие первыми). */
    private inner class HistoryIndex(
        private val sessions: List<Pair<GymSessionEntity, SessionPlan?>>,
        private val setsBySession: Map<Long, List<GymSetEntity>>,
    ) {
        /** Прошлые тренировки упражнения (где оно было в плане), свежие первыми. */
        fun attempts(exerciseId: String): List<ExerciseAttempt> = sessions.mapNotNull { (s, plan) ->
            val planned = plan?.all?.firstOrNull { it.exerciseId == exerciseId } ?: return@mapNotNull null
            ExerciseAttempt(
                planned,
                setsBySession[s.id].orEmpty().filter { it.exerciseId == exerciseId }.map { it.toDomain() },
                s.programId,
            )
        }
    }

    private suspend fun loadHistory(): HistoryIndex {
        val sessions = dao.savedSessions().map { it to decodePlan(it.planJson) }
        return HistoryIndex(sessions, dao.setsOf(sessions.map { it.first.id }).groupBy { it.sessionId })
    }

    /** Упражнения, которые она уже делала (сохранённые тренировки). */
    suspend fun exercisesWithHistory(): Set<String> = dao.savedExerciseIds().toSet()

    /**
     * Замена упражнения [index] (в [SessionPlan.all]) идущей тренировки на [newId] — только в этой тренировке:
     * подходы и повторы те же, вес — рекомендация по истории нового упражнения (нет истории — пусто).
     * [alsoProgram] — то же в программе (строка старого упражнения становится новой). Нельзя, если у старого
     * уже есть подходы, новое уже стоит в тренировке или тренировка закончена. @return true — заменено.
     */
    suspend fun swapInSession(sessionId: Long, index: Int, newId: String, alsoProgram: Boolean): Boolean = db.withTransaction {
        val s = dao.session(sessionId)?.takeIf { !it.finished && !it.deleted } ?: return@withTransaction false
        val plan = decodePlan(s.planJson) ?: return@withTransaction false
        val old = plan.all.getOrNull(index) ?: return@withTransaction false
        val ex = catalog()[newId] ?: return@withTransaction false
        val sets = dao.sets(sessionId).map { it.toDomain() }
        if (!ExerciseSwap.canSwap(old.exerciseId, sets) || plan.all.any { it.exerciseId == newId }) return@withTransaction false
        val base = ExerciseSwap.planItem(old, ex)
        val r = GymRules.explain(base, ex, loadHistory().attempts(newId), plan.programId)
        val item = if (ex.kind == ExerciseKind.WEIGHTED) base.copy(weight = r.item.weight) else base
        dao.setActivePlan(sessionId, json.encodeToString(SessionPlan.serializer(), ExerciseSwap.replaceInPlan(plan, index, item, r.why)))
        if (alsoProgram) {
            val entity = dao.programs().firstOrNull { it.id == plan.programId }
            if (entity != null) {
                val program = entity.toDomain(dao.programItems(entity.id))
                val updated = ExerciseSwap.replaceInProgram(program, old.exerciseId, ex, item.weight)
                if (updated != program) {
                    dao.deleteProgramItems(program.id)
                    dao.insertProgramItems((updated.items + updated.abs).mapIndexed { i, it -> it.toEntity(program.id, SECTION_MAIN, i) })
                }
            }
        }
        true
    }

    suspend fun session(id: Long): GymSession? = dao.session(id)?.takeIf { !it.deleted }?.toDomain()

    fun sessionFlow(id: Long): Flow<GymSession?> = dao.sessionFlow(id).map { it?.takeIf { s -> !s.deleted }?.toDomain() }

    fun setsFlow(sessionId: Long): Flow<List<GymSet>> = dao.setsFlow(sessionId).map { list -> list.map { it.toDomain() } }

    /** Подход записывается сразу. Номер — следующий за последним подходом этого упражнения в тренировке. */
    suspend fun addSet(sessionId: Long, exerciseId: String, weight: Double?, reps: Int?, seconds: Int?, comment: String?): Long =
        db.withTransaction {
            val index = (dao.maxSetIndex(sessionId, exerciseId) ?: -1) + 1
            dao.insertSet(
                GymSetEntity(
                    sessionId = sessionId, exerciseId = exerciseId, setIndex = index,
                    weight = weight, reps = reps, seconds = seconds, atMs = now(), comment = comment?.takeIf { it.isNotBlank() },
                ),
            )
        }

    suspend fun updateSet(setId: Long, weight: Double?, reps: Int?, seconds: Int?, comment: String?) =
        dao.updateSet(setId, weight, reps, seconds, comment?.takeIf { it.isNotBlank() })

    suspend fun deleteSet(setId: Long) = dao.deleteSet(setId)

    /**
     * Сохранённые тренировки, где упражнение делалось (свежие первыми), кроме [exceptSessionId]; [limit] —
     * сколько первых отдать (экран подгружает следующие по «Показать ещё»).
     */
    suspend fun exerciseHistory(exerciseId: String, exceptSessionId: Long, limit: Int = Int.MAX_VALUE): List<ExerciseDay> {
        val sessions = dao.savedSessions().associateBy { it.id }
        return dao.savedSetsOfExercise(exerciseId)
            .filter { it.sessionId != exceptSessionId }
            .groupBy { it.sessionId }
            .map { (sid, sets) ->
                val session = sessions[sid]
                ExerciseDay(
                    sid, session?.startedAtMs ?: sets.first().atMs, sets.map { it.toDomain() },
                    programName = session?.let { decodePlan(it.planJson)?.programName }.orEmpty(),
                )
            }
            .sortedByDescending { it.startedAtMs }
            .take(limit)
    }

    /**
     * Завершить: ≥ 50% подходов — сохраняется сама, иначе черновик (её судьбу решает итог).
     * Конец тренировки — время последнего подхода (нет подходов — старт): забытая на сутки тренировка
     * не покажет в истории «50 ч».
     * @return true — сохранена.
     */
    suspend fun finishSession(id: Long): Boolean = db.withTransaction {
        val s = dao.session(id) ?: return@withTransaction false
        if (s.finished) return@withTransaction s.saved
        val plan = decodePlan(s.planJson)
        val sets = dao.sets(id).map { it.toDomain() }
        val saved = plan != null && GymRules.autoSaved(GymRules.completion(plan, sets))
        // Конец — последний подход; паузы до него (степпер посреди тренировки) в длительность не входят,
        // поэтому конец сдвигается назад на их сумму: длительность везде считается как конец − начало.
        val end = dao.lastSetAt(id) ?: s.startedAtMs
        val paused = pausedMsBefore(id, end).coerceIn(0L, (end - s.startedAtMs).coerceAtLeast(0L))
        dao.finishSession(id, end - paused, saved)
        // Пульс с часов — как будто внесла на итоге сама (уже внесённый руками не трогаем).
        val pulse = endGymPulse(id)
        if (pulse is PulseOutcome.Auto && s.avgPulse == null) dao.setSessionPulse(id, pulse.avg, pulse.max)
        saved
    }

    /** Разминка: «Сделала» — true (повторный тап снимает отметку). В процент не входит. */
    suspend fun setWarmup(id: Long, done: Boolean) = dao.setWarmupDone(id, done)

    /** Экран растяжки: «Сделала» — true, «Пропустить» — false. В процент не входит. */
    suspend fun setStretch(id: Long, done: Boolean) = dao.setStretchDone(id, done)

    /** Сколько шёл таймер разминки ([warmup]) или заминки, с: пишется на «Стоп», «Сделала», на нуле и при завершении; меньше записанного не ставится. */
    suspend fun recordPhaseSec(id: Long, warmup: Boolean, sec: Int) {
        if (sec <= 0) return
        if (warmup) dao.recordWarmupSec(id, sec) else dao.recordCooldownSec(id, sec)
    }

    /** Неделя плана степпера выставлена вручную (1–12): серии сбрасываются, своя программа снимается ([setWeek]). */
    suspend fun setStepperWeek(week: Int): StepperProgress = rebaseStepper { setWeek(week, it.baseLevel) }

    /** Своя программа степпера: план — по ней, серии с нуля, дальше прогрессия идёт от её значений. */
    suspend fun setStepperManual(m: ManualStepper): StepperProgress = rebaseStepper { withManual(it, m) }

    /** «Сбросить к авто»: снова план по неделе. */
    suspend fun resetStepperToAuto(): StepperProgress = rebaseStepper { resetToAuto(it) }


    /**
     * Запись прогрессии для блока: пороги пульса замораживаются здесь. У блока, который уже есть в записях, остаются
     * его прежние пороги (правка пульса из истории оценивает его так же, как при записи; у записей до порогов по
     * возрасту это прежние 150 / 155); у нового блока — текущие. Равные прежним хранятся как null.
     */
    private fun entryFor(l: StepperLedger, blockId: Long, feel: Feel?, pulse: Int?, complete: Boolean): StepperEntry {
        val lim = l.entries.firstOrNull { it.blockId == blockId }?.limits() ?: pulseLimits()
        val frozen = lim != PulseLimits.LEGACY
        return StepperEntry(blockId, feel, pulse, complete, if (frozen) lim.success else null, if (frozen) lim.fail else null)
    }

    /**
     * Базовый уровень степпера: уровень сопротивления, на котором можно идти 10 минут и разговаривать (1–20).
     * Неделя, серии и записи прогрессии остаются; меняются уровни в планах (шаблоны заданы для 6).
     */
    suspend fun setStepperBaseLevel(level: Int): StepperProgress = db.withTransaction {
        val l = ledger()
        val x = level.coerceIn(1, MAX_BASE_LEVEL)
        putLedger(l.copy(base = l.base.copy(baseLevel = x)))
    }

    /**
     * Степпер выбранного уровня ([stepperStart]) на базе без блоков степпера: записи прогрессии начинаются заново
     * с этой недели и базового уровня. Иначе ничего не трогает. Привычный путь (неделя 1, уровень 6) остаётся прежним.
     * @return true — состояние выставлено.
     */
    suspend fun installStepperStart(level: Level, baseLevel: Int): Boolean = db.withTransaction {
        if (dao.allBlockStarts().isNotEmpty()) return@withTransaction false
        putLedger(StepperLedger(stepperStart(level, baseLevel), dao.maxStepperBlockId()))
        true
    }

    /**
     * Ручная смена плана — новая точка отсчёта прогрессии: блоки, записанные до неё, план больше не двигают
     * (даже если пульс внесён позже).
     */
    private suspend fun rebaseStepper(change: (StepperProgress) -> StepperProgress): StepperProgress = db.withTransaction {
        val after = change(stepperProgress())
        putLedger(StepperLedger(after, dao.maxStepperBlockId()))
        after
    }

    /**
     * Записи прогрессии. До правок 6 их не было: при первом обращении заводятся от текущего состояния и
     * последнего существующего блока — блоки, сделанные раньше, план уже никогда не двигают (их пульс меняет
     * только запись). Заводятся при запуске ([ensureSeeded]) и перед записью нового блока.
     */
    private suspend fun ledger(): StepperLedger {
        dao.stepperStateRow(LEDGER_ROW)?.let {
            try {
                return json.decodeFromString(StepperLedger.serializer(), it.json)
            } catch (e: IllegalArgumentException) {
                Log.e(TAG, "bad stepper ledger", e)
            }
        }
        val fresh = StepperLedger(stepperProgress(), dao.maxStepperBlockId())
        dao.putStepperState(StepperStateEntity(LEDGER_ROW, json.encodeToString(StepperLedger.serializer(), fresh)))
        return fresh
    }

    /** Записи и пересчитанное по ним состояние пишутся вместе. */
    private suspend fun putLedger(l: StepperLedger): StepperProgress {
        val state = l.state()
        dao.putStepperState(StepperStateEntity(LEDGER_ROW, json.encodeToString(StepperLedger.serializer(), l)))
        dao.putStepperState(StepperStateEntity(1, json.encodeToString(StepperProgress.serializer(), state)))
        return state
    }

    /**
     * Пульс блока степпера внесён или исправлен из истории ([avg] null — «без пульса»). План степпера
     * пересчитывается по записям с начала: блок считается ровно так, как если бы пульс был внесён вовремя.
     * Блоки, сделанные до начала записей прогрессии (до правок 6) или до ручной смены плана, план не двигают —
     * меняется только запись. [avg] null — «Без пульса»: блок отвечен и больше не просит пульс.
     * @return что стало с планом ([PulseEdit]).
     */
    suspend fun setStepperPulse(blockId: Long, avg: Int?, max: Int?): PulseEdit = db.withTransaction {
        val before = stepperProgress()
        val e = dao.stepperBlock(blockId)
        val block = e?.toDomain()
        if (e == null || block == null || block.skipped) return@withTransaction PulseEdit(before, before, false)
        dao.setStepperPulse(blockId, avg, max.takeIf { avg != null }, unknown = avg == null)
        val l = ledger()
        // Блок старше записей прогрессии (или отвечен до них) — меняется только запись.
        if (blockId <= l.afterBlockId || (!l.has(blockId) && e.answered)) return@withTransaction PulseEdit(before, before, false)
        PulseEdit(before, putLedger(l.put(entryFor(l, blockId, block.feel, avg, isComplete(block.plan, block.actualSeconds)))), true)
    }

    /** Пульс тренировки зала (средний и, если есть, максимальный) — с итога или из истории; null — убрать. */
    suspend fun setSessionPulse(id: Long, avg: Int?, max: Int?) = dao.setSessionPulse(id, avg, max.takeIf { avg != null })

    /**
     * Блок, по которому вопрос о пульсе ещё не закрыт (закончен меньше [STALE_MS] назад, ответа нет):
     * после перезапуска приложение возвращается к этому вопросу. Старше — только «Внести пульс» в истории.
     */
    suspend fun pendingStepperQuestion(): StepperBlock? =
        dao.lastUnansweredStepperBlock()?.takeIf { it.endedAtMs >= now() - STALE_MS }?.toDomain()

    /**
     * Последний сделанный блок, где пульс не внесён, для «Внести пульс» на главной: один, и не старше 7 дней
     * (старые не висят на главной вечно; в истории чип у них остаётся). null — таких нет.
     */
    fun stepperWithoutPulse(): Flow<StepperBlock?> =
        dao.exportableStepperBlocksFlow().map { list ->
            val since = now() - HOME_PULSE_MS
            list.lastOrNull { !it.skipped && !it.answered && it.avgPulse == null && it.endedAtMs >= since }?.toDomain()
        }

    /**
     * Импорт истории: каждая тренировка файла — сохранённая завершённая тренировка зала без степпера,
     * так что рекомендации, графики и история её видят. Названия сравниваются без регистра и «ё»;
     * незнакомые пропускаются (список — в итоге). Упражнение, которое в этот день уже есть в истории,
     * второй раз не пишется — повторный импорт ничего не дублирует.
     */
    suspend fun importHistory(sessions: List<ImportSession>, zone: ZoneId): ImportResult = db.withTransaction {
        // Совпадение названий: своё упражнение важнее библиотечного.
        val byName = catalog().values.sortedBy { if (ExercisePicker.isOwn(it.id)) 1 else 0 }.associateBy { GymImport.normalize(it.name) }
        val programByName = dao.programs().map { it.toDomain(dao.programItems(it.id)) }.associateBy { GymImport.normalize(it.name) }
        val skipped = linkedSetOf<String>()
        val seen = mutableMapOf<String, MutableSet<LocalDate>>()
        suspend fun daysOf(exId: String) = seen.getOrPut(exId) {
            dao.savedStartsWithExercise(exId).map { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }.toMutableSet()
        }
        var createdSessions = 0
        var createdSets = 0
        var duplicates = 0
        for (s in sessions.sortedBy { GymImport.startMs(it.date, zone) }) {
            val start = GymImport.startMs(s.date, zone)
            val day = GymImport.localDate(s.date, zone)
            val program = s.programName?.let { programByName[GymImport.normalize(it)] }
            val chosen = mutableListOf<Pair<CatalogExercise, List<ImportSet>>>()
            for (e in s.exercises) {
                // Общее плие из файла раскладывается на «у груди» / «в опущенных руках», как в миграции 12 → 13.
                val ex = byName[GymImport.normalize(e.name)]?.let { found ->
                    if (found.id != GymSeed.PLIE_OLD) return@let found
                    val split = PlieSplit.target(program?.id ?: IMPORT_PROGRAM_ID, day.dayOfWeek)
                    split?.let { catalog()[it] } ?: found
                }
                if (ex == null) {
                    skipped += e.name
                    continue
                }
                val sets = e.sets.filterNot { it.isEmpty }
                if (sets.isEmpty() || chosen.any { it.first.id == ex.id }) continue
                if (day in daysOf(ex.id)) {
                    duplicates++
                    continue
                }
                chosen += ex to sets
            }
            if (chosen.isEmpty()) continue
            val plan = SessionPlan(
                programId = program?.id ?: IMPORT_PROGRAM_ID,
                programName = program?.name ?: "Импорт",
                items = chosen.map { (ex, sets) -> importPlanItem(ex, sets, program) },
                abs = emptyList(),
                stretch = emptyList(),
            )
            val rows = mutableListOf<GymSetEntity>()
            var at = start
            chosen.forEach { (ex, sets) ->
                sets.forEachIndexed { i, set ->
                    rows += GymSetEntity(
                        sessionId = 0, exerciseId = ex.id, setIndex = i,
                        weight = set.weight, reps = set.reps, seconds = set.seconds, atMs = at, comment = null,
                    )
                    at += GymRules.IMPORT_SET_GAP_MS
                }
                daysOf(ex.id) += day
            }
            val id = dao.insertSession(
                GymSessionEntity(
                    programId = plan.programId, startedAtMs = start, endedAtMs = at - GymRules.IMPORT_SET_GAP_MS,
                    planJson = json.encodeToString(SessionPlan.serializer(), plan),
                    finished = true, saved = true, deleted = false,
                ),
            )
            dao.insertSets(rows.map { it.copy(sessionId = id) })
            createdSessions++
            createdSets += rows.size
        }
        ImportResult(createdSessions, createdSets, skipped.toList(), duplicates)
    }

    /**
     * План импортированного упражнения: строка программы (если упражнение в ней есть) с весом из файла,
     * иначе — сделанное: столько подходов, сколько записано, повторы (секунды) — наименьшие из записанных.
     */
    private fun importPlanItem(ex: CatalogExercise, sets: List<ImportSet>, program: GymProgram?): PlanItem {
        val maxWeight = sets.mapNotNull { it.weight }.maxOrNull()
        val fromProgram = program?.items?.firstOrNull { it.exerciseId == ex.id }
        if (fromProgram != null) return fromProgram.copy(weight = maxWeight ?: fromProgram.weight)
        val timed = ex.kind == ExerciseKind.TIMED
        return PlanItem(
            ex.id, sets.size,
            reps = if (timed) null else sets.mapNotNull { it.reps }.minOrNull(),
            seconds = if (timed) sets.mapNotNull { it.seconds }.minOrNull() else null,
            weight = maxWeight,
        )
    }

    /** Удалить незавершённую тренировку вместе с подходами (кнопка «Удалить» на главной). */
    suspend fun discardActive(id: Long) {
        db.withTransaction {
            if (dao.deleteUnfinished(id) > 0) {
                dao.deleteSetsOf(listOf(id))
                dao.detachStepperBlocksOf(listOf(id))
            }
        }
    }

    /**
     * Тренировка, начатая больше [maxAgeMs] назад и не завершённая, закрывается сама. Записанные подходы не
     * теряются никогда: тренировка с подходами (или блоком степпера) сохраняется, даже меньше 50% — черновик
     * стёрла бы уборка при свежем запуске; без подходов — удаляется. @return id закрытой, null — закрывать нечего.
     *
     * Решение целиком — одна транзакция (никто не увидит её «закрытой, но не сохранённой»), а вызовы идут по
     * очереди ([staleLock]): на свежем запуске её закрывают и уборка активности, и главная.
     */
    suspend fun closeStale(maxAgeMs: Long = STALE_MS): Long? = staleLock.withLock {
        db.withTransaction {
            val s = dao.activeSession() ?: return@withTransaction null
            if (s.startedAtMs >= now() - maxAgeMs) return@withTransaction null
            Log.i(TAG, "auto-closing stale gym session ${s.id}")
            staleCloseHook()
            if (dao.sets(s.id).isNotEmpty()) {
                if (!finishSession(s.id)) dao.markSaved(s.id)
            } else if (dao.deleteUnfinished(s.id) > 0) {
                endGymPulse(s.id) // пустая тренировка убрана — пульс за неё не нужен, часы отпускаем
                dao.deleteSetsOf(listOf(s.id))
                dao.detachStepperBlocksOf(listOf(s.id))
            }
            s.id
        }
    }

    private val staleLock = Mutex()

    /** Для теста гонки: вызывается посреди закрытия забытой тренировки (в приложении — пусто). */
    internal var staleCloseHook: suspend () -> Unit = {}

    /** «Вернуть» удалённый подход: тот же номер, вес, повторы, время и комментарий. */
    suspend fun restoreSet(sessionId: Long, s: GymSet) {
        dao.insertSet(
            GymSetEntity(
                sessionId = sessionId, exerciseId = s.exerciseId, setIndex = s.index,
                weight = s.weight, reps = s.reps, seconds = s.seconds, atMs = s.atMs, comment = s.comment,
            ),
        )
    }

    /** «Сохранить» на итоге черновика: тренировка уходит в историю. */
    suspend fun keepSession(id: Long) = dao.markSaved(id)

    /** Ушла с итога черновика без «Сохранить»: черновик удаляется вместе с подходами. Сохранённые не трогаются. */
    suspend fun discardSession(id: Long) {
        db.withTransaction {
            val draft = dao.draftId(id) ?: return@withTransaction
            dao.deleteSetsOf(listOf(draft))
            dao.detachStepperBlocksOf(listOf(draft))
            dao.deleteSessions(listOf(draft))
        }
    }

    suspend fun summary(id: Long): GymSummary? {
        val s = dao.session(id)?.takeIf { it.finished && !it.deleted } ?: return null
        val session = s.toDomain() ?: return null
        val sets = GymRules.strengthSets(dao.sets(id).map { it.toDomain() })
        val catalog = catalog()
        val earlier = dao.savedSessions().filter { it.id != id && it.startedAtMs < s.startedAtMs }.map { it.id }
        val before = if (earlier.isEmpty()) emptyList() else dao.setsOf(earlier).map { it.toDomain() }
        val prevSame = dao.savedSessions()
            .filter { it.id != id && it.programId == s.programId && it.startedAtMs < s.startedAtMs }
            .maxByOrNull { it.startedAtMs }
        val compare = prevSame?.let { p ->
            val pSets = dao.sets(p.id).map { it.toDomain() }
            val pDur = p.endedAtMs?.let { ((it - p.startedAtMs) / 1000).toInt() }
            val dur = s.endedAtMs?.let { ((it - s.startedAtMs) / 1000).toInt() }
            GymCompare(
                GymRules.volumeKg(sets) { catalog[it] } - GymRules.volumeKg(pSets) { catalog[it] },
                if (pDur != null && dur != null) dur - pDur else null,
            )
        }
        val history = loadHistory()
        val changes = session.plan.all.mapNotNull { item ->
            val ex = catalog[item.exerciseId] ?: return@mapNotNull null
            if (sets.none { it.exerciseId == item.exerciseId }) return@mapNotNull null
            NextChange(ex.name, item, GymRules.recommend(item, ex, history.attempts(item.exerciseId), session.plan.programId))
        }
        return GymSummary(
            session = session,
            compare = compare,
            next = GymNext.line(changes),
            sets = sets,
            completion = GymRules.completion(session.plan, sets),
            records = GymRules.records(sets, before) { catalog[it] },
            volumeKg = GymRules.volumeKg(sets) { catalog[it] },
        )
    }

    /** История: сохранённые и не удалённые тренировки, свежие первыми. */
    fun history(): Flow<List<GymHistoryItem>> = combine(dao.savedSessionsFlow(), dao.savedSetsFlow()) { sessions, sets ->
        val bySession = sets.groupBy { it.sessionId }
        sessions.mapNotNull { s ->
            val plan = decodePlan(s.planJson) ?: return@mapNotNull null
            GymHistoryItem(
                id = s.id,
                programName = plan.programName,
                startedAtMs = s.startedAtMs,
                durationSec = (((s.endedAtMs ?: s.startedAtMs) - s.startedAtMs) / 1000).toInt(),
                completion = GymRules.completion(plan, bySession[s.id].orEmpty().map { it.toDomain() }),
                programId = s.programId,
            )
        }
    }

    /** Удалить из истории (мягко — до [purgeDeleted] можно вернуть [restoreSession]). @return true — удалена. */
    suspend fun deleteSession(id: Long): Boolean = db.withTransaction {
        val s = dao.session(id)
        if (s == null || !s.finished || !s.saved || s.deleted) {
            false
        } else {
            dao.setDeleted(id, true)
            true
        }
    }

    suspend fun restoreSession(id: Long) = dao.setDeleted(id, false)

    suspend fun purgeDeleted(id: Long) = purge(listOf(id))

    private suspend fun purge(ids: List<Long>) {
        if (ids.isEmpty()) return
        db.withTransaction {
            val gone = ids.filter { dao.session(it)?.deleted == true }
            if (gone.isNotEmpty()) {
                dao.deleteSetsOf(gone)
                dao.detachStepperBlocksOf(gone)
                dao.deleteSessions(gone)
            }
        }
    }

    /**
     * Уборка при создании активности. Свежий запуск — итога зала на экране точно нет: удалённые без «Вернуть»
     * и брошенные черновики стираются. Идущая (незавершённая) тренировка остаётся.
     */
    suspend fun cleanupOnActivityCreate(freshStart: Boolean) {
        closeStale()
        if (!freshStart) return
        purge(dao.deletedIds())
        dao.purgeDeletedStepperBlocks()
        db.withTransaction {
            val drafts = dao.draftIds()
            if (drafts.isNotEmpty()) {
                Log.i(TAG, "cleaning gym drafts $drafts")
                dao.deleteSetsOf(drafts)
                dao.detachStepperBlocksOf(drafts)
                dao.deleteSessions(drafts)
            }
        }
    }

    /** Для экспорта: сохранённые тренировки с подходами. */
    suspend fun exportSessions(): List<ExportGymSession> {
        val sessions = dao.savedSessions()
        val sets = dao.setsOf(sessions.map { it.id }).groupBy { it.sessionId }
        return sessions.mapNotNull { s ->
            val plan = decodePlan(s.planJson) ?: return@mapNotNull null
            val mine = sets[s.id].orEmpty()
            ExportGymSession(
                id = s.id, programId = s.programId, startedAtMs = s.startedAtMs, endedAtMs = s.endedAtMs,
                completionPercent = GymRules.percent(GymRules.completion(plan, mine.map { it.toDomain() })),
                plan = plan,
                sets = mine.map { ExportGymSet(it.exerciseId, it.setIndex, it.weight, it.reps, it.seconds, it.atMs, it.comment) },
                avgPulse = s.avgPulse, maxPulse = s.maxPulse,
            )
        }
    }

    // ---- Достижения: сохранённые и не удалённые тренировки ----

    /** Сохранённые тренировки зала с подходами; [hasPhoto] — есть ли фото у (id, старт). */
    suspend fun achievementSessions(hasPhoto: (Long, Long) -> Boolean): List<AchievementFacts.GymSessionData> {
        val sessions = dao.savedSessions()
        val sets = dao.setsOf(sessions.map { it.id }).groupBy { it.sessionId }
        return sessions.mapNotNull { s ->
            val plan = decodePlan(s.planJson) ?: return@mapNotNull null
            AchievementFacts.GymSessionData(
                s.startedAtMs, plan, GymRules.strengthSets(sets[s.id].orEmpty().map { it.toDomain() }), s.stretchDone, hasPhoto(s.id, s.startedAtMs),
                avgPulse = s.avgPulse,
            )
        }
    }

    /** Блоки степпера: «Только степпер» и блоки сохранённых тренировок, не удалённые (пропуски отбросит [AchievementFacts]). */
    suspend fun achievementStepperBlocks(): List<StepperBlock> = dao.exportableStepperBlocks().mapNotNull { it.toDomain() }

    suspend fun exportPrograms(): List<GymProgram> =
        dao.programs().map { it.toDomain(dao.programItems(it.id)) }

    // ---- Степпер ----

    /** Текущее состояние прогрессии степпера (ещё не было блоков — неделя 1). */
    suspend fun stepperProgress(): StepperProgress = dao.stepperState()?.let { decodeProgress(it.json) } ?: StepperProgress()

    fun stepperProgressFlow(): Flow<StepperProgress> =
        dao.stepperStateFlow().map { e -> e?.let { decodeProgress(it.json) } ?: StepperProgress() }

    /**
     * Блок закончен: записывается сразу (без ответа — пульс и ощущения пустые, план не сдвигается).
     * Степпер — отдельная активность (правки 7): блок всегда сам по себе, sessionId пуст. @return id блока.
     */
    suspend fun saveStepperBlock(
        plan: StepperPlan, startedAtMs: Long, endedAtMs: Long, actual: List<Int>,
        /** Пульс с часов за блок (был ≥ 50% времени): вопрос о пульсе уже отвечен, остаётся «Как было?». */
        pulse: PulseOutcome.Auto? = null,
    ): Long =
        db.withTransaction {
            ledger() // записи прогрессии заводятся до блока: он уже считается
            dao.insertStepperBlock(
                StepperBlockEntity(
                    sessionId = null, startedAtMs = startedAtMs, endedAtMs = endedAtMs,
                    planJson = json.encodeToString(StepperPlan.serializer(), plan),
                    actualJson = json.encodeToString(intsSer, actual),
                    feel = null, avgPulse = pulse?.avg, pulseUnknown = false, skipped = false, answered = false, deleted = false,
                    maxPulse = pulse?.max,
                ),
            )
        }

    /**
     * Ответ после блока: ощущения и пульс ([pulse] null + [pulseUnknown] — «Не знаю»), прогрессия сдвигается
     * по [next]; блок короче 80% плана — нейтрально (план повторяется). Повторный ответ и ответ на пропуск
     * ничего не меняют. @return состояние после ответа.
     */
    suspend fun answerStepper(blockId: Long, feel: Feel?, pulse: Int?, pulseUnknown: Boolean, maxPulse: Int? = null): StepperProgress =
        db.withTransaction {
            val state = stepperProgress()
            val block = dao.stepperBlock(blockId)?.toDomain() ?: return@withTransaction state
            if (block.skipped) return@withTransaction state
            if (dao.answerStepperBlock(blockId, feel?.name, pulse, pulseUnknown && pulse == null) == 0) return@withTransaction state
            if (pulse != null && maxPulse != null) dao.setStepperPulse(blockId, pulse, maxPulse, unknown = false)
            // Состояние — пересчёт по записям (правки 6): тот же итог даст и пульс, внесённый позже из истории.
            ledger().let { l -> putLedger(l.put(entryFor(l, blockId, feel, pulse, isComplete(block.plan, block.actualSeconds)))) }
        }

    suspend fun stepperBlock(id: Long): StepperBlock? = dao.stepperBlock(id)?.takeIf { !it.deleted }?.toDomain()

    /**
     * Для шапки «за 7 дней»: тренировки зала и блоки степпера, начатые после [sinceMs] (статусы как в базе —
     * отбирает [gymWeekStats]); поднято — вес × повторы сохранённых тренировок.
     */
    fun weekInput(sinceMs: Long): Flow<Pair<List<WeekSession>, List<WeekStepper>>> = combine(
        dao.sessionsSinceFlow(sinceMs), dao.savedSetsSinceFlow(sinceMs), dao.stepperBlocksSinceFlow(sinceMs),
    ) { sessions, sets, blocks ->
        val catalog = catalog()
        val bySession = sets.groupBy { it.sessionId }
        val ws = sessions.map { s ->
            WeekSession(
                s.id, s.startedAtMs, s.endedAtMs, s.finished, s.saved, s.deleted,
                GymRules.volumeKg(bySession[s.id].orEmpty().map { it.toDomain() }) { catalog[it] },
            )
        }
        val wb = blocks.mapNotNull { e ->
            val actual = try { json.decodeFromString(intsSer, e.actualJson) } catch (x: IllegalArgumentException) { return@mapNotNull null }
            WeekStepper(e.startedAtMs, actual.sum(), e.sessionId, e.skipped, e.deleted)
        }
        ws to wb
    }

    /** Сохранена ли тренировка зала, начатая после [sinceMs] (для напоминаний: «сегодня уже была»). */
    suspend fun gymDoneSince(sinceMs: Long): Boolean = dao.savedSessions().any { it.startedAtMs > sinceMs }

    /** Был ли после [sinceMs] сделанный (не пропущенный, не удалённый) блок степпера. */
    suspend fun stepperDoneSince(sinceMs: Long): Boolean =
        dao.stepperBlocksSince(sinceMs).any { !it.skipped && !it.deleted }

    /**
     * История вкладки «Степпер»: все сделанные блоки, свежие сверху. Блоки, записанные до правок 7 внутри
     * тренировок зала, показываются тут же отдельными тренировками степпера (в базе не менялись).
     */
    fun stepperHistory(): Flow<List<StepperBlock>> = dao.allStepperBlocksFlow().map { list -> list.mapNotNull { it.toDomain() } }

    /** Удалить блок степпера из истории (можно «Вернуть»). Прогрессия не откатывается. @return true — удалён. */
    suspend fun deleteStepperBlock(id: Long): Boolean = db.withTransaction {
        val b = dao.stepperBlock(id)
        if (b == null || b.deleted) {
            false
        } else {
            dao.setStepperDeleted(id, true)
            true
        }
    }

    suspend fun restoreStepperBlock(id: Long) = dao.setStepperDeleted(id, false)

    suspend fun purgeStepperBlock(id: Long) = dao.purgeStepperBlock(id)

    suspend fun exportStepperBlocks(): List<ExportStepperBlock> = dao.exportableStepperBlocks().mapNotNull { e ->
        val b = e.toDomain() ?: return@mapNotNull null
        ExportStepperBlock(
            id = b.id, sessionId = b.sessionId, startedAtMs = b.startedAtMs, endedAtMs = b.endedAtMs, plan = b.plan,
            actualSeconds = b.actual, feel = b.feel?.name, avgPulse = b.avgPulse, pulseUnknown = b.pulseUnknown,
            skipped = b.skipped, answered = b.answered, maxPulse = b.maxPulse,
        )
    }

    private fun decodeProgress(text: String): StepperProgress = try {
        json.decodeFromString(StepperProgress.serializer(), text)
    } catch (e: IllegalArgumentException) {
        Log.e(TAG, "bad stepper state", e)
        StepperProgress()
    }

    private fun StepperBlockEntity.toDomain(): StepperBlock? = try {
        StepperBlock(
            id = id, sessionId = sessionId, startedAtMs = startedAtMs, endedAtMs = endedAtMs,
            plan = json.decodeFromString(StepperPlan.serializer(), planJson),
            actual = json.decodeFromString(intsSer, actualJson),
            feel = Feel.entries.firstOrNull { it.name == feel },
            avgPulse = avgPulse, pulseUnknown = pulseUnknown, skipped = skipped, answered = answered, maxPulse = maxPulse,
        )
    } catch (e: IllegalArgumentException) {
        Log.e(TAG, "bad stepper block $id", e)
        null
    }

    private fun decodePlan(text: String): SessionPlan? = try {
        json.decodeFromString(SessionPlan.serializer(), text).flattened()
    } catch (e: IllegalArgumentException) {
        Log.e(TAG, "bad session plan", e)
        null
    }

    private fun GymSessionEntity.toDomain(): GymSession? {
        val plan = decodePlan(planJson) ?: return null
        return GymSession(id, plan, startedAtMs, endedAtMs, finished, saved, stretchDone, warmupDone, warmupSec, cooldownSec, avgPulse, maxPulse)
    }

    private fun GymProgramEntity.toDomain(items: List<GymProgramItemEntity>): GymProgram {
        val stretch = try {
            json.decodeFromString(stretchSer, stretchJson)
        } catch (e: IllegalArgumentException) {
            emptyList()
        }
        fun section(name: String) = items.filter { it.section == name }.sortedBy { it.position }
            .map { PlanItem(it.exerciseId, it.sets, it.reps, it.seconds, it.weight, it.restSec) }
        // Строки старого «Пресса» читаются как обычные упражнения в конце (пока normalizePrograms их не перенёс).
        return GymProgram(id, name, section(SECTION_MAIN) + section(SECTION_ABS), emptyList(), stretch, TargetGroup.decode(target))
    }

    private fun PlanItem.toEntity(programId: String, section: String, position: Int) =
        GymProgramItemEntity(
            programId = programId, section = section, position = position, exerciseId = exerciseId,
            sets = sets, reps = reps, seconds = seconds, weight = weight, restSec = restSec,
        )

    private fun GymSetEntity.toDomain() = GymSet(exerciseId, setIndex, weight, reps, seconds, atMs, comment, id)

    private companion object {
        const val SECTION_MAIN = "MAIN"
        const val SECTION_ABS = "ABS"

        /** Строка stepper_state с записями прогрессии (StepperLedger). */
        const val LEDGER_ROW = 2

        /** На главной «пульс не внесён» показывается только для блоков моложе этого. */
        const val HOME_PULSE_MS = 7L * 24 * 3600 * 1000

        /** Программа импортированных тренировок, чьё название не совпало ни с одной программой. */
        const val IMPORT_PROGRAM_ID = "import"


        /** Незавершённая тренировка старше этого закрывается сама. */
        const val STALE_MS = 6 * 3600 * 1000L
    }
}
