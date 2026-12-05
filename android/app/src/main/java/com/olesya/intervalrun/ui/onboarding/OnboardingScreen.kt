package com.olesya.intervalrun.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.olesya.intervalrun.IntervalApp
import com.olesya.intervalrun.domain.address.Address
import com.olesya.intervalrun.domain.calories.Calories
import com.olesya.intervalrun.domain.calories.Sex
import com.olesya.intervalrun.domain.onboarding.OnboardingDraft
import com.olesya.intervalrun.domain.onboarding.OnboardingFlow
import com.olesya.intervalrun.domain.onboarding.Pursuit
import com.olesya.intervalrun.domain.onboarding.Step
import com.olesya.intervalrun.ui.setup.ProfileField
import com.olesya.intervalrun.ui.theme.AppColors
import com.olesya.intervalrun.ui.theme.GhostButton
import com.olesya.intervalrun.ui.theme.PrimaryButton
import com.olesya.intervalrun.ui.theme.SegmentedOption
import com.olesya.intervalrun.ui.theme.SoftBox
import kotlinx.coroutines.launch
import java.time.LocalDate

const val ONB_PROGRESS_TAG = "onb_progress"
const val ONB_TITLE_TAG = "onb_title"
const val ONB_NEXT_TAG = "onb_next"
const val ONB_BACK_TAG = "onb_back"
const val ONB_FINISH_TAG = "onb_finish"
const val ONB_WEIGHT_TAG = "onb_weight"
const val ONB_BIRTH_TAG = "onb_birth"
const val ONB_UNDERSTOOD_TAG = "onb_understood"
const val ONB_WEEK_TAG = "onb_week"
fun pursuitTag(p: Pursuit) = "onb_pursuit_${p.name}"
fun sexTag(s: Sex?) = "onb_sex_${s?.name ?: "NONE"}"
fun addressTag(a: Address) = "onb_address_${a.name}"

/**
 * Вход с нуля: шесть экранов, на каждом одна мысль и «Дальше». Черновик ([draft]) целиком хранит хозяин экрана;
 * назад по экранам ответы не теряются. [onFinish] вызывается на последнем экране кнопкой «На главную».
 */
@Composable
fun OnboardingScreen(
    draft: OnboardingDraft,
    onDraft: (OnboardingDraft) -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
    today: LocalDate = LocalDate.now(),
) {
    val page = OnboardingFlow.current(draft)
    val (stepNo, label) = OnboardingFlow.progress(draft)
    val canBack = page.step != Step.HELLO
    BackHandler(enabled = canBack) { onDraft(OnboardingFlow.back(draft)) }

    Surface(modifier.fillMaxSize(), color = AppColors.Bg) {
        Column(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                (1..OnboardingFlow.STEPS).forEach { i ->
                    Box(
                        Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp))
                            .background(if (i <= stepNo) AppColors.Accent else AppColors.Surface2),
                    )
                }
            }
            Text(
                "Шаг $stepNo из ${OnboardingFlow.STEPS} · $label",
                Modifier.padding(top = 8.dp).testTag(ONB_PROGRESS_TAG),
                fontSize = 12.sp, color = AppColors.Muted,
            )
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 12.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (page.step) {
                    Step.HELLO -> HelloPage()
                    Step.PURSUITS -> PursuitsPage(draft, onDraft)
                    Step.LEVEL -> LevelPage(page.pursuit ?: Pursuit.RUN, draft, onDraft)
                    Step.ABOUT -> AboutPage(draft, onDraft, today)
                    Step.IMPORTANT -> ImportantPage(draft, onDraft)
                    Step.DONE -> DonePage(draft)
                }
            }
            Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (canBack) {
                    GhostButton("Назад", onClick = { onDraft(OnboardingFlow.back(draft)) }, modifier = Modifier.testTag(ONB_BACK_TAG))
                }
                if (page.step == Step.DONE) {
                    PrimaryButton(OnboardingFlow.DONE_BUTTON, onClick = onFinish, modifier = Modifier.weight(1f).testTag(ONB_FINISH_TAG))
                } else {
                    PrimaryButton(
                        "Дальше",
                        onClick = { onDraft(OnboardingFlow.next(draft, today)) },
                        enabled = OnboardingFlow.canAdvance(draft, today),
                        modifier = Modifier.weight(1f).testTag(ONB_NEXT_TAG),
                    )
                }
            }
        }
    }
}

@Composable
private fun Title(text: String) {
    Text(text, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, color = AppColors.Text, modifier = Modifier.testTag(ONB_TITLE_TAG))
}

@Composable
private fun HelloPage() {
    Title(OnboardingFlow.HELLO_TITLE)
    OnboardingFlow.HELLO_LINES.forEach { Text(it, fontSize = 16.sp, color = AppColors.Text) }
}

@Composable
private fun PursuitsPage(d: OnboardingDraft, onDraft: (OnboardingDraft) -> Unit) {
    Title("Чем занимаешься")
    Text("Отметь одно или несколько. Каждое получит свою вкладку, остальное можно включить позже в настройках.", fontSize = 14.sp, color = AppColors.Muted)
    val hints = mapOf(
        Pursuit.RUN to "Интервалы и спокойный бег с голосом и картой",
        Pursuit.GYM to "Программы по группам мышц с подсказкой веса",
        Pursuit.STEPPER to "Блоки по уровням сопротивления с голосовым ведением",
    )
    Pursuit.entries.forEach { p ->
        val on = p in d.pursuits
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(AppColors.Surface)
                .toggleable(value = on, role = Role.Checkbox) {
                    onDraft(d.copy(pursuits = if (on) d.pursuits - p else d.pursuits + p))
                }
                .padding(14.dp).testTag(pursuitTag(p)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checked = on, onCheckedChange = null)
            Spacer(Modifier.width(10.dp))
            Column {
                Text(p.title, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = AppColors.Text)
                Text(hints.getValue(p), fontSize = 13.sp, color = AppColors.Muted)
            }
        }
    }
}

@Composable
private fun LevelPage(p: Pursuit, d: OnboardingDraft, onDraft: (OnboardingDraft) -> Unit) {
    Title("Уровень · ${p.title.lowercase()}")
    Text("Выбери карточку, которая про тебя. Уровень можно поменять позже в настройках.", fontSize = 14.sp, color = AppColors.Muted)
    val answers = when (p) {
        Pursuit.RUN -> LevelAnswers(level = d.runLevel, runDays = d.runDays)
        Pursuit.GYM -> LevelAnswers(level = d.gymLevel, gymPlace = d.gymPlace, gymDays = d.gymDays)
        Pursuit.STEPPER -> LevelAnswers(level = d.stepperLevel, stepperBase = d.stepperBase, stepperUnknown = d.stepperUnknown)
    }
    LevelQuestions(p, answers, onChange = { a ->
        onDraft(
            when (p) {
                Pursuit.RUN -> d.copy(runLevel = a.level, runDays = a.runDays)
                Pursuit.GYM -> d.copy(gymLevel = a.level, gymPlace = a.gymPlace, gymDays = a.gymDays)
                Pursuit.STEPPER -> d.copy(stepperLevel = a.level, stepperBase = a.stepperBase, stepperUnknown = a.stepperUnknown)
            },
        )
    })
}

@Composable
private fun Why(text: String) {
    Text(text, fontSize = 13.sp, color = AppColors.Muted)
}

@Composable
private fun AboutPage(d: OnboardingDraft, onDraft: (OnboardingDraft) -> Unit, today: LocalDate) {
    Title("О тебе")
    Text(OnboardingFlow.ABOUT_SKIP, fontSize = 14.sp, color = AppColors.Muted)
    val weightOk = d.weight.isBlank() || Calories.parseWeight(d.weight) != null
    val birthOk = d.birth.isBlank() || Calories.parseBirth(d.birth, today) != null
    ProfileField("Вес, кг", d.weight, weightOk, "30–250", ONB_WEIGHT_TAG, KeyboardType.Decimal) {
        onDraft(d.copy(weight = it.filter { c -> c in '0'..'9' || c == ',' || c == '.' }.take(5)))
    }
    Why(OnboardingFlow.WHY_WEIGHT)
    ProfileField("Дата рождения (дд.мм.гггг)", d.birth, birthOk, "например, 15.03.1995", ONB_BIRTH_TAG, KeyboardType.Number) {
        onDraft(d.copy(birth = it.filter { c -> c in '0'..'9' || c == '.' }.take(10)))
    }
    Why(OnboardingFlow.WHY_BIRTH)
    Text("Пол", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = AppColors.Text)
    SoftBox {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf<Pair<String, Sex?>>("Женский" to Sex.FEMALE, "Мужской" to Sex.MALE, "Не указывать" to null).forEach { (label, value) ->
                SegmentedOption(
                    label, selected = d.sex == value, onClick = { onDraft(d.copy(sex = value)) },
                    modifier = Modifier.weight(1f).testTag(sexTag(value)),
                )
            }
        }
    }
    Why(OnboardingFlow.WHY_SEX)
    Text("Обращение", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = AppColors.Text)
    SoftBox {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(Address.FEMININE to OnboardingFlow.ADDRESS_FEMININE, Address.MASCULINE to OnboardingFlow.ADDRESS_MASCULINE).forEach { (a, label) ->
                SegmentedOption(
                    label, selected = d.address == a, onClick = { onDraft(d.copy(address = a)) },
                    modifier = Modifier.weight(1f).testTag(addressTag(a)),
                )
            }
        }
    }
    Why(OnboardingFlow.WHY_ADDRESS)
}

@Composable
private fun ImportantPage(d: OnboardingDraft, onDraft: (OnboardingDraft) -> Unit) {
    Title("Важное")
    Text(OnboardingFlow.IMPORTANT_TEXT, fontSize = 16.sp, color = AppColors.Text)
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(AppColors.Surface)
            .toggleable(value = d.understood, role = Role.Checkbox) { onDraft(d.copy(understood = it)) }
            .padding(14.dp).testTag(ONB_UNDERSTOOD_TAG),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = d.understood, onCheckedChange = null)
        Spacer(Modifier.width(10.dp))
        Text(OnboardingFlow.IMPORTANT_CHECK, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = AppColors.Text)
    }
}

@Composable
private fun DonePage(d: OnboardingDraft) {
    Title(OnboardingFlow.DONE_TITLE)
    Text(OnboardingFlow.DONE_INTRO, fontSize = 16.sp, color = AppColors.Text)
    OnboardingFlow.firstWeek(d).forEachIndexed { i, line ->
        SoftBox(Modifier.testTag("${ONB_WEEK_TAG}_$i")) {
            Text(line.title, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = AppColors.Text)
            Text(line.detail, fontSize = 14.sp, color = AppColors.Muted)
        }
    }
    Text(OnboardingFlow.DONE_NOTE, fontSize = 13.sp, color = AppColors.Muted)
}

/**
 * Хозяин входа: читает черновик из настроек телефона (после смерти процесса вход продолжается с того же экрана),
 * сохраняет его после каждого ответа и на последнем экране записывает всё одним проходом ([ProgramSetup.finishOnboarding]).
 */
@Composable
fun OnboardingRoute(onFinished: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val app = remember { context.applicationContext as IntervalApp }
    val scope = rememberCoroutineScope()
    var draft by remember { mutableStateOf(OnboardingPrefs.draft(context) ?: OnboardingDraft()) }
    var finishing by remember { mutableStateOf(false) }
    OnboardingScreen(
        draft = draft,
        onDraft = { draft = it; OnboardingPrefs.saveDraft(context, it) },
        onFinish = {
            if (finishing) return@OnboardingScreen
            finishing = true
            scope.launch {
                ProgramSetup.finishOnboarding(context, draft, app.repository, app.gymRepository)
                onFinished()
            }
        },
        modifier = modifier,
    )
}
