package com.olesya.intervalrun.ui.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.olesya.intervalrun.domain.address.Address
import com.olesya.intervalrun.domain.onboarding.OnboardingFlow
import com.olesya.intervalrun.ui.theme.SegmentedOption
import com.olesya.intervalrun.ui.theme.SoftBox

fun addressSettingTag(a: Address) = "address_setting_${a.name}"

/** «Обращение»: в каком роде приложение пишет и говорит о человеке. Голос выбирается отдельно, в «Звук». */
@Composable
fun AddressSettingsBox() {
    val context = LocalContext.current
    var current by remember { mutableStateOf(AddressPrefs.effective(context)) }
    SoftBox(title = "Обращение") {
        Text(
            "Как приложение пишет и говорит о тебе: «пробежала» или «пробежал». Голос выбирается отдельно, в «Звук»: любое сочетание подойдёт.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(Address.FEMININE to OnboardingFlow.ADDRESS_FEMININE, Address.MASCULINE to OnboardingFlow.ADDRESS_MASCULINE).forEach { (a, label) ->
                SegmentedOption(
                    label, selected = current == a,
                    onClick = { current = a; AddressPrefs.set(context, a) },
                    modifier = Modifier.weight(1f).testTag(addressSettingTag(a)),
                )
            }
        }
    }
}