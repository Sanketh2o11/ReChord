package com.music.bitchord.playback

/**
 * The music as the vinyl player draws it: how loud its bass, melody and highs
 * are in the sound being heard right now.
 *
 * The playback side measures, the player screen draws. Levels are not smoothed
 * here; how fast a dot rises and falls belongs to the drawing, which knows its
 * own frame time.
 */
interface SoundLevels {
    /**
     * Whether a vinyl player is on screen and moving. Nothing is measured while
     * this is false, so every other player costs what it did before.
     */
    fun setWatched(watched: Boolean)

    /**
     * Fills [frame] with the sound being heard now, and allocates nothing: it is
     * called once for every frame drawn. False means the sound cannot be read,
     * as when it plays on another device, and [frame] is then left alone.
     */
    fun read(frame: SoundFrame): Boolean
}

/** One reading of [SoundLevels], kept and refilled by whoever draws it. */
class SoundFrame {
    /** Loudness of each band, from 0 for silence to 1. */
    var bass: Float = 0f
    var melody: Float = 0f
    var highs: Float = 0f

    /** How distorted the sound is, from 0 for clean to 1. */
    var roughness: Float = 0f

    /**
     * Counts up by one on every bass hit, and [melodyHits] on every new note, so
     * a hit that falls between two drawn frames is still seen. Only a change
     * means anything; the counts never go back to zero while a song plays.
     */
    var bassHits: Int = 0
    var melodyHits: Int = 0
}
