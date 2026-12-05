package com.olesya.intervalrun.ui.gym

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.olesya.intervalrun.data.GymRepository
import com.olesya.intervalrun.domain.gym.CatalogExercise
import com.olesya.intervalrun.domain.gym.ExerciseSwap
import com.olesya.intervalrun.domain.gym.GymSet
import com.olesya.intervalrun.domain.gym.SessionPlan
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.GymColors
import com.olesya.intervalrun.ui.theme.GymIcons
import com.olesya.intervalrun.ui.theme.PrimaryButton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

const val GYM_SWAP_TAG = "gym_swap"
fun gymSwapRowTag(index: Int) = "gym_swap_row_$index"
const val GYM_SWAP_SHEET_TAG = "gym_swap_sheet"
const val GYM_SWAP_SEARCH_TAG = "gym_swap_search"
const val GYM_SWAP_PROGRAM_TAG = "gym_swap_program"
const val GYM_SWAP_BLOCKED_TAG = "gym_swap_blocked"
fun gymSwapOptionTag(id: String) = "gym_swap_option_$id"

/** Кнопка «Заменить упражнение» (две круговые стрелки). */
@Composable
fun SwapButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, modifier = modifier.size(40.dp)) {
        Icon(GymIcons.Swap, contentDescription = "Заменить упражнение", tint = GymColors.Indigo, modifier = Modifier.size(22.dp))
    }
}

/**
 * Лист «Заменить упражнение»: альтернативы на ту же группу мышц (с её историей — первыми, потом тот же
 * инвентарь), поиск и «Заменить и в программе». [blocked] — у упражнения уже есть подходы: замена недоступна,
 * лист объясняет почему.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExerciseSwapSheet(
    current: CatalogExercise?,
    currentName: String,
    catalog: Collection<CatalogExercise>,
    withHistory: Set<String>,
    exclude: Set<String>,
    blocked: Boolean,
    onDismiss: () -> Unit,
    onPick: (id: String, alsoProgram: Boolean) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var alsoProgram by rememberSaveable { mutableStateOf(false) }
    val options = remember(current, catalog, withHistory, exclude, query) {
        if (current == null) emptyList() else ExerciseSwap.alternatives(current, catalog, withHistory, exclude, query)
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        modifier = Modifier.testTag(GYM_SWAP_SHEET_TAG),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Заменить упражнение", fontSize = 18.sp, fontWeight = FontWeight.Black)
            Text(currentName, color = AppColors.Muted, fontSize = 13.sp)
            if (blocked) {
                Text(
                    "Подходы уже записаны — заменить нельзя: история и прогресс разъехались бы. " +
                        "Удали подходы этого упражнения, если всё-таки хочешь заменить.",
                    fontSize = 14.sp, modifier = Modifier.testTag(GYM_SWAP_BLOCKED_TAG),
                )
                PrimaryButton("Понятно", onClick = onDismiss, modifier = Modifier.fillMaxWidth(), color = GymColors.IndigoDark)
                return@Column
            }
            Text("Только в этой тренировке: подходы и повторы те же, вес — по истории нового.", color = AppColors.Muted, fontSize = 13.sp)
            OutlinedTextField(
                query, { query = it.take(60) },
                modifier = Modifier.fillMaxWidth().testTag(GYM_SWAP_SEARCH_TAG),
                label = { Text("Поиск") },
                singleLine = true,
            )
            Row(
                Modifier.fillMaxWidth().toggleable(alsoProgram, role = Role.Checkbox) { alsoProgram = it }.testTag(GYM_SWAP_PROGRAM_TAG),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(alsoProgram, onCheckedChange = null, colors = CheckboxDefaults.colors(checkedColor = GymColors.Indigo), modifier = Modifier.padding(8.dp))
                Text("Заменить и в программе", fontSize = 15.sp)
            }
            if (options.isEmpty()) {
                Text("Ничего не нашлось", color = AppColors.Muted, fontSize = 14.sp)
            }
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(options, key = { it.id }) { ex ->
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(AppColors.Surface)
                            .clickable(role = Role.Button, onClickLabel = "Заменить") { onPick(ex.id, alsoProgram) }
                            .testTag(gymSwapOptionTag(ex.id))
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ExerciseThumb(ex.imageId, ex.muscle, Modifier.size(44.dp))
                        Column(Modifier.weight(1f)) {
                            Text(ex.name, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 17.sp)
                            Text(
                                listOfNotNull(
                                    if (ex.id in withHistory) "уже выполнялось" else null,
                                    ex.details?.equipment?.takeIf { it.isNotBlank() },
                                ).joinToString(" · ").ifEmpty { " " },
                                fontSize = 12.sp, color = AppColors.Muted,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Лист замены упражнения [index] идущей тренировки, привязанный к базе; выбор пишется в scope навхоста. */
@Composable
fun ExerciseSwapHost(
    sessionId: Long,
    index: Int,
    plan: SessionPlan,
    sets: List<GymSet>,
    catalog: Map<String, CatalogExercise>,
    repo: GymRepository,
    scope: CoroutineScope,
    onDismiss: () -> Unit,
) {
    val item = plan.all.getOrNull(index)
    if (item == null) {
        // Упражнения на этом месте уже нет (план поменялся) — лист закрывается вне композиции.
        androidx.compose.runtime.LaunchedEffect(Unit) { onDismiss() }
        return
    }
    val withHistory by produceState(emptySet<String>()) { value = repo.exercisesWithHistory() }
    val context = androidx.compose.ui.platform.LocalContext.current
    ExerciseSwapSheet(
        current = catalog[item.exerciseId],
        currentName = catalog[item.exerciseId]?.name ?: item.exerciseId,
        catalog = catalog.values,
        withHistory = withHistory,
        exclude = plan.all.map { it.exerciseId }.toSet(),
        blocked = !ExerciseSwap.canSwap(item.exerciseId, sets),
        onDismiss = onDismiss,
        onPick = { id, also ->
            onDismiss()
            scope.launch {
                if (!repo.swapInSession(sessionId, index, id, also)) {
                    android.widget.Toast.makeText(context, "Не получилось заменить", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        },
    )
}
