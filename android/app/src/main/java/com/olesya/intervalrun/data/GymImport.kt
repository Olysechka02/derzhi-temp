package com.olesya.intervalrun.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeParseException

/** Подход из файла импорта: вес (кг), повторы или секунды; всё необязательно. */
data class ImportSet(val weight: Double?, val reps: Int?, val seconds: Int?) {
    val isEmpty: Boolean get() = weight == null && reps == null && seconds == null
}

/** Упражнение из файла: название по-русски, как в каталоге. */
data class ImportExercise(val name: String, val sets: List<ImportSet>)

/** Тренировка из файла: дата ISO (день или день со временем), программа — необязательно. */
data class ImportSession(val date: String, val programName: String?, val exercises: List<ImportExercise>)

/** Итог импорта: сколько тренировок и подходов создано, какие названия не нашлись, сколько (дата, упражнение) уже было. */
data class ImportResult(val sessions: Int, val sets: Int, val skippedNames: List<String>, val duplicates: Int)

/**
 * Формат файла импорта истории зала:
 * `{"sessions": [{"date": "2026-10-05", "programName": "Общая", "exercises": [{"name": "Планка", "sets": [{"seconds": 45}]}]}]}`
 * (или сразу массив тренировок). Вес может быть числом или строкой с запятой. Название упражнения —
 * поле `name` (также принимаются `ru`, `nameRu`, `ruName`).
 */
object GymImport {
    /** Время тренировки, если в файле только дата. */
    const val DEFAULT_HOUR = 12

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** @throws IllegalArgumentException файл не JSON или не в этом формате. */
    fun parse(text: String): List<ImportSession> {
        val root = try {
            json.parseToJsonElement(text)
        } catch (e: Exception) {
            throw IllegalArgumentException("not json", e)
        }
        val list = when (root) {
            is JsonArray -> root
            is JsonObject -> root["sessions"] as? JsonArray ?: bad("no sessions array")
            else -> bad("unexpected root")
        }
        return list.map { el ->
            val o = el as? JsonObject ?: bad("session is not an object")
            val date = o.str("date") ?: bad("session without date")
            // Дата проверяется сразу: плохая дата — ошибка файла, а не тихий пропуск.
            parseDate(date, ZoneId.of("UTC"))
            ImportSession(
                date = date,
                programName = o.str("programName")?.takeIf { it.isNotBlank() },
                exercises = (o["exercises"] as? JsonArray ?: JsonArray(emptyList())).map { ex ->
                    val e = ex as? JsonObject ?: bad("exercise is not an object")
                    val name = listOf("name", "ru", "nameRu", "ruName").firstNotNullOfOrNull { e.str(it) } ?: bad("exercise without name")
                    ImportExercise(
                        name = name.trim(),
                        sets = (e["sets"] as? JsonArray ?: JsonArray(emptyList())).map { s ->
                            val so = s as? JsonObject ?: bad("set is not an object")
                            ImportSet(so.num("weight"), so.num("reps")?.toInt(), so.num("seconds")?.toInt())
                        },
                    )
                },
            )
        }
    }

    /** Название для сравнения: без регистра, «ё» = «е», лишние пробелы не важны. */
    fun normalize(name: String): String =
        name.lowercase().replace('ё', 'е').trim().replace(Regex("\\s+"), " ")

    fun localDate(date: String, zone: ZoneId): LocalDate = Instant.ofEpochMilli(startMs(date, zone)).atZone(zone).toLocalDate()

    /** Начало тренировки: время из файла или [DEFAULT_HOUR]:00 местного времени. */
    fun startMs(date: String, zone: ZoneId): Long = parseDate(date, zone)

    private fun parseDate(text: String, zone: ZoneId): Long {
        val t = text.trim()
        fun <T> attempt(block: () -> T): T? = try { block() } catch (e: DateTimeParseException) { null }
        return attempt { OffsetDateTime.parse(t).toInstant().toEpochMilli() }
            ?: attempt { Instant.parse(t).toEpochMilli() }
            ?: attempt { LocalDateTime.parse(t).atZone(zone).toInstant().toEpochMilli() }
            ?: attempt { LocalDate.parse(t).atTime(DEFAULT_HOUR, 0).atZone(zone).toInstant().toEpochMilli() }
            ?: bad("bad date $t")
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content

    private fun JsonObject.num(key: String): Double? {
        val p = this[key] as? JsonPrimitive ?: return null
        if (p is JsonNull) return null
        return p.content.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it >= 0 }
    }

    private fun bad(msg: String): Nothing = throw IllegalArgumentException(msg)
}
