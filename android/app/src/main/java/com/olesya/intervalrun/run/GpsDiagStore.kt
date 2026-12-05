package com.olesya.intervalrun.run

import android.content.Context
import com.olesya.intervalrun.domain.gps.GpsDiagnostics
import kotlinx.serialization.json.Json
import java.io.File

/**
 * «Диагностика GPS» тренировки — JSON-файл `files/gps_diag/<runId>.json` (без миграции базы).
 * Файлы старше 90 дней убираются при записи нового; убранная тренировка уносит свой файл ([delete]).
 */
object GpsDiagStore {
    private val json = Json { ignoreUnknownKeys = true }
    private const val DIR = "gps_diag"
    private const val KEEP_MS = 90L * 24 * 60 * 60 * 1000

    fun dir(context: Context) = File(context.filesDir, DIR)

    fun save(context: Context, runId: Long, d: GpsDiagnostics) = save(dir(context), runId, d, System.currentTimeMillis())

    fun load(context: Context, runId: Long): GpsDiagnostics? = load(dir(context), runId)

    /** Тренировка убрана (черновик брошен, удалена окончательно) — её диагностика тоже. */
    fun delete(context: Context, runId: Long) = delete(dir(context), runId)

    internal fun delete(dir: File, runId: Long) {
        File(dir, "$runId.json").delete()
    }

    internal fun save(dir: File, runId: Long, d: GpsDiagnostics, nowMs: Long) {
        dir.mkdirs()
        dir.listFiles()?.filter { it.lastModified() < nowMs - KEEP_MS }?.forEach { it.delete() }
        File(dir, "$runId.json").writeText(json.encodeToString(GpsDiagnostics.serializer(), d))
    }

    internal fun load(dir: File, runId: Long): GpsDiagnostics? = runCatching {
        val f = File(dir, "$runId.json")
        if (!f.exists()) null else json.decodeFromString(GpsDiagnostics.serializer(), f.readText())
    }.getOrNull()
}
