package com.olesya.intervalrun.ui.gym

import android.content.Context
import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import com.olesya.intervalrun.ui.theme.AppColors
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.olesya.intervalrun.domain.gym.MuscleGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

const val EXERCISE_IMAGE_TAG = "exercise_image"

/**
 * Фото упражнений из assets/exercises/<id>_<кадр>.jpg (free-exercise-db), у библиотеки — <lib_…>_<кадр>.webp. Декодируются один раз в фоне
 * и держатся в памяти: миниатюры (вдвое меньше) — для списка, полные — для экрана упражнения.
 */
object ExerciseImages {
    private const val TAG = "ExerciseImages"
    private val cache = object : LruCache<String, ImageBitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = value.width * value.height * 4
    }
    private val missing = mutableSetOf<String>()

    private fun key(id: String, frame: Int, thumb: Boolean) = "${id}_$frame" + if (thumb) "_t" else ""

    /** Файл кадра: картинки библиотеки (id с «lib_») — WebP, остальные — JPEG. */
    fun assetPath(id: String, frame: Int): String =
        "exercises/${id}_$frame" + if (id.startsWith(LIBRARY_PREFIX)) ".webp" else ".jpg"

    private const val LIBRARY_PREFIX = "lib_"

    fun cached(id: String, frame: Int, thumb: Boolean): ImageBitmap? = cache.get(key(id, frame, thumb))

    /** null — файла нет или он не декодируется (тогда показывается иконка). */
    suspend fun load(context: Context, id: String, frame: Int, thumb: Boolean): ImageBitmap? {
        val k = key(id, frame, thumb)
        cache.get(k)?.let { return it }
        if (synchronized(missing) { k in missing }) return null
        return withContext(Dispatchers.IO) {
            try {
                context.assets.open(assetPath(id, frame)).use { input ->
                    val opts = BitmapFactory.Options().apply { inSampleSize = if (thumb) 2 else 1 }
                    BitmapFactory.decodeStream(input, null, opts)?.asImageBitmap()
                }
            } catch (e: Exception) {
                Log.w(TAG, "no image $k", e)
                null
            }
        }.also { bmp ->
            if (bmp != null) cache.put(k, bmp) else synchronized(missing) { missing += k }
        }
    }
}

@Composable
private fun rememberExerciseBitmap(id: String?, frame: Int, thumb: Boolean): ImageBitmap? {
    val context = LocalContext.current
    // Состояние ключом (id, кадр, миниатюра): строка списка, получившая другое упражнение, сразу показывает своё
    // (из кэша) или иконку до загрузки — старая картинка не остаётся.
    val state = remember(id, frame, thumb) { mutableStateOf(id?.let { ExerciseImages.cached(it, frame, thumb) }) }
    LaunchedEffect(id, frame, thumb) {
        if (id != null && state.value == null) state.value = ExerciseImages.load(context.applicationContext, id, frame, thumb)
    }
    return state.value
}

/** Миниатюра первого кадра на тёмной скруглённой подложке; нет картинки — иконка группы мышц. */
@Composable
fun ExerciseThumb(imageId: String?, group: MuscleGroup, modifier: Modifier = Modifier, corner: Dp = 14.dp) {
    val bmp = rememberExerciseBitmap(imageId, 0, thumb = true)
    if (imageId == null || bmp == null) {
        MuscleBadge(group, modifier, corner = corner)
        return
    }
    Box(modifier.clip(RoundedCornerShape(corner)).background(AppColors.Surface2), contentAlignment = Alignment.Center) {
        Image(bmp, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

/**
 * Большая картинка: кадры 0 ↔ 1 сменяются раз в секунду плавным проявлением (500 мс); фото обрезано по скруглённой рамке 1 dp, без белой подложки.
 * Тап — пауза/продолжение анимации. Нет картинки — иконка группы мышц.
 */
@Composable
fun ExerciseAnimation(imageId: String?, group: MuscleGroup, modifier: Modifier = Modifier) {
    val first = rememberExerciseBitmap(imageId, 0, thumb = false)
    val second = rememberExerciseBitmap(imageId, 1, thumb = false)
    if (imageId == null || first == null) {
        MuscleBadge(group, modifier, iconSize = 110.dp, corner = 24.dp)
        return
    }
    var paused by rememberSaveable(imageId) { mutableStateOf(false) }
    var frame by remember(imageId) { mutableIntStateOf(0) }
    LaunchedEffect(imageId, paused, second != null) {
        if (paused || second == null) return@LaunchedEffect
        while (true) {
            delay(FRAME_MS)
            frame = 1 - frame
        }
    }
    val desc = if (paused) "Картинка на паузе, нажми, чтобы продолжить" else "Картинка упражнения, нажми для паузы"
    // Кадр 0 лежит непрозрачно, кадр 1 проявляется поверх него: фон сквозь картинку не просвечивает —
    // без вспышки (раньше оба кадра гасли/проявлялись одновременно над белым фоном).
    val secondAlpha by animateFloatAsState(
        if (frame == 1 && second != null) 1f else 0f,
        tween(CROSSFADE_MS, easing = FastOutSlowInEasing),
        label = "exercise_frame",
    )
    Box(
        modifier
            .clip(RoundedCornerShape(24.dp))
            .background(AppColors.Surface2)
            .border(1.dp, AppColors.Line, RoundedCornerShape(24.dp))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button) { paused = !paused }
            .semantics { contentDescription = desc }
            .testTag(EXERCISE_IMAGE_TAG),
        contentAlignment = Alignment.Center,
    ) {
        Image(first, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        if (second != null && secondAlpha > 0f) {
            Image(second, contentDescription = null, contentScale = ContentScale.Crop, alpha = secondAlpha, modifier = Modifier.fillMaxSize())
        }
    }
}

private const val FRAME_MS = 1_000L
private const val CROSSFADE_MS = 500
