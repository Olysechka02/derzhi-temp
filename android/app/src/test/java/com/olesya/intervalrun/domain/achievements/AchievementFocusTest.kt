package com.olesya.intervalrun.domain.achievements

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AchievementFocusTest {
    private fun st(id: String, section: AchSection) = AchievementState(id, id, id, section, false, null)

    private val states = listOf(
        st("a", AchSection.REGULARITY), st("b", AchSection.REGULARITY), st("c", AchSection.REGULARITY),
        st("d", AchSection.RECORDS), st("e", AchSection.RECORDS),
        st("f", AchSection.STEPPER_BODY),
    )

    @Test
    fun index_counts_header_and_rows_of_two() {
        // 0 счётчик; 1 заголовок «Регулярность»; 2 строка a,b; 3 строка c; 4 заголовок «Рекорды»; 5 строка d,e;
        // 6 заголовок «Степпер и тело» (раздел «Объём» пуст); 7 строка f
        assertEquals(2, AchievementFocus.itemIndex(states, "a"))
        assertEquals(2, AchievementFocus.itemIndex(states, "b"))
        assertEquals(3, AchievementFocus.itemIndex(states, "c"))
        assertEquals(5, AchievementFocus.itemIndex(states, "e"))
        assertEquals(7, AchievementFocus.itemIndex(states, "f"))
        assertNull(AchievementFocus.itemIndex(states, "zzz"))
    }

    @Test
    fun target_prefers_focus_then_first_new_in_screen_order() {
        assertEquals("e", AchievementFocus.target(states, setOf("c", "f"), focus = "e"))
        // новых два: «f» раньше в списке по id, но на экране выше «c»
        assertEquals("c", AchievementFocus.target(states, setOf("f", "c"), focus = null))
        assertEquals("c", AchievementFocus.target(states, setOf("c"), focus = "нет такого"))
        assertNull(AchievementFocus.target(states, emptySet(), focus = null))
    }
}
