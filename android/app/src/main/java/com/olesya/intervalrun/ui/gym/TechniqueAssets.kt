package com.olesya.intervalrun.ui.gym

import android.content.Context
import android.util.Log
import com.olesya.intervalrun.domain.gym.ExerciseTechnique
import com.olesya.intervalrun.domain.gym.ExerciseTechniques
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Тексты техники из assets/exercise_technique.json — читаются один раз и держатся в памяти. */
object TechniqueAssets {
    @Volatile
    private var cache: Map<String, ExerciseTechnique>? = null

    suspend fun of(context: Context, exerciseId: String): ExerciseTechnique? = all(context)[exerciseId]

    suspend fun all(context: Context): Map<String, ExerciseTechnique> {
        cache?.let { return it }
        return withContext(Dispatchers.IO) {
            try {
                val text = context.assets.open(ExerciseTechniques.FILE).use { it.readBytes().toString(Charsets.UTF_8) }
                ExerciseTechniques.parse(text)
            } catch (e: Exception) {
                Log.e("TechniqueAssets", "technique not loaded", e)
                emptyMap()
            }
        }.also { cache = it }
    }
}
