package com.olesya.intervalrun.ui.gym

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.olesya.intervalrun.ui.setup.StepperPrefs
import com.olesya.intervalrun.domain.gym.stepper.MAX_BASE_LEVEL
import com.olesya.intervalrun.domain.gym.stepper.MAX_WEEK
import com.olesya.intervalrun.domain.gym.stepper.PulseLimits
import com.olesya.intervalrun.domain.gym.stepper.ManualStepper
import com.olesya.intervalrun.domain.gym.stepper.StepperProgress
import com.olesya.intervalrun.domain.gym.stepper.StepperText
import com.olesya.intervalrun.domain.gym.stepper.planFor
import com.olesya.intervalrun.domain.gym.stepper.weekNumber
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.GhostButton
import com.olesya.intervalrun.ui.theme.GymColors
import com.olesya.intervalrun.ui.theme.PrimaryButton
import com.olesya.intervalrun.ui.theme.TopBar
import kotlinx.coroutines.launch

const val STEPPER_PROGRAM_TOTAL_TAG = "stepper_program_total"
const val STEPPER_PROGRAM_SAVE_TAG = "stepper_program_save"
const val STEPPER_PROGRAM_RESET_TAG = "stepper_program_reset"
const val STEPPER_PROGRAM_STAGE_TAG = "stepper_program_stage"
const val STEPPER_PROGRAM_FIND_TAG = "stepper_program_find_level"
const val STEPPER_PROGRAM_LIMITS_RESET_TAG = "stepper_program_limits_reset"
const val STEPPER_PROGRAM_LIMITS_NOTE_TAG = "stepper_program_limits_note"
fun stepperProgramMinusTag(field: String) = "stepper_program_${field}_minus"
fun stepperProgramPlusTag(field: String) = "stepper_program_${field}_plus"
fun stepperProgramValueTag(field: String) = "stepper_program_${field}_value"

/** Поля редактора своей программы степпера: шаг вниз/вверх в допустимых границах (весь блок — до 35 минут). */
internal enum class ManualField(val key: String, val label: String) {
    TOTAL("total", "Весь блок"),
    PEAKS("peaks", "Пиков"),
    PEAK_SEC("peak", "Пик длится"),
    EASY_SEC("easy", "Лёгкий отрезок"),
    STEADY("steady", "Ровный уровень"),
    PEAK_LEVEL("peaklevel", "Уровень пика"),
    ;

    fun value(m: ManualStepper): String = when (this) {
        TOTAL -> StepperText.span(m.totalSec)
        PEAKS -> "${m.peaks}"
        PEAK_SEC -> StepperText.span(m.peakSec)
        EASY_SEC -> StepperText.span(m.easySec)
        STEADY -> "${m.steadyLevel}"
        PEAK_LEVEL -> "${m.peakLevel}"
    }

    /** Значение после шага [dir] (−1 / +1); null — шаг недоступен (граница или блок вышел бы за 35 минут). */
    fun step(m: ManualStepper, dir: Int): ManualStepper? {
        val part = ManualStepper.PART_STEP_SEC * dir
        val raw = when (this) {
            TOTAL -> {
                val step = ManualStepper.TOTAL_STEP_SEC
                val floor = m.totalSec / step * step
                m.copy(totalSec = if (dir > 0) floor + step else if (floor < m.totalSec) floor else floor - step)
            }
            PEAKS -> m.copy(peaks = m.peaks + dir)
            PEAK_SEC -> m.copy(peakSec = m.peakSec + part)
            EASY_SEC -> m.copy(easySec = m.easySec + part)
            STEADY -> m.copy(steadyLevel = m.steadyLevel + dir, peakLevel = maxOf(m.peakLevel, m.steadyLevel + dir + 1))
            PEAK_LEVEL -> m.copy(peakLevel = m.peakLevel + dir)
        }
        val c = raw.coerced()
        // Шаг считается сделанным, только если само поле приняло новое значение (длительность может подрасти следом).
        val accepted = when (this) {
            TOTAL -> c.totalSec == raw.totalSec
            PEAKS -> c.peaks == raw.peaks
            PEAK_SEC -> c.peakSec == raw.peakSec && c.peaks == raw.peaks
            EASY_SEC -> c.easySec == raw.easySec && c.peaks == raw.peaks
            STEADY -> c.steadyLevel == raw.steadyLevel
            PEAK_LEVEL -> c.peakLevel == raw.peakLevel
        }
        return c.takeIf { accepted && it != m }
    }
}

/**
 * Программа степпера: неделя авто-плана (1–12, «‹ ›») и своя программа — длительность, число пиков, длина пика
 * и лёгкого отрезка, уровни. Итог блока и полоска отрезков обновляются сразу. «Сохранить» — своя программа
 * («своя программа» на карточке), «Сбросить к авто» — снова план по неделе.
 */
@Composable
fun StepperProgramScreen(
    progress: StepperProgress,
    onBack: () -> Unit,
    onSetWeek: (Int) -> Unit,
    onSaveManual: (ManualStepper) -> Unit,
    onReset: () -> Unit,
    /** Базовый уровень сопротивления: «−» / «+» (1–20); по умолчанию правка недоступна. */
    onSetBase: ((Int) -> Unit)? = null,
    /** «Подобрать уровень» — пробный блок «Не знаю»; null — кнопки нет. */
    onFindLevel: (() -> Unit)? = null,
    /** Открыть сразу на разделе «Свой блок» (вход «Свой блок» с нижнего меню вкладки «Степпер»). */
    scrollToOwn: Boolean = false,
    /** Пороги пульса, по которым записываются новые блоки, и признак «заданы вручную». */
    limits: PulseLimits = PulseLimits.LEGACY,
    limitsManual: Boolean = false,
    onSetLimits: ((PulseLimits) -> Unit)? = null,
    onResetLimits: (() -> Unit)? = null,
) {
    val current = planFor(progress)
    // Черновик живёт, пока не сменился сам план (неделя, сброс): тогда редактор начинает с нового плана.
    var draft by rememberSaveable(current.hashCode(), stateSaver = ManualSaver) { mutableStateOf(progress.manual ?: ManualStepper.from(current)) }
    val plan = draft.plan()
    val changed = plan != current
    val scroll = rememberScrollState()
    var ownY by remember { mutableStateOf(-1) }
    LaunchedEffect(scrollToOwn, ownY) { if (scrollToOwn && ownY >= 0) scroll.scrollTo(ownY) }
    Surface(Modifier.fillMaxSize(), color = AppColors.Bg) {
        Column(Modifier.fillMaxSize()) {
            TopBar("Программа степпера", onBack = onBack)
            Column(
                Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(AppColors.Surface).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        (if (changed) StepperText.MANUAL else StepperText.stage(progress)).uppercase(),
                        Modifier.testTag(STEPPER_PROGRAM_STAGE_TAG),
                        fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = GymColors.Indigo,
                    )
                    Text(
                        "Итого ${StepperText.span(plan.totalSeconds)}",
                        Modifier.testTag(STEPPER_PROGRAM_TOTAL_TAG), fontSize = 26.sp, fontWeight = FontWeight.Black,
                    )
                    Text(StepperText.shape(plan), color = AppColors.Muted, fontSize = 14.sp)
                    StepperStrip(plan, -1, Modifier.padding(top = 6.dp))
                }
                SectionLabel("Неделя плана")
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(AppColors.Surface).padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Неделя ${weekNumber(progress)} из $MAX_WEEK", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                        Text(
                            if (progress.manual != null) "сейчас идёт своя программа — неделя ждёт" else StepperText.reason(progress),
                            fontSize = 12.sp, color = AppColors.Muted,
                        )
                    }
                    RoundStep("‹", stepperProgramMinusTag("week"), StepperText.prevWeek(progress)?.let { { onSetWeek(it) } })
                    Box(Modifier.size(8.dp))
                    RoundStep("›", stepperProgramPlusTag("week"), StepperText.nextWeek(progress)?.let { { onSetWeek(it) } })
                }
                SectionLabel("Базовый уровень")
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(AppColors.Surface).padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Уровень ${progress.baseLevel}", Modifier.testTag(stepperProgramValueTag("base")), fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                            Text(
                                "На каком уровне сопротивления ты можешь идти 10 минут и разговаривать. Планы недель строятся от него.",
                                fontSize = 12.sp, color = AppColors.Muted,
                            )
                        }
                        RoundStep("−", stepperProgramMinusTag("base"), onSetBase?.takeIf { progress.baseLevel > 1 }?.let { { it(progress.baseLevel - 1) } })
                        Box(Modifier.size(8.dp))
                        RoundStep("+", stepperProgramPlusTag("base"), onSetBase?.takeIf { progress.baseLevel < MAX_BASE_LEVEL }?.let { { it(progress.baseLevel + 1) } })
                    }
                    if (onFindLevel != null) {
                        GhostButton("Подобрать уровень", onClick = onFindLevel, modifier = Modifier.fillMaxWidth().testTag(STEPPER_PROGRAM_FIND_TAG))
                        Text(
                            "10 минут с уровня 1: каждые 2 минуты голос просит прибавить уровень. Нажми «Хватит», когда говорить на ходу станет трудно. " +
                                "Запишу уровень перед этим как базовый; в историю и в план такой блок не идёт.",
                            fontSize = 12.sp, color = AppColors.Muted,
                        )
                    }
                }
                SectionLabel("Пульс блока")
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(AppColors.Surface).padding(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    LimitRow("Удачно — не выше", "pulseok", limits.success,
                        onSetLimits?.takeIf { limits.success > PulseLimits.MIN_LIMIT }?.let { { it(PulseLimits.clamped(limits.success - 1, limits.fail)) } },
                        onSetLimits?.takeIf { limits.success < limits.fail }?.let { { it(PulseLimits.clamped(limits.success + 1, limits.fail)) } },
                    )
                    LimitRow("Тяжело — выше", "pulsefail", limits.fail,
                        onSetLimits?.takeIf { limits.fail > limits.success }?.let { { it(PulseLimits.clamped(limits.success, limits.fail - 1)) } },
                        onSetLimits?.takeIf { limits.fail < PulseLimits.MAX_LIMIT }?.let { { it(PulseLimits.clamped(limits.success, limits.fail + 1)) } },
                    )
                }
                Text(
                    if (limitsManual) "Пороги заданы вручную."
                    else "Считаю от возраста: «удачно» — не выше ${PulseLimits.SUCCESS_PERCENT} % от максимума (220 минус возраст), «тяжело» — выше ${PulseLimits.FAIL_PERCENT} %. " +
                        "Без даты рождения в профиле — 150 и 155.",
                    Modifier.testTag(STEPPER_PROGRAM_LIMITS_NOTE_TAG), fontSize = 12.sp, color = AppColors.Muted,
                )
                if (onResetLimits != null) {
                    GhostButton(
                        "Сбросить к расчёту", onClick = onResetLimits, enabled = limitsManual,
                        modifier = Modifier.fillMaxWidth().testTag(STEPPER_PROGRAM_LIMITS_RESET_TAG),
                    )
                }
                Box(Modifier.onGloballyPositioned { ownY = it.positionInParent().y.toInt() }) { SectionLabel("Свой блок") }
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(AppColors.Surface).padding(horizontal = 12.dp, vertical = 4.dp),
                ) {
                    ManualField.entries.forEach { f ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(f.label, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            RoundStep("−", stepperProgramMinusTag(f.key), f.step(draft, -1)?.let { n -> { draft = n } })
                            Text(
                                f.value(draft),
                                Modifier.padding(horizontal = 6.dp).size(width = 92.dp, height = 24.dp).testTag(stepperProgramValueTag(f.key)),
                                fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            )
                            RoundStep("+", stepperProgramPlusTag(f.key), f.step(draft, 1)?.let { n -> { draft = n } })
                        }
                    }
                }
                Text(
                    "Разминка 4 мин и заминка 3 мин — всегда. Что остаётся сверх пиков — ровная часть. " +
                        "После своего блока план растёт от твоих значений: два удачных подряд (пульс до ${limits.success}) — шаг вперёд, два тяжёлых — шаг назад.",
                    fontSize = 13.sp, color = AppColors.Muted,
                )
            }
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PrimaryButton(
                    "Сохранить свою программу", onClick = { onSaveManual(draft) }, enabled = changed,
                    modifier = Modifier.fillMaxWidth().testTag(STEPPER_PROGRAM_SAVE_TAG), color = GymColors.IndigoDark,
                )
                GhostButton(
                    "Сбросить к авто", onClick = onReset, enabled = progress.manual != null,
                    modifier = Modifier.fillMaxWidth().testTag(STEPPER_PROGRAM_RESET_TAG),
                )
            }
        }
    }
}

private val ManualSaver = androidx.compose.runtime.saveable.listSaver<ManualStepper, Int>(
    save = { listOf(it.steadyLevel, it.peakLevel, it.peaks, it.peakSec, it.easySec, it.totalSec) },
    restore = { ManualStepper(it[0], it[1], it[2], it[3], it[4], it[5]) },
)

@Composable
private fun SectionLabel(text: String) {
    Text(text, color = AppColors.Muted, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun RoundStep(glyph: String, tag: String, onClick: (() -> Unit)?) {
    Box(
        Modifier
            .size(44.dp)
            .clip(CircleShape)
            .background(if (onClick != null) AppColors.Surface2 else AppColors.Surface2.copy(alpha = 0.4f))
            .clickable(enabled = onClick != null, role = Role.Button) { onClick?.invoke() }
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Text(glyph, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = if (onClick != null) AppColors.Text else AppColors.Muted.copy(alpha = 0.5f))
    }
}

/**
 * Экран программы степпера, привязанный к базе. Идёт блок — он доделывается по старому плану.
 * [onFindLevel] — «Подобрать уровень»: запускает пробный блок (экран блока открывает хозяин маршрута).
 */
@Composable
fun StepperProgramRoute(repo: GymRepository, onBack: () -> Unit, onFindLevel: (() -> Unit)? = null, scrollToOwn: Boolean = false) {
    val progress by remember { repo.stepperProgressFlow() }.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    var manual by remember { mutableStateOf(StepperPrefs.manual(context)) }
    val p = progress ?: return
    StepperProgramScreen(
        progress = p,
        onBack = onBack,
        onSetWeek = { scope.launch { repo.setStepperWeek(it) } },
        onSaveManual = { scope.launch { repo.setStepperManual(it) } },
        onReset = { scope.launch { repo.resetStepperToAuto() } },
        onSetBase = { scope.launch { repo.setStepperBaseLevel(it) } },
        onFindLevel = onFindLevel,
        scrollToOwn = scrollToOwn,
        limits = manual ?: StepperPrefs.calculated(context),
        limitsManual = manual != null,
        onSetLimits = { StepperPrefs.setManual(context, it); manual = StepperPrefs.manual(context) },
        onResetLimits = { StepperPrefs.setManual(context, null); manual = null },
    )
}

@Composable
private fun LimitRow(label: String, field: String, value: Int, onMinus: (() -> Unit)?, onPlus: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        RoundStep("−", stepperProgramMinusTag(field), onMinus)
        Text(
            "$value",
            Modifier.padding(horizontal = 6.dp).size(width = 92.dp, height = 24.dp).testTag(stepperProgramValueTag(field)),
            fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        RoundStep("+", stepperProgramPlusTag(field), onPlus)
    }
}
