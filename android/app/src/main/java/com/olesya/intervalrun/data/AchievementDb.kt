package com.olesya.intervalrun.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import com.olesya.intervalrun.domain.achievements.StoredAchievement
import kotlinx.coroutines.flow.Flow

/**
 * Заработанное достижение. Строка не удаляется никогда (удалённая тренировка не отнимает достижение).
 * seen — видела на экране «Достижения» (бейдж на главной), celebrated — снекбар на итоге уже показан.
 */
@Entity(tableName = "achievements")
data class AchievementEntity(
    @PrimaryKey val id: String,
    val earnedAtMs: Long,
    val seen: Boolean,
    val celebrated: Boolean,
)

internal fun AchievementEntity.toStored() = StoredAchievement(id, earnedAtMs, seen, celebrated)

internal fun StoredAchievement.toEntity() = AchievementEntity(id, earnedAtMs, seen, celebrated)

@Dao
interface AchievementDao {
    @Query("SELECT * FROM achievements ORDER BY earnedAtMs, id")
    suspend fun all(): List<AchievementEntity>

    @Query("SELECT * FROM achievements ORDER BY earnedAtMs, id")
    fun allFlow(): Flow<List<AchievementEntity>>

    /** IGNORE: однажды записанная дата не переписывается. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(list: List<AchievementEntity>)

    @Query("SELECT COUNT(*) FROM achievements WHERE seen = 0")
    fun unseenCountFlow(): Flow<Int>

    @Query("UPDATE achievements SET seen = 1 WHERE seen = 0")
    suspend fun markAllSeen()

    @Query("SELECT * FROM achievements WHERE celebrated = 0 ORDER BY earnedAtMs, id")
    fun uncelebratedFlow(): Flow<List<AchievementEntity>>

    @Query("UPDATE achievements SET celebrated = 1 WHERE id IN (:ids)")
    suspend fun markCelebrated(ids: List<String>)
}
