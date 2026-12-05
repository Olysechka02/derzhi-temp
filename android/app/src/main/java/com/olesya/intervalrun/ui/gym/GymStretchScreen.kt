package com.olesya.intervalrun.ui.gym

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import com.olesya.intervalrun.domain.gym.Cooldown
import com.olesya.intervalrun.domain.gym.StretchAreas
import com.olesya.intervalrun.domain.gym.StretchRow
import com.olesya.intervalrun.domain.gym.WarmupClock
import com.olesya.intervalrun.domain.voice.Phrases
import com.olesya.intervalrun.domain.voice.VoiceQueue
import com.olesya.intervalrun.gym.CooldownTimer
import com.olesya.intervalrun.gym.GymTimer
import com.olesya.intervalrun.gym.Haptics
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.GhostButton
import com.olesya.intervalrun.ui.theme.GymColors
import com.olesya.intervalrun.ui.theme.PrimaryButton
import com.olesya.intervalrun.ui.theme.ProgressRing
import com.olesya.intervalrun.ui.theme.TopBar
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

const val GYM_STRETCH_DONE_TAG = "gym_stretch_done"
const val GYM_STRETCH_SKIP_TAG = "gym_stretch_skip"
const val GYM_FINISH_CONFIRM_TAG = "gym_finish_confirm"
const val GYM_NOT_YET_TAG = "gym_not_yet"
const val GYM_COOLDOWN_TIMER_TAG = "gym_cooldown_timer"
const val GYM_COOLDOWN_ROW_TAG = "gym_cooldown_row"
fun gymCooldownItemTag(i: Int) = "gym_cooldown_item_$i"

/**
 * Заминка — последняя страница свайпа тренировки (и экран «Завершить» с главной): ~5 минут растяжки.
 * Чек-лист — зоны мышц этой тренировки ([StretchAreas.of]: что потянуть и как, а не названия поз; растяжки
 * программы — под своей зоной), как чек-лист суставов в разминке. Таймер «Старт / Стоп», «Сделала» и
 * «Пропустить» (отметка у тренировки, в процент не входит); после любой — «Завершить тренировку?»:
 * «Завершить» — к итогу, «Ещё не всё» — назад к списку. Часы [clock] живут вне экрана (CooldownTimer).
 */
@Composable
fun GymCooldownScreen(
    title: String,
    programName: String,
    items: List<StretchRow>,
    done: Boolean,
    nowMs: Long,
    onBack: () -> Unit,
    /** true — «Сделала», false — «Пропустить». */
    onMark: (Boolean) -> Unit,
    onFinish: () -> Unit,
    onNotYet: () -> Unit,
    clock: WarmupClock = WarmupClock(totalSec = Cooldown.TOTAL_SEC),
    onStart: () -> Unit = {},
    onStop: () -> Unit = {},
) {
    var ask by rememberSaveable { mutableStateOf(false) }
    val running = clock.running
    val elapsedSec = clock.elapsedSec(nowMs)
    val left = clock.remainingSec(nowMs)
    val checked = rememberSaveable(items.size) { mutableStateOf(List(items.size) { false }) }
    Surface(Modifier.fillMaxSize(), color = AppColors.Bg) {
        Column(Modifier.fillMaxSize()) {
            TopBar(title, onBack = onBack)
            Column(
                Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Заминка", fontSize = 20.sp, fontWeight = FontWeight.Black)
                Text("$programName · ${Cooldown.TOTAL_SEC / 60} минут растяжки · в процент не входит", color = AppColors.Muted, fontSize = 13.sp)
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    ProgressRing(
                        fraction = left.toFloat() / clock.totalSec.coerceAtLeast(1),
                        label = GymFormat.clock(left),
                        size = 140.dp,
                        stroke = 12.dp,
                        color = if (running) GymColors.Indigo else AppColors.Line,
                        labelSize = 30.sp,
                    )
                    Text(
                        if (left == 0) "Готово" else "Растяжка",
                        Modifier.padding(top = 6.dp),
                        fontSize = 15.sp, fontWeight = FontWeight.ExtraBold,
                    )
                }
                GhostButton(
                    when {
                        running -> "Стоп"
                        left == 0 -> "Заново"
                        elapsedSec > 0 -> "Продолжить"
                        else -> "Старт"
                    },
                    onClick = { if (running) onStop() else onStart() },
                    modifier = Modifier.fillMaxWidth().testTag(GYM_COOLDOWN_TIMER_TAG),
                )
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(AppColors.Surface).padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text("Что потянуть", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Мышцы, которые работали сегодня. Каждую — спокойно, без боли, дыши ровно", color = AppColors.Muted, fontSize = 13.sp)
                    items.forEachIndexed { i, pose ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .toggleable(checked.value.getOrElse(i) { false }, role = Role.Checkbox) { on ->
                                    checked.value = checked.value.toMutableList().also { if (i < it.size) it[i] = on }
                                }
                                .testTag(gymCooldownItemTag(i)),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = checked.value.getOrElse(i) { false }, onCheckedChange = null,
                                colors = CheckboxDefaults.colors(checkedColor = GymColors.Indigo),
                                modifier = Modifier.padding(8.dp),
                            )
                            Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                                Text(pose.title, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                Text(pose.how, fontSize = 13.sp, lineHeight = 17.sp, color = AppColors.Muted)
                                // Растяжка программы — под своей зоной (если она называется иначе, чем зона).
                                pose.poses.filter { Cooldown.key(it) != Cooldown.key(pose.title) }.takeIf { it.isNotEmpty() }?.let { names ->
                                    Text("из программы: " + names.joinToString(", "), fontSize = 12.sp, color = GymColors.Indigo)
                                }
                            }
                            Text("${pose.seconds} с", Modifier.padding(start = 8.dp), color = AppColors.Muted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            Column(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp, top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (done) {
                    PrimaryButton(
                        "Заминка сделана ✓ — завершить", onClick = { ask = true },
                        modifier = Modifier.fillMaxWidth().testTag(GYM_STRETCH_DONE_TAG), color = GymColors.IndigoDark,
                    )
                } else {
                    PrimaryButton(
                        "Сделано", onClick = { onMark(true); ask = true },
                        modifier = Modifier.fillMaxWidth().testTag(GYM_STRETCH_DONE_TAG), color = GymColors.IndigoDark,
                    )
                    GhostButton(
                        "Пропустить", onClick = { onMark(false); ask = true },
                        modifier = Modifier.fillMaxWidth().testTag(GYM_STRETCH_SKIP_TAG),
                    )
                }
            }
        }
    }
    if (ask) {
        AlertDialog(
            onDismissRequest = { ask = false; onNotYet() },
            title = { Text("Завершить тренировку?") },
            text = { Text("Итог откроется сразу. «Ещё не всё» — назад к списку упражнений.") },
            confirmButton = {
                TextButton(onClick = { ask = false; onFinish() }, modifier = Modifier.testTag(GYM_FINISH_CONFIRM_TAG)) { Text("Завершить") }
            },
            dismissButton = {
                TextButton(onClick = { ask = false; onNotYet() }, modifier = Modifier.testTag(GYM_NOT_YET_TAG)) { Text("Ещё не всё") }
            },
        )
    }
}

/** Старт таймера заминки в scope навхоста: на нуле вибрация и сигнал, даже если страницы уже нет. */
fun startCooldownTimer(scope: CoroutineScope, sessionId: Long, context: Context, voice: VoiceQueue?, repo: GymRepository) {
    CooldownTimer.start(scope, sessionId, System.currentTimeMillis()) {
        Haptics.vibrate(context, 350L)
        if (voice != null && com.olesya.intervalrun.voice.SoundPrefs.beeps(context)) voice.say(listOf(Phrases.TONE_END))
        scope.launch { repo.recordPhaseSec(sessionId, warmup = false, sec = Cooldown.TOTAL_SEC) }
    }
}

/** «Стоп» заминки: пауза, и сколько прошло — в тренировку. */
fun stopCooldownTimer(scope: CoroutineScope, sessionId: Long, repo: GymRepository) {
    val t = System.currentTimeMillis()
    CooldownTimer.stop(sessionId, t)
    CooldownTimer.elapsedSecOf(sessionId, t)?.let { scope.launch { repo.recordPhaseSec(sessionId, warmup = false, sec = it) } }
}

/** «Сделала» / «Пропустить» заминки; со «Сделала» пишется и время таймера (если запускала). */
suspend fun markCooldown(repo: GymRepository, id: Long, done: Boolean) {
    repo.setStretch(id, done)
    if (done) CooldownTimer.elapsedSecOf(id, System.currentTimeMillis())?.let { repo.recordPhaseSec(id, warmup = false, sec = it) }
}

/**
 * Заминка отдельным экраном («Завершить» на главной), привязанная к базе. [scope] — навхоста: завершение
 * не обрывается уходом с экрана.
 */
@Composable
fun GymStretchRoute(
    id: Long,
    repo: GymRepository,
    scope: CoroutineScope,
    /** Назад к списку тренировки. */
    onList: () -> Unit,
    onSummary: () -> Unit,
    voice: VoiceQueue? = null,
) {
    // Заминка отдельным экраном: отдых между подходами здесь не идёт и не говорит.
    androidx.compose.runtime.LaunchedEffect(Unit) { GymTimer.skip() }
    val loaded by remember(id) { repo.sessionFlow(id).map { Optional(it) } }.collectAsState(initial = null)
    val l = loaded ?: return
    val session = l.value
    var finishing by remember { mutableStateOf(false) }
    LaunchedEffect(session == null, session?.finished) {
        when {
            session == null -> onList()
            session.finished && !finishing -> onSummary()
        }
    }
    if (session == null || (session.finished && !finishing)) return
    val context = androidx.compose.ui.platform.LocalContext.current
    val timer by CooldownTimer.state.collectAsState()
    val now by rememberNow()
    val catalog by androidx.compose.runtime.produceState(emptyMap<String, com.olesya.intervalrun.domain.gym.CatalogExercise>()) { value = repo.catalog() }
    GymCooldownScreen(
        title = "Заминка",
        programName = session.programName,
        items = StretchAreas.of(session.plan) { catalog[it] ?: com.olesya.intervalrun.domain.gym.GymSeed.exercise(it) },
        done = session.stretchDone,
        nowMs = now,
        onBack = onList,
        onMark = { done -> scope.launch { markCooldown(repo, id, done) } },
        onFinish = {
            if (!finishing) {
                finishing = true
                scope.launch { if (finishGym(repo, id)) onSummary() else finishing = false }
            }
        },
        onNotYet = onList,
        clock = CooldownTimer.clockOf(timer, id),
        onStart = { startCooldownTimer(scope, id, context, voice, repo) },
        onStop = { stopCooldownTimer(scope, id, repo) },
    )
}

/** «Завершить» с заминки: тренировка закрывается по правилу 50%, отдых и таймер заминки гаснут. */
suspend fun finishGym(repo: GymRepository, id: Long): Boolean {
    val t = System.currentTimeMillis()
    CooldownTimer.stop(id, t)
    CooldownTimer.elapsedSecOf(id, t)?.let { repo.recordPhaseSec(id, warmup = false, sec = it) }
    repo.finishSession(id)
    GymTimer.skip()
    return true
}

private class Optional<T>(val value: T)
