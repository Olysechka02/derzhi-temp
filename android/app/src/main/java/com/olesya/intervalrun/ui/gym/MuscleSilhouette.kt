package com.olesya.intervalrun.ui.gym

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.olesya.intervalrun.R
import com.olesya.intervalrun.domain.gym.TargetGroup

/**
 * Силуэт группы мышц: контуры из react-body-highlighter (MIT, assets/licenses/react-body-highlighter.txt),
 * только целевая группа.
 */
@DrawableRes
fun TargetGroup.silhouette(): Int = when (this) {
    TargetGroup.GLUTES -> R.drawable.muscle_glutes
    TargetGroup.QUADS -> R.drawable.muscle_quads
    TargetGroup.CALVES -> R.drawable.muscle_calves
    TargetGroup.BACK -> R.drawable.muscle_back
    TargetGroup.ARM -> R.drawable.muscle_arm
    TargetGroup.CHEST -> R.drawable.muscle_chest
    TargetGroup.ABS -> R.drawable.muscle_abs
    TargetGroup.FULL -> R.drawable.muscle_full
}

fun gymSilhouetteTag(group: TargetGroup) = "gym_silhouette_${group.name}"

/** Мягкий полупрозрачный силуэт в светлом тоне карточки (≈28%), декоративный — без описания для TalkBack. */
@Composable
fun MuscleSilhouette(
    group: TargetGroup,
    tint: Color,
    modifier: Modifier = Modifier,
    maxHeight: Dp = 150.dp,
    maxWidth: Dp = 140.dp,
    alpha: Float = 0.28f,
) {
    Image(
        painterResource(group.silhouette()),
        contentDescription = null,
        modifier = modifier.heightIn(max = maxHeight).widthIn(max = maxWidth).testTag(gymSilhouetteTag(group)),
        contentScale = ContentScale.Fit,
        alpha = alpha,
        colorFilter = ColorFilter.tint(tint),
    )
}
