package com.music.bitchord

import com.music.bitchord.ui.components.clampFixedPitchDrag
import com.music.bitchord.ui.components.clampVariableHeightDrag
import org.junit.Assert.assertEquals
import org.junit.Test

/** Bounds safety checks for variable-height and fixed-pitch drag reordering. */
class ReorderDragBoundsTest {

    @Test
    fun `variable height drag clamps within upper and lower neighbours`() {
        val heights = listOf(100f, 150f)
        assertEquals(-100f, clampVariableHeightDrag(0f, -250f, startIndex = 1, otherHeights = heights))
        assertEquals(150f, clampVariableHeightDrag(0f, 300f, startIndex = 1, otherHeights = heights))
        assertEquals(40f, clampVariableHeightDrag(10f, 30f, startIndex = 1, otherHeights = heights))
    }

    @Test
    fun `variable height drag returns zero cleanly when startIndex is negative or shrunk`() {
        val heights = listOf(100f)
        assertEquals(0f, clampVariableHeightDrag(12f, 20f, startIndex = -1, otherHeights = heights))
        assertEquals(0f, clampVariableHeightDrag(12f, 20f, startIndex = 2, otherHeights = heights))
        assertEquals(0f, clampVariableHeightDrag(12f, 20f, startIndex = 0, otherHeights = emptyList()))
    }

    @Test
    fun `fixed pitch drag handles empty, single-item, negative index, and shrunk lists`() {
        assertEquals(0f, clampFixedPitchDrag(10f, 5f, startIndex = 0, itemCount = 0, pitch = 60f))
        assertEquals(0f, clampFixedPitchDrag(10f, 5f, startIndex = 0, itemCount = 1, pitch = 60f))
        assertEquals(0f, clampFixedPitchDrag(10f, 5f, startIndex = -1, itemCount = 3, pitch = 60f))
        assertEquals(0f, clampFixedPitchDrag(10f, 5f, startIndex = 3, itemCount = 2, pitch = 60f))
        assertEquals(-60f, clampFixedPitchDrag(0f, -150f, startIndex = 1, itemCount = 3, pitch = 60f))
        assertEquals(60f, clampFixedPitchDrag(0f, 150f, startIndex = 1, itemCount = 3, pitch = 60f))
    }
}
