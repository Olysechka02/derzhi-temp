package com.olesya.intervalrun.domain.address

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Охранный тест обращения: в строках интерфейса нет женских форм, обращённых к человеку. Список слов — из аудита
 * (docs/обращение-аудит.md); новые тексты пишутся без рода или через [Addressing.pick].
 */
class GenderNeutralTextTest {
    private val banned = Regex(
        "\\b(Сделала|сделала|делала|пробежала|внесла|видела|запускала|отпустила|закрепила|вписала|пришла|ушла|решила|получила|" +
            "дошла|Дошла|упёрлась|позанималась|зажала|Зажала|вернула|успела|остановилась|осталась|смогла|справилась|устала|" +
            "Интервальщица|готова|рада|уверена|довольна|сама)\\b",
    )

    /** Тексты, где обе формы названы намеренно (выбор обращения). */
    private val allowedFiles = setOf("OnboardingFlow.kt", "AddressSettings.kt", "VoiceAddress.kt", "Address.kt")

    private fun stringLiterals(text: String): List<String> =
        Regex("\"((?:[^\"\\\\\\n]|\\\\.)*)\"").findAll(text).map { it.groupValues[1] }.toList()

    @Test
    fun noFeminineFormsInUserFacingStrings() {
        val root = File("src/main/java")
        assertTrue("нет исходников: ${root.absolutePath}", root.exists())
        val bad = mutableListOf<String>()
        root.walkTopDown().filter { it.isFile && it.extension == "kt" && it.name !in allowedFiles }.forEach { f ->
            f.readLines(Charsets.UTF_8).forEachIndexed { i, line ->
                val code = line.trim()
                if (code.startsWith("//") || code.startsWith("*") || code.startsWith("/*")) return@forEachIndexed
                stringLiterals(line).forEach { s ->
                    // «сама» бывает про вещь («запись восстанавливалась сама», «главная сама переключит»): проверяем только про человека.
                    val m = banned.find(s) ?: return@forEach
                    if (m.value == "сама" && ("запись" in s || "главная" in s)) return@forEach
                    bad += "${f.name}:${i + 1}: $s"
                }
            }
        }
        assertEquals(bad.joinToString("\n"), emptyList<String>(), bad)
    }

    @Test
    fun pickFollowsTheChosenAddress() {
        val saved = Addressing.current
        try {
            Addressing.current = Address.FEMININE
            assertEquals("пробежала", Addressing.pick("пробежала", "пробежал"))
            Addressing.current = Address.MASCULINE
            assertEquals("пробежал", Addressing.pick("пробежала", "пробежал"))
        } finally {
            Addressing.current = saved
        }
    }
}
