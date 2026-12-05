package com.olesya.intervalrun.data

import android.util.Log
import androidx.room.withTransaction
import com.olesya.intervalrun.domain.achievements.Achievements
import com.olesya.intervalrun.domain.exercise.ExerciseProgress
import com.olesya.intervalrun.domain.exercise.Exercises
import com.olesya.intervalrun.domain.gps.Fix
import com.olesya.intervalrun.domain.model.ExerciseSet
import com.olesya.intervalrun.domain.model.StarterQueue
import com.olesya.intervalrun.domain.model.WorkoutPlan
import com.olesya.intervalrun.domain.model.WorkoutType
import com.olesya.intervalrun.domain.model.segments
import com.olesya.intervalrun.domain.plan.ProgressionEngine
import com.olesya.intervalrun.domain.plan.QueueItem
import com.olesya.intervalrun.domain.plan.moveAmongMovable
import com.olesya.intervalrun.domain.result.DoneWorkout
import com.olesya.intervalrun.domain.result.isRunCounted
import com.olesya.intervalrun.domain.run.RunSnapshot
import com.olesya.intervalrun.domain.run.SegmentResult
import com.olesya.intervalrun.domain.run.SnapFix
import com.olesya.intervalrun.domain.run.SnapResult
import com.olesya.intervalrun.domain.start.Level
import com.olesya.intervalrun.domain.start.runStart
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.OutputStream

private const val TAG = "Repository"

/** Черновик старше суток уже никто не сохранит — его убирает уборка при запуске. */
private const val PROVISIONAL_TTL_MS = 24 * 3600 * 1000L

/** Завершённая тренировка для экрана итога; saved = false — черновик (незасчитанная, ещё не сохранена). */
data class FinishedRun(val workout: DoneWorkout, val saved: Boolean)

class Repository(
    private val db: AppDatabase,
    /** Стирает файл фото удалённой тренировки (uri из photoUri); по умолчанию — ничего. */
    private val deletePhoto: (String) -> Unit = {},
    /** Стирает «Диагностику GPS» (gps_diag/<id>.json) убранной тренировки; по умолчанию — ничего. */
    private val deleteGpsDiag: (Long) -> Unit = {},
    /** Состав недели бега (2–4 пробежки), выбранный при входе; null — как у Олеси: интервальная, спокойный, лёгкая. */
    private val runsPerWeek: () -> Int? = { null },
    private val saveRunsPerWeek: (Int?) -> Unit = {},
    /** Момент, с которого идёт программа бега после «Начать заново» (0 — с самого начала): записи раньше него план не ведут. */
    private val runRestartAt: () -> Long = { 0L },
    private val saveRunRestartAt: (Long) -> Unit = {},
    /** Закладывать ли на пустой базе очередь владельца ([SeedPolicy]); false — база остаётся пустой до входа с нуля. */
    private val seedOwner: Boolean = SeedPolicy.seedOwner,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val dao = db.dao()
    private val gym = GymRepository(db, now = now, seedOwner = seedOwner)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val resultsSer = ListSerializer(SnapResult.serializer())

    fun queue(): Flow<List<QueueItem>> = dao.queueFlow().map { list -> list.map { it.toDomain() } }

    suspend fun ensureSeeded() {
        val seeded = seedOwner && db.withTransaction {
            if (dao.queueCount() == 0 && dao.workoutCount() == 0) {
                dao.insertQueue(
                    StarterQueue.initial().mapIndexed { i, p ->
                        QueueItemEntity(i + 1L, i, json.encodeToString(WorkoutPlan.serializer(), p), manual = false, doneWorkoutId = null)
                    },
                )
                true
            } else {
                false
            }
        }
        if (seeded) rebuildQueue() else migrateIntervalPlan()
    }

    /**
     * Очередь бега выбранного уровня (шаг «вход с нуля»): заменяет очередь первыми занятиями уровня и пересобирает
     * её движком. Только пока нет ни одной тренировки; иначе ничего не трогает. Привычный [ensureSeeded] на уже
     * стоящем приложении остаётся прежним (стартует с «продвинутого»).
     * @return true — очередь собрана.
     */
    suspend fun installRunStart(level: Level, runsPerWeek: Int = 3): Boolean {
        val ok = db.withTransaction {
            if (dao.workoutCount() != 0) {
                false
            } else {
                dao.replaceQueue(
                    runStart(level, runsPerWeek).mapIndexed { i, p ->
                        QueueItemEntity(i + 1L, i, json.encodeToString(WorkoutPlan.serializer(), p), manual = false, doneWorkoutId = null)
                    },
                )
                true
            }
        }
        if (ok) {
            saveRunsPerWeek(runsPerWeek.coerceIn(2, 4))
            rebuildQueue()
        }
        return ok
    }

    /**
     * Смена уровня бега («Уровень и программа» в настройках), история остаётся. Ждущие занятия заменяются первыми
     * занятиями уровня; выполненные (их записи истории) и занятие, которое идёт прямо сейчас, остаются. Дальше очередь
     * ведёт движок, но только по тренировкам с этого момента: прошлые в плане уже не участвуют (в истории они на месте).
     */
    suspend fun restartRunProgram(level: Level, runsPerWeek: Int = 3) {
        val active = dao.activeWorkout()?.queueItemId
        db.withTransaction {
            val kept = dao.queueList().filter { it.doneWorkoutId != null || it.id == active }
            var id = nextQueueId(dao.queueList().maxOfOrNull { it.id })
            val fresh = runStart(level, runsPerWeek).map { p ->
                QueueItemEntity(id++, 0, json.encodeToString(WorkoutPlan.serializer(), p), manual = false, doneWorkoutId = null)
            }
            dao.replaceQueue((kept + fresh).mapIndexed { i, q -> q.copy(position = i) })
        }
        saveRunsPerWeek(runsPerWeek.coerceIn(2, 4))
        saveRunRestartAt(now())
        rebuildQueue(keepPlanOf = active)
    }

    /**
     * Разовая миграция на план интервалов (правки 5): есть невыполненная автоматическая интервальная не из плана
     * (лесенка правок 4, «4 × 400/400») — очередь пересобирается, и первая такая становится занятием 1
     * («Неделя 6 · День 1» — там она остановилась в старом приложении). Ручные и элемент, на котором идёт бег,
     * не трогаются; история — тоже.
     * @return была ли пересборка.
     */
    suspend fun migrateIntervalPlan(): Boolean {
        val active = dao.activeWorkout()?.queueItemId
        val stale = dao.queueList().map { it.toDomain() }.any {
            it.doneWorkoutId == null && !it.manual && !it.plan.fixed && it.plan.type == WorkoutType.INTERVAL &&
                it.plan.intervalSession == null && it.id != active
        }
        if (!stale) return false
        rebuildQueue(keepPlanOf = active)
        return true
    }

    /** [keepPlanOf] — элемент, план которого пересборка оставляет как есть (идущая тренировка). */
    suspend fun rebuildQueue(keepPlanOf: Long? = null) = db.withTransaction {
        val queue = dao.queueList().map { it.toDomain() }
        val restart = runRestartAt()
        val history = dao.finishedList().filter { it.startedAtMs >= restart }.map { it.toDone() }
        var next = nextQueueId(queue.maxOfOrNull { it.id })
        val kept = keepPlanOf?.let { id -> queue.firstOrNull { it.id == id } }
        val rebuilt = ProgressionEngine.rebuild(queue, history, { next++ }, runsPerWeek())
            .map { if (kept != null && it.id == kept.id) kept else it }
        dao.replaceQueue(
            rebuilt.mapIndexed { i, q ->
                QueueItemEntity(q.id, i, json.encodeToString(WorkoutPlan.serializer(), q.plan), q.manual, q.doneWorkoutId)
            },
        )
    }

    suspend fun startRun(queueItemId: Long?, plan: WorkoutPlan?): Long = dao.insertWorkout(
        WorkoutEntity(
            startedAtMs = now(),
            type = (plan?.type ?: WorkoutType.FREE).name,
            planJson = plan?.let { json.encodeToString(WorkoutPlan.serializer(), it) },
            queueItemId = queueItemId,
            meters = 0.0,
            seconds = 0,
            resultsJson = "[]",
            counted = false,
            knee = null, kneeFromKm = null, pulseAvg = null, pulseMax = null, photoUri = null,
            finished = false,
            snapshotJson = null,
            saved = false,
            summaryShown = false,
        ),
    )

    suspend fun appendFixes(runId: Long, fixes: List<Fix>) {
        if (fixes.isEmpty()) return
        dao.insertFixes(fixes.map { FixEntity(runId = runId, tMs = it.tMs, lat = it.lat, lon = it.lon, accuracyM = it.accuracyM) })
    }

    /** Элемент очереди, на котором сейчас идёт тренировка: его нельзя пропустить или изменить. */
    fun activeQueueItemId(): Flow<Long?> = dao.activeQueueItemIdFlow()

    /**
     * Тренировку не восстановить (битый снимок и т. п.): закрываем как незасчитанный черновик —
     * в историю он не попадает (Олеся его не сохраняла), точки трека живут до уборки черновиков.
     */
    suspend fun abandonRun(runId: Long) {
        dao.markAbandoned(runId)
        rebuildQueue()
    }

    suspend fun saveSnapshot(runId: Long, s: RunSnapshot) =
        dao.setSnapshot(runId, json.encodeToString(RunSnapshot.serializer(), s))

    /** Незавершённая тренировка со снимком; битый снимок закрывает её как незасчитанную, чтобы не блокировать новые. */
    suspend fun activeRun(): Pair<Long, RunSnapshot>? {
        val w = dao.activeWorkout() ?: return null
        val snap = w.snapshotJson ?: return null
        val decoded = try {
            json.decodeFromString(RunSnapshot.serializer(), snap)
        } catch (e: IllegalArgumentException) { // SerializationException — его подкласс
            Log.e(TAG, "run ${w.id}: snapshot cannot be decoded, abandoning", e)
            abandonRun(w.id)
            return null
        }
        return w.id to decoded
    }

    /** План тренировки (null — «Без плана» или нет такой записи); нужен для восстановления после смерти процесса. */
    suspend fun runPlan(runId: Long): WorkoutPlan? =
        dao.workout(runId)?.planJson?.let { json.decodeFromString(WorkoutPlan.serializer(), it) }

    /**
     * Засчитанная (≥80% плана; без плана — от 0,5 км) сохраняется сразу и закрывает элемент очереди.
     * Незасчитанная остаётся черновиком: её судьбу решает итог — [keepRun] или [discardRun].
     */
    suspend fun finishRun(runId: Long, results: List<SegmentResult>, meters: Double, seconds: Int) {
        db.withTransaction {
            val w = dao.workout(runId) ?: return@withTransaction
            val plan = w.planJson?.let { json.decodeFromString(WorkoutPlan.serializer(), it) }
            val counted = isRunCounted(plan, results, meters)
            val snaps = results.map { SnapResult(it.segment.index, it.meters, it.seconds) }
            dao.markFinished(runId, meters, seconds, json.encodeToString(resultsSer, snaps), counted, saved = counted)
            if (counted) w.queueItemId?.let { dao.linkQueueItem(it, runId) }
        }
        rebuildQueue()
    }

    /**
     * Пульс с часов (был ≥ 50% времени): пишется в те же поля, что ручной ввод на итоге, — итог покажет его
     * в полях, «Сохранить» и правка из истории работают как всегда (правка перекрывает).
     */
    suspend fun setRunPulse(runId: Long, avg: Int, max: Int) = dao.setRunPulse(runId, avg, max)

    /** Колено, пульс и фото для уже сохранённой тренировки (итог засчитанной или правка из истории). */
    suspend fun updateAfterRun(
        runId: Long, knee: Int?, kneeFromKm: Int?, pulseAvg: Int?, pulseMax: Int?, photoUri: String?,
    ) {
        dao.setAfterRun(runId, knee, kneeFromKm, pulseAvg, pulseMax, photoUri)
        rebuildQueue()
    }

    /**
     * «Сохранить» на итоге: колено/пульс/фото и, если это черновик, перенос в историю как незасчитанной.
     * Элемент очереди при этом остаётся невыполненным.
     */
    suspend fun keepRun(
        runId: Long, knee: Int?, kneeFromKm: Int?, pulseAvg: Int?, pulseMax: Int?, photoUri: String?,
    ) {
        db.withTransaction {
            dao.setAfterRun(runId, knee, kneeFromKm, pulseAvg, pulseMax, photoUri)
            dao.markSaved(runId)
        }
        rebuildQueue()
    }

    /** Ушла с итога, не сохранив черновик: удаляем его вместе с треком. Сохранённые не трогаются. */
    suspend fun discardRun(runId: Long) {
        val removed = db.withTransaction {
            dao.deleteProvisionalFixes(runId)
            dao.deleteProvisional(runId)
        }
        if (removed > 0) dropDiag(listOf(runId))
    }

    private fun dropDiag(ids: List<Long>) = ids.forEach { id ->
        try {
            deleteGpsDiag(id)
        } catch (e: Exception) {
            Log.w(TAG, "gps diag $id not deleted", e)
        }
    }

    /**
     * Уборка черновиков при запуске: старше суток (кроме текущей незавершённой тренировки) и,
     * если [includeShownFinished] (свежий запуск — итог точно не открыт), черновики, итог которых
     * уже показывался и был брошен без «Сохранить». Неувиденный черновик (моложе суток) остаётся:
     * его итог откроется при запуске ([unseenFinishedId]).
     */
    suspend fun cleanupProvisional(includeShownFinished: Boolean) {
        val cleaned = db.withTransaction {
            val ids = dao.provisionalToClean(
                cutoffMs = now() - PROVISIONAL_TTL_MS,
                activeId = dao.activeWorkout()?.id ?: -1L,
                shownFinished = includeShownFinished,
            )
            if (ids.isNotEmpty()) {
                Log.i(TAG, "cleaning provisional runs $ids")
                dao.deleteFixesOf(ids)
                dao.deleteWorkouts(ids)
            }
            ids
        }
        dropDiag(cleaned)
    }

    /** Итог тренировки открыт: с этого момента брошенный черновик убирается при следующем свежем запуске. */
    suspend fun markSummaryShown(runId: Long) = dao.markSummaryShown(runId)

    /**
     * Завершённая тренировка (засчитанная или черновик, не старше суток), итог которой Олеся ещё не видела;
     * null — нет. При запуске для неё открывается поток после бега: упражнения → растяжка → итог.
     */
    suspend fun unseenFinishedId(): Long? = dao.unseenFinishedId(now() - PROVISIONAL_TTL_MS)

    /** Тренировка закончена, не удалена, а её итог ещё не открывался. */
    suspend fun isSummaryPending(runId: Long): Boolean = dao.summaryPendingCount(runId) > 0

    /** Завершённая тренировка (сохранённая или черновик) для экрана итога; null — нет такой. */
    suspend fun finishedRun(runId: Long): FinishedRun? {
        val w = dao.workout(runId)?.takeIf { it.finished && !it.deleted } ?: return null
        return FinishedRun(w.toDone(), w.saved)
    }

    suspend fun editQueueItem(item: QueueItem) {
        if (isInFlight(item.id)) return
        dao.setQueuePlan(item.id, json.encodeToString(WorkoutPlan.serializer(), item.plan))
        rebuildQueue()
    }

    suspend fun addQueueItem(plan: WorkoutPlan, afterId: Long?) {
        db.withTransaction {
            val list = dao.queueList().toMutableList()
            val newId = nextQueueId(list.maxOfOrNull { it.id })
            val at = afterId?.let { id -> list.indexOfFirst { it.id == id }.takeIf { it >= 0 }?.plus(1) } ?: list.size
            list.add(
                at,
                QueueItemEntity(newId, 0, json.encodeToString(WorkoutPlan.serializer(), plan), manual = true, doneWorkoutId = null),
            )
            dao.replaceQueue(list.mapIndexed { i, e -> e.copy(position = i) })
        }
        rebuildQueue()
    }

    suspend fun skipLight(id: Long) {
        val removed = db.withTransaction {
            val list = dao.queueList()
            val e = list.firstOrNull { it.id == id }
            if (e == null || e.doneWorkoutId != null || e.toDomain().plan.type != WorkoutType.LIGHT || isInFlight(id)) {
                false
            } else {
                dao.replaceQueue(list.filter { it.id != id }.mapIndexed { i, q -> q.copy(position = i) })
                true
            }
        }
        if (removed) rebuildQueue()
    }

    /**
     * Удалить сохранённую тренировку из истории (мягко — до [purgeDeleted] её можно вернуть [restoreRun]).
     * Закрытый ею элемент очереди снова ждёт на своём месте. Незавершённую и черновики не трогает.
     * @return true — удалена.
     */
    suspend fun deleteRun(runId: Long): Boolean {
        val ok = db.withTransaction {
            val w = dao.workout(runId)
            if (w == null || !w.finished || !w.saved || w.deleted) {
                false
            } else {
                dao.queueList().firstOrNull { it.doneWorkoutId == runId }?.let { unlinked[runId] = it }
                dao.setDeleted(runId, true)
                dao.unlinkQueueItems(runId)
                true
            }
        }
        if (ok) rebuildQueue()
        return ok
    }

    /**
     * «Вернуть»: тренировка снова в истории. Свой элемент очереди она снова закрывает (с прежним планом),
     * только если он всё ещё ждёт, на нём не идёт тренировка и Олеся его не правила после удаления;
     * иначе тренировка возвращается без привязки, а элемент остаётся как есть.
     */
    suspend fun restoreRun(runId: Long) {
        val ok = db.withTransaction {
            val w = dao.workout(runId)
            if (w == null || !w.deleted) {
                false
            } else {
                dao.setDeleted(runId, false)
                val before = unlinked.remove(runId)
                val now = before?.let { dao.queueItem(it.id) }
                val untouched = before != null && now != null && now.doneWorkoutId == null &&
                    !isInFlight(now.id) && now.manual == before.manual && (!before.manual || now.planJson == before.planJson)
                if (untouched) dao.relinkQueueItem(before!!.id, before.planJson, runId)
                true
            }
        }
        if (ok) rebuildQueue()
    }

    /**
     * Элементы очереди, которые закрывали мягко удалённые тренировки, — как они были до удаления.
     * Живут в памяти: «Вернуть» возможно только в этом процессе (свежий запуск всё удалённое стирает).
     */
    private val unlinked = java.util.concurrent.ConcurrentHashMap<Long, QueueItemEntity>()

    /**
     * Уборка при создании активности. [freshStart] — активность создана с нуля (не пересоздана поворотом,
     * сменой темы и т. п.): только тогда снекбара «Вернуть» точно нет, и удалённое стирается окончательно.
     * При пересоздании ожидающее «Вернуть» переживает его (AppNavHost показывает снекбар снова).
     */
    suspend fun cleanupOnActivityCreate(freshStart: Boolean, serviceRunning: Boolean) {
        cleanupProvisional(includeShownFinished = freshStart && !serviceRunning)
        if (freshStart) purgeAllDeleted()
    }

    /** Окончательно стереть удалённую тренировку: строку, трек и фото. Восстановленные не трогаются. */
    suspend fun purgeDeleted(runId: Long) = purge(listOf(runId))

    /** При запуске: стереть всё, что было удалено и не возвращено (снекбар уже не показать). */
    suspend fun purgeAllDeleted() = purge(dao.deletedIds())

    private suspend fun purge(ids: List<Long>) {
        if (ids.isEmpty()) return
        val (goneIds, photos) = db.withTransaction {
            val gone = ids.mapNotNull { id -> dao.workout(id)?.takeIf { it.deleted } }
            if (gone.isEmpty()) return@withTransaction emptyList<Long>() to emptyList<String>()
            val goneIds = gone.map { it.id }
            goneIds.forEach { unlinked.remove(it) }
            dao.deleteFixesOf(goneIds)
            dao.deleteWorkouts(goneIds)
            goneIds to gone.mapNotNull { it.photoUri }
        }
        dropDiag(goneIds)
        photos.forEach { uri ->
            try {
                deletePhoto(uri)
            } catch (e: Exception) {
                Log.w(TAG, "photo $uri not deleted", e)
            }
        }
    }

    /**
     * Перенести невыполненный элемент на [toIndex] среди переставляемых (невыполненных, кроме того,
     * на котором идёт тренировка). Выполненные и идущий остаются на своих местах, остальные занимают
     * свободные места по порядку. Ручные остаются ручными; автопредложения пересчитываются на новых местах.
     */
    suspend fun movePending(itemId: Long, toIndex: Int) {
        val moved = db.withTransaction {
            val list = dao.queueList()
            val inFlight = dao.activeWorkout()?.queueItemId
            fun fixed(e: QueueItemEntity) = e.doneWorkoutId != null || e.id == inFlight
            val ordered = moveAmongMovable(list, list.indexOfFirst { it.id == itemId }, toIndex) { !fixed(it) }
            if (ordered == list) return@withTransaction false
            dao.replaceQueue(ordered.mapIndexed { i, e -> e.copy(position = i) })
            true
        }
        if (moved) rebuildQueue()
    }

    fun history(): Flow<List<DoneWorkout>> = dao.finishedFlow().map { list -> list.map { it.toDone() } }

    suspend fun track(runId: Long): List<Fix> =
        dao.fixes(runId).map { Fix(it.tMs, it.lat, it.lon, it.accuracyM) }

    suspend fun exerciseProgress(set: ExerciseSet): ExerciseProgress =
        dao.progress(set.name)?.let { json.decodeFromString(ExerciseProgress.serializer(), it.json) }
            ?: Exercises.initial(set)

    /** Сколько блоков упражнений после бега сделано всего (оба комплекса) — для достижений. */
    suspend fun postRunBlocksDone(): Int = ExerciseSet.entries.sumOf { exerciseProgress(it).doneBlocks }

    suspend fun exerciseBlockDone(set: ExerciseSet) {
        val next = Exercises.afterBlockDone(exerciseProgress(set))
        dao.putProgress(ExerciseProgressEntity(set.name, json.encodeToString(ExerciseProgress.serializer(), next)))
    }

    suspend fun exportJson(out: OutputStream) {
        val root = db.withTransaction {
            ExportRoot(
                queue = dao.queueList().map {
                    ExportQueueItem(
                        it.id, it.position, json.decodeFromString(WorkoutPlan.serializer(), it.planJson),
                        it.manual, it.doneWorkoutId,
                    )
                },
                workouts = dao.finishedList().map { w ->
                    ExportWorkout(
                        w.id, w.startedAtMs, w.type,
                        w.planJson?.let { json.decodeFromString(WorkoutPlan.serializer(), it) },
                        w.queueItemId, w.meters, w.seconds, w.counted, w.knee, w.kneeFromKm, w.pulseAvg, w.pulseMax,
                        w.photoUri,
                        json.decodeFromString(resultsSer, w.resultsJson),
                        dao.fixes(w.id).map { SnapFix(it.tMs, it.lat, it.lon, it.accuracyM) },
                    )
                },
                exerciseProgress = dao.allProgress().map { json.decodeFromString(ExerciseProgress.serializer(), it.json) },
                gymPrograms = gym.exportPrograms(),
                gymSessions = gym.exportSessions(),
                stepperProgress = gym.stepperProgress(),
                stepperBlocks = gym.exportStepperBlocks(),
                achievements = db.achievementDao().all().map {
                    ExportAchievement(it.id, Achievements.catalog[it.id]?.title ?: it.id, it.earnedAtMs)
                },
            )
        }
        out.write(json.encodeToString(ExportRoot.serializer(), root).toByteArray(Charsets.UTF_8))
        out.flush()
    }

    /**
     * Новый id элемента очереди: строго больше всех id в очереди и всех, на которые ссылались тренировки.
     * Иначе удалённый id мог бы достаться новому элементу, и идущая на старом тренировка «сожгла» бы его.
     */
    private suspend fun nextQueueId(maxInQueue: Long?): Long =
        maxOf(maxInQueue ?: 0L, dao.maxWorkoutQueueItemId() ?: 0L) + 1

    private suspend fun isInFlight(queueItemId: Long): Boolean = dao.activeWorkout()?.queueItemId == queueItemId

    private fun QueueItemEntity.toDomain() =
        QueueItem(id, json.decodeFromString(WorkoutPlan.serializer(), planJson), manual, doneWorkoutId)

    private fun WorkoutEntity.toDone(): DoneWorkout {
        val plan = planJson?.let { json.decodeFromString(WorkoutPlan.serializer(), it) }
        val segs = plan?.segments().orEmpty()
        val results = json.decodeFromString(resultsSer, resultsJson).mapNotNull { r ->
            segs.getOrNull(r.segmentIndex)?.let { SegmentResult(it, r.meters, r.seconds) }
        }
        return DoneWorkout(
            id, startedAtMs, plan, WorkoutType.valueOf(type), meters, seconds, results, counted,
            knee, kneeFromKm, pulseAvg, pulseMax, photoUri,
        )
    }
}
