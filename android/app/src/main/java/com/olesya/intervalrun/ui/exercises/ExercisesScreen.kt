package com.olesya.intervalrun.ui.exercises

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.olesya.intervalrun.data.Repository
import com.olesya.intervalrun.domain.exercise.ExerciseSession
import com.olesya.intervalrun.domain.exercise.Exercises
import com.olesya.intervalrun.domain.exercise.PostRun
import com.olesya.intervalrun.domain.model.ExerciseSet
import com.olesya.intervalrun.domain.voice.Phrases
import com.olesya.intervalrun.domain.voice.VoiceQueue
import com.olesya.intervalrun.ui.run.formatClock
import com.olesya.intervalrun.ui.theme.IntervalColors
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.GhostButton
import com.olesya.intervalrun.ui.theme.PrimaryButton
import com.olesya.intervalrun.ui.theme.TopBar
import com.olesya.intervalrun.ui.theme.cssGradient
import com.olesya.intervalrun.ui.theme.numbers
import com.olesya.intervalrun.ui.home.label
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

const val EX_DONE_TAG = "ex_done"
const val EX_SKIP_TAG = "ex_skip"
const val EX_FINISH_TAG = "ex_finish"
const val EX_CONFIRM_FINISH_TAG = "ex_confirm_finish"
const val EX_RESULT_TAG = "ex_result"
const val EX_HOME_TAG = "ex_home"
const val EX_TIMER_TAG = "ex_timer"
const val EX_REST_TAG = "ex_rest"
const val EX_REST_SKIP_TAG = "ex_rest_skip"

private const val RESULT_RUNNING = 0
private const val RESULT_COUNTED = 1
private const val RESULT_NOT_COUNTED = 2

private fun String.cap() = replaceFirstChar { it.uppercase() }

private fun amountText(step: Step): String = if (step.timed) formatClock(step.amount) else "${step.amount}"

private fun parseSkipped(csv: String): Set<Int> = csv.split(',').mapNotNull { it.toIntOrNull() }.toSet()

/**
 * Комплекс упражнений. [tick] — одна секунда таймера (в тестах подменяется мгновенной);
 * [say] — очередь голоса; [onBlockDone] вызывается один раз, только если пройдены все круги.
 */
@Composable
fun ExercisesScreen(
    session: ExerciseSession,
    say: (List<String>) -> Unit,
    onBlockDone: suspend () -> Unit,
    onHome: () -> Unit,
    tick: suspend () -> Unit = { delay(1000) },
    /** Системный «Назад» во время комплекса: голос обрывается, даже если она решит продолжить. */
    onStopVoice: () -> Unit = {},
    /** Название комплекса над упражнением («Круговая», «Колено»). */
    setLabel: String? = null,
    /** Комплекс закончен (засчитан или нет): сколько подходов круговой сделано — для плитки на главной. */
    onSetsDone: (Int) -> Unit = {},
    /** После каждого шага: сколько подходов круговой уже сделано (журнал пишется по ходу, не только в конце). */
    onProgress: (Int) -> Unit = {},
    /** Кнопка на экране результата: «На главную» или «К итогу» (комплекс сразу после бега, итог — следующий). */
    doneLabel: String = "На главную",
) {
    val steps = remember(session) { buildSteps(session) }
    var index by rememberSaveable { mutableIntStateOf(0) }
    var skippedCsv by rememberSaveable { mutableStateOf("") }
    var result by rememberSaveable { mutableIntStateOf(RESULT_RUNNING) }
    var finishing by rememberSaveable { mutableStateOf(false) }
    var confirmFinish by rememberSaveable { mutableStateOf(false) }
    // Отдых между кругами: секунд осталось; −1 — не отдых.
    var restLeft by rememberSaveable { mutableIntStateOf(-1) }
    val resting = restLeft >= 0
    val scope = rememberCoroutineScope()
    val skipped = parseSkipped(skippedCsv)
    val running = result == RESULT_RUNNING && !finishing
    val step = steps.getOrNull(index)

    fun finish(counted: Boolean, reached: Int, skippedNow: Set<Int> = skipped) {
        if (finishing || result != RESULT_RUNNING) return
        finishing = true
        restLeft = -1
        onSetsDone(circuitSetsDone(steps, reached, skippedNow))
        scope.launch {
            if (counted) onBlockDone()
            result = if (counted) RESULT_COUNTED else RESULT_NOT_COUNTED
        }
    }

    fun advance(skip: Boolean) {
        if (!running) return
        val newSkipped = if (skip) skipped + index else skipped
        skippedCsv = newSkipped.joinToString(",")
        if (index + 1 >= steps.size) {
            finish(roundsCompleted(steps, steps.size, newSkipped), steps.size, newSkipped)
        } else {
            index += 1
            onProgress(circuitSetsDone(steps, index, newSkipped))
            if (restBefore(steps, index, session.restSec)) restLeft = session.restSec
        }
    }

    var remaining by remember(index) { mutableIntStateOf(step?.amount ?: 0) }

    // Отдых между кругами: «Отдых минута», «Через десять секунд следующий круг», по нулю — сигнал конца и следующий круг.
    LaunchedEffect(resting, running) {
        if (!resting || !running) return@LaunchedEffect
        // «Отдых минута» — только когда отдых и правда минута (в своём наборе он любой).
        if (restLeft == session.restSec && session.restSec == CIRCUIT_REST_SEC) say(Phrases.circuitRest())
        while (restLeft > 0) {
            tick()
            restLeft -= 1
            if (restLeft == 10 && session.restSec > 10) say(Phrases.circuitRestTen())
        }
        say(listOf(Phrases.TONE_END))
        restLeft = -1
    }

    // Озвучка упражнения и таймер для упражнений на время; по нулю — переход дальше.
    LaunchedEffect(index, running, resting) {
        val s = step
        if (!running || resting || s == null) return@LaunchedEffect
        say(Phrases.exercise(s.exercise, s.amount))
        if (s.timed) {
            remaining = s.amount
            while (remaining > 0) {
                tick()
                remaining -= 1
                val left = remaining
                if ((left == 10 && s.amount > 10) || left in 1..3) say(Phrases.countdown(left))
            }
            advance(skip = false)
        }
    }

    BackHandler(enabled = running) {
        onStopVoice()
        confirmFinish = true
    }
    // Итог комплекса: «Назад» = «На главную», голос обрывается там же. Пока блок записывается — ждём.
    BackHandler(enabled = !running) { if (result != RESULT_RUNNING) onHome() }

    Surface(Modifier.fillMaxSize(), color = AppColors.Bg) {
        if (result != RESULT_RUNNING) {
            ResultState(result == RESULT_COUNTED, onHome, doneLabel)
        } else if (step != null) {
            Column(Modifier.fillMaxSize()) {
                TopBar(
                    when (step.phase) {
                        Phase.CIRCUIT -> "Круг ${step.round} из ${session.rounds}"
                        Phase.FINISHER -> "После кругов"
                        Phase.STRETCH -> "Растяжка"
                    },
                    onBack = {
                        onStopVoice()
                        confirmFinish = true
                    },
                    titleTag = "ex_round",
                )
                Column(
                    Modifier.weight(1f).padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (resting) RestCard(restLeft, step.round, session.rounds) else BigCard(step, remaining, setLabel)
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(listRows(steps, step)) { row -> ListRow(row, step) }
                    }
                }
                Column(
                    Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (resting) {
                        PrimaryButton(
                            "Пропустить отдых",
                            onClick = { restLeft = -1 },
                            modifier = Modifier.fillMaxWidth().testTag(EX_REST_SKIP_TAG),
                            color = IntervalColors.ExercisesButton,
                        )
                    } else {
                        PrimaryButton(
                            "Сделано",
                            onClick = { advance(skip = false) },
                            modifier = Modifier.fillMaxWidth().testTag(EX_DONE_TAG),
                            color = IntervalColors.ExercisesButton,
                        )
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!resting) {
                            GhostButton("Пропустить", onClick = { advance(skip = true) }, modifier = Modifier.weight(1f).testTag(EX_SKIP_TAG))
                        }
                        GhostButton("Закончить", onClick = { confirmFinish = true }, modifier = Modifier.weight(1f).testTag(EX_FINISH_TAG))
                    }
                }
            }
        }
    }

    if (confirmFinish && running) {
        val counted = roundsCompleted(steps, index, skipped)
        AlertDialog(
            onDismissRequest = { confirmFinish = false },
            title = { Text("Закончить комплекс?") },
            text = {
                Text(
                    if (counted) "Все круги сделаны — комплекс засчитается."
                    else "Сделаны не все круги — комплекс не засчитается.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { confirmFinish = false; finish(counted, index) },
                    modifier = Modifier.testTag(EX_CONFIRM_FINISH_TAG),
                ) { Text("Закончить") }
            },
            dismissButton = { TextButton(onClick = { confirmFinish = false }) { Text("Продолжить") } },
        )
    }
}

@Composable
private fun ResultState(counted: Boolean, onHome: () -> Unit, doneLabel: String) {
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(if (counted) "💪" else "👌", fontSize = 48.sp)
        Text(
            if (counted) "Готово! Комплекс сделан" else "Комплекс закончен",
            fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center,
            modifier = Modifier.testTag(EX_RESULT_TAG),
        )
        if (!counted) {
            Text(
                "Сделаны не все круги — в прогресс не засчитан",
                color = AppColors.Muted, textAlign = TextAlign.Center,
            )
        }
        PrimaryButton(doneLabel, onClick = onHome, modifier = Modifier.fillMaxWidth().testTag(EX_HOME_TAG))
    }
}

/** Карточка отдыха между кругами: «Отдых», таймер, «дальше круг N из M». */
@Composable
private fun RestCard(left: Int, nextRound: Int?, rounds: Int) {
    val soft = Color.White.copy(alpha = 0.9f)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(cssGradient(135f, IntervalColors.ExercisesGradient))
            .padding(20.dp)
            .testTag(EX_REST_TAG),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text("ОТДЫХ", color = soft, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
        Text(formatClock(left.coerceAtLeast(0)), style = numbers(64), color = Color.White)
        if (nextRound != null) Text("дальше круг $nextRound из $rounds", color = soft, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun BigCard(step: Step, remaining: Int, setLabel: String?) {
    val soft = Color.White.copy(alpha = 0.9f)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(cssGradient(135f, IntervalColors.ExercisesGradient))
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (setLabel != null) {
            Text(setLabel.uppercase(), color = soft, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp)
        }
        Text(
            step.exercise.name.cap(),
            modifier = Modifier.padding(top = 6.dp),
            color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center,
        )
        Text(
            if (step.timed) formatClock(remaining) else "${step.amount}",
            style = numbers(64),
            color = Color.White,
            modifier = Modifier.testTag(EX_TIMER_TAG),
        )
        if (step.exercise.perSide) Text("на каждую сторону", color = soft, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Text(step.exercise.hint, color = soft, fontSize = 13.sp, textAlign = TextAlign.Center)
    }
}

/** Строки списка под карточкой: упражнения текущей группы (круг / финишеры / растяжка) и следующая группа. */
private fun listRows(steps: List<Step>, cur: Step): List<Step> {
    val group = steps.filter { it.phase == cur.phase && it.round == cur.round }
    val next = when (cur.phase) {
        Phase.CIRCUIT -> steps.filter { it.phase == Phase.FINISHER }
        Phase.FINISHER -> steps.filter { it.phase == Phase.STRETCH }
        Phase.STRETCH -> emptyList()
    }
    return group + next
}

@Composable
private fun ListRow(row: Step, cur: Step) {
    val done = row.index < cur.index
    val current = row.index == cur.index
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth()
            .alpha(if (done) 0.4f else 1f)
            .clip(shape)
            .background(if (current) AppColors.Surface2 else AppColors.Surface)
            .then(if (current) Modifier.border(1.5.dp, IntervalColors.Exercises, shape) else Modifier)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(30.dp).clip(RoundedCornerShape(10.dp)).background(IntervalColors.Exercises.copy(alpha = 0.2f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                when {
                    done -> "✓"
                    current -> "●"
                    else -> "○"
                },
                fontSize = if (done || current) 14.sp else 15.sp,
                color = if (current) IntervalColors.Exercises else AppColors.Text,
            )
        }
        Column {
            Text(row.exercise.name.cap(), fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            val tail = when {
                row.phase == Phase.FINISHER && cur.phase == Phase.CIRCUIT -> " · после всех кругов"
                row.phase == Phase.STRETCH && cur.phase != Phase.STRETCH -> " · растяжка"
                row.exercise.perSide -> " · на каждую сторону"
                else -> ""
            }
            Text(amountText(row) + tail, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
        }
    }
}

/**
 * Экран, привязанный к репозиторию и голосу. [onLeave] — уход с экрана результата (или «Назад» на нём):
 * на главную или, если комплекс идёт сразу после бега ([toSummary]), к итогу этой тренировки.
 * [onEnded] — комплекс закончен (засчитан или нет): поток после бега его больше не открывает.
 */
@Composable
fun ExercisesRoute(
    set: ExerciseSet,
    repository: Repository,
    voice: VoiceQueue,
    onLeave: () -> Unit,
    toSummary: Boolean = false,
    onEnded: () -> Unit = {},
    /** Карандаш на первом экране блока — редактор набора; null — карандаша нет. */
    onEdit: (() -> Unit)? = null,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    // Блок с её настройками (правки 6, пункт 20): свой набор, выключатели упражнений и растяжки.
    val settings = rememberPostRunSettings()
    val loaded by produceState<List<ExerciseSession?>?>(null, set, settings) {
        value = listOf(postRunSession(repository, set, settings))
    }
    // Ключ записи журнала — начало комплекса: запись обновляется по ходу и переживает поворот.
    val startedAt by rememberSaveable { mutableStateOf(System.currentTimeMillis()) }
    var started by rememberSaveable { mutableStateOf(false) }
    // Картинки упражнений из библиотеки зала — для первого экрана блока.
    val thumbs by produceState(emptyMap<String, com.olesya.intervalrun.domain.gym.CatalogExercise>()) {
        value = runCatching { (context.applicationContext as com.olesya.intervalrun.IntervalApp).gymRepository.catalog() }.getOrDefault(emptyMap())
    }
    val s = (loaded ?: return).first()
    if (s == null) {
        // Всё выключено (или набор пуст) — показывать нечего: сразу дальше, путь к итогу не блокируется.
        LaunchedEffect(Unit) {
            onEnded()
            onLeave()
        }
        return
    }
    if (!started) {
        PostRunIntro(
            session = s,
            setLabel = set.label(),
            onStart = { started = true },
            onSkipAll = {
                onEnded()
                voice.onFocusLost()
                onLeave()
            },
            onEdit = onEdit,
            catalog = thumbs,
        )
        return
    }
    ExercisesScreen(
        session = s,
        say = voice::say,
        // Прогрессия — только у стандартного комплекса с упражнениями: свой набор и одна растяжка её не двигают.
        onBlockDone = { if (!s.custom && PostRun.hasExercises(s)) repository.exerciseBlockDone(set) },
        onHome = { voice.onFocusLost(); onLeave() },
        onStopVoice = voice::onFocusLost,
        setLabel = set.label(),
        onSetsDone = {
            com.olesya.intervalrun.ui.home.ExerciseLog.put(context, startedAt, it)
            onEnded()
        },
        onProgress = { com.olesya.intervalrun.ui.home.ExerciseLog.put(context, startedAt, it) },
        doneLabel = if (toSummary) "К итогу" else "На главную",
    )
}
