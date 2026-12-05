package com.olesya.intervalrun.domain.gym.stepper

import org.junit.Assert.assertEquals
import org.junit.Test

class StepperTextTest {
    private val w2 = StepperPlan.forWeek(1)

    @Test fun summaryAndShape() {
        assertEquals("22 мин · ровно ур. 6 · пики ур. 8 × 5", StepperText.summary(w2, 22 * 60 + 10))
        assertEquals("ровно ур. 6 · пики ур. 7 × 2", StepperText.shape(StepperPlan.forWeek(0)))
        assertEquals("ровно ур. 7 · пики ур. 9 × 8", StepperText.shape(StepperPlan.forWeek(3)))
    }

    @Test fun sessionLine() {
        assertEquals("22 мин · ур. 6 / пики 8 · пульс 148", StepperText.sessionLine(w2, 22 * 60, 148, false))
        assertEquals("27 мин · ур. 6 / пики 8 · пульс не знаю", StepperText.sessionLine(w2, 27 * 60, null, true))
        assertEquals("1 мин · ур. 6 / пики 8", StepperText.sessionLine(w2, 20, null, false))
    }

    @Test fun planLine() {
        assertEquals("неделя 1 · ~25 мин", StepperText.planLine(StepperProgress()))
        assertEquals("неделя 5 · ~31 мин", StepperText.planLine(setWeek(5)))
    }

    @Test fun previewForwardAndSame() {
        val s0 = StepperProgress()
        val one = next(s0, Feel.NORMAL, 140)
        assertEquals("В следующий раз: тот же план. Ещё одна такая тренировка — и шаг вперёд.", StepperText.preview(s0, one))
        assertEquals(
            "В следующий раз: неделя 2 (ровно ур. 6 · пики ур. 8 × 5, ~27 мин).",
            StepperText.preview(one, next(one, Feel.NORMAL, 140)),
        )
        assertEquals(
            "В следующий раз: тот же план — неделя 1 (ровно ур. 6 · пики ур. 7 × 2, ~25 мин).",
            StepperText.preview(s0, next(s0, Feel.NORMAL, null)),
        )
    }

    @Test fun previewBackAndWarning() {
        val w3 = StepperProgress(weekIndex = 2)
        val bad1 = next(w3, Feel.HARD, 160)
        assertEquals("В следующий раз: тот же план. Если снова будет тяжело — шаг назад.", StepperText.preview(w3, bad1))
        assertEquals(
            "В следующий раз шаг назад: неделя 2 (ровно ур. 6 · пики ур. 8 × 5, ~27 мин).",
            StepperText.preview(bad1, next(bad1, Feel.HARD, 160)),
        )
    }

    @Test fun position() {
        // неделя 2: разминка, 5 мин ур. 6, затем 5 × (пик 8 / 2 мин ур. 6), заминка
        assertEquals("дальше ур. 6", StepperText.position(w2, 0))
        assertEquals("1 из 5 · дальше ур. 6", StepperText.position(w2, 2))
        assertEquals("1 из 5 · дальше ур. 8", StepperText.position(w2, 3))
        assertEquals("5 из 5 · дальше ур. 6", StepperText.position(w2, 10))
        assertEquals("дальше ур. 4", StepperText.position(w2, 11)) // после последнего пика — не повтор
        assertEquals("последний отрезок", StepperText.position(w2, 12))
    }

    @Test fun parsePulse() {
        assertEquals(148, StepperText.parsePulse("148"))
        assertEquals(60, StepperText.parsePulse("60"))
        assertEquals(220, StepperText.parsePulse("220"))
        assertEquals(null, StepperText.parsePulse("59"))
        assertEquals(null, StepperText.parsePulse("221"))
        assertEquals(null, StepperText.parsePulse(""))
        assertEquals(null, StepperText.parsePulse("1a5"))
    }

    @Test fun pulseVerdictAgreesWithNext() {
        assertEquals("Пульс 148 — отлично.", StepperText.pulseVerdict(148, Feel.NORMAL))
        assertEquals("Пульс 153 — на грани, план повторим.", StepperText.pulseVerdict(153, Feel.EASY))
        assertEquals("Пульс 160 — высоковато, план повторим.", StepperText.pulseVerdict(160, Feel.NORMAL))
        val noPulse = "Без пульса блок не идёт ни в плюс, ни в минус. Внести пульс можно позже в истории."
        assertEquals(noPulse, StepperText.pulseVerdict(null, Feel.NORMAL))
        // Без пульса неудачей не бывает; «Тяжело» при 151–155 — неудача
        assertEquals(noPulse, StepperText.pulseVerdict(null, Feel.HARD))
        assertEquals("Пульс 153, но было тяжело — план повторим.", StepperText.pulseVerdict(153, Feel.HARD))
        assertEquals("Блок короче 80% — план степпера повторим.", StepperText.pulseVerdict(140, Feel.EASY, complete = false))
        for (feel in Feel.entries) for (p in listOf(null, 120, 150, 151, 155, 156, 190)) {
            val outcome = classify(feel, p)
            val after = next(StepperProgress(), feel, p)
            when (outcome) {
                Outcome.SUCCESS -> assertEquals(1, after.successStreak)
                Outcome.FAIL -> assertEquals(1, after.failStreak)
                Outcome.NEUTRAL -> assertEquals(StepperProgress(), after)
            }
        }
    }

    @Test fun shortBlockIsNeutral() {
        val p = StepperPlan.forWeek(0)
        assertEquals(true, isComplete(p, 20 * 60))
        assertEquals(false, isComplete(p, 20 * 60 - 1))
        // Короткий блок — мимо серий (правки 6).
        assertEquals(StepperProgress(successStreak = 1), next(StepperProgress(successStreak = 1), Feel.EASY, 120, complete = false))
        assertEquals(StepperProgress(failStreak = 1), next(StepperProgress(failStreak = 1, weekIndex = 0), Feel.HARD, 170, complete = false))
    }

    @Test fun weekControlLabelAndNeighbours() {
        assertEquals("2 из 4", StepperText.weekLabel(StepperProgress(weekIndex = 1)))
        assertEquals("6 · ур. 8 / пики 10", StepperText.weekLabel(StepperProgress(weekIndex = 4, steadyLevel = 8, peakLevel = 10)))
        assertEquals(null, StepperText.prevWeek(StepperProgress(weekIndex = 0)))
        assertEquals(1, StepperText.prevWeek(StepperProgress(weekIndex = 1)))
        assertEquals(4, StepperText.prevWeek(setWeek(5)))
        assertEquals(2, StepperText.nextWeek(StepperProgress(weekIndex = 0)))
        assertEquals(5, StepperText.nextWeek(StepperProgress(weekIndex = 3)))
        assertEquals(null, StepperText.nextWeek(setWeek(MAX_WEEK)))
    }

    private val small = StepperPlan(
        listOf(
            StepperSegment(4, 120, SegmentKind.WARMUP),
            StepperSegment(7, 300, SegmentKind.STEADY),
            StepperSegment(8, 60, SegmentKind.PEAK),
            StepperSegment(8, 15, SegmentKind.PEAK),
            StepperSegment(4, 90, SegmentKind.COOLDOWN),
        ),
    )

    /** Подсказка по тапу на отрезок полоски: уровень, длительность и когда он. */
    @Test fun segmentTip() {
        assertEquals("Уровень 4 · 2 мин · сейчас", StepperText.segmentTip(small, 0, positionSec = 30))
        assertEquals("Уровень 8 · 1 мин · через 6 мин", StepperText.segmentTip(small, 2, positionSec = 60))
        assertEquals("Уровень 8 · 15 с · через 40 с", StepperText.segmentTip(small, 3, positionSec = 440))
        assertEquals("Уровень 4 · 1 мин 30 с · через 55 с", StepperText.segmentTip(small, 4, positionSec = 440))
        assertEquals("Уровень 7 · 5 мин · пройден", StepperText.segmentTip(small, 1, positionSec = 450))
        assertEquals("Уровень 7 · 5 мин", StepperText.segmentTip(small, 1, positionSec = null))
    }

    /** Вопрос перед переходом на будущий отрезок. */
    @Test fun jumpQuestion() {
        assertEquals("Перейти к «Основная часть, ур. 7»? Пройденное время сохранится.", StepperText.jumpQuestion(small, 1))
        assertEquals("Перейти к «Пик, ур. 8»? Пройденное время сохранится.", StepperText.jumpQuestion(small, 2))
        assertEquals("Перейти к «Заминка, ур. 4»? Пройденное время сохранится.", StepperText.jumpQuestion(small, 4))
    }
}
