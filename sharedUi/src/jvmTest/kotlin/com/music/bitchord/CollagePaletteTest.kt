package com.music.bitchord

import com.music.bitchord.ui.screens.collagePaletteIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class CollagePaletteTest {

    @Test
    fun aNameHashingToTheSmallestIntStillGetsAColour() {
        val name = "polygenelubricants"
        assertEquals(Int.MIN_VALUE, name.hashCode())
        assertTrue(collagePaletteIndex(name) in 0 until 6)
    }

    @Test
    fun everyOtherArtistKeepsTheColourTheyHad() {
        listOf("", "Radiohead", "Daft Punk", "Arijit Singh", "Björk").forEach { name ->
            assertEquals(name, abs(name.hashCode()) % 6, collagePaletteIndex(name))
        }
    }
}
