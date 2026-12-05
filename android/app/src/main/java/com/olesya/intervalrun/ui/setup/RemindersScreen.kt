package com.olesya.intervalrun.ui.setup

import android.Manifest
import android.app.TimePickerDialog
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.olesya.intervalrun.domain.reminder.DayPlan
import com.olesya.intervalrun.domain.reminder.ReminderSettings
import com.olesya.intervalrun.reminder.ReminderNotifier
import com.olesya.intervalrun.reminder.ReminderPrefs
import com.olesya.intervalrun.reminder.ReminderScheduler
import com.olesya.intervalrun.ui.history.HistoryDates
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.GhostButton
import com.olesya.intervalrun.ui.theme.SoftBox
import com.olesya.intervalrun.ui.theme.TopBar
import java.time.DayOfWeek
import java.time.ZonedDateTime

const val REMINDERS_SWITCH_TAG = "reminders_switch"
const val REMINDERS_TIME_TAG = "reminders_time"
const val REMINDERS_PERMISSION_TAG = "reminders_permission"
const val REMINDERS_NEXT_TAG = "reminders_next"
const val REMINDERS_VERSION_TAG = "reminders_version"
fun reminderDayTag(day: DayOfWeek, plan: DayPlan) = "reminders_${day.name}_${plan.name}"

private val DAY_NAMES = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")

/** «16:30». */
internal fun timeText(h: Int, m: Int) = "%02d:%02d".format(h, m)

/** «Следующее: пт, 23 октября в 16:30»; выключено или вся неделя — отдых — своей фразой. */
internal fun nextText(s: ReminderSettings, next: ZonedDateTime?): String = when {
    !s.enabled -> "Напоминания выключены"
    next == null -> "Вся неделя — отдых: напоминать не о чем"
    else -> "Следующее: ${DAY_NAMES[next.dayOfWeek.value - 1].lowercase()}, ${HistoryDates.longDate(next.toLocalDate())} в ${timeText(next.hour, next.minute)}"
}

/** Экран «Напоминания»: настройки из файла, правка сразу ставит будильник заново, разрешение на уведомления. */
@Composable
fun RemindersRoute(onBack: () -> Unit) {
    val context = LocalContext.current
    var settings by remember { mutableStateOf(ReminderPrefs.load(context)) }
    var canPost by remember { mutableStateOf(ReminderNotifier.canPost(context)) }
    var next by remember { mutableStateOf<ZonedDateTime?>(null) }
    LaunchedEffect(Unit) { next = ReminderScheduler.schedule(context) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val o = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) canPost = ReminderNotifier.canPost(context) }
        lifecycle.addObserver(o)
        onDispose { lifecycle.removeObserver(o) }
    }
    val openSettings = {
        context.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        canPost = ReminderNotifier.canPost(context)
    }
    // Системный вопрос — пока его не задавали; потом (отказала) — кнопка ведёт в настройки уведомлений.
    fun askPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !ReminderPrefs.permissionAsked(context)) {
            ReminderPrefs.setPermissionAsked(context)
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openSettings()
        }
    }
    RemindersScreen(
        settings = settings,
        canPost = canPost,
        nextText = nextText(settings, next),
        onChange = { s ->
            val turnedOn = s.enabled && !settings.enabled
            settings = s
            ReminderPrefs.save(context, s)
            next = ReminderScheduler.schedule(context)
            // «Неделя без пропусков» считается по расписанию — пересчитать.
            (context.applicationContext as com.olesya.intervalrun.IntervalApp).achievementRepository.poke()
            if (turnedOn && !canPost) askPermission()
        },
        onAskPermission = ::askPermission,
        onPickTime = {
            TimePickerDialog(context, { _, h, m ->
                val s = settings.copy(hour = h, minute = m)
                settings = s
                ReminderPrefs.save(context, s)
                next = ReminderScheduler.schedule(context)
            }, settings.hour, settings.minute, true).show()
        },
        onBack = onBack,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RemindersScreen(
    settings: ReminderSettings,
    canPost: Boolean,
    nextText: String,
    onChange: (ReminderSettings) -> Unit,
    onAskPermission: () -> Unit,
    onPickTime: () -> Unit,
    onBack: () -> Unit,
) {
    Surface(Modifier.fillMaxSize(), color = AppColors.Bg) {
        Column(Modifier.fillMaxSize()) {
            TopBar("Напоминания", onBack = onBack)
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SoftBox {
                    Row(
                        Modifier.fillMaxWidth().toggleable(settings.enabled, role = Role.Switch) { onChange(settings.copy(enabled = it)) }
                            .testTag(REMINDERS_SWITCH_TAG),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("Напоминать о тренировке", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                            Text(
                                "Раз в день, за пару часов до тренировки. В дни отдыха и если тренировка уже сделана — молчу.",
                                fontSize = 13.sp, color = AppColors.Muted,
                            )
                        }
                        Switch(
                            checked = settings.enabled, onCheckedChange = null,
                            modifier = Modifier.padding(start = 10.dp),
                            colors = SwitchDefaults.colors(checkedTrackColor = AppColors.Accent),
                        )
                    }
                    if (settings.enabled && !canPost) {
                        Text("Уведомления для приложения выключены — напоминания не появятся.", fontSize = 13.sp, color = AppColors.Worse)
                        GhostButton("Разрешить уведомления", onClick = onAskPermission, modifier = Modifier.testTag(REMINDERS_PERMISSION_TAG))
                    }
                    Text(nextText, Modifier.testTag(REMINDERS_NEXT_TAG), fontSize = 13.sp, color = AppColors.Muted)
                }
                SoftBox(title = "Время") {
                    GhostButton(
                        timeText(settings.hour, settings.minute), onClick = onPickTime,
                        modifier = Modifier.fillMaxWidth().testTag(REMINDERS_TIME_TAG),
                    )
                }
                SoftBox(title = "По дням") {
                    DayOfWeek.entries.forEach { day ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(DAY_NAMES[day.value - 1], Modifier.width(34.dp), fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
                            FlowRow(
                                Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                DayPlan.entries.forEach { plan ->
                                    val on = settings.plan(day) == plan
                                    Text(
                                        plan.label,
                                        Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (on) AppColors.Primary else AppColors.Surface2)
                                            .selectable(on, role = Role.RadioButton) {
                                                onChange(settings.copy(days = settings.days + (day to plan)))
                                            }
                                            .testTag(reminderDayTag(day, plan))
                                            .padding(horizontal = 10.dp, vertical = 7.dp),
                                        color = if (on) Color.White else AppColors.Muted,
                                        fontSize = 13.sp,
                                        fontWeight = if (on) FontWeight.ExtraBold else FontWeight.SemiBold,
                                    )
                                }
                            }
                        }
                    }
                }
                Text(
                    AppVersion.text(),
                    Modifier.fillMaxWidth().testTag(REMINDERS_VERSION_TAG),
                    color = AppColors.Muted, fontSize = 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
    }
}
