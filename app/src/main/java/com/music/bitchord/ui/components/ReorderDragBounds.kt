package com.music.bitchord.ui.components

/**
 * Clamps a variable-height vertical drag distance to the combined height of the
 * rows above and below the slot where the gesture began.
 *
 * Returns `0f` when the list is empty or [startIndex] is out of range for
 * [otherHeights], preventing [IllegalArgumentException] from invalid `take` /
 * `coerceIn` bounds if list membership changes around an active drag.
 */
internal fun clampVariableHeightDrag(
    currentTotalDrag: Float,
    delta: Float,
    startIndex: Int,
    otherHeights: List<Float>,
): Float {
    if (otherHeights.isEmpty() || startIndex !in 0..otherHeights.size) return 0f
    val minDrag = -otherHeights.take(startIndex).sumOf { it.coerceAtLeast(0f).toDouble() }.toFloat()
    val maxDrag = otherHeights.drop(startIndex).sumOf { it.coerceAtLeast(0f).toDouble() }.toFloat()
    val safeMin = if (minDrag < 0f) minDrag else 0f
    val safeMax = if (maxDrag > 0f) maxDrag else 0f
    return (currentTotalDrag + delta).coerceIn(safeMin, safeMax)
}

/**
 * Clamps a fixed-pitch vertical drag distance to the first and last slot of
 * a list of size [itemCount].
 *
 * Returns `0f` when [pitch] is non-positive, fewer than two rows exist, or
 * [startIndex] is no longer valid in the current list.
 */
internal fun clampFixedPitchDrag(
    currentTotalDrag: Float,
    delta: Float,
    startIndex: Int,
    itemCount: Int,
    pitch: Float,
): Float {
    if (pitch <= 0f || itemCount <= 1 || startIndex !in 0 until itemCount) return 0f
    val minDrag = (-startIndex * pitch).coerceAtMost(0f)
    val maxDrag = ((itemCount - 1 - startIndex) * pitch).coerceAtLeast(0f)
    return (currentTotalDrag + delta).coerceIn(minDrag, maxDrag)
}
