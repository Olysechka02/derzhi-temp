package com.olesya.intervalrun.data

import androidx.room.withTransaction
import com.olesya.intervalrun.domain.achievements.AchievementFacts
import com.olesya.intervalrun.domain.achievements.AchievementInput
import com.olesya.intervalrun.domain.achievements.AchievementNotice
import com.olesya.intervalrun.domain.achievements.AchievementState
import com.olesya.intervalrun.domain.achievements.AchievementSync
import com.olesya.intervalrun.domain.achievements.Achievements
import com.olesya.intervalrun.domain.reminder.DayPlan
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId

/**
 * Достижения: факты из сохранённых (не удалённых) тренировок → [Achievements.evaluate] → заработанное пишется
 * в базу навсегда. [initialized] / [markInitialized] — был ли уже первый (тихий) пересчёт истории.
 */
class AchievementRepository(
    private val db: AppDatabase,
    private val runs: Repository,
    private val gym: GymRepository,
    /** Расписание напоминаний по дням (Зал / Бег / Бег или степпер / Отдых). */
    private val schedule: () -> Map<DayOfWeek, DayPlan>,
    private val initialized: () -> Boolean,
    private val markInitialized: () -> Unit,
    /** Есть ли фото у тренировки зала (id, старт) — фото зала хранятся файлами. */
    private val gymPhoto: (Long, Long) -> Boolean = { _, _ -> false },
    private val zone: () -> ZoneId = ZoneId::systemDefault,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val dao = db.achievementDao()
    private val photoRepo = PhotoRepository(db)
    private val gymDao = db.gymDao()
    private val mutex = Mutex()
    private val pokes = MutableStateFlow(0)

    suspend fun input(): AchievementInput {
        val runFacts = runs.history().first().map { AchievementFacts.run(it) }
        val exercises = gym.catalog()
        val gymPhotoOwners = photoRepo.owners(PhotoKind.GYM)
        val gymFacts = AchievementFacts.gym(gym.achievementSessions { id, start -> id in gymPhotoOwners || gymPhoto(id, start) }) { exercises[it] }
        val stepperFacts = AchievementFacts.steppers(
            gym.achievementStepperBlocks(), gym.stepperProgress(), photoRepo.owners(PhotoKind.STEPPER),
        )
        return AchievementInput(
            runFacts, gymFacts, stepperFacts, schedule(), zone(), Instant.ofEpochMilli(now()),
            postRunBlocks = runs.postRunBlocksDone(),
        )
    }

    /** Пересчитать и записать новое. @return о чём сказать (null — ничего нового). */
    suspend fun refresh(): AchievementNotice? = mutex.withLock { refreshLocked(silent = false) }

    /**
     * Массовая правка истории (импорт): пока идёт [block], обычный пересчёт ждёт; потом — тихий проход, как при
     * первом запуске (даты из истории, без снекбара, одно сводное «У тебя уже N достижений»).
     * @return результат [block] и что сказать.
     */
    suspend fun <T> silently(block: suspend () -> T): Pair<T, AchievementNotice?> = mutex.withLock {
        val r = block()
        r to refreshLocked(silent = true)
    }

    private suspend fun refreshLocked(silent: Boolean): AchievementNotice? {
        val evaluated = Achievements.evaluate(input())
        val first = !initialized()
        val plan = db.withTransaction {
            val p = AchievementSync.plan(dao.all().map { it.toStored() }, evaluated, initialized = !first && !silent, nowMs = now())
            if (p.insert.isNotEmpty()) dao.insert(p.insert.map { it.toEntity() })
            p
        }
        if (first) markInitialized()
        return plan.notice
    }

    /** Для экрана: свежий пересчёт, однажды заработанное — с сохранённой датой. */
    suspend fun states(): List<AchievementState> =
        AchievementSync.merge(Achievements.evaluate(input()), dao.all().map { it.toStored() })

    fun storedFlow(): Flow<List<com.olesya.intervalrun.domain.achievements.StoredAchievement>> =
        dao.allFlow().map { list -> list.map { it.toStored() } }

    /** Достижения, заработанные тренировкой, начатой в [startMs] (дата достижения — старт тренировки, которая его дала). */
    fun earnedAtFlow(startMs: Long): Flow<List<AchievementState>> =
        storedFlow().map { list -> list.filter { it.earnedAtMs == startMs }.mapNotNull { Achievements.catalog[it.id] } }

    fun unseenCount(): Flow<Int> = dao.unseenCountFlow()

    suspend fun markAllSeen() = dao.markAllSeen()

    /** Заработанные, для которых снекбар на итоге ещё не показан. */
    fun uncelebrated(): Flow<List<AchievementState>> =
        dao.uncelebratedFlow().map { list -> list.mapNotNull { Achievements.catalog[it.id] } }

    suspend fun markCelebrated(ids: List<String>) {
        if (ids.isNotEmpty()) dao.markCelebrated(ids)
    }

    /** Что-то, от чего зависят достижения, могло поменяться не в базе (фото зала, расписание). */
    fun poke() {
        pokes.value = pokes.value + 1
    }

    /**
     * Любая правка сохранённых тренировок (сохранение, правка, удаление, ответ степпера) и [poke].
     * Источники — только сохранённые строки, и каждый пропускает одинаковые списки: снимок идущей пробежки
     * (раз в ~10 с) и подходы идущей тренировки зала таблицу трогают, но пересчёта не вызывают.
     */
    fun changes(): Flow<Unit> = combine(
        db.dao().finishedFlow().distinctUntilChanged(),
        gymDao.savedSessionsFlow().distinctUntilChanged(),
        gymDao.savedSetsFlow().distinctUntilChanged(),
        gymDao.exportableStepperBlocksFlow().distinctUntilChanged(),
        combine(gymDao.stepperStateFlow().distinctUntilChanged(), pokes) { a, b -> a to b },
    ) { _, _, _, _, _ -> }
}
