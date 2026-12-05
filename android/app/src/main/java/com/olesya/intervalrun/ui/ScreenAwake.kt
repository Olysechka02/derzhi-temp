package com.olesya.intervalrun.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.SoftBox
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

const val SCREEN_KEEP_ON_TAG = "screen_keep_on"

/** Настройка «Не гасить экран» (по умолчанию включена). */
object ScreenPrefs {
    private const val FILE = "screen"
    private const val KEY_KEEP_ON = "keep_on"

    private var flow: MutableStateFlow<Boolean>? = null

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun keepOn(context: Context): Boolean = prefs(context).getBoolean(KEY_KEEP_ON, true)

    /** Живое значение: экран подхватывает переключатель сразу. */
    @Synchronized
    fun keepOnFlow(context: Context): StateFlow<Boolean> = flow ?: MutableStateFlow(keepOn(context)).also { flow = it }

    fun setKeepOn(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_KEEP_ON, on).apply()
        keepOnFlow(context)
        flow?.value = on
    }
}

object ScreenAwake {
    /**
     * Не гасить экран, пока приложение на экране: везде (степпер, зал, главная…), кроме экрана идущего бега —
     * там телефон в поясе, горящий экран сажает батарею и ловит касания в кармане; бег идёт через сервис и
     * экран блокировки, как раньше.
     */
    fun shouldKeepOn(route: String?, enabled: Boolean): Boolean = enabled && route != Routes.RUN
}

/** Флаг «экран не гаснет» у окна приложения — по текущему экрану навигации [nav]. */
@Composable
fun KeepScreenAwake(nav: NavHostController) {
    val entry by nav.currentBackStackEntryAsState()
    KeepScreenAwakeFor(entry?.destination?.route)
}

/** То же для экрана [route] (keepScreenOn у view окна действует, только пока приложение видно). */
@Composable
fun KeepScreenAwakeFor(route: String?) {
    val context = LocalContext.current
    val enabled by remember { ScreenPrefs.keepOnFlow(context) }.collectAsState()
    val view = LocalView.current
    val on = ScreenAwake.shouldKeepOn(route, enabled)
    DisposableEffect(view, on) {
        view.keepScreenOn = on
        onDispose { view.keepScreenOn = false }
    }
}

/** Блок «Экран» в настройках. */
@Composable
fun ScreenSettingsRoute() {
    val context = LocalContext.current
    val on by remember { ScreenPrefs.keepOnFlow(context) }.collectAsState()
    SoftBox(title = "Экран") {
        Row(
            Modifier.fillMaxWidth().toggleable(on, role = Role.Switch) { ScreenPrefs.setKeepOn(context, it) }.testTag(SCREEN_KEEP_ON_TAG),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Не гасить экран", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    "Пока приложение открыто: степпер, зал, главная. На экране бега не действует — там экран гаснет как обычно.",
                    fontSize = 13.sp, color = AppColors.Muted,
                )
            }
            Switch(
                checked = on, onCheckedChange = null,
                modifier = Modifier.padding(start = 10.dp),
                colors = SwitchDefaults.colors(checkedTrackColor = AppColors.Accent),
            )
        }
    }
}
