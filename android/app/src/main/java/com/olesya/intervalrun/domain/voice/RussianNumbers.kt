package com.olesya.intervalrun.domain.voice

enum class Gender { M, F }

/** Форма слова при числе: 0 — «один километр», 1 — «два километра», 2 — «пять километров». */
fun plural(n: Int): Int {
    val a = kotlin.math.abs(n)
    if (a % 100 in 11..14) return 2
    return when (a % 10) {
        1 -> 0
        in 2..4 -> 1
        else -> 2
    }
}

/** Число 0..999 → id клипов: 241 (F) → ["num_200", "num_40", "num_1_f"]. */
fun numberClips(n: Int, g: Gender): List<String> = numberClips(n, g, accusative = false)

/**
 * [accusative] влияет только на женский род единицы: «одну» (num_1_fa) — «на одну секунду».
 * «две», «двадцать» и т.п. в винительном совпадают с именительным.
 */
internal fun numberClips(n: Int, g: Gender, accusative: Boolean): List<String> {
    require(n in 0..999) { "number out of range: $n" }
    if (n == 0) return listOf("num_0")
    val out = mutableListOf<String>()
    val hundreds = n / 100 * 100
    if (hundreds > 0) out += "num_$hundreds"
    val rest = n % 100
    if (rest in 1..19) {
        out += unit(rest, g, accusative)
    } else if (rest > 0) {
        out += "num_${rest / 10 * 10}"
        if (rest % 10 > 0) out += unit(rest % 10, g, accusative)
    }
    return out
}

private fun unit(n: Int, g: Gender, accusative: Boolean): String = when {
    g == Gender.F && n == 1 -> if (accusative) "num_1_fa" else "num_1_f"
    g == Gender.F && n == 2 -> "num_2_f"
    else -> "num_$n"
}
