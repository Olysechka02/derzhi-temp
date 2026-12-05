package com.olesya.intervalrun.domain.address

/**
 * Обращение к человеку: в каком роде приложение пишет и говорит о нём («пробежала» / «пробежал»). Не связано с
 * голосом озвучки: женский и мужской голос выбираются отдельно, возможны все четыре сочетания.
 */
enum class Address { FEMININE, MASCULINE }

/**
 * Действующее обращение для текстов, которые собираются без доступа к настройкам (чистые функции домена).
 * Выставляется при запуске приложения и после выбора в настройках; по умолчанию женское (у владельца ничего не меняется).
 * Предпочтительно писать текст без рода; [pick] — только там, где без рода не обойтись.
 */
object Addressing {
    @Volatile
    var current: Address = Address.FEMININE

    /** Форма с родом: [feminine] или [masculine] по выбранному обращению. */
    fun pick(feminine: String, masculine: String): String = if (current == Address.FEMININE) feminine else masculine
}
