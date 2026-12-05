package com.olesya.intervalrun.ui.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.olesya.intervalrun.domain.gym.stepper.MAX_BASE_LEVEL
import com.olesya.intervalrun.domain.onboarding.OnboardingFlow
import com.olesya.intervalrun.domain.onboarding.Pursuit
import com.olesya.intervalrun.domain.start.GymPlace
import com.olesya.intervalrun.domain.start.Level
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.GhostButton
import com.olesya.intervalrun.ui.theme.PrimaryButton
import com.olesya.intervalrun.ui.theme.SegmentedOption
import com.olesya.intervalrun.ui.theme.SoftBox

fun levelCardTag(level: Level) = "onb_level_${level.name}"
fun daysTag(p: Pursuit, n: Int) = "onb_days_${p.name}_$n"
fun gymPlaceTag(place: GymPlace) = "onb_place_${place.name}"
const val STEPPER_BASE_TAG = "onb_stepper_base"
const val STEPPER_UNKNOWN_TAG = "onb_stepper_unknown"

/** Ответы по одной тренировке: общий вид для входа с нуля и для «Уровень и программа» в настройках. */
data class LevelAnswers(
    val level: Level? = null,
    val runDays: Int = 3,
    val gymPlace: GymPlace? = null,
    val gymDays: Int = 3,
    val stepperBase: String = "",
    val stepperUnknown: Boolean = false,
)

/**
 * Вопросы одной тренировки: три карточки уровня («для кого» и первая тренировка) и дополнительные вопросы
 * (бег — сколько раз в неделю для среднего и продвинутого; зал — место и дни; степпер — комфортный уровень числом
 * или «Не знаю»).
 */
@Composable
fun LevelQuestions(pursuit: Pursuit, a: LevelAnswers, onChange: (LevelAnswers) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OnboardingFlow.cards(pursuit).forEach { card ->
            val selected = a.level == card.level
            Column(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(AppColors.Surface)
                    .border(2.dp, if (selected) AppColors.Accent else Color.Transparent, RoundedCornerShape(18.dp))
                    .selectable(selected = selected, role = Role.RadioButton) { onChange(a.copy(level = card.level)) }
                    .padding(14.dp)
                    .testTag(levelCardTag(card.level)),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(card.title, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = AppColors.Text)
                Text(card.forWhom, fontSize = 14.sp, color = AppColors.Text)
                Text("Первая тренировка: " + card.first.replaceFirstChar { it.lowercase() }, fontSize = 13.sp, color = AppColors.Muted)
            }
        }
        when (pursuit) {
            Pursuit.RUN -> if (a.level != null && a.level != Level.BEGINNER) {
                Question(OnboardingFlow.RUN_DAYS_QUESTION)
                DaysRow(Pursuit.RUN, a.runDays) { onChange(a.copy(runDays = it)) }
            }
            Pursuit.GYM -> {
                Question(OnboardingFlow.GYM_PLACE_QUESTION)
                SoftBox {
                    listOf(GymPlace.GYM to OnboardingFlow.GYM_PLACE_MACHINES, GymPlace.NO_MACHINE to OnboardingFlow.GYM_PLACE_HOME).forEach { (place, label) ->
                        SegmentedOption(
                            label, selected = a.gymPlace == place, onClick = { onChange(a.copy(gymPlace = place)) },
                            modifier = Modifier.fillMaxWidth().testTag(gymPlaceTag(place)),
                        )
                    }
                }
                Question(OnboardingFlow.GYM_DAYS_QUESTION)
                DaysRow(Pursuit.GYM, a.gymDays) { onChange(a.copy(gymDays = it)) }
            }
            Pursuit.STEPPER -> {
                Question(OnboardingFlow.STEPPER_QUESTION)
                OutlinedTextField(
                    value = a.stepperBase,
                    onValueChange = { v -> onChange(a.copy(stepperBase = v.filter { it in '0'..'9' }.take(2), stepperUnknown = false)) },
                    label = { Text("Уровень, 1–$MAX_BASE_LEVEL") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = AppColors.Surface2, unfocusedContainerColor = AppColors.Surface2,
                        focusedBorderColor = AppColors.Accent, unfocusedBorderColor = Color.Transparent,
                        focusedLabelColor = AppColors.Accent, unfocusedLabelColor = AppColors.Muted, cursorColor = AppColors.Accent,
                    ),
                    modifier = Modifier.fillMaxWidth().testTag(STEPPER_BASE_TAG),
                )
                if (a.stepperUnknown) {
                    PrimaryButton(OnboardingFlow.STEPPER_UNKNOWN, onClick = {}, modifier = Modifier.fillMaxWidth().testTag(STEPPER_UNKNOWN_TAG))
                    Text(OnboardingFlow.STEPPER_UNKNOWN_HINT, fontSize = 13.sp, color = AppColors.Muted)
                } else {
                    GhostButton(
                        OnboardingFlow.STEPPER_UNKNOWN,
                        onClick = { onChange(a.copy(stepperUnknown = true, stepperBase = "")) },
                        modifier = Modifier.fillMaxWidth().testTag(STEPPER_UNKNOWN_TAG),
                    )
                }
            }
        }
    }
}

@Composable
private fun Question(text: String) {
    Text(text, Modifier.padding(top = 6.dp), fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = AppColors.Text)
}

@Composable
private fun DaysRow(p: Pursuit, selected: Int, onSelect: (Int) -> Unit) {
    SoftBox {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(2, 3, 4).forEach { n ->
                SegmentedOption("$n раза", selected = selected == n, onClick = { onSelect(n) }, modifier = Modifier.weight(1f).testTag(daysTag(p, n)))
            }
        }
    }
}
