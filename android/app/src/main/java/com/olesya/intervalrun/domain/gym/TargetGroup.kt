package com.olesya.intervalrun.domain.gym

import kotlinx.serialization.Serializable

/** Целевая группа мышц программы — по ней на карточке рисуется силуэт. */
@Serializable
enum class TargetGroup(val label: String) {
    GLUTES("Ягодицы"),
    QUADS("Ноги"),
    CALVES("Икры"),
    BACK("Спина"),
    ARM("Руки"),
    CHEST("Грудь"),
    ABS("Пресс"),
    FULL("Всё тело"),
    ;

    companion object {
        /** Порядок выбора в редакторе. */
        val PICKER: List<TargetGroup> = listOf(GLUTES, QUADS, CALVES, BACK, ARM, CHEST, ABS, FULL)

        /**
         * Группа программы: выбранная в редакторе, иначе — заложенная для программ сида
         * (legs → ягодицы, arms → руки, old → спина, general → всё тело), иначе всё тело.
         */
        fun of(p: GymProgram): TargetGroup = allOf(p).first()

        /** Все группы программы: выбранные в редакторе (можно несколько), иначе одна заложенная ([of]). Не пусто. */
        fun allOf(p: GymProgram): List<TargetGroup> = p.targets.ifEmpty {
            listOf(
                when (p.id) {
                    "legs" -> GLUTES
                    "arms" -> ARM
                    "old" -> BACK
                    else -> FULL
                },
            )
        }

        /** Подпись групп для карточки: «Спина · Руки». */
        fun label(groups: List<TargetGroup>): String = groups.joinToString(" · ") { it.label }

        /** В базе — имена через запятую (одно имя — как до правок 7); null — по умолчанию. */
        fun encode(groups: List<TargetGroup>): String? = groups.distinct().takeIf { it.isNotEmpty() }?.joinToString(",") { it.name }

        fun decode(text: String?): List<TargetGroup> =
            text.orEmpty().split(',').mapNotNull { n -> entries.firstOrNull { it.name == n.trim() } }.distinct()

        /**
         * Нажатие на чип в мультивыборе: «Всё тело» — это «все», поэтому выбирается отдельно (снимает остальные);
         * любая другая группа снимает «Всё тело». Последнюю группу снять нельзя — остаётся хотя бы одна.
         */
        fun toggle(selected: List<TargetGroup>, t: TargetGroup): List<TargetGroup> = when {
            t == FULL -> listOf(FULL)
            t in selected -> if (selected.size == 1) selected else selected - t
            else -> (selected - FULL + t).sortedBy { PICKER.indexOf(it) }
        }
    }
}
