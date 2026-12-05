package com.olesya.intervalrun.ui.gym

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.olesya.intervalrun.domain.gym.CatalogExercise
import com.olesya.intervalrun.domain.gym.ExerciseKind
import com.olesya.intervalrun.domain.gym.ExercisePicker
import com.olesya.intervalrun.domain.gym.GymProgram
import com.olesya.intervalrun.domain.gym.GymRules
import com.olesya.intervalrun.domain.gym.MuscleGroup
import com.olesya.intervalrun.domain.gym.PlanItem
import com.olesya.intervalrun.domain.gym.PlanSection
import com.olesya.intervalrun.domain.gym.ProgramEdit
import com.olesya.intervalrun.domain.gym.TargetGroup
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import com.olesya.intervalrun.domain.plan.moveAmongMovable
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.GhostButton
import com.olesya.intervalrun.ui.theme.GymColors
import com.olesya.intervalrun.ui.theme.SegmentedOption
import com.olesya.intervalrun.ui.theme.TopBar
import kotlinx.coroutines.launch

fun gymProgramTag(id: String) = "gym_program_$id"
fun gymEditRowTag(section: PlanSection, i: Int) = "gym_edit_${section.name}_$i"
fun gymEditDeleteTag(section: PlanSection, i: Int) = "gym_edit_delete_${section.name}_$i"
fun gymEditAddTag(section: PlanSection) = "gym_edit_add_${section.name}"
fun gymPickTag(id: String) = "gym_pick_$id"
fun gymKindTag(kind: ExerciseKind) = "gym_kind_${kind.name}"
const val GYM_EDIT_LIST_TAG = "gym_edit_list"
const val GYM_RESTORE_TAG = "gym_restore"
const val GYM_RESTORE_CONFIRM_TAG = "gym_restore_confirm"
const val GYM_ITEM_SAVE_TAG = "gym_item_save"
const val GYM_SEARCH_TAG = "gym_search"
const val GYM_PICK_LIST_TAG = "gym_pick_list"
fun gymGroupChipTag(group: String?) = "gym_group_${group ?: "all"}"
fun gymEquipmentChipTag(e: String?) = "gym_equipment_${e ?: "all"}"
const val GYM_CREATE_TAG = "gym_create"
const val GYM_CREATE_SAVE_TAG = "gym_create_save"
const val GYM_UNDO_TAG = "gym_undo"
/** Ряд фильтра инвентаря в выборе упражнения (первым — «Без тренажёров»). */
const val GYM_EQUIPMENT_ROW_TAG = "gym_equipment_row"
fun gymTargetTag(t: TargetGroup) = "gym_target_${t.name}"
const val GYM_DELETE_PROGRAM_TAG = "gym_delete_program"
const val GYM_DELETE_PROGRAM_CONFIRM_TAG = "gym_delete_program_confirm"
const val GYM_NEW_PROGRAM_TAG = "gym_new_program"
const val GYM_NEW_PROGRAM_NAME_TAG = "gym_new_program_name"
const val GYM_NEW_PROGRAM_SAVE_TAG = "gym_new_program_save"

/** «Новая программа»: название (пустое — нельзя сохранить). */
@Composable
fun NewProgramDialog(onDismiss: () -> Unit, onCreate: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    val valid = ProgramEdit.programName(name) != null
    GymSheet(
        onDismissRequest = onDismiss,
        title = "Новая программа",
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(
                    name, "Название", GYM_NEW_PROGRAM_NAME_TAG, KeyboardType.Text,
                    { name = it.take(ProgramEdit.MAX_PROGRAM_NAME) }, placeholder = "Например, «Спина и плечи»",
                )
                Text(
                    "Дальше — упражнения и группа мышц в редакторе программы.",
                    fontSize = 12.sp, color = AppColors.Muted,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { ProgramEdit.programName(name)?.let(onCreate) },
                enabled = valid,
                modifier = Modifier.testTag(GYM_NEW_PROGRAM_SAVE_TAG),
            ) { Text("Создать") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

/**
 * Выбор групп мышц программы (можно несколько; «Всё тело» — отдельно, см. [TargetGroup.toggle]) —
 * по первой выбранной рисуется силуэт на карточке.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun TargetPicker(selected: List<TargetGroup>, onPick: (TargetGroup) -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        TargetGroup.PICKER.forEach { t ->
            val on = t in selected
            Text(
                t.label,
                Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (on) GymColors.Indigo else AppColors.Surface)
                    .toggleable(value = on, role = Role.Checkbox) { onPick(t) }
                    .testTag(gymTargetTag(t))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                color = if (on) androidx.compose.ui.graphics.Color.White else AppColors.Text,
                fontSize = 14.sp,
                fontWeight = if (on) FontWeight.ExtraBold else FontWeight.SemiBold,
            )
        }
    }
}

/** Список программ — вход в редактор; «+ Новая программа» в конце. */
@Composable
fun GymProgramsScreen(
    programs: List<GymProgram>,
    catalog: Map<String, CatalogExercise>,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    /** Создать программу с этим названием (вызывающий создаёт и открывает редактор). */
    onCreate: (String) -> Unit = {},
) {
    var askName by rememberSaveable { mutableStateOf(false) }
    Surface(Modifier.fillMaxSize(), color = AppColors.Bg) {
        Column(Modifier.fillMaxSize()) {
            TopBar("Программы", onBack = onBack)
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(programs, key = { it.id }) { p ->
                    val n = p.items.size
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(AppColors.Surface)
                            .clickable(role = Role.Button, onClickLabel = "Изменить") { onOpen(p.id) }
                            .testTag(gymProgramTag(p.id))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(p.name, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
                        val minutes = GymRules.estimateMinutes(p.items, emptyList(), p.stretch) { catalog[it] }
                        Text("$n ${GymRules.exercisesWord(n)} · ${GymRules.estimateText(minutes)}", fontSize = 13.sp, color = AppColors.Muted)
                        Text(
                            "${TargetGroup.label(TargetGroup.allOf(p))} · " + p.items.take(3).joinToString(", ") { catalog[it.exerciseId]?.name ?: it.exerciseId }
                                .ifEmpty { "пока без упражнений" },
                            fontSize = 12.sp, color = AppColors.Muted, maxLines = 2,
                        )
                    }
                }
                item(key = "new") {
                    GhostButton(
                        "+ Новая программа", onClick = { askName = true },
                        modifier = Modifier.fillMaxWidth().testTag(GYM_NEW_PROGRAM_TAG),
                        borderColor = GymColors.Indigo.copy(alpha = 0.6f),
                    )
                }
            }
        }
    }
    if (askName) NewProgramDialog(onDismiss = { askName = false }, onCreate = { askName = false; onCreate(it) })
}

/**
 * Редактор программы: упражнения (перетаскивание, правка, удаление с «Вернуть»), несколько групп мышц,
 * «+ упражнение» из каталога с поиском и своим упражнением, «Вернуть исходную». Каждая правка сразу
 * уходит в [onChange] (вызывающий записывает в базу).
 */
@Composable
fun GymProgramEditScreen(
    program: GymProgram,
    catalogIn: Map<String, CatalogExercise>,
    onBack: () -> Unit,
    onChange: (GymProgram) -> Unit,
    onRestore: () -> Unit,
    onCreateExercise: (CatalogExercise) -> Unit,
    onWeightStep: (exerciseId: String, step: Double) -> Unit,
    nowMs: () -> Long = System::currentTimeMillis,
    /** Группы мышц изменены (можно несколько; силуэт на карточке — по первой). */
    onTargets: (List<TargetGroup>) -> Unit = {},
    /** Удалить свою программу; null — программа заложенная (у неё «Вернуть исходную»). */
    onDelete: (() -> Unit)? = null,
    /** Тап по строке — карточка упражнения (картинка, техника, история); null — сразу правка строки. */
    onOpenExercise: ((exerciseId: String) -> Unit)? = null,
    /** С карточки нажато «Изменить в программе»: открыть правку строки этого упражнения. */
    editExerciseId: String? = null,
    onEditHandled: () -> Unit = {},
    /** Потолок веса упражнения (во всех программах); null — без потолка. */
    onMaxWeight: (exerciseId: String, max: Double?) -> Unit = { _, _ -> },
) {
    // Текущая версия: правки видны сразу, не дожидаясь базы; новая версия из базы её заменяет.
    // Одно состояние на весь экран (на него ссылается «Вернуть» в снекбаре), синхронизируется с базой.
    var current by remember { mutableStateOf(program) }
    LaunchedEffect(program) { current = program }
    // Своё упражнение видно сразу, ещё до того, как каталог перечитается из базы.
    var created by remember { mutableStateOf(emptyMap<String, CatalogExercise>()) }
    val catalog = catalogIn + created
    fun change(p: GymProgram) {
        current = p
        onChange(p)
    }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val reorder = remember(listState) { GymReorderState(listState) }
    val mainOrder = remember(current.items) { mutableStateListOf(*current.items.toTypedArray()) }

    var editing by remember { mutableStateOf<Pair<PlanSection, Int>?>(null) }
    LaunchedEffect(editExerciseId) {
        val exId = editExerciseId ?: return@LaunchedEffect
        val i = current.items.indexOfFirst { it.exerciseId == exId }
        editing = if (i >= 0) PlanSection.MAIN to i else null
        onEditHandled()
    }
    var addingTo by rememberSaveable { mutableStateOf<PlanSection?>(null) }
    var creatingFor by rememberSaveable { mutableStateOf<PlanSection?>(null) }
    var askRestore by rememberSaveable { mutableStateOf(false) }
    var askDeleteProgram by rememberSaveable { mutableStateOf(false) }

    fun delete(section: PlanSection, index: Int) {
        val removed = ProgramEdit.section(current, section).getOrNull(index) ?: return
        change(ProgramEdit.remove(current, section, index))
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val name = catalog[removed.exerciseId]?.name ?: removed.exerciseId
            val r = snackbar.showSnackbar("Удалено: $name", actionLabel = "Вернуть", duration = SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) change(ProgramEdit.insert(current, section, index, removed))
        }
    }

    fun LazyListScope.section(sec: PlanSection, title: String, order: SnapshotStateList<PlanItem>) {
        item(key = "title_${sec.name}") { EditSectionTitle(title) }
        val keys = planRowKeys(sec, order)
        itemsIndexed(order, key = { i, _ -> keys[i] }) { i, item ->
            val key = keys[i]
            Box(
                (if (reorder.draggingKey == key) Modifier.zIndex(1f) else Modifier.animateItem()).dragToReorder(
                    reorder, key, enabled = true,
                    canSwapWith = { (it as? String)?.startsWith(sec.name + ":") == true },
                    onSwap = { target ->
                        val now = planRowKeys(sec, order)
                        val from = now.indexOf(key)
                        val to = now.indexOf(target)
                        if (from >= 0 && to >= 0) {
                            val moved = moveAmongMovable(order.toList(), from, to) { true }
                            moved.forEachIndexed { j, e -> if (order[j] != e) order[j] = e }
                        }
                    },
                    onEnd = {
                        val persisted = ProgramEdit.section(current, sec)
                        val from = planRowKeys(sec, persisted).indexOf(key)
                        val to = planRowKeys(sec, order).indexOf(key)
                        if (from >= 0 && to >= 0 && from != to) change(ProgramEdit.move(current, sec, from, to))
                    },
                    onCancel = { order.clear(); order.addAll(ProgramEdit.section(current, sec)) },
                ),
            ) {
                EditRow(
                    item, catalog[item.exerciseId],
                    onClick = {
                        if (!reorder.clickSuppressed()) {
                            val open = onOpenExercise
                            if (open != null) open(item.exerciseId) else editing = sec to i
                        }
                    },
                    onDelete = { delete(sec, i) },
                    modifier = Modifier.liftWhenDragged(reorder, key).testTag(gymEditRowTag(sec, i)),
                    deleteTag = gymEditDeleteTag(sec, i),
                )
            }
        }
        item(key = "add_${sec.name}") {
            GhostButton(
                "+ упражнение", onClick = { addingTo = sec },
                modifier = Modifier.fillMaxWidth().testTag(gymEditAddTag(sec)),
                borderColor = GymColors.Indigo.copy(alpha = 0.6f),
            )
        }
    }

    Surface(Modifier.fillMaxSize(), color = AppColors.Bg) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                TopBar(current.name, onBack = onBack)
                Text(
                    "Зажми упражнение, чтобы переставить; нажми — чтобы изменить",
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    color = AppColors.Muted, fontSize = 12.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                LazyColumn(
                    Modifier.fillMaxWidth().weight(1f).testTag(GYM_EDIT_LIST_TAG),
                    state = listState,
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 80.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(key = "target") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            EditSectionTitle("Группы мышц")
                            TargetPicker(TargetGroup.allOf(current)) { t ->
                                val next = TargetGroup.toggle(TargetGroup.allOf(current), t)
                                current = current.copy(targets = next)
                                onTargets(next)
                            }
                        }
                    }
                    section(PlanSection.MAIN, "Упражнения", mainOrder)
                    if (current.stretch.isNotEmpty()) {
                        item(key = "stretch") {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                EditSectionTitle("Растяжка")
                                current.stretch.forEach {
                                    Text("${it.name} · ${it.seconds} с", fontSize = 13.sp, color = AppColors.Muted)
                                }
                            }
                        }
                    }
                    item(key = "restore") {
                        if (onDelete != null) {
                            GhostButton(
                                "Удалить программу", onClick = { askDeleteProgram = true },
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag(GYM_DELETE_PROGRAM_TAG),
                                contentColor = AppColors.Worse,
                            )
                        } else {
                            GhostButton(
                                "Вернуть исходную", onClick = { askRestore = true },
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag(GYM_RESTORE_TAG),
                                contentColor = AppColors.Worse,
                            )
                        }
                    }
                }
            }
            SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(16.dp)) { data ->
                androidx.compose.material3.Snackbar(
                    action = {
                        data.visuals.actionLabel?.let { label ->
                            TextButton(onClick = { data.performAction() }, modifier = Modifier.testTag(GYM_UNDO_TAG)) { Text(label) }
                        }
                    },
                ) { Text(data.visuals.message) }
            }
        }
    }

    editing?.let { (sec, i) ->
        val item = ProgramEdit.section(current, sec).getOrNull(i)
        if (item == null) {
            editing = null
        } else {
            EditItemDialog(
                item, catalog[item.exerciseId],
                onDismiss = { editing = null },
                onSave = { edited, step, max ->
                    editing = null
                    if (step != null && step != catalog[item.exerciseId]?.weightStep) onWeightStep(item.exerciseId, step)
                    if (max != null && max.value != catalog[item.exerciseId]?.maxWeight) onMaxWeight(item.exerciseId, max.value)
                    if (edited != item) change(ProgramEdit.replace(current, sec, i, edited))
                },
            )
        }
    }

    addingTo?.let { sec ->
        PickExerciseDialog(
            catalog.values,
            inProgram = current.items.map { it.exerciseId }.toSet(),
            onDismiss = { addingTo = null },
            onPick = { ex ->
                addingTo = null
                change(ProgramEdit.insert(current, sec, Int.MAX_VALUE, ProgramEdit.newItem(ex)))
                editing = sec to ProgramEdit.section(current, sec).lastIndex
            },
            onCreate = { addingTo = null; creatingFor = sec },
        )
    }

    creatingFor?.let { sec ->
        CreateExerciseDialog(
            onDismiss = { creatingFor = null },
            onCreate = { name, kind, step, muscle ->
                val ex = ProgramEdit.customExercise(name, kind, step, muscle, nowMs())
                if (ex != null) {
                    creatingFor = null
                    created = created + (ex.id to ex)
                    onCreateExercise(ex)
                    change(ProgramEdit.insert(current, sec, Int.MAX_VALUE, ProgramEdit.newItem(ex)))
                    editing = sec to ProgramEdit.section(current, sec).lastIndex
                }
            },
        )
    }

    if (askDeleteProgram && onDelete != null) {
        AlertDialog(
            onDismissRequest = { askDeleteProgram = false },
            title = { Text("Удалить программу?") },
            text = { Text("«${current.name}» пропадёт из карусели и списка. Тренировки по ней останутся в истории.") },
            confirmButton = {
                TextButton(onClick = { askDeleteProgram = false; onDelete() }, modifier = Modifier.testTag(GYM_DELETE_PROGRAM_CONFIRM_TAG)) {
                    Text("Удалить", color = AppColors.Worse)
                }
            },
            dismissButton = { TextButton(onClick = { askDeleteProgram = false }) { Text("Отмена") } },
        )
    }

    if (askRestore) {
        AlertDialog(
            onDismissRequest = { askRestore = false },
            title = { Text("Вернуть исходную?") },
            text = { Text("Программа станет такой, как была заложена: твои правки в ней пропадут. История тренировок останется.") },
            confirmButton = {
                TextButton(onClick = { askRestore = false; onRestore() }, modifier = Modifier.testTag(GYM_RESTORE_CONFIRM_TAG)) { Text("Вернуть") }
            },
            dismissButton = { TextButton(onClick = { askRestore = false }) { Text("Отмена") } },
        )
    }
}

@Composable
private fun EditSectionTitle(text: String) {
    Text(
        text.uppercase(),
        Modifier.padding(start = 4.dp, top = 8.dp, bottom = 2.dp),
        fontSize = 12.sp, letterSpacing = 0.7.sp, color = AppColors.Muted, fontWeight = FontWeight.SemiBold,
    )
}

/** «3 × 12 × 22,5 кг · отдых 90 с». */
internal fun editRowText(item: PlanItem, ex: CatalogExercise?): String {
    val rest = item.restSec ?: ex?.restSec ?: CatalogExercise.DEFAULT_REST_SEC
    return "${GymRules.planText(item)} · отдых $rest с"
}

@Composable
private fun EditRow(
    item: PlanItem,
    ex: CatalogExercise?,
    onClick: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier,
    deleteTag: String,
) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(AppColors.Surface)
            .clickable(role = Role.Button, onClickLabel = "Изменить", onClick = onClick)
            .padding(start = 8.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ExerciseThumb(ex?.imageId, ex?.muscle ?: MuscleGroup.CORE, Modifier.size(48.dp))
        Column(Modifier.weight(1f)) {
            Text(ex?.name ?: item.exerciseId, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 17.sp)
            Text(editRowText(item, ex), fontSize = 12.sp, color = AppColors.Muted)
        }
        IconButton(onClick = onDelete, modifier = Modifier.size(44.dp).testTag(deleteTag)) {
            Icon(Icons.Filled.Delete, contentDescription = "Удалить", tint = AppColors.Worse, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = GymColors.Indigo,
    unfocusedBorderColor = AppColors.Line,
    focusedLabelColor = GymColors.Indigo,
    cursorColor = GymColors.Indigo,
)

@Composable
private fun Field(value: String, label: String, tag: String, type: KeyboardType, onChange: (String) -> Unit, placeholder: String? = null) {
    OutlinedTextField(
        value, onChange,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = type),
        colors = fieldColors(),
        modifier = Modifier.fillMaxWidth().testTag(tag),
    )
}

fun gymFieldTag(name: String) = "gym_field_$name"

/** Правка строки: подходы, повторы или секунды, вес, отдых, шаг веса (у упражнения во всех программах). */
@Composable
private fun EditItemDialog(
    item: PlanItem,
    ex: CatalogExercise?,
    onDismiss: () -> Unit,
    /** Строка, шаг веса и потолок ([MaxWeight] null — у упражнения без веса не меняется). */
    onSave: (PlanItem, Double?, MaxWeight?) -> Unit,
) {
    val kind = ex?.kind ?: when {
        item.seconds != null -> ExerciseKind.TIMED
        item.weight != null -> ExerciseKind.WEIGHTED
        else -> ExerciseKind.BODYWEIGHT
    }
    var sets by rememberSaveable { mutableStateOf(item.sets.toString()) }
    var amount by rememberSaveable { mutableStateOf(((if (kind == ExerciseKind.TIMED) item.seconds else item.reps) ?: 0).toString()) }
    var weight by rememberSaveable { mutableStateOf(item.weight?.let { GymRules.formatWeight(it) } ?: "") }
    var rest by rememberSaveable { mutableStateOf(item.restSec?.toString() ?: "") }
    var step by rememberSaveable { mutableStateOf(ex?.weightStep?.let { GymRules.formatWeight(it) } ?: "") }
    var maxText by rememberSaveable { mutableStateOf(ex?.maxWeight?.let { GymRules.formatWeight(it) } ?: "") }
    val edited = ProgramEdit.edited(item, kind, sets, amount, weight, rest)
    val stepValue = if (kind == ExerciseKind.WEIGHTED) ProgramEdit.parseStep(step) else null
    val maxValue = if (kind == ExerciseKind.WEIGHTED) parseMaxWeight(maxText) else null
    val valid = edited != null && (kind != ExerciseKind.WEIGHTED || (stepValue != null && maxValue != null))
    GymSheet(
        onDismissRequest = onDismiss,
        title = ex?.name ?: item.exerciseId,
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(sets, "Подходы", gymFieldTag("sets"), KeyboardType.Number, { sets = it })
                Field(
                    amount, if (kind == ExerciseKind.TIMED) "Секунды" else "Повторы", gymFieldTag("amount"),
                    KeyboardType.Number, { amount = it },
                )
                if (kind == ExerciseKind.WEIGHTED) {
                    Field(weight, "Вес, кг (на одну гантель)", gymFieldTag("weight"), KeyboardType.Decimal, { weight = it })
                }
                Field(
                    rest, "Отдых, с", gymFieldTag("rest"), KeyboardType.Number, { rest = it },
                    placeholder = "по умолчанию ${ex?.restSec ?: CatalogExercise.DEFAULT_REST_SEC}",
                )
                if (kind == ExerciseKind.WEIGHTED) {
                    Field(step, "Шаг прибавки, кг", gymFieldTag("step"), KeyboardType.Decimal, { step = it })
                    Field(maxText, "Макс. вес, кг", gymFieldTag("max"), KeyboardType.Decimal, { maxText = it }, placeholder = "нет потолка")
                    Text(
                        "Шаг и макс. вес — у упражнения во всех программах. Дойдёт до макс. веса — дальше растут повторы, потом подходы",
                        fontSize = 12.sp, color = AppColors.Muted,
                    )
                }
                if (!valid) Text("Проверь числа", color = AppColors.Worse, fontSize = 13.sp)
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (edited != null) onSave(edited, stepValue, maxValue) },
                enabled = valid,
                modifier = Modifier.testTag(GYM_ITEM_SAVE_TAG),
            ) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

/** Потолок веса из поля: [value] null — без потолка. */
data class MaxWeight(val value: Double?)

/** «Макс. вес»: пусто — без потолка; число больше 0 — потолок; иначе null (ошибка ввода). */
internal fun parseMaxWeight(text: String): MaxWeight? {
    if (text.isBlank()) return MaxWeight(null)
    val v = GymRules.parseWeight(text) ?: return null
    return if (v > 0) MaxWeight(v) else null
}

/**
 * Выбор упражнения из каталога (~400 с библиотекой): поиск по-русски, фильтры по группе мышц и инвентарю,
 * ленивый список с миниатюрами (кэш [ExerciseImages]); «Создать своё» — если нужного нет.
 */
@Composable
private fun PickExerciseDialog(
    catalog: Collection<CatalogExercise>,
    /** Уже есть в программе — серые, второй раз не добавляются (иначе подходы считались бы дважды). */
    inProgram: Set<String>,
    onDismiss: () -> Unit,
    onPick: (CatalogExercise) -> Unit,
    onCreate: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var groupsPicked by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var equipment by rememberSaveable { mutableStateOf<String?>(null) }
    val groups = remember(catalog) { ExercisePicker.groups(catalog) }
    val equipments = remember(catalog) { ExercisePicker.equipment(catalog) }
    val found = remember(catalog, query, groupsPicked, equipment) { ExercisePicker.filter(catalog, query, null, equipment, groupsPicked.toSet()) }
    val listState = rememberLazyListState()
    LaunchedEffect(query, groupsPicked, equipment) { listState.scrollToItem(0) }
    androidx.activity.compose.BackHandler(onBack = onDismiss)
    Surface(Modifier.fillMaxSize(), color = AppColors.Bg) {
        Column(Modifier.fillMaxSize().imePadding()) {
            TopBar("Добавить упражнение", onBack = onDismiss)
            OutlinedTextField(
                query, { query = it },
                label = { Text("Поиск") },
                singleLine = true,
                colors = fieldColors(),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag(GYM_SEARCH_TAG),
            )
            if (groups.isNotEmpty()) {
                // Несколько групп сразу: нажатие добавляет или снимает группу, «Все группы» сбрасывает выбор.
                FilterChips(
                    listOf(null) + groups, groupsPicked.toSet(), all = "Все группы", tag = ::gymGroupChipTag,
                    onPick = { g -> groupsPicked = if (g == null) emptyList() else if (g in groupsPicked) groupsPicked - g else groupsPicked + g },
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            if (equipments.isNotEmpty()) {
                FilterChips(
                    listOf(null) + equipments, setOfNotNull(equipment), all = "Любой инвентарь", tag = ::gymEquipmentChipTag,
                    onPick = { equipment = it }, modifier = Modifier.padding(top = 6.dp).testTag(GYM_EQUIPMENT_ROW_TAG),
                )
            }
            Text(
                pickCountText(found.size),
                Modifier.padding(start = 16.dp, top = 8.dp, bottom = 2.dp),
                fontSize = 12.sp, color = AppColors.Muted,
            )
            LazyColumn(
                Modifier.fillMaxWidth().weight(1f).testTag(GYM_PICK_LIST_TAG),
                state = listState,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(found, key = { it.id }, contentType = { "exercise" }) { ex ->
                    val already = ex.id in inProgram
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .alpha(if (already) 0.45f else 1f)
                            .clip(RoundedCornerShape(12.dp))
                            .then(if (already) Modifier else Modifier.clickable(role = Role.Button) { onPick(ex) })
                            .testTag(gymPickTag(ex.id))
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ExerciseThumb(ex.imageId, ex.muscle, Modifier.size(44.dp), corner = 10.dp)
                        Column(Modifier.weight(1f)) {
                            Text(ex.name, fontSize = 14.sp, fontWeight = FontWeight.Bold, lineHeight = 18.sp)
                            Text(
                                if (already) "уже в программе" else pickSubtitle(ex),
                                fontSize = 12.sp, color = AppColors.Muted, maxLines = 1,
                            )
                        }
                    }
                }
                if (found.isEmpty()) item { Text("Ничего не нашлось", color = AppColors.Muted, fontSize = 13.sp) }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss) { Text("Отмена") }
                TextButton(onClick = onCreate, modifier = Modifier.testTag(GYM_CREATE_TAG)) { Text("Создать своё") }
            }
        }
    }
}

/** Строка чипов фильтра: null — «все» ([all]), подсвечена, пока ничего не выбрано; выбрать можно несколько. */
@Composable
private fun FilterChips(
    options: List<String?>,
    selected: Set<String>,
    all: String,
    tag: (String?) -> String,
    onPick: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    androidx.compose.foundation.lazy.LazyRow(
        modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        items(options, key = { it ?: "" }) { o ->
            val on = if (o == null) selected.isEmpty() else o in selected
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (on) GymColors.IndigoDark else AppColors.Surface2)
                    .selectable(selected = on, role = Role.Tab) { onPick(o) }
                    .testTag(tag(o))
                    .padding(horizontal = 12.dp, vertical = 7.dp),
            ) {
                Text(
                    o ?: all, fontSize = 13.sp, maxLines = 1,
                    color = if (on) androidx.compose.ui.graphics.Color.White else AppColors.Text,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                )
            }
        }
    }
}

/** Подпись строки выбора: инвентарь (у своих без описания — вид упражнения). */
internal fun pickSubtitle(ex: CatalogExercise): String =
    ex.details?.equipment?.takeIf { it.isNotBlank() } ?: kindText(ex.kind)

internal fun pickCountText(n: Int): String {
    val word = when {
        n % 100 in 11..14 -> "упражнений"
        n % 10 == 1 -> "упражнение"
        n % 10 in 2..4 -> "упражнения"
        else -> "упражнений"
    }
    return "$n $word"
}

internal fun kindText(kind: ExerciseKind) = when (kind) {
    ExerciseKind.WEIGHTED -> "с весом"
    ExerciseKind.BODYWEIGHT -> "без веса"
    ExerciseKind.TIMED -> "на время"
}

private fun muscleText(m: MuscleGroup) = when (m) {
    MuscleGroup.BACK -> "Спина"
    MuscleGroup.CHEST -> "Грудь"
    MuscleGroup.SHOULDERS -> "Плечи"
    MuscleGroup.ARMS -> "Руки"
    MuscleGroup.LEGS -> "Ноги"
    MuscleGroup.GLUTES -> "Ягодицы"
    MuscleGroup.CORE -> "Пресс"
}

/** Своё упражнение: название, вид (с весом / без веса / на время), шаг веса, группа мышц для иконки. */
@Composable
private fun CreateExerciseDialog(
    onDismiss: () -> Unit,
    onCreate: (String, ExerciseKind, Double, MuscleGroup) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf(ExerciseKind.WEIGHTED) }
    var step by rememberSaveable { mutableStateOf("2,5") }
    var muscle by rememberSaveable { mutableStateOf(MuscleGroup.LEGS) }
    val stepValue = if (kind == ExerciseKind.WEIGHTED) ProgramEdit.parseStep(step) else 1.0
    val valid = name.isNotBlank() && stepValue != null
    GymSheet(
        onDismissRequest = onDismiss,
        title = "Своё упражнение",
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(name, "Название", gymFieldTag("name"), KeyboardType.Text, { name = it })
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(AppColors.Surface2).padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    ExerciseKind.entries.forEach { k ->
                        SegmentedOption(
                            kindText(k), k == kind, onClick = { kind = k },
                            modifier = Modifier.weight(1f).testTag(gymKindTag(k)), selectedColor = GymColors.IndigoDark,
                        )
                    }
                }
                if (kind == ExerciseKind.WEIGHTED) {
                    Field(step, "Шаг прибавки, кг", gymFieldTag("new_step"), KeyboardType.Decimal, { step = it })
                }
                Text("Группа мышц (для значка)", fontSize = 12.sp, color = AppColors.Muted)
                MuscleGroup.entries.chunked(4).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        row.forEach { m ->
                            SegmentedOption(
                                muscleText(m), m == muscle, onClick = { muscle = m },
                                modifier = Modifier.weight(1f), selectedColor = GymColors.IndigoDark,
                            )
                        }
                        repeat(4 - row.size) { Box(Modifier.weight(1f)) }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (stepValue != null) onCreate(name, kind, stepValue, muscle) },
                enabled = valid,
                modifier = Modifier.testTag(GYM_CREATE_SAVE_TAG),
            ) { Text("Создать") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

/**
 * Полноэкранная панель поверх экрана (вместо системного диалога: поля ввода в ней удобнее и с клавиатурой).
 * Параметры как у AlertDialog.
 */
@Composable
internal fun GymSheet(
    onDismissRequest: () -> Unit,
    title: String,
    text: @Composable () -> Unit,
    confirmButton: @Composable () -> Unit,
    dismissButton: @Composable () -> Unit,
) {
    androidx.activity.compose.BackHandler(onBack = onDismissRequest)
    Surface(Modifier.fillMaxSize(), color = AppColors.Bg) {
        Column(Modifier.fillMaxSize().imePadding()) {
            TopBar(title, onBack = onDismissRequest)
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            ) { text() }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                dismissButton()
                confirmButton()
            }
        }
    }
}
