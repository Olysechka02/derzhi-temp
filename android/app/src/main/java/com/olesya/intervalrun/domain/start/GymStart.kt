package com.olesya.intervalrun.domain.start

import com.olesya.intervalrun.domain.gym.GymProgram
import com.olesya.intervalrun.domain.gym.PlanItem
import com.olesya.intervalrun.domain.gym.ProgramEdit
import com.olesya.intervalrun.domain.gym.TargetGroup

/** Где человек занимается: зал с тренажёрами или дома / на улице (только свой вес, гантели, резинка). */
enum class GymPlace { GYM, NO_MACHINE }

/**
 * Стартовые программы зала выбранного уровня. Упражнения — только из каталога приложения (id проверяет тест);
 * для [GymPlace.NO_MACHINE] — только те, что делаются без тренажёров. Весов нет: человек вписывает их сам на первой
 * тренировке (строка-подсказка — [firstWeightHint]), со второй работает обычная рекомендация.
 *
 * Сколько программ — решают уровень и [daysPerWeek] (2, 3 или 4; другое число приводится к ближайшему):
 *  - начальный: две тренировки на всё тело (А и Б) при любом числе дней, при трёх-четырёх они чередуются;
 *  - средний: «Верх» и «Низ»; при четырёх днях ещё «Верх Б» и «Низ Б» с другими упражнениями;
 *  - продвинутый: три тренировки по группам мышц; при четырёх днях четыре.
 * Программа — плоский список упражнений (6 / 7 / 7–8): ни строки степпера, ни отдельного блока «Пресс»; упражнения на
 * кор — обычные упражнения в конце списка. Степпер живёт на своей вкладке.
 */
fun gymStart(level: Level, place: GymPlace, daysPerWeek: Int): List<GymProgram> {
    val days = daysPerWeek.coerceIn(2, 4)
    val specs = GymStartData.specs(level, place, days)
    return specs.map { s ->
        GymProgram(
            id = ProgramEdit.CUSTOM_PROGRAM_PREFIX + "start_" + s.code,
            name = s.name,
            items = s.items.take(targetSize(level) - s.abs.size) + s.abs,
            abs = emptyList(),
            stretch = emptyList(),
            targets = listOf(s.target),
        )
    }
}

/** Строка перед первым подходом, пока у упражнения нет веса: «Возьми вес, с которым сделаешь 12 повторов и останется сил ещё на два». */
fun firstWeightHint(reps: Int?): String = "Возьми вес, с которым сделаешь ${reps ?: 12} ${repsWord(reps ?: 12)} и останется сил ещё на два"

private fun repsWord(n: Int): String {
    val m100 = n % 100
    val m10 = n % 10
    return when {
        m100 in 11..14 -> "повторов"
        m10 == 1 -> "повтор"
        m10 in 2..4 -> "повтора"
        else -> "повторов"
    }
}

internal data class StartSpec(
    val code: String,
    val name: String,
    val target: TargetGroup,
    val items: List<PlanItem>,
    val abs: List<PlanItem>,
)

internal object GymStartData {
    private fun w(id: String, sets: Int, reps: Int = 12) = PlanItem(id, sets, reps = reps)
    private fun t(id: String, sets: Int, sec: Int) = PlanItem(id, sets, seconds = sec)
    private fun spec(code: String, name: String, target: TargetGroup, items: List<PlanItem>, abs: List<PlanItem>) =
        StartSpec(code, name, target, items, abs)

    fun specs(level: Level, place: GymPlace, days: Int): List<StartSpec> = when (place) {
        GymPlace.GYM -> gym(level, days)
        GymPlace.NO_MACHINE -> home(level, days)
    }

    // ---------------- Зал с тренажёрами ----------------

    private fun gym(level: Level, days: Int): List<StartSpec> = when (level) {
        Level.BEGINNER -> listOf(
            spec(
                "gym_full_a", "Всё тело А", TargetGroup.FULL,
                listOf(
                    w("leg_press", 3), w("machine_bench_press", 3), w("lat_pulldown", 3),
                    w("seated_leg_curl", 3), w("machine_shoulder_military_press", 2), w("hip_abduction", 2),
                ),
                listOf(t("plank", 2, 30)),
            ),
            spec(
                "gym_full_b", "Всё тело Б", TargetGroup.FULL,
                listOf(
                    w("leg_extension", 3), w("chest_fly_machine", 3), w("seated_row", 3),
                    w("hip_adduction", 2), w("rear_delt_machine", 2), w("rope_pushdown", 2),
                ),
                listOf(w("ab_crunch_machine", 2)),
            ),
        )
        Level.INTERMEDIATE -> buildList {
            add(
                spec(
                    "gym_upper", "Верх", TargetGroup.BACK,
                    listOf(
                        w("machine_bench_press", 3), w("lat_pulldown", 3), w("machine_shoulder_military_press", 3),
                        w("seated_row", 3), w("rear_delt_machine", 3), w("rope_pushdown", 3), w("db_curl", 3),
                    ),
                    listOf(t("plank", 3, 40)),
                ),
            )
            add(
                spec(
                    "gym_lower", "Низ", TargetGroup.QUADS,
                    listOf(
                        w("leg_press", 3), w("romanian_deadlift", 3), w("seated_leg_curl", 3), w("leg_extension", 3),
                        w("glute_bridge", 3), w("hip_abduction", 3), w("standing_calf_raises", 3, 15),
                    ),
                    listOf(w("russian_twist", 3, 20)),
                ),
            )
            if (days == 4) {
                add(
                    spec(
                        "gym_upper_b", "Верх Б", TargetGroup.CHEST,
                        listOf(
                            w("incline_db_press", 3), w("v_bar_pulldown", 3), w("dumbbell_shoulder_press", 3),
                            w("one_arm_dumbbell_row", 3), w("chest_fly_machine", 3), w("triceps_pushdown", 3), w("hammer_curls", 3),
                        ),
                        listOf(w("crunches", 3, 20)),
                    ),
                )
                add(
                    spec(
                        "gym_lower_b", "Низ Б", TargetGroup.GLUTES,
                        listOf(
                            w("hack_squat", 3), w("smith_machine_stiff_legged_deadlift", 3), w("lying_leg_curl", 3),
                            w("bulgarian_squat", 3), w("hip_adduction", 3), w("hip_abduction", 3), w("seated_calf_raise", 3, 15),
                        ),
                        listOf(t("plank", 3, 40)),
                    ),
                )
            }
        }
        Level.ADVANCED -> buildList {
            if (days == 4) {
                add(
                    spec(
                        "gym_legs", "Ноги", TargetGroup.QUADS,
                        listOf(
                            w("smith_machine_squat", 4), w("leg_press", 4), w("hack_squat", 3), w("leg_extension", 3),
                            w("seated_leg_curl", 3), w("romanian_deadlift", 3), w("standing_calf_raises", 4, 15),
                        ),
                        listOf(t("plank", 3, 45)),
                    ),
                )
            } else {
                add(
                    spec(
                        "gym_legs_glutes", "Ноги и ягодицы", TargetGroup.QUADS,
                        listOf(
                            w("smith_machine_squat", 4), w("romanian_deadlift", 4), w("leg_press", 3), w("seated_leg_curl", 3),
                            w("leg_extension", 3), w("glute_bridge", 3), w("hip_abduction", 3), w("standing_calf_raises", 4, 15),
                        ),
                        listOf(t("plank", 3, 45)),
                    ),
                )
            }
            add(
                spec(
                    "gym_back_biceps", "Спина и бицепс", TargetGroup.BACK,
                    listOf(
                        w("lat_pulldown", 4), w("seated_row", 4), w("leverage_iso_row", 3), w("one_arm_dumbbell_row", 3),
                        w("straight_arm_pulldown", 3), w("rear_delt_machine", 3), w("db_curl", 3), w("hammer_curls", 3),
                    ),
                    listOf(w("cable_crunch", 3, 15)),
                ),
            )
            add(
                spec(
                    "gym_chest_shoulders", "Грудь, плечи, трицепс", TargetGroup.CHEST,
                    listOf(
                        w("dumbbell_bench_press", 4), w("incline_db_press", 4), w("chest_fly_machine", 3),
                        w("dumbbell_shoulder_press", 4), w("side_lateral_raise", 3), w("rope_pushdown", 3),
                        w("lying_dumbbell_tricep_extension", 3),
                    ),
                    listOf(w("reverse_crunch", 3, 15)),
                ),
            )
            if (days == 4) {
                add(
                    spec(
                        "gym_glutes", "Ягодицы и пресс", TargetGroup.GLUTES,
                        listOf(
                            w("glute_bridge", 4), w("pull_through", 3), w("hip_abduction", 3), w("bulgarian_squat", 3),
                            w("reverse_hyperextension", 3, 15), w("hip_adduction", 3), w("seated_calf_raise", 3, 15),
                        ),
                        listOf(w("cable_crunch", 3, 15), t("plank", 3, 45)),
                    ),
                )
            }
        }
    }

    // ---------------- Дома или на улице: свой вес, гантели, резинка ----------------

    private fun home(level: Level, days: Int): List<StartSpec> = when (level) {
        Level.BEGINNER -> listOf(
            spec(
                "home_full_a", "Всё тело А", TargetGroup.FULL,
                listOf(
                    w("bodyweight_squat", 3), w("knee_pushup", 3), w("superman", 3),
                    w("butt_lift_bridge", 3), w("bodyweight_walking_lunge", 2), w("side_leg_raises", 2),
                ),
                listOf(t("plank", 2, 30)),
            ),
            spec(
                "home_full_b", "Всё тело Б", TargetGroup.FULL,
                listOf(
                    w("split_squats", 3), w("incline_push_up_medium", 3), w("hyperextensions_with_no_hyperextension_bench", 3),
                    w("glute_kickback", 2), w("step_up_with_knee_raise", 2), w("body_tricep_press", 2),
                ),
                listOf(w("dead_bug", 2, 10)),
            ),
        )
        Level.INTERMEDIATE -> buildList {
            add(
                spec(
                    "home_upper", "Верх", TargetGroup.BACK,
                    listOf(
                        w("dumbbell_floor_press", 3), w("bent_over_two_dumbbell_row", 3), w("dumbbell_shoulder_press", 3),
                        w("pushups", 3), w("side_lateral_raise", 3), w("dumbbell_bicep_curl", 3), w("tricep_dumbbell_kickback", 3),
                    ),
                    listOf(t("plank", 3, 40)),
                ),
            )
            add(
                spec(
                    "home_lower", "Низ", TargetGroup.QUADS,
                    listOf(
                        w("dumbbell_squat", 3), w("stiff_legged_dumbbell_deadlift", 3), w("bulgarian_squat", 3),
                        w("single_leg_glute_bridge", 3), w("dumbbell_rear_lunge", 3), w("standing_dumbbell_calf_raise", 3, 15),
                        w("side_leg_raises", 3, 15),
                    ),
                    listOf(w("russian_twist", 3, 20)),
                ),
            )
            if (days == 4) {
                add(
                    spec(
                        "home_upper_b", "Верх Б", TargetGroup.CHEST,
                        listOf(
                            w("push_up_wide", 3), w("one_arm_dumbbell_row", 3), w("arnold_dumbbell_press", 3),
                            w("seated_bent_over_rear_delt_raise", 3), w("hammer_curls", 3),
                            w("standing_dumbbell_triceps_extension", 3), w("front_dumbbell_raise", 3),
                        ),
                        listOf(w("crunches", 3, 20)),
                    ),
                )
                add(
                    spec(
                        "home_lower_b", "Низ Б", TargetGroup.GLUTES,
                        listOf(
                            w("dumbbell_lunges", 3), w("plie_chest", 3), w("hip_extension_with_bands", 3), w("butt_lift_bridge", 3, 15),
                            w("step_up_with_knee_raise", 3), w("dumbbell_seated_one_leg_calf_raise", 3, 15), w("monster_walk", 3, 15),
                        ),
                        listOf(t("plank", 3, 40)),
                    ),
                )
            }
        }
        Level.ADVANCED -> buildList {
            if (days == 4) {
                add(
                    spec(
                        "home_legs", "Ноги", TargetGroup.QUADS,
                        listOf(
                            w("dumbbell_squat", 4), w("bulgarian_squat", 4), w("dumbbell_rear_lunge", 3), w("dumbbell_step_ups", 3),
                            w("plie_chest", 3), w("standing_dumbbell_calf_raise", 4, 15), w("dumbbell_seated_one_leg_calf_raise", 3, 15),
                        ),
                        listOf(t("plank", 3, 45)),
                    ),
                )
            } else {
                add(
                    spec(
                        "home_legs_glutes", "Ноги и ягодицы", TargetGroup.QUADS,
                        listOf(
                            w("dumbbell_squat", 4), w("stiff_legged_dumbbell_deadlift", 4), w("bulgarian_squat", 3),
                            w("dumbbell_rear_lunge", 3), w("single_leg_glute_bridge", 3), w("dumbbell_step_ups", 3),
                            w("standing_dumbbell_calf_raise", 4, 15), w("monster_walk", 3, 15),
                        ),
                        listOf(t("plank", 3, 45)),
                    ),
                )
            }
            add(
                spec(
                    "home_back_biceps", "Спина и бицепс", TargetGroup.BACK,
                    listOf(
                        w("bent_over_two_dumbbell_row", 4), w("one_arm_dumbbell_row", 4), w("superman", 3),
                        w("straight_arm_dumbbell_pullover", 3), w("seated_bent_over_rear_delt_raise", 3),
                        w("dumbbell_bicep_curl", 3), w("hammer_curls", 3),
                    ),
                    listOf(w("crunches", 3, 20)),
                ),
            )
            add(
                spec(
                    "home_chest_shoulders", "Грудь, плечи, трицепс", TargetGroup.CHEST,
                    listOf(
                        w("dumbbell_floor_press", 4), w("push_ups_with_feet_elevated", 4), w("dumbbell_shoulder_press", 4),
                        w("arnold_dumbbell_press", 3), w("side_lateral_raise", 3), w("standing_dumbbell_triceps_extension", 3),
                        w("tricep_dumbbell_kickback", 3),
                    ),
                    listOf(w("reverse_crunch", 3, 15)),
                ),
            )
            if (days == 4) {
                add(
                    spec(
                        "home_glutes", "Ягодицы и пресс", TargetGroup.GLUTES,
                        listOf(
                            w("single_leg_glute_bridge", 4), w("stiff_legged_dumbbell_deadlift", 3), w("hip_extension_with_bands", 3),
                            w("monster_walk", 3, 15), w("glute_kickback", 3, 15), w("side_leg_raises", 3, 15), w("dumbbell_lunges", 3),
                        ),
                        listOf(w("crunches", 3, 20), t("plank", 3, 45)),
                    ),
                )
            }
        }
    }
}

/** Сколько упражнений в программе: начальный 6, средний 7, продвинутый до 8. */
private fun targetSize(level: Level): Int = when (level) {
    Level.BEGINNER -> 6
    Level.INTERMEDIATE -> 7
    Level.ADVANCED -> 8
}
