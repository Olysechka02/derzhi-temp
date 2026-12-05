package com.olesya.intervalrun.ui.run

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.olesya.intervalrun.domain.exercise.ExerciseSession
import com.olesya.intervalrun.domain.model.WorkoutPlan
import com.olesya.intervalrun.domain.model.WorkoutType
import com.olesya.intervalrun.domain.model.typeTitle
import com.olesya.intervalrun.domain.model.estimatedMinutes
import com.olesya.intervalrun.domain.model.shortLabel
import com.olesya.intervalrun.domain.plan.IntervalPlan
import com.olesya.intervalrun.ui.exercises.estimateMinutes
import com.olesya.intervalrun.ui.home.gradient
import com.olesya.intervalrun.ui.home.title
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.PrimaryButton
import com.olesya.intervalrun.ui.theme.TopBar
import com.olesya.intervalrun.ui.theme.cssGradient

const val RUN_PREVIEW_START_TAG = "run_preview_start"
const val RUN_PREVIEW_TIME_TAG = "run_preview_time"
const val RUN_PREVIEW_BLOCKS_TAG = "run_preview_blocks"

/** «~42 мин · бег ~27 + упражнения ~15». */
internal fun previewTimeText(plan: WorkoutPlan, exercises: ExerciseSession?): String {
    val run = plan.estimatedMinutes()
    val ex = exercises?.let(::estimateMinutes) ?: return "~$run мин"
    return "~${run + ex} мин · бег ~$run + упражнения ~$ex"
}

/**
 * Предпросмотр тренировки перед стартом: что впереди — отрезки бега и упражнения после него одним списком,
 * примерное время. Только «Начать тренировку» запускает GPS и запись.
 */
@Composable
fun RunPreviewScreen(
    plan: WorkoutPlan,
    exercises: ExerciseSession?,
    setLabel: String?,
    onBack: () -> Unit,
    onStart: () -> Unit,
) {
    val rows = overviewRows(plan, exercises, setLabel, currentIndex = null)
    val textColor = if (plan.type == WorkoutType.FREE) AppColors.Text else Color.White
    Surface(Modifier.fillMaxSize(), color = AppColors.Bg) {
        Column(Modifier.fillMaxSize()) {
            TopBar(plan.typeTitle(), onBack = onBack)
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(cssGradient(135f, plan.type.gradient()))
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(plan.shortLabel(), color = textColor, fontSize = 24.sp, fontWeight = FontWeight.Black)
                    plan.intervalSession?.let { n ->
                        Text("Фаза «${IntervalPlan.phaseName(n)}»", color = textColor.copy(alpha = 0.92f), fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        previewTimeText(plan, exercises),
                        Modifier.testTag(RUN_PREVIEW_TIME_TAG),
                        color = textColor.copy(alpha = 0.92f), fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    )
                    plan.note?.let { Text(it, color = textColor.copy(alpha = 0.85f), fontSize = 13.sp) }
                    // Блоки как в её старом приложении: «3 раза: 2:30 бег · 0:30 80% · …».
                    if (plan.intervalSession != null) {
                        Column(Modifier.padding(top = 6.dp).testTag(RUN_PREVIEW_BLOCKS_TAG), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            IntervalPlan.blockLines(plan).forEach { Text(it, color = textColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
                        }
                    }
                }
                WorkoutOverviewList(rows)
            }
            PrimaryButton(
                "Начать тренировку",
                onClick = onStart,
                modifier = Modifier.fillMaxWidth().padding(16.dp).testTag(RUN_PREVIEW_START_TAG),
            )
        }
    }
}
