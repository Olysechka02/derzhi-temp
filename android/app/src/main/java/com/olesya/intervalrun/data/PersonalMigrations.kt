package com.olesya.intervalrun.data

import androidx.sqlite.db.SupportSQLiteDatabase

/** Сборка «для всех»: старых данных владельца нет, база всегда создаётся сразу на последней версии. */
object PersonalMigrations {
    fun seedSetsToFour(db: SupportSQLiteDatabase) = Unit
}
