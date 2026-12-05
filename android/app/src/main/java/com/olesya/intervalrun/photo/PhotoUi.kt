package com.olesya.intervalrun.photo

import android.content.ActivityNotFoundException
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.olesya.intervalrun.BuildConfig
import com.olesya.intervalrun.IntervalApp
import com.olesya.intervalrun.data.PhotoEntity
import com.olesya.intervalrun.ui.summary.ShareImage
import com.olesya.intervalrun.ui.theme.AppColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Фото для показа: id записи и uri нашего FileProvider. */
data class PhotoItem(val id: Long, val uri: String)

const val PHOTO_ADD_TAG = "photo_add"
const val PHOTO_ROW_TAG = "photo_row"
const val PHOTO_CLOSE_TAG = "photo_close"
const val PHOTO_DELETE_TAG = "photo_delete"
fun photoCardTag(i: Int) = "photo_card_$i"

const val PHOTO_NO_CAMERA = "Не нашлось приложения камеры"
const val PHOTO_FAILED = "Не удалось сделать снимок"

/** Файлы снимков: `filesDir/photos/photo_<вид>_<владелец>_<время>.jpg` (имя не пересекается с прежними фото бега и зала). */
object PhotoFiles {
    private const val AUTHORITY_SUFFIX = ".files"

    fun newTarget(context: Context, kind: String, ownerId: Long): Uri {
        val dir = File(context.filesDir, "photos").apply { mkdirs() }
        val file = File(dir, "photo_${kind}_${ownerId}_${System.currentTimeMillis()}.jpg")
        return FileProvider.getUriForFile(context, BuildConfig.APPLICATION_ID + AUTHORITY_SUFFIX, file)
    }

    /** Снимок готов к записи: файл есть и не пустой. */
    fun isReady(context: Context, uri: String): Boolean = try {
        context.contentResolver.openAssetFileDescriptor(Uri.parse(uri), "r")?.use { it.length > 0 } ?: false
    } catch (e: Exception) {
        false
    }
}

/** Фото вида [kind] владельца [ownerId] (null — владельца ещё нет: пусто), живой список. */
@Composable
fun rememberPhotos(kind: String, ownerId: Long?): List<PhotoItem> {
    val context = LocalContext.current
    val repo = (context.applicationContext as? IntervalApp)?.photoRepository ?: return emptyList()
    val flow = remember(kind, ownerId) {
        if (ownerId == null) kotlinx.coroutines.flow.flowOf(emptyList<PhotoEntity>()) else repo.photos(kind, ownerId)
    }
    val list by flow.collectAsState(initial = emptyList<PhotoEntity>())
    return list.map { PhotoItem(it.id, it.uri) }
}

/**
 * Камера «в любой момент»: возвращает действие «снять». Снимок кладётся в фото владельца ([kind], [ownerId]) и в галерею;
 * таймеры, голос и GPS живут в сервисах и не прерываются. Ошибка (нет камеры, пустой файл) — [onError] (снекбар).
 * Отмена съёмки ошибкой не считается.
 */
@Composable
fun rememberPhotoCapture(kind: String, ownerId: Long?, onError: suspend (String) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    val toGallery = rememberGallerySaver(onError)
    val owner = ownerId
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val uri = pending
        pending = null
        if (uri == null || owner == null) return@rememberLauncherForActivityResult
        if (!ok) {
            runCatching { ShareImage.deleteOwnPhoto(context, uri) }
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val ready = withContext(Dispatchers.IO) { PhotoFiles.isReady(context, uri) }
            if (!ready) {
                runCatching { withContext(Dispatchers.IO) { ShareImage.deleteOwnPhoto(context, uri) } }
                onError(PHOTO_FAILED)
                return@launch
            }
            val app = context.applicationContext as? IntervalApp
            withContext(Dispatchers.IO) { app?.photoRepository?.add(kind, owner, uri) }
            app?.achievementRepository?.poke()
            toGallery(Uri.parse(uri))
        }
    }
    return remember(kind, owner) {
        {
            if (owner != null) {
                try {
                    val target = PhotoFiles.newTarget(context, kind, owner)
                    pending = target.toString()
                    camera.launch(target)
                } catch (e: ActivityNotFoundException) {
                    Log.w("PhotoUi", "no camera app", e)
                    pending = null
                    scope.launch { onError(PHOTO_NO_CAMERA) }
                } catch (e: Exception) {
                    Log.w("PhotoUi", "camera failed", e)
                    pending = null
                    scope.launch { onError(PHOTO_FAILED) }
                }
            }
        }
    }
}

/**
 * Ряд карточек 16:10 на всю ширину содержимого, листается вбок; «+» новой фотки — за краем, видна только после
 * прокрутки вправо. Пусто — одна широкая «+ Добавить фото». Тап — на весь экран.
 */
@Composable
fun PhotoCardsRow(
    photos: List<PhotoItem>,
    onAdd: () -> Unit,
    onDelete: ((PhotoItem) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var open by rememberSaveable { mutableStateOf<Long?>(null) }
    if (photos.isEmpty()) {
        Box(
            modifier
                .fillMaxWidth()
                .height(56.dp)
                .clip(RoundedCornerShape(16.dp))
                .border(1.5.dp, AppColors.Line, RoundedCornerShape(16.dp))
                .clickable(onClickLabel = "Добавить фото", onClick = onAdd)
                .testTag(PHOTO_ADD_TAG),
            contentAlignment = Alignment.Center,
        ) {
            Text("+ Добавить фото", color = AppColors.Muted, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
    } else {
        LazyRow(modifier.fillMaxWidth().testTag(PHOTO_ROW_TAG), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(photos.size, key = { photos[it].id }) { i ->
                PhotoCard(photos[i], Modifier.fillParentMaxWidth().aspectRatio(16f / 10f).testTag(photoCardTag(i))) { open = photos[i].id }
            }
            item {
                Box(
                    Modifier
                        .width(64.dp)
                        .fillParentMaxHeight()
                        .clip(RoundedCornerShape(16.dp))
                        .border(1.5.dp, AppColors.Line, RoundedCornerShape(16.dp))
                        .clickable(onClickLabel = "Добавить фото", onClick = onAdd)
                        .testTag(PHOTO_ADD_TAG),
                    contentAlignment = Alignment.Center,
                ) { Text("+", color = AppColors.Muted, fontSize = 26.sp) }
            }
        }
    }
    val shown = photos.firstOrNull { it.id == open }
    if (shown != null) {
        PhotoViewer(shown, onClose = { open = null }, onDelete = onDelete?.let { del -> { del(shown); open = null } })
    }
}

@Composable
private fun PhotoCard(photo: PhotoItem, modifier: Modifier, onClick: () -> Unit) {
    val context = LocalContext.current
    val bmp by produceState<Bitmap?>(null, photo.uri) {
        value = withContext(Dispatchers.IO) { ShareImage.loadPhoto(context, photo.uri, 700) }
    }
    Box(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(Color(0xFF1A2944))
            .clickable(onClickLabel = "Открыть фото", onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val b = bmp
        if (b != null) {
            Image(b.asImageBitmap(), contentDescription = "Фото с тренировки", Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Text("фото", color = AppColors.Muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun PhotoViewer(photo: PhotoItem, onClose: () -> Unit, onDelete: (() -> Unit)?) {
    val context = LocalContext.current
    val bmp by produceState<Bitmap?>(null, photo.uri) {
        value = withContext(Dispatchers.IO) { ShareImage.loadPhoto(context, photo.uri, 1600) }
    }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black)) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                bmp?.let { Image(it.asImageBitmap(), "Фото с тренировки", Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
            }
            Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                if (onDelete != null) {
                    TextButton(onClick = onDelete, modifier = Modifier.testTag(PHOTO_DELETE_TAG)) { Text("Удалить фото", color = AppColors.Worse) }
                } else {
                    Box(Modifier)
                }
                TextButton(onClick = onClose, modifier = Modifier.testTag(PHOTO_CLOSE_TAG)) { Text("Закрыть", color = Color.White) }
            }
        }
    }
}

const val CAMERA_BUTTON_TAG = "camera_button"

/** Круглая кнопка «снять фото» для экранов бега, зала и степпера (рядом с остальными круглыми кнопками). */
@Composable
fun CameraButton(onClick: () -> Unit, modifier: Modifier = Modifier, size: androidx.compose.ui.unit.Dp = 60.dp) {
    Box(
        modifier
            .size(size)
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(AppColors.Surface2)
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClickLabel = "Снять фото", onClick = onClick)
            .testTag(CAMERA_BUTTON_TAG),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.material3.Icon(
            com.olesya.intervalrun.ui.achievements.AchievementIcons.of("photo_report"),
            contentDescription = "Снять фото", tint = AppColors.Text, modifier = Modifier.size(26.dp),
        )
    }
}
