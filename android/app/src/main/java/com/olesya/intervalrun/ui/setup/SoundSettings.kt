package com.olesya.intervalrun.ui.setup

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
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
import com.olesya.intervalrun.domain.voice.VoicePack
import com.olesya.intervalrun.domain.voice.VoicePacks
import com.olesya.intervalrun.domain.voice.VoiceQueue
import com.olesya.intervalrun.run.AndroidAudioOut
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.AppIcons
import com.olesya.intervalrun.ui.theme.SoftBox
import com.olesya.intervalrun.voice.SoundPrefs
import com.olesya.intervalrun.voice.VoicePackStore

const val SOUND_BEEPS_TAG = "sound_beeps"
private const val STANDARD = "standard"
fun voiceOptionTag(packId: String?) = "sound_voice_${packId ?: STANDARD}"
fun voicePreviewTag(packId: String?) = "sound_preview_${packId ?: STANDARD}"

/** Блок «Звук» в настройках: файлы настроек + ▶ (фраза выбранным голосом, музыка приглушается, как на тренировке). */
@Composable
fun SoundSettingsRoute() {
    val context = LocalContext.current
    val packs = remember { VoicePackStore.packs(context) }
    var beeps by remember { mutableStateOf(SoundPrefs.beeps(context)) }
    var selected by remember { mutableStateOf(VoicePackStore.current(context)?.id) }
    // Для ▶ — своя очередь: голос, который сейчас пробуют, а не сохранённый.
    var previewPack by remember { mutableStateOf<VoicePack?>(null) }
    val queue = remember {
        val out = AndroidAudioOut(context) { previewPack }
        VoiceQueue(out).also { out.onFocusLost = it::onFocusLost }
    }
    DisposableEffect(Unit) { onDispose { queue.shutdown() } }
    SoundSettingsBox(
        beeps = beeps,
        onBeeps = { beeps = it; SoundPrefs.setBeeps(context, it) },
        packs = packs,
        selected = selected,
        onSelect = { selected = it; SoundPrefs.setVoicePack(context, it) },
        onPreview = { id ->
            queue.onFocusLost() // прошлая проба обрывается
            previewPack = packs.firstOrNull { it.id == id }
            queue.say(VoicePacks.preview(previewPack))
        },
    )
}

@Composable
fun SoundSettingsBox(
    beeps: Boolean,
    onBeeps: (Boolean) -> Unit,
    packs: List<VoicePack>,
    selected: String?,
    onSelect: (String?) -> Unit,
    onPreview: (String?) -> Unit,
) {
    SoftBox(title = "Звук") {
        Row(
            Modifier.fillMaxWidth().toggleable(beeps, role = Role.Switch) { onBeeps(it) }.testTag(SOUND_BEEPS_TAG),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Звуковые сигналы", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    "Бег и степпер: один высокий сигнал, когда начинается новый отрезок, два коротких — в конце.",
                    fontSize = 13.sp, color = AppColors.Muted,
                )
            }
            Switch(
                checked = beeps, onCheckedChange = null,
                modifier = Modifier.padding(start = 10.dp),
                colors = SwitchDefaults.colors(checkedTrackColor = AppColors.Accent),
            )
        }
        Text("Голос", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 4.dp))
        Text(
            "Бег, степпер, отдых и упражнения на время. Чего нет в твоей записи — скажет стандартный голос.",
            fontSize = 13.sp, color = AppColors.Muted,
        )
        VoiceRow(null, VoicePacks.STANDARD_NAME, selected == null, onSelect, onPreview)
        packs.forEach { VoiceRow(it.id, it.name, selected == it.id, onSelect, onPreview) }
    }
}

@Composable
private fun VoiceRow(id: String?, name: String, on: Boolean, onSelect: (String?) -> Unit, onPreview: (String?) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (on) AppColors.Surface2 else AppColors.Surface)
            .selectable(on, role = Role.RadioButton) { onSelect(id) }
            .testTag(voiceOptionTag(id))
            .padding(start = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = on, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = AppColors.Accent))
        Text(
            name, Modifier.weight(1f).padding(start = 8.dp), fontSize = 15.sp,
            fontWeight = if (on) FontWeight.ExtraBold else FontWeight.SemiBold,
        )
        IconButton(onClick = { onPreview(id) }, modifier = Modifier.testTag(voicePreviewTag(id))) {
            Box(Modifier.size(34.dp).clip(CircleShape).background(AppColors.Accent.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                Icon(AppIcons.Play, contentDescription = "Послушать: $name", tint = AppColors.Accent, modifier = Modifier.size(18.dp))
            }
        }
    }
}
