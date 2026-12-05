package com.olesya.intervalrun.ui.summary

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.olesya.intervalrun.ui.theme.AppColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Подпись внизу картинки «Поделиться». */
const val SHARE_SIGNATURE = "Держи темп"

/** Сколько экранов по высоте — потолок картинки «Поделиться» (видимый итог + раскрытое «Подробнее»). */
const val SHARE_MAX_SCREENS = 2

const val SHARE_SIGNATURE_TAG = "share_signature"
const val SHARE_PHOTO_TAG = "share_photo"
const val SHARE_HOST_TAG = "share_host"

/** Сколько кадров ждать первой отрисовки содержимого (около двух секунд), прежде чем сдаться. */
private const val MAX_WAIT_FRAMES = 120

/** Сколько ждать готовую картинку из слоя. */
private const val SNAPSHOT_TIMEOUT_MS = 5_000L

/**
 * «Поделиться» (правки 7): картинка — снимок итога таким, каким она его видит: шапка, три числа, карточка пульса и
 * калорий, «что дальше», первое фото и «Подробнее» (только если раскрыто), без кнопок и системных панелей, на фоне
 * приложения, с подписью «Держи темп» внизу. Содержимое [content] собирается из тех же компонентов, что и экран, и
 * записывается в графический слой Compose: фон, шрифты и цвета — настоящие, не отдельная отрисовка. Высота — не
 * больше [SHARE_MAX_SCREENS] экранов.
 *
 * Пока идёт снимок (пара кадров), содержимое на мгновение показывается поверх экрана (накладка во весь экран — ставить её последней в корневом контейнере экрана). [onBitmap] — готовая
 * картинка (null — снять не удалось).
 */
@Composable
fun ShareCaptureHost(
    onBitmap: (Bitmap?) -> Unit,
    /** Снимать можно, когда всё содержимое готово (в приложении — сразу; тест держит false, пока не отрисует окно). */
    ready: Boolean = true,
    /** Как получить картинку из записанного слоя; по умолчанию — штатный [toImageBitmap] (в тестах без GPU подменяется). */
    snapshot: suspend (androidx.compose.ui.graphics.layer.GraphicsLayer) -> Bitmap? = { it.toImageBitmap().asAndroidBitmap() },
    content: @Composable ColumnScope.() -> Unit,
) {
    val layer = androidx.compose.ui.graphics.rememberGraphicsLayer()
    val cap = LocalConfiguration.current.screenHeightDp.dp * SHARE_MAX_SCREENS
    // Накладка во весь экран поверх итога (не отдельное окно): рисуется вместе с экраном, слой записывается при отрисовке.
    Box(Modifier.fillMaxSize().background(AppColors.Bg).testTag(SHARE_HOST_TAG)) {
        Column(
            Modifier
                .fillMaxWidth()
                .wrapContentHeight(Alignment.Top, unbounded = true)
                .heightIn(max = cap)
                .drawWithContent {
                    // Запись именно через DrawScope.record: она перенаправляет рисование содержимого в слой. Прямой вызов
                    // GraphicsLayer.record(density, …) рисовал содержимое мимо слоя — картинка выходила пустой (чёрной).
                    // Размер берём до with(layer): внутри него size — это размер самого слоя (пока нулевой).
                    val content = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt())
                    with(layer) {
                        record(content) {
                            this@drawWithContent.drawContent()
                        }
                    }
                    // На экране показываем записанный слой; программная отрисовка (не через GPU) слой рисовать не умеет.
                    if (drawContext.canvas.nativeCanvas.isHardwareAccelerated) drawLayer(layer) else drawContent()
                }
                .background(AppColors.Bg)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            content()
            Text(
                SHARE_SIGNATURE,
                Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp).testTag(SHARE_SIGNATURE_TAG),
                textAlign = TextAlign.Center, color = AppColors.Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold,
            )
        }
    }
    LaunchedEffect(ready) {
        if (!ready) return@LaunchedEffect
        // Кадр на композицию, кадр на раскладку и рисование: слой записывается при первой отрисовке окна.
        repeat(3) { withFrameNanos { } }
        var frames = 0
        while (layer.size.width <= 0 && frames++ < MAX_WAIT_FRAMES) withFrameNanos { }
        val bmp = try {
            kotlinx.coroutines.withTimeoutOrNull(SNAPSHOT_TIMEOUT_MS) { snapshot(layer) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("ShareCapture", "capture failed", e)
            null
        }
        onBitmap(bmp)
    }
}

/** Первое фото в картинке: на всю ширину, 16:10, готовая [bitmap] (грузится до снимка — слой не ждёт фоновую загрузку). */
@Composable
fun SharePhoto(bitmap: Bitmap) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(AppColors.Surface)
            .padding(10.dp),
    ) {
        Image(
            bitmap.asImageBitmap(), contentDescription = "Фото с тренировки",
            Modifier.fillMaxWidth().aspectRatio(16f / 10f).clip(RoundedCornerShape(16.dp)).testTag(SHARE_PHOTO_TAG),
            contentScale = ContentScale.Crop,
        )
    }
}

/** «Подробнее» в картинке — раскрытым, как на экране: карточка с содержимым (без заголовка-кнопки). */
@Composable
fun ShareDetailsCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(AppColors.Surface).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) { content() }
}

/** Задание на снимок: фото уже загружено ([photo] null — фото нет). */
class ShareJob(val photo: Bitmap?)

/**
 * Состояние «Поделиться» экрана итога: [start] грузит первое фото и открывает [ShareCaptureHost] ([job]); пока
 * идёт подготовка, кнопка неактивна ([busy]). Хост в экране: `share.job?.let { ShareCaptureHost(...) }`.
 */
class ShareController {
    var job by mutableStateOf<ShareJob?>(null)
    var starting by mutableStateOf(false)
    val busy: Boolean get() = starting || job != null

    fun start(context: Context, scope: kotlinx.coroutines.CoroutineScope, firstPhotoUri: String?) {
        if (busy) return
        starting = true
        scope.launch {
            try {
                val photo = firstPhotoUri?.let { withContext(Dispatchers.IO) { ShareImage.loadPhoto(context, it, 1080) } }
                job = ShareJob(photo)
                    } finally {
                starting = false
            }
        }
    }

    fun finish() {
        job = null
    }
}

@Composable
fun rememberShareController(): ShareController = remember { ShareController() }

/** Готовая картинка снята: пишем PNG (не на главном потоке) и открываем системное «Поделиться». */
suspend fun deliverShare(context: Context, bitmap: Bitmap?, prefix: String, onError: suspend (String) -> Unit) {
    try {
        if (bitmap == null) error("empty capture")
        val uri = withContext(Dispatchers.IO) { ShareImage.writePng(context, bitmap, prefix) }
        ShareImage.send(context, uri)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e("ShareScreenshot", "share failed", e)
        onError("Не удалось подготовить картинку")
    }
}
