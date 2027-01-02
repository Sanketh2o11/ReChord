package com.music.bitchord.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import coil3.compose.LocalPlatformContext
import com.music.bitchord.ui.graphics.ColorUtils
import com.music.bitchord.ui.graphics.Swatch
import com.music.bitchord.ui.graphics.paletteSwatches
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.min

/** The cover's colour for the controls under the vinyl player; null on every other player. */
internal val LocalPlayerAccent = compositionLocalOf<Color?> { null }

/** The three colours the vinyl player takes from a cover: its dots from the inside out. */
@Immutable
internal data class VinylColors(
    val inner: Color,
    /** Also the seek bar, the needle tip and the icons. */
    val middle: Color,
    val outer: Color,
)

/** For a black and white cover: no tint is made up for it. */
private val SilverVinylColors = VinylColors(Color(0xFFABABAB), Color(0xFFD4D4D4), Color.White)

@Composable
internal fun rememberVinylColors(imageUrl: String?): VinylColors {
    val context = LocalPlatformContext.current
    // Not keyed on the cover: the last song's colours stay until the next are read, then fade.
    var colors by remember { mutableStateOf(SilverVinylColors) }
    LaunchedEffect(imageUrl) {
        if (imageUrl == null) {
            colors = SilverVinylColors
            return@LaunchedEffect
        }
        val bitmap = loadArtworkPaletteBitmap(context, imageUrl) ?: return@LaunchedEffect
        colors = withContext(Dispatchers.Default) {
            vinylColorsOf(paletteSwatches(bitmap, 24, clearFilters = true))
        }
    }
    return colors
}

private class Tone(val hue: Float, val saturation: Float, val lightness: Float, val weight: Float) {
    fun isFarFrom(other: Tone): Boolean {
        val gap = abs(hue - other.hue)
        return min(gap, 360f - gap) >= 24f || abs(lightness - other.lightness) >= 0.18f
    }

    /** Lifted to [floor] at least, so a dark cover's colour still shows on a black record. */
    fun color(floor: Float, ceiling: Float, lift: Float = 0f): Color = Color(
        ColorUtils.HSLToColor(floatArrayOf(hue, saturation, (lightness + lift).coerceIn(floor, ceiling))),
    )
}

internal fun vinylColorsOf(swatches: List<Swatch>): VinylColors {
    val total = swatches.sumOf { it.population }.coerceAtLeast(1)
    val hsl = FloatArray(3)
    val tones = swatches.mapNotNull { swatch ->
        ColorUtils.colorToHSL(swatch.rgb, hsl)
        // Greys, near-blacks, near-whites and specks are not the cover's colour.
        if (hsl[1] < 0.25f || hsl[2] < 0.12f || hsl[2] > 0.92f || swatch.population < total / 100) {
            null
        } else {
            Tone(hsl[0], hsl[1], hsl[2], swatch.population * (0.4f + hsl[1]))
        }
    }.sortedByDescending { it.weight }

    val picks = mutableListOf<Tone>()
    for (tone in tones) if (picks.size < 5 && picks.all { tone.isFarFrom(it) }) picks += tone
    val first = picks.firstOrNull() ?: return SilverVinylColors
    val second = picks.getOrNull(1)
    val lightest = picks.drop(2).maxByOrNull { it.lightness }
    return VinylColors(
        inner = first.color(0.6f, 0.8f),
        // A cover of one colour gets lighter shades of it, never another hue.
        middle = second?.color(0.62f, 0.82f) ?: first.color(0.62f, 0.82f, lift = 0.12f),
        outer = lightest?.color(0.74f, 0.9f) ?: (second ?: first).color(0.74f, 0.9f, lift = 0.24f),
    )
}
