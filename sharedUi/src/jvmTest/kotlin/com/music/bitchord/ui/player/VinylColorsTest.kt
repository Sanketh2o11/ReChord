package com.music.bitchord.ui.player

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.music.bitchord.ui.graphics.ColorUtils
import com.music.bitchord.ui.graphics.Swatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VinylColorsTest {

    @Test
    fun severalColoursGoStrongestSecondThenLightestOutwards() {
        val colors = vinylColorsOf(
            listOf(swatch(0xCC2222, 500), swatch(0x2244CC, 300), swatch(0x22AA44, 200)),
        )
        assertHue(0f, colors.inner)
        assertHue(228f, colors.middle)
        assertHue(135f, colors.outer)
    }

    @Test
    fun oneColourGetsLighterShadesAndNoOtherHue() {
        val colors = vinylColorsOf(listOf(swatch(0xCC2222, 900)))
        listOf(colors.inner, colors.middle, colors.outer).forEach { assertHue(0f, it) }
        assertTrue(lightness(colors.inner) < lightness(colors.middle))
        assertTrue(lightness(colors.middle) < lightness(colors.outer))
    }

    @Test
    fun blackAndWhiteStaysSilver() {
        val colors = vinylColorsOf(
            listOf(swatch(0x000000, 500), swatch(0xFFFFFF, 300), swatch(0x808080, 200)),
        )
        listOf(colors.inner, colors.middle, colors.outer).forEach { color ->
            assertEquals(color.red, color.green, 0.001f)
            assertEquals(color.green, color.blue, 0.001f)
            assertTrue(lightness(color) >= 0.6f)
        }
    }

    @Test
    fun aVeryDarkCoverIsBrightenedInItsOwnHue() {
        val colors = vinylColorsOf(listOf(swatch(0x3A0A0A, 800), swatch(0x000000, 200)))
        listOf(colors.inner, colors.middle, colors.outer).forEach { color ->
            assertHue(0f, color)
            assertTrue(lightness(color) >= 0.59f)
        }
    }

    private fun swatch(rgb: Int, population: Int) = Swatch(rgb or (0xFF shl 24), population)

    private fun hsl(color: Color) = FloatArray(3).also { ColorUtils.colorToHSL(color.toArgb(), it) }

    private fun lightness(color: Color) = hsl(color)[2]

    /** Within a few degrees, either side of red. */
    private fun assertHue(expected: Float, color: Color) {
        val hue = hsl(color)[0]
        val gap = Math.abs(hue - expected)
        assertTrue("hue $hue, expected $expected", minOf(gap, 360f - gap) < 4f)
    }
}
