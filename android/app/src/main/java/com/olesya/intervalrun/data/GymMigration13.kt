package com.olesya.intervalrun.data

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.olesya.intervalrun.domain.gym.GymSeed
import com.olesya.intervalrun.domain.gym.PlieSplit
import java.time.Instant
import java.time.ZoneId

/**
 * 12 → 13 (правки 4, зал, 28.10.2026). Ничего не стирается:
 * - у каталога — потолок веса `maxWeight` (NULL — без потолка; у новых плие 25 кг ставит сид);
 * - у тренировки — отметка разминки `warmupDone` (0 у прежних);
 * - плие разделено: строки программ general / legs и подходы прежних тренировок общего плие
 *   переходят на «у груди» / «в опущенных руках» ([PlieSplit]: по программе, у импорта — по дню недели),
 *   в снимке плана тренировки id меняется так же; остальное общее плие остаётся как было;
 * - «Разведение ног сидя»: подсказка по технике — наклон корпуса вперёд.
 */
object GymMigration13 {
    val HIP_ABDUCTION_CUES = listOf(
        "Наклон корпуса вперёд, спина ровная — так сильнее работает средняя ягодичная",
        "Пауза в крайней точке, возвращай медленно",
    )

    fun migration(zone: () -> ZoneId = ZoneId::systemDefault) = object : Migration(12, 13) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `gym_exercises` ADD COLUMN `maxWeight` REAL")
            db.execSQL("ALTER TABLE `gym_sessions` ADD COLUMN `warmupDone` INTEGER NOT NULL DEFAULT 0")
            splitPlie(db, zone())
            db.execSQL(
                "UPDATE gym_exercises SET cues = ? WHERE id = 'hip_abduction' AND libGroup IS NOT NULL",
                arrayOf<Any>(HIP_ABDUCTION_CUES.joinToString("\n")),
            )
        }
    }

    private fun splitPlie(db: SupportSQLiteDatabase, zone: ZoneId) {
        val old = GymSeed.PLIE_OLD
        db.execSQL("UPDATE gym_program_items SET exerciseId = ? WHERE programId = 'general' AND exerciseId = ?", arrayOf<Any>(GymSeed.PLIE_CHEST, old))
        db.execSQL("UPDATE gym_program_items SET exerciseId = ? WHERE programId = 'legs' AND exerciseId = ?", arrayOf<Any>(GymSeed.PLIE_HANG, old))
        val moves = mutableListOf<Pair<Long, String>>()
        db.query(
            "SELECT id, programId, startedAtMs FROM gym_sessions WHERE planJson LIKE '%\"$old\"%' " +
                "OR id IN (SELECT sessionId FROM gym_sets WHERE exerciseId = '$old')",
        ).use { c ->
            while (c.moveToNext()) {
                val day = Instant.ofEpochMilli(c.getLong(2)).atZone(zone).dayOfWeek
                PlieSplit.target(c.getString(1), day)?.let { moves += c.getLong(0) to it }
            }
        }
        moves.forEach { (id, target) ->
            db.execSQL("UPDATE gym_sets SET exerciseId = ? WHERE sessionId = ? AND exerciseId = ?", arrayOf<Any>(target, id, old))
            db.execSQL(
                "UPDATE gym_sessions SET planJson = REPLACE(planJson, ?, ?) WHERE id = ?",
                arrayOf<Any>("\"$old\"", "\"$target\"", id),
            )
        }
    }
}
