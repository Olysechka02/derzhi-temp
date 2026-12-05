package com.olesya.intervalrun.ui.achievements

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import com.olesya.intervalrun.domain.achievements.AchievementFocus
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.olesya.intervalrun.data.AchievementRepository
import com.olesya.intervalrun.domain.achievements.AchSection
import com.olesya.intervalrun.domain.achievements.AchievementState
import com.olesya.intervalrun.domain.achievements.AchievementText
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.TopBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.ZoneId

const val ACHIEVEMENTS_GRID_TAG = "achievements_grid"

fun AchSection.title(): String = when (this) {
    AchSection.REGULARITY -> "Регулярность"
    AchSection.RECORDS -> "Рекорды"
    AchSection.VOLUME -> "Объём"
    AchSection.STEPPER_BODY -> "Степпер и тело"
}

const val ACHIEVEMENT_NEW_TAG = "achievement_new"

/**
 * Экран «Достижения»: новые (ещё не виденные) помечены «Новое», при открытии список прокручивается к первой из них
 * (или к [focus] — ачивке с итога тренировки) и она один раз подсвечивается. Открытие отмечает всё просмотренным
 * (бейдж на главной гаснет), а «Новое» на этом заходе остаётся.
 */
@Composable
fun AchievementsRoute(repo: AchievementRepository, onBack: () -> Unit, focus: String? = null) {
    val stored by remember { repo.storedFlow() }.collectAsState(initial = null)
    // Что было новым в момент открытия — запоминаем один раз, до отметки «просмотрено».
    var newIds by remember { mutableStateOf<Set<String>?>(null) }
    val states by produceState<List<AchievementState>?>(null, stored) {
        value = withContext(Dispatchers.IO) { repo.states() }
    }
    LaunchedEffect(stored) {
        val list = stored ?: return@LaunchedEffect
        if (newIds == null) newIds = list.filter { !it.seen }.map { it.id }.toSet()
        repo.markAllSeen()
    }
    val ids = newIds
    AchievementsScreen(if (ids == null) null else states, remember { ZoneId.systemDefault() }, onBack, ids ?: emptySet(), focus)
}

@Composable
fun AchievementsScreen(
    states: List<AchievementState>?,
    zone: ZoneId,
    onBack: () -> Unit,
    /** Достижения, которых она ещё не видела: бейдж «Новое». */
    newIds: Set<String> = emptySet(),
    /** Ачивка, к которой прокрутить (из итога тренировки). */
    focus: String? = null,
) {
    Surface(Modifier.fillMaxSize(), color = AppColors.Bg) {
        Column(Modifier.fillMaxSize()) {
            TopBar("Достижения", onBack = onBack)
            if (states == null) return@Column
            val earned = states.count { it.earned }
            val listState = rememberLazyListState()
            val target = remember(states.isEmpty()) { AchievementFocus.target(states, newIds, focus) }
            // Подсветка играет один раз за заход (карточка может уехать за экран и вернуться).
            val played = remember { mutableSetOf<String>() }
            LaunchedEffect(target) {
                val id = target ?: return@LaunchedEffect
                AchievementFocus.itemIndex(states, id)?.let { listState.animateScrollToItem(it) }
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize().testTag(ACHIEVEMENTS_GRID_TAG),
                state = listState,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "count") {
                    Text(
                        "Получено $earned из ${states.size}",
                        fontSize = 14.sp, color = AppColors.Muted, fontWeight = FontWeight.SemiBold,
                    )
                }
                AchSection.entries.forEach { section ->
                    val list = states.filter { it.section == section }
                    if (list.isEmpty()) return@forEach
                    item(key = "h_${section.name}") {
                        Text(
                            section.title().uppercase(),
                            modifier = Modifier.padding(top = 10.dp).semantics { heading() },
                            fontSize = 12.sp, letterSpacing = 0.7.sp, color = AppColors.Muted, fontWeight = FontWeight.SemiBold,
                        )
                    }
                    // Сетка по две карточки: в строке — одинаковой высоты.
                    items(list.chunked(2), key = { row -> row.first().id }) { row ->
                        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach {
                                AchievementCard(
                                    it, zone, Modifier.weight(1f),
                                    isNew = it.id in newIds,
                                    highlight = it.id == target,
                                    played = played,
                                )
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AchievementCard(
    a: AchievementState,
    zone: ZoneId,
    modifier: Modifier = Modifier,
    isNew: Boolean = false,
    highlight: Boolean = false,
    played: MutableSet<String> = mutableSetOf(),
) {
    val tint = AchievementText.tier(a.id).color()
    // Подсветка: три мягких вспышки цвета уровня, один раз за заход.
    val pulse = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (highlight && played.add(a.id)) {
            delay(350)
            repeat(3) {
                pulse.animateTo(1f, tween(450))
                pulse.animateTo(0f, tween(450))
            }
        }
    }
    val status = when {
        a.earned -> a.earnedAt?.let { "Получено ${AchievementText.date(it, zone)}" } ?: "Получено"
        a.current != null && a.target != null -> AchievementText.progress(a.id, a.current!!, a.target!!)
        else -> "Ещё не получено"
    }
    Column(
        modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(18.dp))
            .background(AppColors.Surface)
            .background(tint.copy(alpha = 0.28f * pulse.value))
            .padding(14.dp)
            .semantics(mergeDescendants = true) { contentDescription = (if (isNew) "Новое. " else "") + "${a.title}. ${a.description}. $status" }
            .testTag("achievement_${a.id}"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(if (a.earned) tint.copy(alpha = 0.18f) else AppColors.Line)
                .alpha(if (a.earned) 1f else 0.6f),
            contentAlignment = Alignment.Center,
        ) {
            Icon(AchievementIcons.of(a.id), contentDescription = null, tint = if (a.earned) tint else AppColors.Muted, modifier = Modifier.size(24.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                a.title,
                modifier = Modifier.weight(1f, fill = false).alpha(if (a.earned) 1f else 0.7f),
                fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = AppColors.Text,
            )
            if (isNew) {
                Text(
                    "Новое",
                    Modifier.clip(RoundedCornerShape(999.dp)).background(AppColors.Accent).padding(horizontal = 8.dp, vertical = 2.dp)
                        .testTag(ACHIEVEMENT_NEW_TAG),
                    color = AppColors.Bg, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold,
                )
            }
        }
        Text(a.description, fontSize = 12.sp, color = AppColors.Muted, lineHeight = 16.sp)
        Spacer(Modifier.weight(1f))
        val cur = a.current
        val target = a.target
        if (!a.earned && cur != null && target != null && target > 0) {
            val share = (cur / target).toFloat().coerceIn(0f, 1f)
            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(AppColors.Line)) {
                Box(Modifier.fillMaxWidth(share).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(tint.copy(alpha = 0.75f)))
            }
        }
        Text(
            status,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = if (a.earned) tint else AppColors.Muted,
        )
    }
}
