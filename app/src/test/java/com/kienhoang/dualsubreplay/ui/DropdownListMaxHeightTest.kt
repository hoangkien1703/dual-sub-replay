package com.kienhoang.dualsubreplay.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class DropdownListMaxHeightTest {
    private fun maxHeight(
        windowHeight: Int,
        anchorTop: Int,
        anchorBottom: Int,
    ) = dropdownListMaxHeight(windowHeight, anchorTop, anchorBottom, margin = 100, preferBelow = 600)

    @Test
    fun aFieldHighOnTheScreenOpensItsListBelowWithAllTheRoomThere() {
        assertEquals(1_500, maxHeight(windowHeight = 2_400, anchorTop = 700, anchorBottom = 800))
    }

    @Test
    fun aFieldLowOnTheScreenOpensItsListAboveRatherThanOverIt() {
        assertEquals(1_700, maxHeight(windowHeight = 2_400, anchorTop = 1_800, anchorBottom = 1_900))
    }

    @Test
    fun noRoomOnEitherSideNeverGoesBelowZero() {
        assertEquals(0, maxHeight(windowHeight = 300, anchorTop = 50, anchorBottom = 250))
    }
}
