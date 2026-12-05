package com.olesya.intervalrun.data

import com.olesya.intervalrun.BuildConfig

/**
 * Единственное место, где сборка решает: закладывать на пустой базе программы владельца (personal — как всегда)
 * или оставить базу пустой, чтобы человека встретил вход с нуля (open). Остальной код флага не читает: репозитории
 * получают значение параметром, по умолчанию отсюда.
 */
object SeedPolicy {
    val seedOwner: Boolean get() = BuildConfig.PERSONAL_SEED
}
