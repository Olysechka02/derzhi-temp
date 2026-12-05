package com.olesya.intervalrun.data

import android.content.Context
import com.olesya.intervalrun.domain.gym.ExerciseLibrary
import com.olesya.intervalrun.domain.gym.LibraryEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Библиотека упражнений из assets/exercise_library.json (читается при закладке каталога). */
object ExerciseLibraryAssets {
    const val FILE = "exercise_library.json"

    suspend fun load(context: Context): List<LibraryEntry> = withContext(Dispatchers.IO) {
        val text = context.assets.open(FILE).use { it.readBytes().toString(Charsets.UTF_8) }
        ExerciseLibrary.parse(text)
    }
}
