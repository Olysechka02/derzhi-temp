package com.olesya.intervalrun.ui.gym

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.olesya.intervalrun.domain.gym.stepper.StepperText
import com.olesya.intervalrun.ui.theme.GymColors

const val PULSE_CHIP_TAG = "pulse_chip"
const val PULSE_AVG_TAG = "pulse_avg"
const val PULSE_MAX_TAG = "pulse_max"
const val PULSE_SAVE_TAG = "pulse_save"
const val PULSE_NONE_TAG = "pulse_none"

/** Что введено в окне пульса: средний обязателен (60–220), максимальный — пусто или не меньше среднего. */
internal data class PulseInput(val avg: Int, val max: Int?)

internal fun parsePulseInput(avgText: String, maxText: String): PulseInput? {
    val avg = StepperText.parsePulse(avgText) ?: return null
    if (maxText.isBlank()) return PulseInput(avg, null)
    val max = StepperText.parsePulse(maxText) ?: return null
    return if (max >= avg) PulseInput(avg, max) else null
}

/** «пульс 148», «пульс 148 · макс 171»; null — пульса нет. */
internal fun pulseLine(avg: Int?, max: Int?): String? =
    avg?.let { a -> "пульс $a" + (max?.let { " · макс $it" } ?: "") }

/** Чип «Внести пульс» (или «Изменить пульс»): виден там, где у тренировки или блока степпера пульса нет. */
@Composable
fun PulseChip(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Text(
        text,
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(GymColors.Indigo.copy(alpha = 0.16f))
            .clickable(role = Role.Button, onClick = onClick)
            .testTag(PULSE_CHIP_TAG)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        color = GymColors.Indigo, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold,
    )
}

/**
 * Панель пульса прошедшей тренировки или блока степпера: средний и (по желанию) максимальный. Занимает весь
 * экран ([GymSheet]) — вызывающий кладёт её поверх своего содержимого (оно остаётся под ней).
 */
@Composable
fun PulseDialog(
    title: String,
    avg: Int?,
    max: Int?,
    /** Что изменится после сохранения (для степпера — «план пересчитаю»); null — без строки. */
    note: String? = null,
    onDismiss: () -> Unit,
    /** «Без пульса»: запись закрывается без пульса и больше его не просит; null — кнопки нет. */
    onNoPulse: (() -> Unit)? = null,
    onSave: (Int, Int?) -> Unit,
) {
    var avgText by rememberSaveable { mutableStateOf(avg?.toString().orEmpty()) }
    var maxText by rememberSaveable { mutableStateOf(max?.toString().orEmpty()) }
    val input = parsePulseInput(avgText, maxText)
    GymSheet(
        onDismissRequest = onDismiss,
        title = title,
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = avgText,
                    onValueChange = { v -> avgText = v.filter(Char::isDigit).take(3) },
                    label = { Text("Средний пульс") },
                    singleLine = true,
                    isError = avgText.isNotEmpty() && StepperText.parsePulse(avgText) == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().testTag(PULSE_AVG_TAG),
                )
                OutlinedTextField(
                    value = maxText,
                    onValueChange = { v -> maxText = v.filter(Char::isDigit).take(3) },
                    label = { Text("Максимальный") },
                    singleLine = true,
                    isError = maxText.isNotEmpty() && input == null && StepperText.parsePulse(avgText) != null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().testTag(PULSE_MAX_TAG),
                )
                Text(
                    listOfNotNull("Пульс — от ${StepperText.PULSE_MIN} до ${StepperText.PULSE_MAX}. Максимальный — если знаешь, не меньше среднего.", note)
                        .joinToString(" "),
                    fontSize = 13.sp,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { input?.let { onSave(it.avg, it.max) } },
                enabled = input != null,
                modifier = Modifier.testTag(PULSE_SAVE_TAG),
            ) { Text("Сохранить") }
        },
        dismissButton = {
            if (onNoPulse != null) {
                TextButton(onClick = onNoPulse, modifier = Modifier.testTag(PULSE_NONE_TAG)) { Text("Без пульса") }
            }
            TextButton(onClick = onDismiss) { Text("Отмена") }
        },
    )
}
