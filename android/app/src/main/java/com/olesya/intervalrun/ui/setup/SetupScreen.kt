package com.olesya.intervalrun.ui.setup

import androidx.compose.ui.platform.testTag
import com.olesya.intervalrun.data.GymImport
import com.olesya.intervalrun.data.ImportResult
import com.olesya.intervalrun.ui.gym.GymFormat

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.olesya.intervalrun.BuildConfig
import com.olesya.intervalrun.IntervalApp
import com.olesya.intervalrun.run.RunController
import com.olesya.intervalrun.ui.exercises.PostRunToggles
import com.olesya.intervalrun.ui.rememberLocationEnabler
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.GhostButton
import com.olesya.intervalrun.ui.theme.PrimaryButton
import com.olesya.intervalrun.ui.theme.SoftBox
import com.olesya.intervalrun.ui.theme.TopBar
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val PREFS = "settings"
private const val KEY_SETUP_DONE = "setup_done"
private const val KEY_AUTOSTART_CONFIRMED = "autostart_confirmed"
private const val KEY_LOCK_CONFIRMED = "recents_lock_confirmed"
private const val KEY_RUNS_PER_WEEK = "runs_per_week"
private const val KEY_RUN_RESTART_AT = "run_restart_at"
private const val KEY_BATTERY_HINT = "battery_hint_shown"
private const val KEY_LIMITS_CONFIRMED = "background_limits_confirmed"

object SetupPrefs {
    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isDone(context: Context): Boolean = prefs(context).getBoolean(KEY_SETUP_DONE, false)

    fun markDone(context: Context) {
        prefs(context).edit().putBoolean(KEY_SETUP_DONE, true).apply()
    }

    // Автозапуск и замок в недавних HyperOS/MIUI не отдают через API — Олеся отмечает сама.
    fun autostartConfirmed(context: Context): Boolean = prefs(context).getBoolean(KEY_AUTOSTART_CONFIRMED, false)

    fun setAutostartConfirmed(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTOSTART_CONFIRMED, value).apply()
    }

    /** Состав недели бега, выбранный при входе (2–4 пробежки); null — не выбирали (очередь как у Олеси). */
    fun runsPerWeek(context: Context): Int? = prefs(context).getInt(KEY_RUNS_PER_WEEK, 0).takeIf { it in 2..4 }

    fun setRunsPerWeek(context: Context, value: Int?) {
        prefs(context).edit().apply { if (value == null) remove(KEY_RUNS_PER_WEEK) else putInt(KEY_RUNS_PER_WEEK, value.coerceIn(2, 4)) }.apply()
    }

    /** Когда начата программа бега заново («Уровень и программа»); 0 — не начинали, план идёт по всей истории. */
    fun runRestartAt(context: Context): Long = prefs(context).getLong(KEY_RUN_RESTART_AT, 0L)

    fun setRunRestartAt(context: Context, ms: Long) {
        prefs(context).edit().putLong(KEY_RUN_RESTART_AT, ms).apply()
    }

    fun lockConfirmed(context: Context): Boolean = prefs(context).getBoolean(KEY_LOCK_CONFIRMED, false)

    /** Подсказка «Чтобы GPS не терялся» перед стартом пробежки уже показывалась (показываем один раз). */
    fun batteryHintShown(context: Context): Boolean = prefs(context).getBoolean(KEY_BATTERY_HINT, false)

    fun markBatteryHintShown(context: Context) {
        prefs(context).edit().putBoolean(KEY_BATTERY_HINT, true).apply()
    }

    fun limitsConfirmed(context: Context): Boolean = prefs(context).getBoolean(KEY_LIMITS_CONFIRMED, false)

    fun setLimitsConfirmed(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_LIMITS_CONFIRMED, value).apply()
    }

    fun setLockConfirmed(context: Context, value: Boolean) {
        prefs(context).edit().putBoolean(KEY_LOCK_CONFIRMED, value).apply()
    }
}

private data class SetupChecks(val location: Boolean, val notifications: Boolean, val battery: Boolean, val coarseOnly: Boolean = false)

private fun readChecks(context: Context) = SetupChecks(
    coarseOnly = com.olesya.intervalrun.run.LocationSource.locationAccess(context) == com.olesya.intervalrun.domain.gps.LocationAccess.COARSE_ONLY,
    location = RunController.hasLocationPermission(context),
    notifications = NotificationManagerCompat.from(context).areNotificationsEnabled(),
    battery = context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName),
)

const val SETUP_GYM_IMPORT_TAG = "setup_gym_import"
const val SETUP_REMINDERS_TAG = "setup_reminders"
const val SETUP_POST_RUN_TAG = "setup_post_run"
const val SETUP_VERSION_TAG = "setup_version"
const val SETUP_HR_TAG = "setup_hr"

/** Итог импорта для Олеси: сколько добавлено, что уже было, какие упражнения не нашлись в каталоге. */
internal fun importText(r: ImportResult): String = buildString {
    append("Добавлено: ${GymFormat.workouts(r.sessions)}, подходов — ${r.sets}.")
    if (r.duplicates > 0) append(" Уже были в истории и пропущены: ${r.duplicates}.")
    if (r.skippedNames.isNotEmpty()) append(" Не нашлись в каталоге (пропущены): ${r.skippedNames.joinToString(", ")}.")
}

/** Настройка телефона под запись с погашенным экраном (HyperOS/MIUI агрессивно убивает фон). */
@Composable
fun SetupScreen(
    onDone: () -> Unit,
    onDebugRunStarted: () -> Unit = {},
    onBack: (() -> Unit)? = null,
    /** «Напоминания» — ежедневные напоминания о тренировке; null — кнопки нет. */
    onReminders: (() -> Unit)? = null,
    /** «Упражнения после бега» — редактор комплекса; null — блока «После бега» нет. */
    onPostRun: (() -> Unit)? = null,
    /** «Часы и пульс» — подключение часов по Bluetooth; null — блока нет. */
    onHeartRate: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    var checks by remember { mutableStateOf(readChecks(context)) }
    var autostartConfirmed by remember { mutableStateOf(SetupPrefs.autostartConfirmed(context)) }
    var lockConfirmed by remember { mutableStateOf(SetupPrefs.lockConfirmed(context)) }
    var limitsConfirmed by remember { mutableStateOf(SetupPrefs.limitsConfirmed(context)) }
    var debugMessage by remember { mutableStateOf<String?>(null) }
    val enableLocation = rememberLocationEnabler {
        if (RunController.startWithPlan(context, FieldTestPlan.plan) == RunController.StartResult.STARTED) {
            debugMessage = null
            onDebugRunStarted()
        } else {
            debugMessage = RunController.error.value ?: "Не удалось начать тренировку"
            RunController.clearError()
        }
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) checks = readChecks(context) }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        checks = readChecks(context)
        // Отказ «больше не спрашивать» или выбрано «приблизительно» — ведём в настройки приложения.
        if (res[Manifest.permission.ACCESS_FINE_LOCATION] != true) openAppDetails(context)
    }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        checks = readChecks(context)
        if (!granted) openNotificationSettings(context)
    }

    val scope = rememberCoroutineScope()
    var exportMessage by remember { mutableStateOf<String?>(null) }
    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            scope.launch {
                exportMessage = try {
                    val repo = (context.applicationContext as IntervalApp).repository
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { repo.exportJson(it) }
                            ?: error("no stream")
                    }
                    "Данные сохранены"
                } catch (e: Exception) {
                    "Не удалось сохранить данные"
                }
            }
        }
    }

    var importMessage by remember { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            importing = true
            scope.launch {
                importMessage = try {
                    val gym = (context.applicationContext as IntervalApp).gymRepository
                    val text = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: error("no stream")
                    }
                    val sessions = withContext(Dispatchers.Default) { GymImport.parse(text) }
                    gym.ensureSeeded()
                    // Импорт — массовая правка истории: достижения из неё — тихо, с датами из истории, одним уведомлением.
                    val app = context.applicationContext as IntervalApp
                    val (result, notice) = withContext(Dispatchers.IO) {
                        app.achievementRepository.silently { gym.importHistory(sessions, java.time.ZoneId.systemDefault()) }
                    }
                    notice?.let { com.olesya.intervalrun.achievements.AchievementNotifier.post(app, it) }
                    importText(result)
                } catch (e: IllegalArgumentException) {
                    "Не удалось прочитать файл: нужен JSON со списком sessions (дата, упражнения, подходы)."
                } catch (e: Exception) {
                    "Не удалось импортировать историю"
                } finally {
                    importing = false
                }
            }
        }
    }

    Surface(Modifier.fillMaxSize(), color = AppColors.Bg) {
      Column(Modifier.fillMaxSize()) {
        TopBar("Настройка телефона", onBack = onBack)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, end = 16.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Чтобы трек не обрывался, когда экран погашен, а телефон в поясе, пройди эти шаги.",
                style = MaterialTheme.typography.bodyMedium,
                color = AppColors.Muted,
            )

            SetupStep(1, "Геолокация «точно»", "Без точной геолокации дистанцию не посчитать.", checks.location, "Разрешить") {
                locationLauncher.launch(
                    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
                )
            }
            SetupStep(2, "Уведомления", "Уведомление показывает отрезок и километры во время бега.", checks.notifications, "Разрешить") {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    openNotificationSettings(context)
                }
            }
            SetupStep(3, "Отключить оптимизацию батареи", "Иначе система может остановить запись.", checks.battery, "Отключить") {
                requestIgnoreBatteryOptimizations(context)
            }
            SoftBox {
                StepHeader(4, "Автозапуск", autostartConfirmed)
                Text("Включи «Автозапуск» для «Держи темп», чтобы запись восстанавливалась сама.", style = MaterialTheme.typography.bodyMedium)
                GhostButton("Открыть настройки автозапуска", onClick = { openAutostart(context) })
                ConfirmRow("Готово, автозапуск включён", autostartConfirmed) {
                    autostartConfirmed = it
                    SetupPrefs.setAutostartConfirmed(context, it)
                }
            }
            SoftBox {
                StepHeader(5, "Закрепи в недавних", lockConfirmed)
                Text(
                    "В недавних приложениях закрепи «Держи темп» замком: потяни карточку вниз или удерживай её.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                ConfirmRow("Готово, закреплено замком", lockConfirmed) {
                    lockConfirmed = it
                    SetupPrefs.setLockConfirmed(context, it)
                }
            }

            SoftBox {
                StepHeader(6, "Контроль активности", limitsConfirmed)
                Text(
                    "Поставь «Держи темп» в «Нет ограничений». Иначе, когда на экране другое приложение (Mi Fitness) или он погас, " +
                        "телефон отдаёт нам только грубые точки — и километры не считаются.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                GhostButton("Открыть контроль активности", onClick = { openBackgroundLimits(context) })
                ConfirmRow("Готово, стоит «Нет ограничений»", limitsConfirmed) {
                    limitsConfirmed = it
                    SetupPrefs.setLimitsConfirmed(context, it)
                }
            }
            if (!checks.location && checks.coarseOnly) {
                Text(
                    "Сейчас разрешено только примерное местоположение. Открой разрешения приложения и включи «Точное местоположение».",
                    style = MaterialTheme.typography.bodyMedium, color = AppColors.Worse,
                )
            }

            if (onPostRun != null) {
                SoftBox(title = "После бега") {
                    PostRunToggles()
                    GhostButton("Упражнения после бега", onClick = onPostRun, modifier = Modifier.testTag(SETUP_POST_RUN_TAG))
                }
            }

            if (onReminders != null) {
                SoftBox(title = "Напоминания") {
                    Text("Каждый день за пару часов до тренировки: зал, бег или степпер — по твоей неделе.", style = MaterialTheme.typography.bodyMedium)
                    GhostButton("Настроить напоминания", onClick = onReminders, modifier = Modifier.testTag(SETUP_REMINDERS_TAG))
                }
            }

            MyWorkoutsBox()
            com.olesya.intervalrun.ui.onboarding.ProgramLevelBox()
            ProfileSettingsBox()
            AddressSettingsBox()
            if (onHeartRate != null) {
                SoftBox(title = "Часы и пульс") {
                    val watch = remember { com.olesya.intervalrun.hr.HrMonitor.device() }
                    Text(
                        watch?.let { "Подключены: ${it.name ?: "часы без имени"}. Пульс пишется сам." }
                            ?: "Пульс с часов по Bluetooth записывается сам. Без часов — вносишь руками, как раньше.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    GhostButton(if (watch == null) "Подключить часы" else "Часы и пульс", onClick = onHeartRate, modifier = Modifier.testTag(SETUP_HR_TAG))
                }
            }

            SoundSettingsRoute()

            com.olesya.intervalrun.ui.ScreenSettingsRoute()

            SoftBox(title = "Данные") {
                Text("Все тренировки хранятся только на телефоне. Сохрани копию в файл.", style = MaterialTheme.typography.bodyMedium)
                GhostButton("Экспорт данных", onClick = { exportLauncher.launch("interval-export.json") })
                exportMessage?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                Text(
                    "Импорт истории зала — из JSON-файла с прошлыми тренировками. Повторный импорт того же файла ничего не дублирует.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppColors.Muted,
                )
                GhostButton(
                    if (importing) "Импортирую…" else "Импорт истории зала",
                    onClick = { importLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    enabled = !importing,
                    modifier = Modifier.testTag(SETUP_GYM_IMPORT_TAG),
                )
                importMessage?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            }

            if (BuildConfig.DEBUG) {
                SoftBox(title = "Отладка") {
                    GhostButton("Тест 2 × 200/200", onClick = {
                        when (RunController.startWithPlan(context, FieldTestPlan.plan)) {
                            RunController.StartResult.STARTED -> onDebugRunStarted()
                            RunController.StartResult.LOCATION_OFF -> {
                                debugMessage = "Включи геолокацию"
                                enableLocation()
                            }
                            RunController.StartResult.FAILED -> {
                                debugMessage = RunController.error.value ?: "Не удалось начать тренировку"
                                RunController.clearError()
                            }
                        }
                    })
                    debugMessage?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                }
            }

            Spacer(Modifier.height(4.dp))
            PrimaryButton("Готово", onClick = onDone, modifier = Modifier.fillMaxWidth())
            Text(
                AppVersion.text(),
                Modifier.fillMaxWidth().testTag(SETUP_VERSION_TAG),
                color = AppColors.Muted, fontSize = 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
      }
    }
}

@Composable
private fun SetupStep(n: Int, title: String, hint: String, done: Boolean?, action: String, onClick: () -> Unit) {
    SoftBox {
        StepHeader(n, title, done)
        Text(hint, style = MaterialTheme.typography.bodyMedium)
        GhostButton(action, onClick = onClick)
    }
}

/** Ручное подтверждение шага, состояние которого система не отдаёт. */
@Composable
private fun ConfirmRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun StepHeader(n: Int, title: String, done: Boolean?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("$n. $title", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
        if (done != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                if (done) "✓" else "—",
                style = MaterialTheme.typography.titleMedium,
                color = if (done) AppColors.Better else AppColors.Muted,
            )
        }
    }
}

private fun tryStart(context: Context, intent: Intent): Boolean = try {
    context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (e: ActivityNotFoundException) {
    false
} catch (e: SecurityException) {
    false
}

internal fun openAppDetails(context: Context) {
    tryStart(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
}

private fun openNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    if (!tryStart(context, intent)) openAppDetails(context)
}

@SuppressLint("BatteryLife") // приложение записи тренировок с погашенным экраном — ровно этот случай
internal fun requestIgnoreBatteryOptimizations(context: Context) {
    val request = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
    if (!tryStart(context, request) && !tryStart(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))) {
        openAppDetails(context)
    }
}

internal fun openAutostart(context: Context) {
    val miui = Intent().setComponent(
        ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
    )
    if (!tryStart(context, miui)) openAppDetails(context)
}

/**
 * HyperOS/MIUI «Контроль активности» приложения (нужно «Нет ограничений», иначе в фоне душится геолокация).
 * Экрана нет (не Xiaomi или другая версия) — настройки приложения: там «Экономия заряда / Контроль активности».
 */
internal fun openBackgroundLimits(context: Context) {
    val miui = Intent()
        .setComponent(ComponentName("com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity"))
        .putExtra("package_name", context.packageName)
        .putExtra("package_label", "Держи темп")
    if (!tryStart(context, miui)) openAppDetails(context)
}
