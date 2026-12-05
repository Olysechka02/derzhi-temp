package com.olesya.intervalrun.ui.exercises

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.olesya.intervalrun.data.GymRepository
import com.olesya.intervalrun.data.Repository
import com.olesya.intervalrun.domain.exercise.CustomExercise
import com.olesya.intervalrun.domain.exercise.CustomSet
import com.olesya.intervalrun.domain.exercise.ExerciseSession
import com.olesya.intervalrun.domain.exercise.Exercises
import com.olesya.intervalrun.domain.exercise.PostRun
import com.olesya.intervalrun.domain.exercise.PostRunSection
import com.olesya.intervalrun.domain.exercise.PostRunSettings
import com.olesya.intervalrun.domain.gym.CatalogExercise
import com.olesya.intervalrun.domain.model.ExerciseSet
import com.olesya.intervalrun.ui.gym.ExerciseThumb
import com.olesya.intervalrun.ui.gym.GymReorderState
import com.olesya.intervalrun.ui.gym.dragToReorder
import com.olesya.intervalrun.ui.gym.liftWhenDragged
import com.olesya.intervalrun.ui.home.label
import com.olesya.intervalrun.ui.home.roundsWord
import com.olesya.intervalrun.ui.run.formatClock
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.GhostButton
import com.olesya.intervalrun.ui.theme.IntervalColors
import com.olesya.intervalrun.ui.theme.PrimaryButton
import com.olesya.intervalrun.ui.theme.SoftBox
import com.olesya.intervalrun.ui.theme.TopBar
import com.olesya.intervalrun.ui.theme.cssGradient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Настройки блока после бега (правки 6, пункт 20) — JSON в SharedPreferences, без миграции базы.
 * [version] меняется после каждой записи: экраны (главная, предпросмотр, комплекс) пересобирают блок.
 */
object PostRunStore {
    private const val FILE = "post_run"
    private const val KEY = "settings"
    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun load(context: Context): PostRunSettings = PostRunSettings.decode(prefs(context).getString(KEY, null))

    fun save(context: Context, settings: PostRunSettings) {
        prefs(context).edit().putString(KEY, settings.encode()).apply()
        _version.value++
    }

    /**
     * Правка от того, что записано СЕЙЧАС, а не от снимка, с которым нарисован экран (ревью правок 6, замечание b):
     * два нажатия за один кадр раньше оба считали от старого снимка, и первое терялось.
     */
    fun update(context: Context, change: (PostRunSettings) -> PostRunSettings) = save(context, change(load(context)))
}

@Composable
fun rememberPostRunSettings(): PostRunSettings {
    val context = LocalContext.current
    val v by PostRunStore.version.collectAsState()
    return remember(v) { PostRunStore.load(context) }
}

/** Блок после бега для комплекса [set] с её настройками; null — показывать нечего. */
suspend fun postRunSession(repository: Repository, set: ExerciseSet?, settings: PostRunSettings): ExerciseSession? =
    PostRun.session(set?.let { Exercises.session(repository.exerciseProgress(it)) }, settings, set)

const val POST_RUN_START_TAG = "post_run_start"
const val POST_RUN_SKIP_ALL_TAG = "post_run_skip_all"
const val POST_RUN_EDIT_TAG = "post_run_edit"
const val POST_RUN_INTRO_TAG = "post_run_intro"
const val POST_RUN_RESTORE_TAG = "post_run_restore"
const val POST_RUN_LIST_TAG = "post_run_list"
const val POST_RUN_INTRO_LIST_TAG = "post_run_intro_list"
const val POST_RUN_PICK_SEARCH_TAG = "post_run_pick_search"
const val POST_RUN_ROUNDS_TAG = "post_run_rounds"
const val POST_RUN_REST_TAG = "post_run_rest"
const val POST_RUN_TOGGLE_EX_TAG = "post_run_toggle_exercises"
const val POST_RUN_TOGGLE_STRETCH_TAG = "post_run_toggle_stretch"

fun postRunHeaderTag(section: PostRunSection) = "post_run_header_${section.name}"
fun postRunAddTag(section: PostRunSection) = "post_run_add_${section.name}"
fun postRunOffTag(section: PostRunSection) = "post_run_off_${section.name}"
fun postRunRowTag(id: String) = "post_run_row_$id"
fun postRunRemoveTag(id: String) = "post_run_remove_$id"
fun postRunHandleTag(id: String) = "post_run_handle_$id"
fun postRunPlusTag(id: String) = "post_run_plus_$id"
fun postRunMinusTag(id: String) = "post_run_minus_$id"
fun postRunUnitTag(id: String) = "post_run_unit_$id"
fun postRunPickTag(id: String) = "post_run_pick_$id"
fun postRunThumbTag(id: String) = "post_run_thumb_$id"

private fun String.cap() = replaceFirstChar { it.uppercase() }

private fun amountText(reps: Boolean, amount: Int) = if (reps) "$amount раз" else formatClock(amount)

/** Одна строка под заголовком блока: «2 круга · ~12 мин» или просто «~2 мин» (одна растяжка). */
internal fun introSubtitle(s: ExerciseSession): String {
    val minutes = "~${estimateMinutes(s).coerceAtLeast(1)} мин"
    return if (s.circuit.isNotEmpty()) "${s.rounds} ${roundsWord(s.rounds)} · $minutes" else minutes
}

@Composable
private fun SectionHeader(title: String, tag: String) {
    Text(title, Modifier.fillMaxWidth().padding(top = 6.dp).testTag(tag), fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
}

/**
 * Первый экран блока после бега: что предстоит — по частям в порядке выполнения («1. Круги…», «2. После кругов…»,
 * «3. Растяжка…»), «Начать», «Пропустить всё» (сразу дальше — к итогу) и карандаш — редактор набора. У упражнений
 * из библиотеки зала слева картинка ([catalog] — каталог зала по id). Ничего не звучит, пока не нажато «Начать».
 */
@Composable
fun PostRunIntro(
    session: ExerciseSession,
    setLabel: String,
    onStart: () -> Unit,
    onSkipAll: () -> Unit,
    onEdit: (() -> Unit)?,
    catalog: Map<String, CatalogExercise> = emptyMap(),
) {
    BackHandler(onBack = onSkipAll)
    val onlyStretch = !PostRun.hasExercises(session)
    val groups = remember(session) { PostRun.groups(session) }
    Surface(Modifier.fillMaxSize().testTag(POST_RUN_INTRO_TAG), color = AppColors.Bg) {
        Column(Modifier.fillMaxSize()) {
            Box {
                TopBar("После бега", onBack = onSkipAll)
                if (onEdit != null) {
                    Box(
                        Modifier
                            .align(Alignment.CenterEnd)
                            .padding(end = 16.dp, top = 6.dp)
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(AppColors.Surface)
                            .clickable(role = Role.Button, onClickLabel = "Изменить упражнения", onClick = onEdit)
                            .semantics { contentDescription = "Изменить упражнения" }
                            .testTag(POST_RUN_EDIT_TAG),
                        contentAlignment = Alignment.Center,
                    ) { Text("✎", fontSize = 18.sp, color = AppColors.Text) }
                }
            }
            Column(Modifier.weight(1f).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(26.dp))
                        .background(cssGradient(135f, IntervalColors.ExercisesGradient))
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        if (onlyStretch) "Растяжка" else setLabel,
                        color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold,
                    )
                    Text(introSubtitle(session), color = Color.White.copy(alpha = 0.9f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                }
                LazyColumn(Modifier.weight(1f).testTag(POST_RUN_INTRO_LIST_TAG), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    groups.forEach { group ->
                        item(key = "h_${group.section.name}") { SectionHeader(group.title, postRunHeaderTag(group.section)) }
                        items(group.rows) { (ex, amount) ->
                            val lib = catalog[ex.id]
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(AppColors.Surface)
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (lib?.imageId != null) {
                                    Box(Modifier.testTag(postRunThumbTag(ex.id))) {
                                        ExerciseThumb(lib.imageId, lib.muscle, Modifier.size(48.dp), corner = 12.dp)
                                    }
                                }
                                Column(Modifier.weight(1f)) {
                                    Text(ex.name.cap(), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    Text(
                                        amountText(ex.baseReps != null, amount) + if (ex.perSide) " · на каждую сторону" else "",
                                        color = AppColors.Muted, fontSize = 12.sp,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Column(
                Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PrimaryButton(
                    "Начать", onClick = onStart, modifier = Modifier.fillMaxWidth().testTag(POST_RUN_START_TAG),
                    color = IntervalColors.ExercisesButton,
                )
                GhostButton("Пропустить всё", onClick = onSkipAll, modifier = Modifier.fillMaxWidth().testTag(POST_RUN_SKIP_ALL_TAG))
            }
        }
    }
}

/** Выключатели «Упражнения после бега» и «Растяжка после бега» (Настройки и редактор). */
@Composable
fun PostRunToggles() {
    val context = LocalContext.current
    val settings = rememberPostRunSettings()
    ToggleRow("Упражнения после бега", settings.exercisesOn, POST_RUN_TOGGLE_EX_TAG) { on ->
        PostRunStore.update(context) { it.copy(exercisesOn = on) }
    }
    ToggleRow("Растяжка после бега", settings.stretchOn, POST_RUN_TOGGLE_STRETCH_TAG) { on ->
        PostRunStore.update(context) { it.copy(stretchOn = on) }
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, tag: String, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Switch, onValueChange = onChange).testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun Mini(text: String, tag: String, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier
            .size(36.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(AppColors.Surface2)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics { contentDescription = label }
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) { Text(text, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = if (enabled) AppColors.Text else AppColors.Muted.copy(alpha = 0.4f)) }
}

@Composable
private fun Stepper(label: String, value: String, tag: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Mini("−", "${tag}_minus", "$label: меньше", onClick = onMinus)
        Text(value, Modifier.widthIn(min = 40.dp).testTag(tag), fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
        Mini("+", "${tag}_plus", "$label: больше", onClick = onPlus)
    }
}

/**
 * Строка упражнения в редакторе. Помещается на экране 360 dp при названии в две строки: слева ручка для
 * перетаскивания (жест «зажать и тащить» — на зоне захвата поверх неё), в середине название и под ним «− 15 + раз», справа ✕.
 */
@Composable
private fun ExerciseRow(
    e: CustomExercise,
    section: PostRunSection,
    modifier: Modifier,
    lifted: Boolean,
    update: ((CustomSet) -> CustomSet) -> Unit,
) {
    val step = if (e.counted) 1 else 5
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (lifted) AppColors.Surface2 else AppColors.Surface)
            .padding(start = 4.dp, end = 10.dp, top = 8.dp, bottom = 8.dp).testTag(postRunRowTag(e.id)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Только значок: сам жест — на зоне захвата поверх него (см. обёртку строки в списке).
        Box(Modifier.size(width = HANDLE_WIDTH - 4.dp, height = 56.dp), contentAlignment = Alignment.Center) {
            Text("≡", fontSize = 22.sp, color = AppColors.Muted)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(e.name.cap(), fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Mini("−", postRunMinusTag(e.id), "Меньше") { update { c -> PostRun.changeAmount(c, e.id, -step, section) } }
                Text(
                    if (e.counted) "${e.amount}" else formatClock(e.amount),
                    Modifier.widthIn(min = 34.dp),
                    fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center,
                )
                Mini("+", postRunPlusTag(e.id), "Больше") { update { c -> PostRun.changeAmount(c, e.id, step, section) } }
                // Тап по единице меняет её: «раз» ⇄ «сек».
                Text(
                    if (e.counted) "раз" else "сек",
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(AppColors.Surface2)
                        .clickable(role = Role.Button, onClickLabel = "Сменить: повторы или секунды") {
                            update { c -> PostRun.toggleUnit(c, e.id, section) }
                        }
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                        .testTag(postRunUnitTag(e.id)),
                    fontSize = 13.sp, fontWeight = FontWeight.Bold,
                )
            }
        }
        Mini("✕", postRunRemoveTag(e.id), "Убрать") { update { c -> PostRun.remove(c, e.id, section) } }
    }
}

/**
 * Редактор «Упражнения после бега»: набор для каждого комплекса плана («Круговая», «Упражнения для колен»).
 * Три части в порядке выполнения — «1. Круги», «2. После кругов», «3. Растяжка»; в каждой: «+ Добавить упражнение»
 * из библиотеки зала (сначала без тренажёра), ✕, «− +», перестановка — зажать ручку слева и перетащить.
 * Правки сохраняются сразу и считаются от самого свежего состояния ([onChange] получает правку, а не готовый
 * результат). «Вернуть стандартный» — прежний комплекс с его прогрессией.
 */
@Composable
fun PostRunEditorScreen(
    set: ExerciseSet,
    onSelectSet: (ExerciseSet) -> Unit,
    standard: ExerciseSession,
    settings: PostRunSettings,
    catalog: Collection<CatalogExercise>,
    onChange: ((PostRunSettings) -> PostRunSettings) -> Unit,
    onBack: () -> Unit,
    /** Выключатели упражнений и растяжки (в приложении — [PostRunToggles]). */
    toggles: @Composable () -> Unit = { PostRunToggles() },
) {
    val current = PostRun.editable(standard, settings, set)
    fun update(f: (CustomSet) -> CustomSet) = onChange { s -> s.withCustom(set, f(PostRun.editable(standard, s, set))) }

    // Куда добавляем из библиотеки (имя части); null — выбор закрыт.
    var pickingName by rememberSaveable { mutableStateOf<String?>(null) }
    val picking = PostRunSection.entries.firstOrNull { it.name == pickingName }
    val listState = rememberLazyListState()

    if (picking != null) {
        ExercisePickScreen(
            catalog = catalog,
            taken = current.rows(picking).map { it.id }.toSet(),
            stretchFirst = picking == PostRunSection.STRETCH,
            onPick = { ex ->
                update { c -> PostRun.add(c, ex, picking) }
                pickingName = null
            },
            onClose = { pickingName = null },
        )
        return
    }

    val reorder = remember(listState) { GymReorderState(listState) }
    val circuit = remember(current.circuit) { mutableStateListOf(*current.circuit.toTypedArray()) }
    val after = remember(current.finishers) { mutableStateListOf(*current.finishers.toTypedArray()) }
    val stretch = remember(current.stretch) { mutableStateListOf(*current.stretch.orEmpty().toTypedArray()) }

    fun LazyListScope.section(sec: PostRunSection, number: Int, order: SnapshotStateList<CustomExercise>, on: Boolean, offNote: String) {
        item(key = "title_${sec.name}") { SectionHeader(PostRun.sectionTitle(sec, number, current.rounds), postRunHeaderTag(sec)) }
        if (!on) {
            item(key = "off_${sec.name}") {
                Text(offNote, Modifier.fillMaxWidth().testTag(postRunOffTag(sec)), color = AppColors.Muted, fontSize = 13.sp)
            }
            return
        }
        if (sec == PostRunSection.CIRCUIT) {
            item(key = "rounds") {
                SoftBox {
                    Stepper("Кругов", "${current.rounds}", POST_RUN_ROUNDS_TAG,
                        onMinus = { update { c -> PostRun.setRounds(c, c.rounds - 1) } },
                        onPlus = { update { c -> PostRun.setRounds(c, c.rounds + 1) } })
                    Stepper("Отдых между кругами", if (current.restSec == 0) "нет" else formatClock(current.restSec), POST_RUN_REST_TAG,
                        onMinus = { update { c -> PostRun.setRest(c, c.restSec - 15) } },
                        onPlus = { update { c -> PostRun.setRest(c, c.restSec + 15) } })
                }
            }
        }
        items(order, key = { "${sec.name}:${it.id}" }) { e ->
            val key = "${sec.name}:${e.id}"
            val handle = Modifier.dragToReorder(
                reorder, key, enabled = true,
                canSwapWith = { (it as? String)?.startsWith(sec.name + ":") == true },
                onSwap = { target ->
                    val from = order.indexOfFirst { it.id == e.id }
                    val to = order.indexOfFirst { "${sec.name}:${it.id}" == target }
                    if (from >= 0 && to >= 0 && from != to) order.add(to, order.removeAt(from))
                },
                // Отпустила — записываем новое место; запись идёт от свежего состояния набора.
                onEnd = {
                    val to = order.indexOfFirst { it.id == e.id }
                    val from = current.rows(sec).indexOfFirst { it.id == e.id }
                    if (to >= 0 && to != from) update { c -> PostRun.moveTo(c, sec, e.id, to) }
                },
                onCancel = {
                    order.clear()
                    order.addAll(current.rows(sec))
                },
            )
            Box(if (reorder.draggingKey == key) Modifier.zIndex(1f) else Modifier.animateItem()) {
                ExerciseRow(e, sec, Modifier.liftWhenDragged(reorder, key), lifted = reorder.draggingKey == key, update = ::update)
                // Зона захвата — поверх значка «≡», но в неподвижной обёртке строки, а не в поднятой карточке:
                // [GymReorderState] считает положение пальца от места строки в списке (как на экранах зала, где жест
                // висит на обёртке). Внутри карточки, которая сама едет за пальцем, координаты «убегали» бы вместе
                // с ней — карточка шла бы за пальцем вполовину и дрожала (повторное ревью, пункт 3).
                Box(Modifier.matchParentSize()) {
                    Box(
                        Modifier
                            .width(HANDLE_WIDTH)
                            .fillMaxHeight()
                            .then(handle)
                            .semantics { contentDescription = "Зажми и перетащи, чтобы поменять порядок" }
                            .testTag(postRunHandleTag(e.id)),
                    )
                }
            }
        }
        item(key = "add_${sec.name}") {
            GhostButton("+ Добавить упражнение", onClick = { pickingName = sec.name }, modifier = Modifier.fillMaxWidth().testTag(postRunAddTag(sec)))
        }
    }

    Surface(Modifier.fillMaxSize(), color = AppColors.Bg) {
        Column(Modifier.fillMaxSize()) {
            TopBar("Упражнения после бега", onBack = onBack)
            LazyColumn(
                Modifier.fillMaxSize().testTag(POST_RUN_LIST_TAG),
                state = listState,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item(key = "sets") {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExerciseSet.entries.forEach { s ->
                            val selected = s == set
                            Text(
                                s.label(),
                                Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(if (selected) IntervalColors.ExercisesButton else AppColors.Surface)
                                    .clickable(role = Role.Tab) { onSelectSet(s) }
                                    .padding(vertical = 10.dp, horizontal = 8.dp)
                                    .testTag("post_run_set_${s.name}"),
                                color = if (selected) Color.White else AppColors.Text,
                                fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
                item(key = "hint") {
                    Text(
                        (if (settings.isCustom(set)) "Твой набор: числа ставишь ты, прогрессия стандартного по нему не идёт. "
                        else "Стандартный комплекс. Поменяй что угодно — он станет твоим набором. ") +
                            "Порядок после бега всегда один: круги → после кругов → растяжка.",
                        color = AppColors.Muted, fontSize = 13.sp,
                    )
                }
                item(key = "toggles") { SoftBox { toggles() } }
                val exercisesOff = "Упражнения после бега выключены — включи выше, чтобы они были."
                section(PostRunSection.CIRCUIT, 1, circuit, settings.exercisesOn, exercisesOff)
                section(PostRunSection.AFTER, 2, after, settings.exercisesOn, exercisesOff)
                section(PostRunSection.STRETCH, 3, stretch, settings.stretchOn, "Растяжка после бега выключена — включи выше, чтобы она была.")
                item(key = "restore") {
                    GhostButton(
                        "Вернуть стандартный",
                        onClick = { onChange { it.restored(set) } },
                        enabled = settings.isCustom(set),
                        modifier = Modifier.fillMaxWidth().testTag(POST_RUN_RESTORE_TAG),
                    )
                }
            }
        }
    }
}

/**
 * Выбор упражнения из библиотеки зала: поиск, «Только без тренажёра» (включено), сначала без тренажёра;
 * для части «Растяжка» ([stretchFirst]) — сначала упражнения группы «Растяжка».
 */
@Composable
private fun ExercisePickScreen(
    catalog: Collection<CatalogExercise>,
    taken: Set<String>,
    stretchFirst: Boolean,
    onPick: (CatalogExercise) -> Unit,
    onClose: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var noMachineOnly by rememberSaveable { mutableStateOf(true) }
    val found = remember(catalog, query, noMachineOnly, taken, stretchFirst) {
        PostRun.pick(catalog, query, noMachineOnly, stretchFirst).filter { it.id !in taken }.take(PICK_LIMIT)
    }
    // Экран поверх редактора (не диалог: в отдельном окне поле поиска сразу брало фокус и поднимало клавиатуру).
    BackHandler(onBack = onClose)
    Surface(Modifier.fillMaxSize(), color = AppColors.Bg) {
        Column(Modifier.fillMaxSize()) {
            TopBar("Добавить упражнение", onBack = onClose)
            Column(Modifier.weight(1f).padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, singleLine = true,
                    placeholder = { Text("Поиск") },
                    modifier = Modifier.fillMaxWidth().testTag(POST_RUN_PICK_SEARCH_TAG),
                )
                ToggleRow("Только без тренажёра", noMachineOnly, "post_run_pick_no_machine") { noMachineOnly = it }
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(found, key = { it.id }) { ex ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(AppColors.Surface)
                                .clickable(role = Role.Button) { onPick(ex) }
                                .padding(horizontal = 12.dp, vertical = 9.dp)
                                .testTag(postRunPickTag(ex.id)),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (ex.imageId != null) ExerciseThumb(ex.imageId, ex.muscle, Modifier.size(44.dp), corner = 12.dp)
                            Column(Modifier.weight(1f)) {
                                Text(ex.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                val d = ex.details
                                Text(
                                    if (d != null) "${d.group} · ${d.equipment}" else "своё упражнение",
                                    color = AppColors.Muted, fontSize = 12.sp,
                                )
                            }
                        }
                    }
                    if (found.isEmpty()) {
                        item { Text("Ничего не нашлось. Попробуй выключить «Только без тренажёра».", color = AppColors.Muted, fontSize = 13.sp) }
                    }
                }
            }
        }
    }
}

private const val PICK_LIMIT = 80
private val HANDLE_WIDTH = 36.dp

/** Редактор, привязанный к хранилищу, прогрессу стандартных комплексов и каталогу зала. */
@Composable
fun PostRunEditorRoute(initialSet: ExerciseSet, repository: Repository, gymRepository: GymRepository, onBack: () -> Unit) {
    val context = LocalContext.current
    val settings = rememberPostRunSettings()
    var setName by rememberSaveable { mutableStateOf(initialSet.name) }
    val set = ExerciseSet.entries.firstOrNull { it.name == setName } ?: initialSet
    // Пара «комплекс → его стандартный набор»: пока после смены вкладки не догрузился новый, редактор не рисуется.
    val standard by produceState<Pair<ExerciseSet, ExerciseSession>?>(null, set) { value = set to Exercises.session(repository.exerciseProgress(set)) }
    val catalog by produceState<Collection<CatalogExercise>>(emptyList()) {
        gymRepository.ensureSeeded()
        value = gymRepository.catalog().values
    }
    val s = standard?.takeIf { it.first == set }?.second ?: return
    PostRunEditorScreen(
        set = set,
        onSelectSet = { setName = it.name },
        standard = s,
        settings = settings,
        catalog = catalog,
        onChange = { change -> PostRunStore.update(context, change) },
        onBack = onBack,
    )
}
