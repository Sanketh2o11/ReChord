package com.music.bitchord.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import coil3.compose.LocalPlatformContext
import com.music.bitchord.ui.graphics.ColorUtils
import com.music.bitchord.ui.graphics.Swatch
import com.music.bitchord.ui.graphics.paletteSwatches
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min

/**
 * The cover's colour for the controls under the vinyl player; null on every
 * other player. A [State], so that a fade is read by whatever draws it and
 * recomposes nothing on the way here.
 */
internal val LocalPlayerAccent = compositionLocalOf<State<Color>?> { null }

/** How fast colours follow a new cover, per second: the dots and the controls alike. */
private const val COLOUR_RATE = 3.5f

/** The share of the way to the new colour to go in [seconds]. */
internal fun colourShare(seconds: Float): Float = 1f - exp(-seconds * COLOUR_RATE)

internal fun Color.hasReached(other: Color): Boolean =
    abs(red - other.red) + abs(green - other.green) + abs(blue - other.blue) < 0.02f

/** [target], faded to as the dots are. At once where [snap] is set. */
@Composable
internal fun rememberFadingColor(target: Color, snap: Boolean): State<Color> {
    val color = remember { mutableStateOf(target) }
    LaunchedEffect(target, snap) {
        if (snap) color.value = target
        var last = withFrameNanos { it }
        while (color.value != target) {
            withFrameNanos { now ->
                val next = lerp(color.value, target, colourShare((now - last) / 1e9f))
                color.value = if (next.hasReached(target)) target else next
                last = now
            }
        }
    }
    return color
}

/** Recolours white content in [color], read in draw. Does nothing where it is null. */
internal fun Modifier.tintedBy(color: State<Color>?): Modifier =
    if (color == null) {
        this
    } else {
        drawWithCache {
            val bounds = size.toRect()
            val paint = Paint()
            onDrawWithContent {
                paint.colorFilter = ColorFilter.tint(color.value)
                drawIntoCanvas { canvas ->
                    canvas.saveLayer(bounds, paint)
                    drawContent()
                    canvas.restore()
                }
            }
        }
    }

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
