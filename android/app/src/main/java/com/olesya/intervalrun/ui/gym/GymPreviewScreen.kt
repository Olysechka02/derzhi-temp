package com.olesya.intervalrun.ui.gym

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.olesya.intervalrun.domain.gym.CatalogExercise
import com.olesya.intervalrun.domain.gym.GymRules
import com.olesya.intervalrun.domain.gym.MuscleGroup
import com.olesya.intervalrun.domain.gym.PlanItem
import com.olesya.intervalrun.domain.gym.SessionPlan
import com.olesya.intervalrun.domain.gym.Warmup
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.GymColors
import com.olesya.intervalrun.ui.theme.PrimaryButton
import com.olesya.intervalrun.ui.theme.TopBar

const val GYM_PREVIEW_START_TAG = "gym_preview_start"
const val GYM_PREVIEW_LIST_TAG = "gym_preview_list"
const val GYM_PREVIEW_MISSING_TAG = "gym_preview_missing"
fun gymPreviewItemTag(i: Int) = "gym_preview_item_$i"

/** Оценка длительности тренировки с разминкой и заминкой (растяжка программы — в ней), минут. */
internal fun previewMinutes(plan: SessionPlan, catalog: Map<String, CatalogExercise>): Int =
    GymRules.estimateMinutes(plan.items, plan.abs, emptyList()) { catalog[it] } + Warmup.TOTAL_SEC / 60 +
        com.olesya.intervalrun.domain.gym.Cooldown.TOTAL_SEC / 60

/**
 * Перед стартом: что будет в тренировке — разминка, упражнения с планом (рекомендации на сегодня),
 * растяжка и ~время. Тренировку начинает только «Начать тренировку».
 */
@Composable
fun GymPreviewScreen(
    plan: SessionPlan,
    catalog: Map<String, CatalogExercise>,
    onBack: () -> Unit,
    onStart: () -> Unit,
    /** Старт уже нажат — кнопка неактивна (вторая тренировка не начнётся). */
    starting: Boolean = false,
) {
    Surface(Modifier.fillMaxSize(), color = AppColors.Bg) {
        Column(Modifier.fillMaxSize()) {
            TopBar(plan.programName, onBack = onBack)
            Text(
                "${plan.items.size} ${GymRules.exercisesWord(plan.items.size)} · ${GymRules.estimateText(previewMinutes(plan, catalog))}",
                Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                color = AppColors.Muted, fontSize = 13.sp,
            )
            LazyColumn(
                Modifier.fillMaxWidth().weight(1f).testTag(GYM_PREVIEW_LIST_TAG),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "warmup") { PreviewLine("Разминка", "5 мин · суставы + лёгкое кардио", null, MuscleGroup.CORE) }
                items(plan.items.size, key = { "main_$it" }) { i -> PreviewItem(i, plan.items[i], catalog) }
                item(key = "cooldown") {
                    val areas = com.olesya.intervalrun.domain.gym.StretchAreas.of(plan) { catalog[it] }
                    PreviewLine(
                        "Заминка", "5 мин · потянуть: " + areas.joinToString(", ") { it.title.replaceFirstChar(Char::lowercase) },
                        null, MuscleGroup.CORE, Modifier.testTag(GYM_PREVIEW_COOLDOWN_TAG),
                    )
                }
            }
            PrimaryButton(
                "Начать тренировку", onClick = onStart, enabled = !starting,
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp, top = 4.dp).testTag(GYM_PREVIEW_START_TAG),
                color = GymColors.IndigoDark,
            )
        }
    }
}

const val GYM_PREVIEW_COOLDOWN_TAG = "gym_preview_cooldown"

/** Программы нет (удалена, пока открывался экран): заголовок с «Назад» и пояснение. */
@Composable
fun GymPreviewMissing(onBack: () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = AppColors.Bg) {
        Column(Modifier.fillMaxSize()) {
            TopBar("Программа не найдена", onBack = onBack)
            Text(
                "Её больше нет — вернись и выбери другую.",
                Modifier.fillMaxWidth().padding(horizontal = 20.dp).testTag(GYM_PREVIEW_MISSING_TAG),
                color = AppColors.Muted, fontSize = 14.sp,
            )
        }
    }
}

@Composable
private fun PreviewItem(i: Int, item: PlanItem, catalog: Map<String, CatalogExercise>) {
    val ex = catalog[item.exerciseId]
    PreviewLine(ex?.name ?: item.exerciseId, GymRules.planText(item), ex?.imageId, ex?.muscle ?: MuscleGroup.CORE, Modifier.testTag(gymPreviewItemTag(i)))
}

@Composable
private fun PreviewLine(title: String, subtitle: String, imageId: String?, group: MuscleGroup, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(AppColors.Surface)
            .padding(start = 8.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ExerciseThumb(imageId, group, Modifier.size(44.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 17.sp)
            Text(subtitle, fontSize = 12.sp, color = AppColors.Muted)
        }
    }
}
