package com.olesya.intervalrun.photo

import android.util.Log
import com.olesya.intervalrun.IntervalApp
import com.olesya.intervalrun.data.PhotoKind
import com.olesya.intervalrun.gym.StepperRun
import com.olesya.intervalrun.ui.gym.GymPhotos
import com.olesya.intervalrun.ui.summary.ShareImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Уборка фото при запуске: фото зала, снятые до таблицы фото (один файл на тренировку), переезжают в неё;
 * записи и файлы тех, чьей тренировки больше нет, стираются. Блоки степпера не трогаются, пока блок идёт
 * (его фото уже есть, а блок в базе ещё не записан).
 */
suspend fun maintainPhotos(app: IntervalApp) = withContext(Dispatchers.IO) {
    try {
        val photos = app.photoRepository
        val gymStarts = app.gymEditRepository.sessionStarts()
        gymStarts.forEach { (id, start) ->
            val uri = GymPhotos.uri(app, id, start) ?: return@forEach
            if (photos.list(PhotoKind.GYM, id).none { it.uri == uri }) photos.add(PhotoKind.GYM, id, uri)
        }
        val gone = buildList {
            addAll(photos.prune(PhotoKind.RUN, app.db.dao().allWorkoutIds().toSet()))
            addAll(photos.prune(PhotoKind.GYM, gymStarts.keys))
            if (StepperRun.active.value == null) addAll(photos.prune(PhotoKind.STEPPER, app.db.gymDao().allBlockStarts().toSet()))
        }
        gone.forEach { runCatching { ShareImage.deleteOwnPhoto(app, it) } }
    } catch (e: Exception) {
        Log.w("PhotoMaintenance", "photo maintenance failed", e)
    }
}
