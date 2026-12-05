package com.olesya.intervalrun.domain.exercise

import com.olesya.intervalrun.domain.model.ExerciseSet
import kotlinx.serialization.Serializable

/** Упражнение: либо повторы ([baseReps]), либо время ([baseSeconds]). */
data class Exercise(
    val id: String,
    val name: String,
    val hint: String,
    val baseReps: Int?,
    val baseSeconds: Int?,
    val perSide: Boolean,
    /** Есть клип с названием (`ex_<id>`); у упражнений из библиотеки зала его нет — голос говорит только количество. */
    val voiced: Boolean = true,
)

@Serializable
data class ExerciseProgress(
    val set: ExerciseSet,
    val doneBlocks: Int,
    val bonusReps: Int,
    val rounds: Int,
    val extraAdded: Int,
)

/** Int в парах — повторы или секунды (на сторону, если [Exercise.perSide]). */
data class ExerciseSession(
    val rounds: Int,
    val circuit: List<Pair<Exercise, Int>>,
    val finishers: List<Pair<Exercise, Int>>,
    val stretch: List<Pair<Exercise, Int>>,
    /** Отдых между кругами, секунды (0 — без отдыха). */
    val restSec: Int = 60,
    /** Свой набор (правки 6): прогрессия стандартного комплекса по нему не идёт. */
    val custom: Boolean = false,
)

object Exercises {
    private const val MAX_ROUNDS = 4

    private fun reps(id: String, name: String, hint: String, n: Int, perSide: Boolean = false) =
        Exercise(id, name, hint, n, null, perSide)

    private fun timed(id: String, name: String, hint: String, s: Int, perSide: Boolean = false) =
        Exercise(id, name, hint, null, s, perSide)

    private val strengthCircuit = listOf(
        reps("knee_pushup", "отжимания с колен средним хватом", "Руки на ширине плеч, корпус прямой, грудь к земле.", 15),
        reps("squat", "приседания", "Стопы на ширине плеч, таз назад, колени по линии носков.", 15),
        reps("bench_dip", "обратные отжимания от лавки", "Руки на краю лавки, локти назад, опускайся до прямого угла.", 15),
        reps("jump_squat", "выпрыгивания", "Присядь и выпрыгни вверх, приземляйся мягко на носки.", 15),
    )
    private val strengthFinisher =
        timed("plank", "планка", "Упор на прямых руках или на лавке, тело в одну линию.", 60)
    private val strengthReserve = listOf(
        reps("bench_close_pushup", "отжимания от скамейки узким хватом", "Руки на скамейке уже плеч, локти вдоль корпуса.", 15),
        reps("mountain_climber", "«скалолаз»", "Упор руками на лавке, поочерёдно подтягивай колени к груди.", 20),
        reps("jump_lunge", "выпады вперёд с прыжком", "Выпад вперёд, в прыжке смени ноги, приземляйся мягко.", 10, perSide = true),
        reps("pushup", "обычные отжимания", "Упор на руках и носках, корпус прямой.", 10),
    )

    private val kneeCircuit = listOf(
        reps("bench_glute_bridge", "ягодичный мост от скамейки", "Лопатки на скамейке, поднимай таз и сожми ягодицы вверху.", 15),
        reps("reverse_lunge", "выпады назад", "Шаг назад, переднее колено над стопой, корпус прямой.", 10, perSide = true),
        reps("calf_raise", "подъёмы на носки", "Поднимайся на носки высоко, медленно опускайся.", 20),
        reps("single_leg_rdl", "румынская тяга на одной ноге", "Таз назад, корпус вперёд, спина прямая, опорное колено мягкое.", 10, perSide = true),
    )
    private val kneeFinisher = timed(
        "side_plank_bench", "боковая планка от скамейки",
        "Рука на скамейке, тело в одну линию, таз не проваливай.", 30, perSide = true,
    )
    private val kneeReserve = listOf(
        reps("step_up", "зашагивания на скамейку", "Ставь стопу на скамейку целиком, вставай усилием ноги.", 10, perSide = true),
        reps("bulgarian_split_squat", "болгарские сплит-приседания", "Задняя нога на скамейке, опускайся вниз, колено над стопой.", 8, perSide = true),
        reps("side_squat_walk", "ходьба боком в полуприседе", "Держи полуприсед, шагай вбок, колени не заваливай внутрь.", 20),
        timed("wall_sit", "полуприсед у стены", "Спина к стене или стойке, бёдра почти параллельно земле.", 30),
    )

    private val stretch = listOf(
        timed("stretch_quad", "растяжка квадрицепса", "Стоя, подтяни пятку к ягодице, колени вместе.", 30),
        timed("stretch_calf", "растяжка икр", "Руки на опоре, пятка задней ноги прижата к земле.", 30),
        timed("stretch_hamstring", "растяжка задней поверхности бедра", "Пятка на скамейке, наклоняйся вперёд прямой спиной.", 30),
    )

    private fun circuitOf(set: ExerciseSet) = if (set == ExerciseSet.STRENGTH) strengthCircuit else kneeCircuit
    private fun finisherOf(set: ExerciseSet) = if (set == ExerciseSet.STRENGTH) strengthFinisher else kneeFinisher
    private fun reserveOf(set: ExerciseSet) = if (set == ExerciseSet.STRENGTH) strengthReserve else kneeReserve
    private fun startRounds(set: ExerciseSet) = if (set == ExerciseSet.STRENGTH) 2 else 3

    private val all: Map<String, Exercise> by lazy {
        (strengthCircuit + strengthFinisher + strengthReserve + kneeCircuit + kneeFinisher + kneeReserve + stretch).associateBy { it.id }
    }

    /** Стандартное упражнение по id (у него есть клип с названием); null — упражнение из библиотеки зала. */
    fun byId(id: String): Exercise? = all[id]

    fun initial(set: ExerciseSet): ExerciseProgress =
        ExerciseProgress(set, doneBlocks = 0, bonusReps = 0, rounds = startRounds(set), extraAdded = 0)

    fun session(p: ExerciseProgress): ExerciseSession {
        val reserve = reserveOf(p.set)
        val exercises = circuitOf(p.set) + reserve.take(p.extraAdded.coerceIn(0, reserve.size))
        val circuit = exercises.map { ex ->
            ex to if (ex.baseReps != null) ex.baseReps + p.bonusReps else ex.baseSeconds!! + 3 * p.bonusReps
        }
        val fin = finisherOf(p.set)
        val finisherSeconds = fin.baseSeconds!! + 10 * (p.doneBlocks / 4)
        return ExerciseSession(p.rounds, circuit, listOf(fin to finisherSeconds), stretch.map { it to it.baseSeconds!! })
    }

    fun afterBlockDone(p: ExerciseProgress): ExerciseProgress {
        val done = p.doneBlocks + 1
        var bonus = p.bonusReps
        var rounds = p.rounds
        var extra = p.extraAdded
        if (done % 4 == 0) bonus += 2
        if (bonus >= 10) {
            if (rounds < MAX_ROUNDS) {
                rounds += 1
                bonus = 0
            } else if (extra < reserveOf(p.set).size) {
                // потолок 4 кругов пробит: следующий запасной, круги заново
                extra += 1
                rounds = startRounds(p.set)
                bonus = 0
            }
            // запас кончился: rounds остаётся 4, bonus растёт дальше без сброса
        }
        return ExerciseProgress(p.set, done, bonus, rounds, extra)
    }
}
