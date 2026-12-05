package com.olesya.intervalrun.domain.plan

import org.junit.Assert.assertEquals
import org.junit.Test

class ReorderTest {
    /** Заглавные — выполненные/идущий (не двигаются), строчные — переставляемые. */
    private fun movable(s: String) = s[0].isLowerCase()

    @Test fun fixedItemsKeepTheirSlotsWhenInterleaved() {
        val list = listOf("A", "b", "C", "d", "e")
        assertEquals(listOf("A", "e", "C", "b", "d"), moveAmongMovable(list, 4, 0, ::movable))
        assertEquals(listOf("A", "d", "C", "e", "b"), moveAmongMovable(list, 1, 2, ::movable))
    }

    @Test fun fixedOrSameIndexIsNoOp() {
        val list = listOf("A", "b", "c")
        assertEquals(list, moveAmongMovable(list, 0, 1, ::movable))
        assertEquals(list, moveAmongMovable(list, 1, 0, ::movable))
        assertEquals(listOf("A", "c", "b"), moveAmongMovable(list, 1, 99, ::movable))
    }
}
