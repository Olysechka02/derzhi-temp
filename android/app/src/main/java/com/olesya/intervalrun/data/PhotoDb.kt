package com.olesya.intervalrun.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** Чьё фото. */
object PhotoKind {
    const val RUN = "run"
    const val GYM = "gym"

    /** Блок степпера: владелец — время старта блока (самого блока при съёмке ещё нет). */
    const val STEPPER = "stepper"
}

/** Фото тренировки: файл в filesDir/photos (uri нашего FileProvider). Одна тренировка — сколько угодно фото. */
@Entity(tableName = "photos", indices = [Index("kind", "ownerId")])
data class PhotoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    val ownerId: Long,
    val uri: String,
    val atMs: Long,
)

@Dao
interface PhotoDao {
    @Insert
    suspend fun insert(p: PhotoEntity): Long

    @Query("SELECT * FROM photos WHERE kind = :kind AND ownerId = :ownerId ORDER BY atMs, id")
    fun flow(kind: String, ownerId: Long): Flow<List<PhotoEntity>>

    @Query("SELECT * FROM photos WHERE kind = :kind AND ownerId = :ownerId ORDER BY atMs, id")
    suspend fun list(kind: String, ownerId: Long): List<PhotoEntity>

    @Query("SELECT * FROM photos WHERE id = :id")
    suspend fun byId(id: Long): PhotoEntity?

    @Query("DELETE FROM photos WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT COUNT(*) FROM photos")
    suspend fun count(): Int

    @Query("SELECT * FROM photos")
    suspend fun all(): List<PhotoEntity>

    @Query("SELECT * FROM photos WHERE kind = :kind")
    suspend fun ofKind(kind: String): List<PhotoEntity>

    @Query("SELECT COUNT(*) FROM photos")
    fun countFlow(): Flow<Int>

    @Query("UPDATE workouts SET photoUri = :uri WHERE id = :runId AND photoUri IS NULL")
    suspend fun setRunCoverIfEmpty(runId: Long, uri: String)
}

/**
 * Фото тренировок бега, зала и блоков степпера. Для бега первое фото дублируется в `workouts.photoUri`
 * (по нему считаются достижения и экспорт); показ всегда идёт из таблицы фото.
 */
class PhotoRepository(private val db: AppDatabase, private val now: () -> Long = System::currentTimeMillis) {
    private val dao = db.photoDao()

    fun photos(kind: String, ownerId: Long): Flow<List<PhotoEntity>> = dao.flow(kind, ownerId)

    suspend fun list(kind: String, ownerId: Long): List<PhotoEntity> = dao.list(kind, ownerId)

    suspend fun add(kind: String, ownerId: Long, uri: String): Long {
        val id = dao.insert(PhotoEntity(kind = kind, ownerId = ownerId, uri = uri, atMs = now()))
        if (kind == PhotoKind.RUN) dao.setRunCoverIfEmpty(ownerId, uri)
        return id
    }

    /** Убирает запись о фото; @return uri, файл которого нужно стереть (null — такого фото нет). */
    suspend fun remove(id: Long): String? {
        val p = dao.byId(id) ?: return null
        dao.delete(id)
        return p.uri
    }

    suspend fun count(): Int = dao.count()

    fun countFlow(): Flow<Int> = dao.countFlow()

    /** Владельцы вида [kind], у которых есть хоть одно фото. */
    suspend fun owners(kind: String): Set<Long> = dao.ofKind(kind).map { it.ownerId }.toSet()

    /** Стирает записи фото, чьих владельцев [kind] больше нет ([alive]); @return их uri (стереть файлы). */
    suspend fun prune(kind: String, alive: Set<Long>): List<String> {
        val gone = dao.ofKind(kind).filter { it.ownerId !in alive }
        gone.forEach { dao.delete(it.id) }
        return gone.map { it.uri }
    }
}
