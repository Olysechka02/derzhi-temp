package com.olesya.intervalrun.ui.gym

import android.content.Context
import androidx.core.content.FileProvider
import com.olesya.intervalrun.BuildConfig
import java.io.File

/**
 * Фото в конце тренировки зала: один файл на тренировку, `filesDir/photos/gym_<id>_<старт>.jpg` (тот же
 * FileProvider, что и у бега). Без колонки в базе: фото находится по id и времени старта тренировки
 * (время в имени — чтобы новая тренировка с освободившимся id не получила чужое фото); файлы удалённых
 * тренировок стираются уборкой [prune].
 */
object GymPhotos {
    private const val DIR = "photos"
    private const val AUTHORITY_SUFFIX = ".files"

    private fun dir(context: Context) = File(context.filesDir, DIR)

    fun file(context: Context, sessionId: Long, startedAtMs: Long) = File(dir(context), "gym_${sessionId}_$startedAtMs.jpg")

    private fun pending(context: Context, sessionId: Long, startedAtMs: Long) =
        File(dir(context), "gym_${sessionId}_${startedAtMs}_new.jpg")

    fun has(context: Context, sessionId: Long, startedAtMs: Long): Boolean =
        file(context, sessionId, startedAtMs).let { it.isFile && it.length() > 0 }

    /** uri фото для чтения (ShareImage.loadPhoto), null — фото нет. */
    fun uri(context: Context, sessionId: Long, startedAtMs: Long): String? =
        if (has(context, sessionId, startedAtMs)) {
            FileProvider.getUriForFile(context, BuildConfig.APPLICATION_ID + AUTHORITY_SUFFIX, file(context, sessionId, startedAtMs)).toString()
        } else {
            null
        }

    /** Куда камере писать новый снимок (старое фото не трогается, пока снимок не готов). */
    fun newTarget(context: Context, sessionId: Long, startedAtMs: Long): android.net.Uri {
        dir(context).mkdirs()
        val f = pending(context, sessionId, startedAtMs)
        f.delete()
        return FileProvider.getUriForFile(context, BuildConfig.APPLICATION_ID + AUTHORITY_SUFFIX, f)
    }

    /** Камера вернула результат: удачный снимок становится фото тренировки, отменённый — стирается. */
    fun commit(context: Context, sessionId: Long, startedAtMs: Long, ok: Boolean): Boolean {
        val p = pending(context, sessionId, startedAtMs)
        if (!ok || !p.isFile || p.length() == 0L) {
            p.delete()
            return false
        }
        val target = file(context, sessionId, startedAtMs)
        target.delete()
        return p.renameTo(target)
    }

    fun delete(context: Context, sessionId: Long, startedAtMs: Long) {
        file(context, sessionId, startedAtMs).delete()
        pending(context, sessionId, startedAtMs).delete()
    }

    /** Стирает фото тренировок, которых больше нет в базе ([existing] — id → время старта всех тренировок зала). */
    fun prune(context: Context, existing: Map<Long, Long>) {
        dir(context).listFiles()?.forEach { f ->
            val (id, start) = GymPhotoNames.parse(f.name) ?: return@forEach
            if (existing[id] != start) f.delete()
        }
    }
}

/** Имена файлов фото зала (без android). */
object GymPhotoNames {
    private val NAME = Regex("""gym_(\d+)_(\d+)(_new)?\.jpg""")

    /** «gym_7_1700000000000.jpg» → (7, 1700000000000); чужие файлы (фото бега) — null. */
    fun parse(name: String): Pair<Long, Long>? {
        val m = NAME.matchEntire(name) ?: return null
        val id = m.groupValues[1].toLongOrNull() ?: return null
        val start = m.groupValues[2].toLongOrNull() ?: return null
        return id to start
    }
}
