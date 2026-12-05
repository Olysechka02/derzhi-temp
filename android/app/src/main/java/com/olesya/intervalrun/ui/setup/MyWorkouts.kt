package com.olesya.intervalrun.ui.setup

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.olesya.intervalrun.ui.home.HomePrefs
import com.olesya.intervalrun.ui.home.HomeTab
import com.olesya.intervalrun.ui.home.HomeTabs
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.SoftBox

fun myWorkoutsTag(t: HomeTab) = "my_workouts_${t.name}"

/** «Мои тренировки»: какие вкладки показывать на главной. Последнюю включённую выключить нельзя. */
@Composable
fun MyWorkoutsBox() {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(HomePrefs.enabledTabs(context)) }
    SoftBox(title = "Мои тренировки") {
        Text("Какие вкладки показывать на главной. Данные выключенной вкладки остаются, она просто скрыта.", style = MaterialTheme.typography.bodyMedium)
        HomeTab.entries.forEach { t ->
            val on = t in enabled
            val canChange = HomeTabs.canSwitchOff(enabled, t)
            Row(
                Modifier.fillMaxWidth().padding(vertical = 2.dp).testTag(myWorkoutsTag(t))
                    .toggleable(value = on, enabled = canChange, role = Role.Checkbox) {
                        HomeTabs.toggle(enabled, t)?.let { next ->
                            enabled = next
                            HomePrefs.setEnabledTabs(context, next)
                        }
                    },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = on, onCheckedChange = null, enabled = canChange)
                Spacer(Modifier.width(8.dp))
                Text(t.label, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (enabled.size == 1) {
            Text("Одна вкладка должна остаться включённой.", style = MaterialTheme.typography.bodyMedium, color = AppColors.Muted)
        }
    }
}
