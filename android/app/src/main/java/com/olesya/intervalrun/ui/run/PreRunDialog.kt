package com.olesya.intervalrun.ui.run

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.olesya.intervalrun.domain.gps.PreRun
import com.olesya.intervalrun.ui.setup.openAppDetails
import com.olesya.intervalrun.ui.setup.openAutostart
import com.olesya.intervalrun.ui.setup.openBackgroundLimits
import com.olesya.intervalrun.ui.setup.requestIgnoreBatteryOptimizations
import com.olesya.intervalrun.ui.theme.GhostButton

const val PRE_RUN_COARSE_TAG = "pre_run_coarse"
const val PRE_RUN_BATTERY_TAG = "pre_run_battery"
const val PRE_RUN_START_TAG = "pre_run_start"
const val PRE_RUN_LATER_TAG = "pre_run_later"

/**
 * Проверка перед стартом пробежки (правки 6, пункты 8–9).
 * [PreRun.COARSE_ONLY] — старт заблокирован: с «примерным местоположением» точки приходят с точностью ~80 м и хуже,
 * дистанция не считается; кнопка ведёт в настройки приложения.
 * [PreRun.BATTERY_HINT] — один раз: HyperOS душит GPS у приложения не на экране; кнопки ведут на системные экраны,
 * «Начать тренировку», «Позже» и тап мимо окна — все стартуют: подсказка старт не отменяет. Те же шаги всегда
 * есть в «Настройках».
 */
@Composable
fun PreRunDialog(kind: PreRun?, onClose: () -> Unit, onStart: () -> Unit) {
    val context = LocalContext.current
    when (kind) {
        PreRun.COARSE_ONLY -> AlertDialog(
            modifier = Modifier.testTag(PRE_RUN_COARSE_TAG),
            onDismissRequest = onClose,
            title = { Text("Геолокация только примерная") },
            text = {
                Text(
                    "Сейчас телефон отдаёт «Держи темп» только примерное место — с точностью около 80 метров и хуже. " +
                        "Километры по таким точкам не посчитать.\n\n" +
                        "Открой настройки → Разрешения → Местоположение и включи «Точное местоположение».",
                )
            },
            confirmButton = {
                TextButton(onClick = { openAppDetails(context); onClose() }) { Text("Открыть настройки") }
            },
            dismissButton = { TextButton(onClick = onClose) { Text("Отмена") } },
        )
        PreRun.BATTERY_HINT -> AlertDialog(
            modifier = Modifier.testTag(PRE_RUN_BATTERY_TAG),
            // Подсказка старт не отменяет (ревью правок 6, пункт 4): «Позже» и тап мимо окна тоже начинают тренировку.
            onDismissRequest = onStart,
            title = { Text("Чтобы GPS не терялся") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Телефон может придушить геолокацию, когда «Держи темп» не на экране: открыта Mi Fitness или экран погас. " +
                            "Настрой один раз — потом это есть в «Настройках».",
                    )
                    GhostButton("Снять ограничение батареи", onClick = { requestIgnoreBatteryOptimizations(context) }, modifier = Modifier.fillMaxWidth())
                    GhostButton("Контроль активности: «Нет ограничений»", onClick = { openBackgroundLimits(context) }, modifier = Modifier.fillMaxWidth())
                    GhostButton("Автозапуск", onClick = { openAutostart(context) }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(onClick = onStart, modifier = Modifier.testTag(PRE_RUN_START_TAG)) { Text("Начать тренировку") }
            },
            dismissButton = { TextButton(onClick = onStart, modifier = Modifier.testTag(PRE_RUN_LATER_TAG)) { Text("Позже") } },
        )
        else -> Unit
    }
}
