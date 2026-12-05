package com.olesya.intervalrun.ui.setup

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.olesya.intervalrun.domain.calories.Calories
import com.olesya.intervalrun.domain.calories.Profile
import com.olesya.intervalrun.domain.calories.Sex
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.SegmentedOption
import com.olesya.intervalrun.ui.theme.SoftBox
import java.time.LocalDate

const val PROFILE_WEIGHT_TAG = "profile_weight"
const val PROFILE_BIRTH_TAG = "profile_birth"
fun profileSexTag(s: Sex?) = "profile_sex_${s?.name ?: "NONE"}"

/** Профиль для калорий (вес, дата рождения, пол): хранится в настройках телефона, всё необязательное. */
object ProfilePrefs {
    private const val FILE = "profile"
    private const val KEY_WEIGHT = "weight"
    private const val KEY_BIRTH = "birth"
    private const val KEY_SEX = "sex"

    private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun load(context: Context): Profile {
        val p = prefs(context)
        return Profile(
            weightKg = p.getString(KEY_WEIGHT, null)?.toDoubleOrNull(),
            birthDate = p.getString(KEY_BIRTH, null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
            sex = Sex.entries.firstOrNull { it.name == p.getString(KEY_SEX, null) },
        )
    }

    fun setWeight(context: Context, kg: Double?) {
        prefs(context).edit().apply { if (kg == null) remove(KEY_WEIGHT) else putString(KEY_WEIGHT, kg.toString()) }.apply()
    }

    fun setBirth(context: Context, d: LocalDate?) {
        prefs(context).edit().apply { if (d == null) remove(KEY_BIRTH) else putString(KEY_BIRTH, d.toString()) }.apply()
        StepperPrefs.apply(context) // пороги пульса степпера считаются от возраста
    }

    fun setSex(context: Context, s: Sex?) {
        prefs(context).edit().apply { if (s == null) remove(KEY_SEX) else putString(KEY_SEX, s.name) }.apply()
    }
}

private fun weightText(kg: Double?): String =
    kg?.let { if (it % 1.0 == 0.0) it.toInt().toString() else it.toString().replace('.', ',') }.orEmpty()

/** «Профиль»: вес (кг), дата рождения, пол — для калорий на итогах. Сохраняется сразу, как только введено верно. */
@Composable
fun ProfileSettingsBox() {
    val context = LocalContext.current
    val start = remember { ProfilePrefs.load(context) }
    var weight by remember { mutableStateOf(weightText(start.weightKg)) }
    var birth by remember { mutableStateOf(start.birthDate?.let(Calories::formatBirth).orEmpty()) }
    var sex by remember { mutableStateOf(start.sex) }
    val weightOk = weight.isBlank() || Calories.parseWeight(weight) != null
    val birthOk = birth.isBlank() || Calories.parseBirth(birth) != null

    SoftBox(title = "Профиль") {
        Text(
            "Нужен только для калорий на итоге тренировки. Всё необязательное, без веса калории не считаются.",
            style = MaterialTheme.typography.bodyMedium,
        )
        ProfileField("Вес, кг", weight, weightOk, "30–250", PROFILE_WEIGHT_TAG, KeyboardType.Decimal) {
            weight = it.filter { c -> c in '0'..'9' || c == ',' || c == '.' }.take(5)
            if (weight.isBlank()) ProfilePrefs.setWeight(context, null)
            else Calories.parseWeight(weight)?.let { kg -> ProfilePrefs.setWeight(context, kg) }
        }
        ProfileField("Дата рождения (дд.мм.гггг)", birth, birthOk, "например, 15.03.2002", PROFILE_BIRTH_TAG, KeyboardType.Number) {
            birth = it.filter { c -> c in '0'..'9' || c == '.' }.take(10)
            if (birth.isBlank()) ProfilePrefs.setBirth(context, null)
            else Calories.parseBirth(birth)?.let { d -> ProfilePrefs.setBirth(context, d) }
        }
        Text("Пол", style = MaterialTheme.typography.bodyMedium, color = AppColors.Muted)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf<Pair<String, Sex?>>("Женский" to Sex.FEMALE, "Мужской" to Sex.MALE, "Не указан" to null).forEach { (label, value) ->
                SegmentedOption(
                    label, selected = sex == value,
                    onClick = { sex = value; ProfilePrefs.setSex(context, value) },
                    modifier = Modifier.weight(1f).testTag(profileSexTag(value)),
                )
            }
        }
    }
}

@Composable
internal fun ProfileField(
    label: String, value: String, valid: Boolean, hint: String, tag: String, keyboard: KeyboardType, onChange: (String) -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            label = { Text(label) },
            placeholder = { Text(hint) },
            singleLine = true,
            isError = !valid,
            supportingText = if (valid) null else ({ Text("Проверь значение: $hint") }),
            keyboardOptions = KeyboardOptions(keyboardType = keyboard),
            shape = RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = AppColors.Surface2,
                unfocusedContainerColor = AppColors.Surface2,
                errorContainerColor = AppColors.Surface2,
                focusedBorderColor = AppColors.Accent,
                unfocusedBorderColor = Color.Transparent,
                focusedLabelColor = AppColors.Accent,
                unfocusedLabelColor = AppColors.Muted,
                cursorColor = AppColors.Accent,
            ),
            modifier = Modifier.fillMaxWidth().testTag(tag),
        )
    }
}
