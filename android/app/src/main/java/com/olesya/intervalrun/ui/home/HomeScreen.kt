package com.olesya.intervalrun.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.olesya.intervalrun.domain.model.ExerciseSet
import com.olesya.intervalrun.domain.model.WorkoutPlan
import com.olesya.intervalrun.domain.model.WorkoutType
import com.olesya.intervalrun.domain.model.typeTitle
import com.olesya.intervalrun.domain.model.estimatedMinutes
import com.olesya.intervalrun.domain.model.shortLabel
import com.olesya.intervalrun.domain.plan.QueueItem
import com.olesya.intervalrun.ui.achievements.AchievementIcons
import com.olesya.intervalrun.domain.plan.IntervalPlan
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.AppIcons
import com.olesya.intervalrun.ui.theme.GhostButton
import com.olesya.intervalrun.ui.theme.IntervalColors
import com.olesya.intervalrun.ui.theme.PrimaryButton
import com.olesya.intervalrun.ui.theme.cssGradient

const val PAGER_TAG = "home_pager"
const val HOME_NAV_TAG = "home_nav"
const val FREE_RUN_TAG = "home_free_run"
/** «Начать» / «Вернуться к тренировке» в видимой карточке «Бег»; у остальных — [runStartTag]. */
const val RUN_START_TAG = "home_run_start"
fun runStartTag(id: Long) = "home_run_start_$id"
fun runCardTag(id: Long) = "home_run_card_$id"

fun WorkoutType.title(): String = when (this) {
    WorkoutType.INTERVAL -> "Интервалы"
    WorkoutType.EASY -> "Спокойный бег"
    WorkoutType.LIGHT -> "Лёгкая"
    WorkoutType.FREE -> "Без плана"
}

/** Сплошной цвет типа (точки, рамки, карта). */
fun WorkoutType.color(): Color = when (this) {
    WorkoutType.INTERVAL -> IntervalColors.Interval
    WorkoutType.EASY -> IntervalColors.Easy
    WorkoutType.LIGHT -> IntervalColors.Light
    WorkoutType.FREE -> AppColors.Muted
}

/** Градиент карточки типа; «без плана» — нейтральный. */
fun WorkoutType.gradient(): List<Color> = when (this) {
    WorkoutType.INTERVAL -> IntervalColors.IntervalGradient
    WorkoutType.EASY -> IntervalColors.EasyGradient
    WorkoutType.LIGHT -> IntervalColors.LightGradient
    WorkoutType.FREE -> listOf(AppColors.Surface2, AppColors.Surface2)
}

/** Название комплекса упражнений в интерфейсе (enum не переименовываем). */
fun ExerciseSet.label(): String = when (this) {
    ExerciseSet.STRENGTH -> "Круговая"
    ExerciseSet.KNEE -> "Упражнения для колен"
}

internal fun roundsWord(n: Int): String {
    val m100 = n % 100
    val m10 = n % 10
    return when {
        m100 in 11..14 -> "кругов"
        m10 == 1 -> "круг"
        m10 in 2..4 -> "круга"
        else -> "кругов"
    }
}

@Composable
fun HomeScreen(
    items: List<QueueItem>,
    exerciseRounds: (ExerciseSet) -> Int?,
    onStart: (Long) -> Unit,
    onSkipLight: (Long) -> Unit,
    onFreeRun: () -> Unit,
    onHistory: () -> Unit,
    onPlan: () -> Unit,
    onSettings: () -> Unit,
    activeRun: Boolean = false,
    onReturnToRun: () -> Unit = {},
    /** Элемент, на котором сейчас идёт тренировка: «Пропустить» у него не показываем. */
    activeItemId: Long? = null,
    /** Сводка за 7 дней для шапки (null — пробежек за 7 дней не было). */
    weekStats: WeekStats? = null,
    /** Содержимое вкладки «Зал»; null — переключателя «Бег / Зал» нет. */
    gymTab: (@Composable () -> Unit)? = null,
    gymSelected: Boolean = false,
    onSelectGym: (Boolean) -> Unit = {},
    /** Шапка во вкладке «Зал»: три плитки за 7 дней (в зале · поднято). */
    gymTiles: List<GymTile> = emptyList(),
    /** Нижнее меню во вкладке «Зал»: «＋ Новая» (новая программа) и «Программы». */
    onGymNew: () -> Unit = {},
    onGymPrograms: () -> Unit = {},
    /** Над «Следующей» во вкладке «Бег» — идущая тренировка зала (null — нет). */
    runTabTop: (@Composable () -> Unit)? = null,
    /** Кубок «Достижения» в шапке (обе вкладки); null — кубка нет. [achievementsBadge] — новых непросмотренных. */
    onAchievements: (() -> Unit)? = null,
    achievementsBadge: Int = 0,
    /** Шапка во вкладке «Бег»: плитки за 7 дней (км · время бега · упражнения); null — прежние чипы. */
    runTiles: List<GymTile>? = null,
    /** Содержимое вкладки «Степпер»; null — такой вкладки нет. */
    stepperTab: (@Composable () -> Unit)? = null,
    /** Выбранная вкладка (по умолчанию — по [gymSelected]: «Зал» или «Бег»). */
    tab: HomeTab = if (gymSelected) HomeTab.GYM else HomeTab.RUN,
    /** Тап по вкладке; null — как прежний [onSelectGym] («Зал» / не «Зал»). */
    onSelectTab: ((HomeTab) -> Unit)? = null,
    /** Какие вкладки включены в настройках («Мои тренировки»); показаны те из них, у которых есть содержимое. */
    enabledTabs: Set<HomeTab> = HomeTab.entries.toSet(),
    /** Шапка во вкладке «Степпер»: плитки за 7 дней (степпер · блоков). */
    stepperTiles: List<GymTile> = emptyList(),
    /** Нижнее меню во вкладке «Степпер»: «Программа». */
    onStepperProgram: () -> Unit = {},
    /** Нижнее меню вкладки «Степпер»: «Свой блок» — свой блок степпера (экран программы, раздел «Свой блок»). */
    onStepperOwn: () -> Unit = {},
) {
    val shownTabs = HomeTab.entries.filter {
        it in enabledTabs && (it == HomeTab.RUN || (it == HomeTab.GYM && gymTab != null) || (it == HomeTab.STEPPER && stepperTab != null))
    }.ifEmpty { listOf(HomeTab.RUN) }
    val current = if (tab in shownTabs) tab else shownTabs.first()
    val showGym = current == HomeTab.GYM
    val showStepper = current == HomeTab.STEPPER
    val selectTab = onSelectTab ?: { t -> onSelectGym(t == HomeTab.GYM) }
    val pager = rememberPagerState { items.size }
    val scope = rememberCoroutineScope()
    Surface(Modifier.fillMaxSize(), color = AppColors.Bg) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Header(
                    weekStats, onSettings,
                    onAchievements = onAchievements,
                    achievementsBadge = achievementsBadge,
                    sectionSwitch = if (shownTabs.size > 1) ({ SectionSwitch(shownTabs, current, selectTab) }) else null,
                    gymTiles = when {
                        showGym -> gymTiles
                        showStepper -> stepperTiles
                        else -> runTiles
                    },
                )
                if (showGym || showStepper) {
                    Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
                        (if (showGym) gymTab else stepperTab)?.invoke()
                        Spacer(Modifier.height(NAV_HEIGHT + 28.dp))
                    }
                } else {
                    runTabTop?.let { Box(Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp)) { it() } }
                    Text(
                        "СЛЕДУЮЩАЯ",
                        modifier = Modifier.padding(start = 20.dp, top = 18.dp, bottom = 8.dp),
                        fontSize = 12.sp,
                        letterSpacing = 0.7.sp,
                        color = AppColors.Muted,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (items.isEmpty()) {
                        Box(
                            Modifier.padding(horizontal = 20.dp).fillMaxWidth().height(CARD_HEIGHT)
                                .clip(RoundedCornerShape(22.dp)).background(AppColors.Surface).clickable(onClick = onPlan)
                                .padding(18.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("Очередь пуста — добавь тренировку в плане", color = AppColors.Muted)
                        }
                    } else {
                        HorizontalPager(
                            state = pager,
                            modifier = Modifier.fillMaxWidth().height(CARD_HEIGHT).testTag(PAGER_TAG),
                            contentPadding = PaddingValues(start = 20.dp, end = 44.dp),
                            pageSpacing = 12.dp,
                        ) { page ->
                            val item = items[page]
                            val set = item.plan.exercises
                            WorkoutCard(
                                item, set, set?.let(exerciseRounds), onSkipLight, canSkip = item.id != activeItemId,
                                // Тап по карточке и «Начать» внутри неё — старт (через предпросмотр); идёт бег — вернуться к нему.
                                // Соседняя карточка, видная краем, по тапу только листается к себе.
                                action = {
                                    when {
                                        page != pager.currentPage -> scope.launch { pager.animateScrollToPage(page) }
                                        activeRun -> onReturnToRun()
                                        else -> onStart(item.id)
                                    }
                                },
                                actionLabel = if (activeRun) "Вернуться к тренировке" else "Начать",
                                shown = page == pager.currentPage,
                            )
                        }
                        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.Center) {
                            repeat(items.size) { i ->
                                val on = i == pager.currentPage
                                Box(
                                    Modifier.padding(horizontal = 3.dp).height(6.dp).width(if (on) 18.dp else 6.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(if (on) AppColors.Accent else AppColors.Muted.copy(alpha = 0.4f)),
                                )
                            }
                        }
                    }
                    if (items.isEmpty() && activeRun) {
                        Column(Modifier.padding(horizontal = 20.dp).padding(top = 16.dp)) {
                            PrimaryButton(
                                "Вернуться к тренировке",
                                onClick = onReturnToRun,
                                modifier = Modifier.fillMaxWidth().testTag(RUN_START_TAG),
                                color = IntervalColors.IntervalGradient.last(),
                            )
                        }
                    }
                    Spacer(Modifier.height(NAV_HEIGHT + 28.dp))
                }
            }
            if (showStepper) {
                StepperBottomNav(
                    modifier = Modifier.align(Alignment.BottomCenter),
                    onHistory = onHistory,
                    onProgram = onStepperProgram,
                    onOwn = onStepperOwn,
                )
            } else if (showGym) {
                GymBottomNav(
                    modifier = Modifier.align(Alignment.BottomCenter),
                    onNew = onGymNew,
                    onHistory = onHistory,
                    onPrograms = onGymPrograms,
                )
            } else {
                BottomNav(
                    modifier = Modifier.align(Alignment.BottomCenter),
                    showFreeRun = !activeRun,
                    onFreeRun = onFreeRun,
                    onHistory = onHistory,
                    onPlan = onPlan,
                )
            }
        }
    }
}

private val CARD_HEIGHT = 228.dp
private val NAV_HEIGHT = 62.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Header(
    stats: WeekStats?,
    onSettings: () -> Unit,
    sectionSwitch: (@Composable () -> Unit)? = null,
    /** Не null — вкладка «Зал»: плитки зала вместо беговой сводки. */
    gymTiles: List<GymTile>? = null,
    onAchievements: (() -> Unit)? = null,
    achievementsBadge: Int = 0,
) {
    val gradient = cssGradient(140f, 0f to Color(0xFF1F5FAE), 0.5f to Color(0xFF123A80), 1f to Color(0xFF0A1838))
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 26.dp, bottomEnd = 26.dp))
            .background(gradient)
            .padding(start = 20.dp, end = 16.dp, top = 16.dp, bottom = 16.dp),
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(AppIcons.Flame, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                Text("Держи темп", color = Color.White.copy(alpha = 0.95f), fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
            }
            // Без крупного «Погнали?»: строка бренда, переключатель и сводка за 7 дней — шапка ниже.
            sectionSwitch?.invoke()
            if (gymTiles != null) {
                Text(
                    "за 7 дней",
                    modifier = Modifier.padding(top = 12.dp),
                    color = Color.White.copy(alpha = 0.75f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
                GymTilesRow(gymTiles, Modifier.padding(top = 6.dp))
            } else {
                Text(
                    "за 7 дней",
                    modifier = Modifier.padding(top = 10.dp),
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 12.sp,
                )
                if (stats == null) {
                    Text(
                        "за 7 дней пробежек не было",
                        modifier = Modifier.padding(top = 6.dp),
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 13.sp,
                    )
                } else {
                    FlowRow(
                        Modifier.padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        weekChips(stats).forEach { StatChipView(it) }
                    }
                }
            }
        }
        Row(Modifier.align(Alignment.TopEnd), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (onAchievements != null) AchievementsButton(achievementsBadge, onAchievements)
            Box(
                Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.13f))
                    .clickable(role = Role.Button, onClickLabel = "Настройки", onClick = onSettings),
                contentAlignment = Alignment.Center,
            ) {
                Icon(AppIcons.Gear, contentDescription = "Настройки", tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
    }
}

const val ACHIEVEMENTS_BUTTON_TAG = "home_achievements"

/** Кубок в шапке; новые непросмотренные — золотой кружок с числом. */
@Composable
private fun AchievementsButton(badge: Int, onClick: () -> Unit) {
    val label = if (badge > 0) "Достижения, новых: $badge" else "Достижения"
    Box(Modifier.size(34.dp)) {
        Box(
            Modifier
                .matchParentSize()
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.13f))
                .clickable(role = Role.Button, onClickLabel = "Достижения", onClick = onClick)
                .semantics { contentDescription = label }
                .testTag(ACHIEVEMENTS_BUTTON_TAG),
            contentAlignment = Alignment.Center,
        ) {
            Icon(AchievementIcons.Trophy, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
        }
        if (badge > 0) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 0.dp)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFF7C948)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (badge > 9) "9+" else badge.toString(),
                    color = Color(0xFF1B2436), fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 9.sp,
                )
            }
        }
    }
}

const val SECTION_RUN_TAG = "home_section_run"
const val SECTION_GYM_TAG = "home_section_gym"
const val SECTION_STEPPER_TAG = "home_section_stepper"
const val STEPPER_NAV_PROGRAM_TAG = "stepper_nav_program"
const val STEPPER_NAV_OWN_TAG = "stepper_nav_own"

private fun sectionTag(t: HomeTab) = when (t) {
    HomeTab.RUN -> SECTION_RUN_TAG
    HomeTab.GYM -> SECTION_GYM_TAG
    HomeTab.STEPPER -> SECTION_STEPPER_TAG
}

/** Переключатель вкладок («Бег» / «Зал» / «Степпер») в шапке (белый выбранный сегмент на полупрозрачной подложке, как в макете). */
@Composable
private fun SectionSwitch(tabs: List<HomeTab>, selected: HomeTab, onSelect: (HomeTab) -> Unit) {
    Row(
        Modifier
            .padding(top = 14.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.11f))
            .padding(4.dp),
    ) {
        tabs.forEach { t ->
            val on = selected == t
            Box(
                Modifier
                    .weight(1f)
                    .height(36.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (on) Color.White else Color.Transparent)
                    .selectable(selected = on, role = Role.Tab) { onSelect(t) }
                    .testTag(sectionTag(t)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    t.label,
                    color = if (on) AppColors.Bg else Color.White.copy(alpha = 0.7f),
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 14.sp,
                )
            }
        }
    }
}

@Composable
private fun StatChipView(chip: StatChip) {
    Row(
        Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.10f))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(chip.value, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
        if (chip.arrow != null) {
            val color = when (chip.trend) {
                Trend.BETTER -> AppColors.Better
                Trend.WORSE -> AppColors.Worse
                else -> Color.White.copy(alpha = 0.7f)
            }
            val text = if (chip.trend == Trend.SAME) chip.arrow else "${chip.arrow} ${chip.delta}"
            Text(
                text,
                modifier = Modifier.padding(start = 5.dp),
                color = color,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WorkoutCard(
    item: QueueItem,
    set: ExerciseSet?,
    rounds: Int?,
    onSkipLight: (Long) -> Unit,
    canSkip: Boolean,
    action: () -> Unit,
    actionLabel: String,
    shown: Boolean,
) {
    val plan: WorkoutPlan = item.plan
    val light = plan.type == WorkoutType.LIGHT
    val shape = RoundedCornerShape(22.dp)
    val free = plan.type == WorkoutType.FREE
    val textColor = if (free) AppColors.Text else Color.White
    Box(
        Modifier
            .fillMaxSize()
            .clip(shape)
            .background(cssGradient(135f, plan.type.gradient()))
            // Одно действие для TalkBack: карточка с текстом и кнопкой внутри — один элемент.
            .semantics(mergeDescendants = true) {}
            .clickable(role = Role.Button, onClickLabel = actionLabel, onClick = action)
            .testTag(runCardTag(item.id))
            .drawBehind {
                if (light) {
                    // «по желанию»: пунктирная обводка внутри карточки
                    val inset = 7.dp.toPx()
                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.5f),
                        topLeft = Offset(inset, inset),
                        size = Size(size.width - 2 * inset, size.height - 2 * inset),
                        cornerRadius = CornerRadius(16.dp.toPx()),
                        style = Stroke(width = 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))),
                    )
                }
            }
            .padding(18.dp),
    ) {
        Column(Modifier.align(Alignment.TopStart), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(plan.typeTitle(), fontSize = 23.sp, fontWeight = FontWeight.ExtraBold, color = textColor)
            val sub = if (light) "${plan.shortLabel()} · по желанию" else plan.shortLabel()
            Text(sub, color = textColor.copy(alpha = 0.92f), fontSize = 16.sp)
        }
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FlowRow(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                CardChip("~${plan.estimatedMinutes()} мин")
                plan.intervalSession?.let { CardChip(IntervalPlan.phaseName(it)) }
                if (set != null && rounds != null) {
                    CardChip("+ ${set.label().lowercase()}, $rounds ${roundsWord(rounds)}")
                }
            }
            if (light && canSkip) {
                GhostButton(
                    "Пропустить",
                    onClick = { onSkipLight(item.id) },
                    borderColor = Color.White.copy(alpha = 0.8f),
                    contentColor = Color.White,
                    modifier = Modifier.height(36.dp),
                )
            }
        }
        // «Начать» — внутри карточки, как у зала (белая, текст цветом карточки).
        Box(
            Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(if (free) AppColors.Accent else Color.White)
                // Без своей семантики: для TalkBack это часть карточки (одно действие), пальцем — та же кнопка.
                .pointerInput(action) { detectTapGestures { action() } }
                .testTag(if (shown) RUN_START_TAG else runStartTag(item.id)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                actionLabel,
                color = if (free) Color.White else plan.type.gradient().last(),
                fontSize = 16.sp,
                fontWeight = FontWeight.Black,
            )
        }
        }
    }
}

@Composable
private fun CardChip(text: String) {
    Text(
        text,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = 0.165f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        color = Color.White,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
    )
}

const val GYM_TILES_TAG = "home_gym_tiles"
fun gymTileTag(i: Int) = "home_gym_tile_$i"
fun gymTileDeltaTag(i: Int) = "home_gym_tile_delta_$i"
fun gymTileArrowTag(i: Int) = "home_gym_tile_arrow_$i"
/** Размер шрифта строки разницы в плитках зала. */
const val DELTA_FONT_SP = 11f
const val GYM_NAV_NEW_TAG = "home_gym_new"
const val GYM_NAV_PROGRAMS_TAG = "home_gym_programs"

/**
 * Три равные плитки зала: значение, подпись и сравнение с прошлыми 7 днями. Высота плитки постоянная,
 * строки (значение / подпись / разница) одинаковые по высоте — стрелки стоят на одной линии во всех трёх.
 */
@Composable
private fun GymTilesRow(tiles: List<GymTile>, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().testTag(GYM_TILES_TAG), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        tiles.forEachIndexed { i, t ->
            Column(
                Modifier
                    .weight(1f)
                    .height(TILE_HEIGHT)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.10f))
                    .testTag(gymTileTag(i))
                    .padding(horizontal = 6.dp, vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                TileLine(t.value, 20.dp, Color.White, 15.sp, FontWeight.Black)
                TileLine(t.label, 14.dp, Color.White.copy(alpha = 0.85f), 10.sp, FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                val color = when (t.trend) {
                    Trend.BETTER -> AppColors.Better
                    Trend.WORSE -> AppColors.Worse
                    Trend.SAME -> Color.White.copy(alpha = 0.6f)
                }
                DeltaLine(t.delta, color, Modifier.testTag(gymTileDeltaTag(i)), Modifier.testTag(gymTileArrowTag(i)))
            }
        }
    }
}

@Composable
private fun TileLine(
    text: String,
    height: androidx.compose.ui.unit.Dp,
    color: Color,
    size: androidx.compose.ui.unit.TextUnit,
    weight: FontWeight,
    modifier: Modifier = Modifier,
) {
    // Высота строки задана явно: «▲» из запасного шрифта не делает строку выше — разницы во всех плитках на одной линии.
    Box(Modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) {
        Text(
            text, modifier, color = color, fontSize = size, fontWeight = weight, maxLines = 1, softWrap = false,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            style = androidx.compose.material3.LocalTextStyle.current.merge(
                lineHeight = (size.value + 3).sp,
                platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
                lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(
                    androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center,
                    androidx.compose.ui.text.style.LineHeightStyle.Trim.None,
                ),
            ),
        )
    }
}

/**
 * Строка разницы «▲ 40 мин»: стрелка нарисована треугольником (символ «▲» берётся из запасного шрифта и
 * сдвигает строку) и стоит по центру высоты цифр; текст — тем же шрифтом, что «=», поэтому во всех плитках
 * он стоит на одной базовой линии.
 */
@Composable
private fun DeltaLine(delta: String, color: Color, textModifier: Modifier, arrowModifier: Modifier = Modifier) {
    val up = delta.startsWith("▲")
    val down = delta.startsWith("▼")
    val text = if (up || down) delta.drop(1).trim() else delta
    val spoken = when {
        up -> "больше на $text"
        down -> "меньше на $text"
        else -> "столько же"
    }
    // Своя раскладка: текст по центру строки (у «=» и у чисел одна базовая линия — шрифт и строка одинаковые),
    // треугольник — по центру высоты цифр (базовая линия − 0,35 em), а не по центру коробки текста.
    androidx.compose.ui.layout.Layout(
        content = {
            Text(
                text, textModifier, color = color, fontSize = DELTA_FONT_SP.sp, fontWeight = FontWeight.ExtraBold,
                maxLines = 1, softWrap = false,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
            if (up || down) {
                androidx.compose.foundation.Canvas(arrowModifier.size(width = 8.dp, height = 7.dp)) {
                    val path = androidx.compose.ui.graphics.Path().apply {
                        if (up) {
                            moveTo(size.width / 2, 0f); lineTo(size.width, size.height); lineTo(0f, size.height)
                        } else {
                            moveTo(0f, 0f); lineTo(size.width, 0f); lineTo(size.width / 2, size.height)
                        }
                        close()
                    }
                    drawPath(path, color)
                }
            }
        },
        modifier = Modifier.fillMaxWidth().height(15.dp).semantics(mergeDescendants = true) { contentDescription = spoken },
    ) { measurables, constraints ->
        val gap = 3.dp.roundToPx()
        val arrow = measurables.getOrNull(1)?.measure(androidx.compose.ui.unit.Constraints())
        val arrowSpace = if (arrow != null) arrow.width + gap else 0
        val label = measurables[0].measure(
            constraints.copy(minWidth = 0, minHeight = 0, maxWidth = (constraints.maxWidth - arrowSpace).coerceAtLeast(0)),
        )
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        layout(w, h) {
            val x0 = (w - arrowSpace - label.width) / 2
            val ty = (h - label.height) / 2
            label.placeRelative(x0 + arrowSpace, ty)
            if (arrow != null) {
                val base = label[androidx.compose.ui.layout.FirstBaseline]
                val centre = ty + base - DELTA_FONT_SP.sp.toPx() * 0.35f
                arrow.placeRelative(x0, kotlin.math.round(centre - arrow.height / 2f).toInt())
            }
        }
    }
}

private val TILE_HEIGHT = 66.dp

/** Нижнее меню во вкладке «Зал»: «＋ Новая», «Главная», «История», «Программы». */
@Composable
private fun GymBottomNav(modifier: Modifier, onNew: () -> Unit, onHistory: () -> Unit, onPrograms: () -> Unit) {
    Row(
        modifier
            .padding(14.dp)
            .fillMaxWidth()
            .height(NAV_HEIGHT)
            .clip(RoundedCornerShape(22.dp))
            .background(AppColors.Surface)
            .testTag(HOME_NAV_TAG),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NavItem(AppIcons.Plus, "Новая", selected = false, onClick = onNew, tag = GYM_NAV_NEW_TAG)
        NavItem(AppIcons.Home, "Главная", selected = true, onClick = {})
        NavItem(AppIcons.Calendar, "История", selected = false, onClick = onHistory)
        NavItem(AppIcons.List, "Программы", selected = false, onClick = onPrograms, tag = GYM_NAV_PROGRAMS_TAG)
    }
}

/** Нижнее меню во вкладке «Степпер»: «Свой блок», «Главная», «История», «Программа» (как «Без плана» у бега и «Новая» у зала). */
@Composable
private fun StepperBottomNav(modifier: Modifier, onHistory: () -> Unit, onProgram: () -> Unit, onOwn: () -> Unit) {
    Row(
        modifier
            .padding(14.dp)
            .fillMaxWidth()
            .height(NAV_HEIGHT)
            .clip(RoundedCornerShape(22.dp))
            .background(AppColors.Surface)
            .testTag(HOME_NAV_TAG),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NavItem(AppIcons.Plus, "Свой блок", selected = false, onClick = onOwn, tag = STEPPER_NAV_OWN_TAG)
        NavItem(AppIcons.Home, "Главная", selected = true, onClick = {})
        NavItem(AppIcons.Calendar, "История", selected = false, onClick = onHistory)
        NavItem(AppIcons.List, "Программа", selected = false, onClick = onProgram, tag = STEPPER_NAV_PROGRAM_TAG)
    }
}

/** Плавающее нижнее меню. «Главная» — текущий экран. */
@Composable
private fun BottomNav(
    modifier: Modifier,
    showFreeRun: Boolean,
    onFreeRun: () -> Unit,
    onHistory: () -> Unit,
    onPlan: () -> Unit,
) {
    Row(
        modifier
            .padding(14.dp)
            .fillMaxWidth()
            .height(NAV_HEIGHT)
            .clip(RoundedCornerShape(22.dp))
            .background(AppColors.Surface)
            .testTag(HOME_NAV_TAG),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showFreeRun) NavItem(AppIcons.Runner, "Без плана", selected = false, onClick = onFreeRun, tag = FREE_RUN_TAG)
        NavItem(AppIcons.Home, "Главная", selected = true, onClick = {})
        NavItem(AppIcons.Calendar, "История", selected = false, onClick = onHistory)
        NavItem(AppIcons.List, "План", selected = false, onClick = onPlan)
    }
}

@Composable
private fun NavItem(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit, tag: String = "") {
    val color = if (selected) AppColors.Accent else AppColors.Muted
    Column(
        Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(role = Role.Tab, onClick = onClick)
            .then(if (tag.isNotEmpty()) Modifier.testTag(tag) else Modifier)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(22.dp))
        Text(label, color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}
