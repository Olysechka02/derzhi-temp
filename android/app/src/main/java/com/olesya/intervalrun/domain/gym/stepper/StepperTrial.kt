package com.olesya.intervalrun.domain.gym.stepper

/**
 * Пробный блок «Не знаю»: 10 минут, старт с уровня 1, каждые 2 минуты голос просит прибавить уровень
 * (пять отрезков: уровни 1–5). Человек жмёт «Хватит», когда говорить на ходу становится трудно: уровень перед
 * последним — его комфортный базовый ([baseFor], не меньше 1). Блок в историю и в прогрессию не идёт.
 */
object StepperTrial {
    const val STEP_SEC = 120
    const val LEVELS = 5

    val plan: StepperPlan = StepperPlan(List(LEVELS) { StepperSegment(it + 1, STEP_SEC, SegmentKind.STEADY) })

    fun isTrial(p: StepperPlan): Boolean = p == plan

    /**
     * Базовый уровень по фактическим секундам отрезков ([actual], как у `StepperRunner.actualSeconds`).
     * «Хватит» на уровне L → L − 1 (не меньше 1); дошла до конца всех пяти уровней, не нажав, — 5 (сверх пробы
     * уровень поправляется в «Программе степпера»). Ничего не прошла — 1.
     */
    fun baseFor(actual: List<Int>): Int {
        val reached = actual.indexOfLast { it > 0 } + 1
        if (reached <= 0) return 1
        val completedAll = reached == LEVELS && actual[LEVELS - 1] >= STEP_SEC - 1
        return if (completedAll) LEVELS else maxOf(1, reached - 1)
    }
}
