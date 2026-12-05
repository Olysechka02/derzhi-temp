package com.olesya.intervalrun.ui.setup

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.olesya.intervalrun.domain.hr.HrChip
import com.olesya.intervalrun.domain.hr.HrSetupText
import com.olesya.intervalrun.domain.hr.ScanList
import com.olesya.intervalrun.domain.hr.SeenDevice
import com.olesya.intervalrun.hr.BleScanner
import com.olesya.intervalrun.hr.HrMonitor
import com.olesya.intervalrun.hr.HrPermissions
import com.olesya.intervalrun.hr.HrPrefs
import com.olesya.intervalrun.hr.HrProbe
import com.olesya.intervalrun.ui.hr.HrLiveChip
import com.olesya.intervalrun.ui.hr.rememberHrChip
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.GhostButton
import com.olesya.intervalrun.ui.theme.PrimaryButton
import com.olesya.intervalrun.ui.theme.SoftBox
import com.olesya.intervalrun.ui.theme.TopBar
import kotlinx.coroutines.delay

const val HR_CONNECT_TAG = "hr_connect"
const val HR_FORGET_TAG = "hr_forget"
const val HR_STATUS_TAG = "hr_status"
const val HR_DEVICE_TAG = "hr_device"
const val HR_LIVE_TAG = "hr_live"
const val HR_SHOW_ALL_TAG = "hr_show_all"
const val HR_EMPTY_TAG = "hr_empty"
fun hrFoundTag(address: String) = "hr_found_$address"

private const val SCAN_MS = 20_000L

/**
 * «Часы и пульс»: поиск (только здесь; сначала по сервису пульса, ничего за 8 с — все устройства рядом с именем),
 * выбор с проверкой сервиса пульса, живой пульс как проверка, «Забыть часы».
 */
@Composable
fun HrSettingsRoute(onBack: () -> Unit) {
    val context = LocalContext.current
    var device by remember { mutableStateOf(HrMonitor.device()) }
    var status by remember { mutableStateOf(HrSetupText.status(HrPermissions.env(context))) }
    val scanner = remember { BleScanner(context) }
    var scanning by remember { mutableStateOf(false) }
    var wide by remember { mutableStateOf(false) }
    var showAll by remember { mutableStateOf(false) }
    var scanned by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var probing by remember { mutableStateOf<String?>(null) }
    var probe by remember { mutableStateOf<HrProbe?>(null) }
    val seen = remember { mutableStateListOf<SeenDevice>() }

    fun runScan(filtered: Boolean) {
        scanner.stop()
        wide = !filtered
        message = null
        scanning = scanner.start(
            onFound = { f ->
                val d = SeenDevice(f.address, f.name, f.rssi, f.advertisesHr)
                val i = seen.indexOfFirst { it.address == d.address }
                if (i >= 0) seen[i] = ScanList.merge(seen[i], d) else seen += d
            },
            onFailed = {
                scanning = false
                message = "Поиск не запустился — выключи и включи Bluetooth и попробуй снова"
            },
            filtered = filtered,
        )
        if (!scanning && message == null) message = "Поиск не запустился — проверь Bluetooth"
    }

    fun startScan() {
        status = HrSetupText.status(HrPermissions.env(context))
        if (status != null) return
        seen.clear()
        scanned = true
        runScan(filtered = !showAll)
    }

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        status = HrSetupText.status(HrPermissions.env(context))
        if (HrPermissions.canScan(context)) startScan()
    }

    // Состояние Bluetooth / разрешений могли поменять в шторке — перепроверяем, пока экран открыт.
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_500)
            status = HrSetupText.status(HrPermissions.env(context))
        }
    }
    // Фильтр по сервису пульса ничего не дал за 8 с — многие часы не кладут его в рекламу: ищем всех рядом.
    LaunchedEffect(scanning, wide) {
        if (scanning && !wide) {
            delay(ScanList.WIDEN_AFTER_MS)
            if (ScanList.shouldWiden(ScanList.WIDEN_AFTER_MS, seen.any { it.advertisesHr })) {
                showAll = true
                runScan(filtered = false)
            }
        }
    }
    LaunchedEffect(scanning) {
        if (scanning) {
            delay(SCAN_MS)
            scanner.stop()
            scanning = false
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            scanner.stop()
            probe?.cancel()
        }
    }
    // Живой пульс как проверка: пока экран открыт и часы запомнены, держим соединение. На время проверки другого
    // устройства — отпускаем (часы держат одно подключение).
    DisposableEffect(device, probing) {
        if (device != null && probing == null) HrMonitor.acquire(OWNER)
        onDispose { HrMonitor.release(OWNER) }
    }

    HrSettingsScreen(
        device = device,
        status = status,
        chip = rememberHrChip(),
        scanning = scanning,
        found = ScanList.visible(seen, showAll),
        showAll = showAll,
        scanned = scanned,
        probing = probing,
        message = message,
        onBack = onBack,
        onConnect = {
            val env = HrPermissions.env(context)
            if (env.hasBle && !env.permitted) permissions.launch(HrPermissions.required()) else startScan()
        },
        onShowAll = { on ->
            showAll = on
            if (on && scanning && !wide) runScan(filtered = false)
        },
        onPick = { f ->
            if (probing == null) {
                scanner.stop()
                scanning = false
                message = null
                probing = f.address
                probe = HrProbe(context, f.address) { r ->
                    probing = null
                    probe = null
                    val problem = HrSetupText.verify(r)
                    if (problem != null) {
                        message = problem
                    } else {
                        val d = HrPrefs.Device(f.address, f.name)
                        HrMonitor.remember(context, d)
                        device = d
                        seen.clear()
                        scanned = false
                    }
                }.also { it.start() }
            }
        },
        onForget = {
            HrMonitor.forget(context)
            device = null
        },
    )
}

private const val OWNER = "settings"

@Composable
fun HrSettingsScreen(
    device: HrPrefs.Device?,
    status: String?,
    chip: HrChip,
    scanning: Boolean,
    found: List<SeenDevice>,
    message: String?,
    onBack: () -> Unit,
    onConnect: () -> Unit,
    onPick: (SeenDevice) -> Unit,
    onForget: () -> Unit,
    showAll: Boolean = false,
    onShowAll: (Boolean) -> Unit = {},
    /** Был поиск (для подсказки при пустом списке). */
    scanned: Boolean = false,
    /** Адрес устройства, которое сейчас проверяется. */
    probing: String? = null,
) {
    Surface(Modifier.fillMaxSize(), color = AppColors.Bg) {
        Column(Modifier.fillMaxSize()) {
            TopBar("Часы и пульс", onBack = onBack)
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SoftBox(title = "Часы") {
                    if (device == null) {
                        Text("Часы не подключены. Без них пульс вносишь руками, как раньше.", style = MaterialTheme.typography.bodyMedium)
                    } else {
                        Text(
                            device.name ?: "Часы без имени",
                            fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.testTag(HR_DEVICE_TAG),
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            HrLiveChip(chip = chip)
                            Text(
                                if (chip is HrChip.Bpm) "Пульс идёт — всё работает" else "Жду пульс: включи на часах трансляцию пульса",
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (chip is HrChip.Bpm) AppColors.Better else AppColors.Muted,
                                modifier = Modifier.weight(1f).testTag(HR_LIVE_TAG),
                            )
                        }
                        GhostButton("Забыть часы", onClick = onForget, modifier = Modifier.testTag(HR_FORGET_TAG))
                    }
                }

                if (status != null) {
                    Text(status, color = AppColors.Worse, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag(HR_STATUS_TAG))
                }
                message?.let { Text(it, color = AppColors.Worse, style = MaterialTheme.typography.bodyMedium) }

                PrimaryButton(
                    when {
                        scanning -> "Ищу часы…"
                        device != null -> "Подключить другие часы"
                        else -> "Подключить часы"
                    },
                    onClick = onConnect,
                    enabled = !scanning,
                    modifier = Modifier.fillMaxWidth().testTag(HR_CONNECT_TAG),
                )

                Row(
                    Modifier.fillMaxWidth().testTag(HR_SHOW_ALL_TAG),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Показать все устройства рядом", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = showAll, onCheckedChange = onShowAll)
                }
                if (scanning && found.isEmpty()) {
                    Text("Ищу рядом устройства с пульсом…", color = AppColors.Muted, style = MaterialTheme.typography.bodyMedium)
                }
                if (scanned && found.isEmpty()) {
                    Text(HrSetupText.EMPTY_HINT, color = AppColors.Muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag(HR_EMPTY_TAG))
                }
                if (!scanned && !scanning && found.isEmpty() && message == null && status == null && device == null) {
                    Text("Нажми «Подключить часы» — найду часы рядом и покажу списком.", color = AppColors.Muted, style = MaterialTheme.typography.bodyMedium)
                }
                found.forEach { f ->
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(AppColors.Surface)
                            .clickable(role = Role.Button, onClick = { onPick(f) })
                            .padding(14.dp)
                            .testTag(hrFoundTag(f.address)),
                    ) {
                        Text(
                            (f.name ?: "Без имени") + if (f.advertisesHr) "  ♥ пульс" else "",
                            fontSize = 16.sp, fontWeight = FontWeight.Bold,
                        )
                        Text(
                            HrSetupText.signal(f.rssi) + if (probing == f.address) " · проверяю, есть ли пульс…" else " · нажми, чтобы запомнить",
                            color = AppColors.Muted, fontSize = 13.sp,
                        )
                    }
                }

                SoftBox(title = "Как включить на COROS") {
                    Text("1. Зажми кнопку BACK.", style = MaterialTheme.typography.bodyMedium)
                    Text("2. Открой Toolbox.", style = MaterialTheme.typography.bodyMedium)
                    Text("3. Выбери Broadcast HR — часы начнут транслировать пульс.", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Пока идёт трансляция, часы отключаются от приложения COROS на телефоне. После тренировки выключи трансляцию — и они снова синхронизируются.",
                        style = MaterialTheme.typography.bodyMedium, color = AppColors.Muted,
                    )
                }
                SoftBox(title = "Другие часы и пояса") {
                    Text(
                        "Подойдёт любое устройство со стандартным Bluetooth-пульсом: включи на нём трансляцию пульса и нажми «Подключить часы».",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                SoftBox(title = "Во время тренировки") {
                    Text(
                        "На беге, в зале и на степпере приложение само подключится к запомненным часам и запишет средний и максимальный пульс. " +
                            "Если пульс был меньше половины тренировки — внесёшь руками, как раньше.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}
