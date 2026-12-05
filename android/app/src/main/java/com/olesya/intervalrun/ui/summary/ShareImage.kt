package com.olesya.intervalrun.ui.summary

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.ui.graphics.toArgb
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import androidx.core.content.FileProvider
import com.olesya.intervalrun.BuildConfig
import java.io.File

/** Файлы «Поделиться» и фото тренировок. Сама картинка — снимок экрана итога ([ShareCaptureHost]). */
object ShareImage {
    /** Фон картинки — фон приложения ([com.olesya.intervalrun.ui.theme.AppColors.Bg]). */
    private val SHARE_BACKGROUND: Int
        get() = com.olesya.intervalrun.ui.theme.AppColors.Bg.toArgb()

    private const val AUTHORITY_SUFFIX = ".files"

    /** Сохраняет картинку в cache/share и открывает системный выбор приложения. */
    fun share(context: Context, image: Bitmap) = send(context, writePng(context, image))

    /** Пишет картинку в cache/share (тяжёлая часть — звать не на главном потоке); uri для «Поделиться». */
    fun writePng(context: Context, image: Bitmap, prefix: String = "run"): Uri {
        val dir = File(context.cacheDir, "share").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "${prefix}_${System.currentTimeMillis()}.png")
        // Прозрачных мест в картинке быть не должно (в мессенджерах они чёрные): кладём снимок на фон приложения.
        val flat = Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888)
        android.graphics.Canvas(flat).apply {
            drawColor(SHARE_BACKGROUND)
            drawBitmap(if (image.config == Bitmap.Config.HARDWARE) image.copy(Bitmap.Config.ARGB_8888, false) else image, 0f, 0f, null)
        }
        file.outputStream().use { flat.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return FileProvider.getUriForFile(context, BuildConfig.APPLICATION_ID + AUTHORITY_SUFFIX, file)
    }

    /** Системное «Поделиться» для готовой картинки [uri]. */
    fun send(context: Context, uri: Uri) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri("", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, "Поделиться").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Файл для снимка с камеры в filesDir/photos и его uri через тот же FileProvider. */
    fun newPhotoTarget(context: Context, runId: Long): Uri {
        val dir = File(context.filesDir, "photos").apply { mkdirs() }
        val file = File(dir, "${runId}_${System.currentTimeMillis()}.jpg")
        return FileProvider.getUriForFile(context, BuildConfig.APPLICATION_ID + AUTHORITY_SUFFIX, file)
    }

    /** Стирает снимок удалённой тренировки — только свой (filesDir/photos через наш FileProvider). */
    fun deleteOwnPhoto(context: Context, uri: String) {
        val u = Uri.parse(uri)
        if (u.authority != BuildConfig.APPLICATION_ID + AUTHORITY_SUFFIX) return
        if (u.pathSegments.firstOrNull() != "photos") return
        context.contentResolver.delete(u, null, null)
    }

    /** Читает фото по uri уменьшенным (длинная сторона около [maxSide]) с учётом поворота из EXIF. */
    fun loadPhoto(context: Context, uri: String, maxSide: Int): Bitmap? = runCatching {
        val u = Uri.parse(uri)
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        val bmp = resolver.openInputStream(u)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return@runCatching null
        val degrees = resolver.openInputStream(u)?.use {
            when (ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } ?: 0f
        if (degrees == 0f) {
            bmp
        } else {
            Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(degrees) }, true)
        }
    }.getOrNull()
}
