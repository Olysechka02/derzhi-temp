package com.olesya.intervalrun.ui.summary

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.TabularText
import com.olesya.intervalrun.ui.theme.numbers

const val SUMMARY_HEAD_TAG = "summary_head"
const val SUMMARY_NEXT_TAG = "summary_next"
const val SUMMARY_INFO_TAG = "summary_info"
const val SUMMARY_MORE_TAG = "summary_more"
const val SUMMARY_MORE_BODY_TAG = "summary_more_body"
const val SUMMARY_KCAL_TAG = "summary_kcal"
const val SUMMARY_PULSE_LINE_TAG = "summary_pulse_line"
const val SUMMARY_ACHIEVEMENT_TAG = "summary_achievement"
fun summaryNumberTag(i: Int) = "summary_number_$i"

/** Одно из трёх главных чисел: значение, единица («км», «мин», «%») и подпись. */
data class HeadNumber(val value: String, val unit: String, val label: String)

/** Шапка итога: плашка-чип + дата и три главных числа; [below] — под числами (полоска блока степпера). */
@Composable
fun SummaryHead(
    chip: String,
    chipColor: Color,
    chipTextColor: Color,
    date: String,
    numbers: List<HeadNumber>,
    modifier: Modifier = Modifier,
    below: @Composable () -> Unit = {},
) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(AppColors.Surface).padding(16.dp).testTag(SUMMARY_HEAD_TAG),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(
                chip,
                Modifier.clip(RoundedCornerShape(999.dp)).background(chipColor).padding(horizontal = 10.dp, vertical = 3.dp),
                color = chipTextColor, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            )
            Text(date, color = AppColors.Muted, fontSize = 13.sp)
        }
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            numbers.forEachIndexed { i, n ->
                Column(Modifier.weight(1f).testTag(summaryNumberTag(i)), horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        TabularText(
                            n.value, style = numbers(27, FontWeight.ExtraBold), color = AppColors.Text, minFontSize = 16.sp,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (n.unit.isNotEmpty()) Text(n.unit, color = AppColors.Muted, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 2.dp, bottom = 3.dp))
                    }
                    Text(n.label, color = AppColors.Muted, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 5.dp))
                }
            }
        }
        below()
    }
}

/** Карточка со строками «название — значение». */
@Composable
fun SummaryCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(AppColors.Surface).padding(horizontal = 16.dp, vertical = 8.dp),
    ) { content() }
}

/** Строка карточки: подпись слева (приглушённая), значение справа; [onClick] — строка нажимается (ведёт в настройки). */
@Composable
fun InfoLine(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = AppColors.Text,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = AppColors.Muted, fontSize = 15.sp)
        Text(value, color = valueColor, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, modifier = Modifier.padding(start = 12.dp))
    }
}

/** Одна строка «что дальше» со стрелкой в зелёном кружке. */
@Composable
fun NextLine(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(AppColors.Surface).padding(16.dp).testTag(SUMMARY_NEXT_TAG),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(AppColors.Better.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
            Text("↑", color = AppColors.Better, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
        }
        Text(text, fontSize = 15.sp, lineHeight = 20.sp, modifier = Modifier.weight(1f))
    }
}

/** Новая ачивка с этой тренировки: тап ведёт на экран достижений к ней. */
@Composable
fun AchievementLine(title: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(AppColors.Surface)
            .clickable(role = Role.Button, onClickLabel = "Открыть достижения", onClick = onClick)
            .padding(16.dp).testTag(SUMMARY_ACHIEVEMENT_TAG),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("🏆", fontSize = 20.sp)
        Text("Новая ачивка: $title", fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        Text("›", color = AppColors.Muted, fontSize = 20.sp)
    }
}

/** «Подробнее»: свёрнутая карточка (подсказка справа — что внутри); раскрывается по тапу. */
@Composable
fun MoreCard(
    hint: String,
    modifier: Modifier = Modifier,
    /** Раскрытость снаружи (экран знает её для «Поделиться»: в картинку «Подробнее» попадает, только если раскрыто); null — своё состояние. */
    expanded: Boolean? = null,
    onToggle: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    var own by rememberSaveable { mutableStateOf(false) }
    val open = expanded ?: own
    val toggle = onToggle ?: { own = !own }
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(AppColors.Surface),
    ) {
        Row(
            Modifier.fillMaxWidth()
                .clickable(role = Role.Button, onClickLabel = if (open) "Свернуть" else "Раскрыть") { toggle() }
                .padding(16.dp).testTag(SUMMARY_MORE_TAG),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Подробнее", fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(if (open) "▴" else "$hint ▾", color = AppColors.Muted, fontSize = 13.sp, textAlign = TextAlign.End, modifier = Modifier.padding(start = 12.dp))
        }
        if (open) {
            Column(
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp).testTag(SUMMARY_MORE_BODY_TAG),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) { content() }
        }
    }
}
