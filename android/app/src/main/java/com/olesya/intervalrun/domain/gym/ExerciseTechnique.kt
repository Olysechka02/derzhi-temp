package com.olesya.intervalrun.domain.gym

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

/**
 * Подробная техника упражнения для экрана упражнения (правки 5): «Как выполнять» (шаги по порядку),
 * «Частые ошибки», «Дыхание», «Что работает». Тексты — assets/exercise_technique.json по id упражнения
 * (её четыре программы и круг после бега); у остальных упражнений библиотеки — подсказки из библиотеки.
 */
@Serializable
data class ExerciseTechnique(
    val steps: List<String>,
    val mistakes: List<String> = emptyList(),
    val breathing: String = "",
    val muscles: String = "",
)

object ExerciseTechniques {
    const val FILE = "exercise_technique.json"

    private val json = Json { ignoreUnknownKeys = true }

    fun parse(text: String): Map<String, ExerciseTechnique> =
        json.decodeFromString(MapSerializer(String.serializer(), ExerciseTechnique.serializer()), text)
}
