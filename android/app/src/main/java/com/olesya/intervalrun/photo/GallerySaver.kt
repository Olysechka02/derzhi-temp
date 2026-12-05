package com.olesya.intervalrun.photo

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Копия снятого в приложении фото в галерее телефона (правки 5, пункт 14): `Pictures/Держи темп`, JPEG,
 * дата и время съёмки в имени. Своя копия приложения (filesDir/photos) остаётся как была — галерея только
 * дополнительно. На Android 10+ (API 29) разрешение не нужно (MediaStore), ниже — WRITE_EXTERNAL_STORAGE
 * (в манифесте с maxSdkVersion 28, спрашивается только там).
 */
object GallerySaver {
    const val ALBUM = "Держи темп"
    private const val TAG = "GallerySaver"
    private val nameFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")

    /** «Держи темп 2026-11-11_08-30-15.jpg» — дата съёмки в имени. */
    fun displayName(atMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        "$ALBUM ${nameFormat.format(Instant.ofEpochMilli(atMs).atZone(zone))}.jpg"

    fun needsPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED

    /** Копирует фото [source] (uri своего FileProvider) в галерею. @return false — не получилось (без исключений). */
    fun save(context: Context, source: Uri, atMs: Long = System.currentTimeMillis()): Boolean = try {
        val input = context.contentResolver.openInputStream(source) ?: error("no photo at $source")
        input.use { copyToGallery(context, it, displayName(atMs), atMs) }
        true
    } catch (e: Exception) {
        Log.w(TAG, "photo not saved to the gallery", e)
        false
    }

    private fun copyToGallery(context: Context, input: InputStream, name: String, atMs: Long) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$ALBUM")
                put(MediaStore.Images.Media.DATE_TAKEN, atMs)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val collection = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val item = resolver.insert(collection, values) ?: error("MediaStore insert failed")
            try {
                val out = resolver.openOutputStream(item) ?: error("no output stream")
                out.use { input.copyTo(it) }
                resolver.update(item, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            } catch (e: Exception) {
                runCatching { resolver.delete(item, null, null) }
                throw e
            }
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), ALBUM)
            if (!dir.isDirectory && !dir.mkdirs()) error("cannot create $dir")
            val file = File(dir, name)
            file.outputStream().use { input.copyTo(it) }
            MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf("image/jpeg"), null)
        }
    }
}

/**
 * Сохранение в галерею для экрана с камерой: вызывать после удачного снимка. Ниже Android 10 сначала спрашивает
 * разрешение (отказ — та же короткая ошибка). Ошибка → [onError] (снекбар), остальное приложение не задето.
 */
@Composable
fun rememberGallerySaver(onError: suspend (String) -> Unit): (Uri) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val error by rememberUpdatedState(onError)
    val pending = remember { arrayOfNulls<Uri>(1) }
    fun run(uri: Uri) {
        val at = System.currentTimeMillis()
        scope.launch {
            val ok = withContext(Dispatchers.IO) { GallerySaver.save(context, uri, at) }
            if (!ok) error(GALLERY_ERROR)
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val uri = pending[0]
        pending[0] = null
        if (uri == null) return@rememberLauncherForActivityResult
        if (granted) run(uri) else scope.launch { error(GALLERY_ERROR) }
    }
    return remember {
        { uri: Uri ->
            if (GallerySaver.needsPermission(context)) {
                pending[0] = uri
                permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            } else {
                run(uri)
            }
        }
    }
}

const val GALLERY_ERROR = "Не удалось сохранить фото в галерею"
