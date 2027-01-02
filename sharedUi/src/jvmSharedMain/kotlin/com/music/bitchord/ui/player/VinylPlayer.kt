package com.music.bitchord.ui.player

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import coil3.compose.AsyncImage
import com.music.bitchord.playback.SoundFrame
import com.music.bitchord.playback.SoundLevels
import com.music.bitchord.sharedui.resources.*
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

// The record in the artwork's square, as shares of its side.
private const val DISC_RADIUS = 0.36f
private const val DISC_CENTRE_X = 0.47f
private const val DISC_CENTRE_Y = 0.5f

// Everything else in disc radii.
private const val LABEL_RADIUS = 0.629f
private const val SPINDLE_RADIUS = 0.043f
private const val PIVOT_X = 1.19f
private const val PIVOT_Y = -1f
private const val ARM_LENGTH = 1.45f
private const val OUTER_GROOVE = 0.966f
private const val INNER_GROOVE = 0.672f
private const val GROOVES = 34

/** The radius of the record in the units the dots and the arm are measured in. */
private const val UNITS = 116f

private const val DEGREES = 57.29578f
private const val REST_ANGLE = -4f

/** 33 1/3 turns a minute. */
private const val RECORD_SPEED = 200f
private const val MOTOR_SECONDS = 0.4f
private const val NEEDLE_LIFT_SECONDS = 0.55f
private const val COVER_FADE_MS = 700

private const val DOTS = 1900
private const val WAVES = 8

/** A smoothed frame time past this, for this long, and half the dots are left out. */
private const val LATE_FRAME_SECONDS = 0.022f
private const val LATE_RUN_SECONDS = 1f

/** The most one frame counts for in that average, so a single stall says little. */
private const val COUNTED_FRAME_SECONDS = 0.04f

private fun ease(rate: Float, dt: Float): Float = 1f - exp(-dt * rate)

/**
 * The arm's angle, in degrees from straight down towards the record, with its
 * tip [progress] of the way through the song.
 */
private fun needleAngle(progress: Float): Float {
    val centre = hypot(PIVOT_X, PIVOT_Y)
    val groove = 0.957f - 0.284f * progress.coerceIn(0f, 1f)
    val cosine = (centre * centre + ARM_LENGTH * ARM_LENGTH - groove * groove) / (2f * ARM_LENGTH * centre)
    return atan2(PIVOT_X, -PIVOT_Y) * DEGREES - acos(cosine.coerceIn(-1f, 1f)) * DEGREES
}

/** Where the record sits in a box of this size, in pixels. */
private class Deck(width: Float, height: Float) {
    val side = min(width, height)
    val radius = side * DISC_RADIUS
    val centre = Offset((width - side) / 2f + side * DISC_CENTRE_X, (height - side) / 2f + side * DISC_CENTRE_Y)
    val pivot = Offset(centre.x + radius * PIVOT_X, centre.y + radius * PIVOT_Y)

    val grooveStroke = Stroke(radius * 1.3f / 232f)
    val rimStroke = Stroke(radius / UNITS)
    val spindleStroke = Stroke(radius * 2f / UNITS)

    /** The light lying across the record. */
    val sheen = Brush.sweepGradient(
        0f to Color.Transparent,
        0.08f to Color.Transparent,
        0.13f to Color.White.copy(alpha = 0.14f),
        0.19f to Color.Transparent,
        0.57f to Color.Transparent,
        0.63f to Color.White.copy(alpha = 0.1f),
        0.69f to Color.Transparent,
        1f to Color.Transparent,
        center = centre,
    )

    /** Whether [at] is on the arm, give or take [reach]. */
    fun isOnArm(at: Offset, angle: Float, reach: Float): Boolean {
        val length = radius * ARM_LENGTH
        val dx = -sin(angle / DEGREES) * length
        val dy = cos(angle / DEGREES) * length
        // From below the pivot to the tip: the pivot itself turns nothing.
        val along = (((at.x - pivot.x) * dx + (at.y - pivot.y) * dy) / (length * length)).coerceIn(0.3f, 1.05f)
        return hypot(at.x - pivot.x - dx * along, at.y - pivot.y - dy * along) <= reach
    }
}

/**
 * Everything that moves, stepped by elapsed time so that 60, 90 and 120 Hz
 * look the same. Plain fields, read and written in the draw phase only, and
 * nothing allocated once it is built.
 */
private class VinylMotion {
    // What the screen says is happening.
    var playing = false
    var held = false
    var still = false
    var shown = 0f
    var levels: SoundLevels? = null
    private var colors: VinylColors? = null
    private var songKey: String? = null

    // What is drawn.
    var angle = 0f
    var needle = REST_ANGLE
    var inner = Color.White
    var middle = Color.White
    var outer = Color.White
    var swell = 1f
    var settled = false
    var fewDots = false

    private var deckSize = Size.Unspecified
    private var deck: Deck? = null

    /** Built again only when the box changes size, not once a frame. */
    fun deck(size: Size): Deck {
        deck?.let { if (size == deckSize) return it }
        deckSize = size
        return Deck(size.width, size.height).also { deck = it }
    }

    private var lastNanos = 0L
    private var running = false
    private var frameSeconds = 0.016f
    private var lateSeconds = 0f
    private var spin = 0f
    private var lift = 0f
    private var time = 0f
    private var flow = 0f
    private var coloured = false

    private val frame = SoundFrame()
    private var primed = false
    private var bassHits = 0
    private var melodyHits = 0
    private var bass = 0f
    private var melody = 0f
    private var highs = 0f
    private var rough = 0f
    private var usualBass = 0f
    private var beat = 0f
    private var quiet = 0f
    private var pull = 0f
    private var burst = 0f
    private var sinceWave = 1f

    private val waveAge = FloatArray(WAVES)
    private val waveStrength = FloatArray(WAVES)
    private val wavePhase = FloatArray(WAVES)
    private val waveSpeed = FloatArray(WAVES)
    private val waveWidth = FloatArray(WAVES)
    private val waveLife = FloatArray(WAVES)

    private val dotAngle = FloatArray(DOTS)
    private val dotRadius = FloatArray(DOTS)
    private val dotSize = FloatArray(DOTS)
    private val dotAlpha = FloatArray(DOTS)
    private val dotPhase = FloatArray(DOTS)

    init {
        val random = Random(33)
        for (i in 0 until DOTS) {
            val k = random.nextFloat()
            val group = group(i)
            val start = if (group == 0) 113f else if (group == 1) 125f else 141f
            val spread = if (group == 0) 38f else if (group == 1) 50f else 58f
            dotAngle[i] = random.nextFloat() * (2 * PI).toFloat()
            dotRadius[i] = start + k.pow(1.5f) * spread
            dotSize[i] = 0.9f + random.nextFloat() * 1.3f
            dotAlpha[i] = 0.95f - 0.4f * k
            dotPhase[i] = random.nextFloat() * (2 * PI).toFloat()
        }
    }

    /** Four dots in nine move to the bass, three to the melody, two to the highs. */
    private fun group(dot: Int): Int = when {
        dot % 9 < 4 -> 0
        dot % 9 < 7 -> 1
        else -> 2
    }

    /** There is something to move. Only after a [rest] does the time in between not count. */
    fun wake() {
        settled = false
        if (running) return
        running = true
        lastNanos = 0L
    }

    /** No more frames are being asked for. */
    fun rest() {
        running = false
        primed = false
    }

    /** Takes up the song and its colours as they are now, without stopping anything. */
    fun follow(song: String, tones: VinylColors) {
        colors = tones
        if (songKey != null && songKey != song) {
            lift = NEEDLE_LIFT_SECONDS
            usualBass = 0f
            beat = 0f
            quiet = 0f
            fewDots = false
            lateSeconds = 0f
            primed = false
        }
        songKey = song
    }

    fun step(nanos: Long) {
        val dt = if (lastNanos == 0L) 0f else ((nanos - lastNanos) / 1e9f).coerceIn(0f, 0.25f)
        lastNanos = nanos
        // Both wrap where every sine below comes round to the same value.
        time = (time + dt) % (2 * PI).toFloat()
        if (lift > 0f) lift -= dt
        val moving = playing && !held && lift <= 0f

        spin += ((if (playing && !held && !still) RECORD_SPEED else 0f) - spin) * ease(1f / MOTOR_SECONDS, dt)
        if (still) spin = 0f
        angle = (angle + spin * dt) % 360f

        if (playing && !still && dt > 0f) {
            val counted = min(dt, COUNTED_FRAME_SECONDS)
            frameSeconds += (counted - frameSeconds) * 0.05f
            lateSeconds = if (frameSeconds > LATE_FRAME_SECONDS) lateSeconds + counted else 0f
            if (lateSeconds >= LATE_RUN_SECONDS) fewDots = true
        }

        var heard = false
        var nowBass = 0f
        var nowMelody = 0f
        var nowHighs = 0f
        var nowRough = 0f
        var bassHit = false
        var melodyHit = false
        if (moving && !still) {
            heard = levels?.read(frame) == true
            if (heard) {
                nowBass = frame.bass
                nowMelody = frame.melody
                nowHighs = frame.highs
                nowRough = frame.roughness
                bassHit = primed && frame.bassHits != bassHits
                melodyHit = primed && frame.melodyHits != melodyHits
                bassHits = frame.bassHits
                melodyHits = frame.melodyHits
                primed = true
            } else {
                primed = false
                // The sound cannot be read: gentle steady waves, and no beats made up.
                nowBass = 0.22f
                nowMelody = 0.22f
                nowHighs = 0.16f
            }
        } else {
            // Hits counted while nothing was read are not news when reading starts again.
            primed = false
        }

        val rise = nowBass - usualBass
        usualBass += (nowBass - usualBass) * ease(4f, dt)
        sinceWave += dt
        beat = max(nowBass, beat * exp(-dt / 14f))
        rough += (nowRough - rough) * ease(5f, dt)

        // A beat that drops out for a while draws the dots in, and they burst on the next hit.
        quiet = if (heard && nowBass < 0.2f && beat > 0.45f) quiet + dt else 0f
        val pulledBefore = pull
        val pullTarget = if (quiet > 0.7f) min(1f, (quiet - 0.7f) / 2.6f) else 0f
        pull += (pullTarget - pull) * ease(if (quiet > 0f) 5f else 16f, dt)

        if (bassHit && sinceWave > 0.38f) {
            val released = pulledBefore > 0.4f
            if (released) burst = 1f
            val strength = min(1f, 0.5f + max(0f, rise) * 1.3f) + if (released) 0.7f else 0f
            addWave(strength, time * 9f, 80f, 260f, 1.3f)
        } else if (melodyHit && beat < 0.35f && sinceWave > 0.5f) {
            addWave(0.5f, time * 3f, 34f, 900f, 3.4f)
        }
        burst *= exp(-dt * 2.2f)

        val release = if (beat < 0.35f) 2.5f else 6f
        bass += (nowBass - bass) * ease(if (nowBass > bass) 28f else release, dt)
        melody += (nowMelody - melody) * ease(if (nowMelody > melody) 28f else release, dt)
        highs += (nowHighs - highs) * ease(if (nowHighs > highs) 28f else release, dt)
        flow = (flow + dt * (0.5f + 1.3f * beat + rough)) % (20 * PI).toFloat()
        swell = if (still) 1f else 1f + bass * bass * 0.03f

        var wavesLeft = false
        for (w in 0 until WAVES) {
            waveAge[w] += dt
            if (waveAge[w] < waveLife[w]) wavesLeft = true
        }

        var colourSettled = true
        colors?.let { target ->
            val share = if (still || !coloured) 1f else colourShare(dt)
            inner = lerp(inner, target.inner, share)
            middle = lerp(middle, target.middle, share)
            outer = lerp(outer, target.outer, share)
            coloured = true
            colourSettled = inner.hasReached(target.inner) && middle.hasReached(target.middle) && outer.hasReached(target.outer)
        }

        val needleTarget = when {
            held -> needle
            playing && lift <= 0f -> needleAngle(shown)
            else -> REST_ANGLE
        }
        needle += (needleTarget - needle) * if (still) 1f else ease(6f, dt)

        settled = !held && lift <= 0f && spin < 0.5f && bass + melody + highs < 0.01f &&
            !wavesLeft && burst < 0.01f && pull < 0.01f && colourSettled &&
            abs(needleTarget - needle) < 0.05f
    }

    /** Takes the place of the wave closest to its end. */
    private fun addWave(strength: Float, phase: Float, speed: Float, width: Float, life: Float) {
        var slot = 0
        for (w in 1 until WAVES) if (waveLife[w] - waveAge[w] < waveLife[slot] - waveAge[slot]) slot = w
        waveAge[slot] = 0f
        waveStrength[slot] = strength
        wavePhase[slot] = phase
        waveSpeed[slot] = speed
        waveWidth[slot] = width
        waveLife[slot] = life
        sinceWave = 0f
    }

    fun DrawScope.drawDots(deck: Deck) {
        if (still) return
        val unit = deck.radius / UNITS
        val step = if (fewDots) 2 else 1
        var i = 0
        while (i < DOTS) {
            val group = group(i)
            val level = if (group == 0) bass else if (group == 1) melody else highs
            val a = dotAngle[i]
            val home = dotRadius[i]
            var r = home
            var lit = 0f
            r += when (group) {
                0 -> level * 24f * (0.35f + 0.65f * sin(2f * a - flow * 1.4f + home * 0.13f))
                1 -> level * 28f * sin(5f * a + flow) * (0.5f + 0.5f * sin(home * 0.07f - flow * 1.3f))
                else -> level * 18f * sin(dotPhase[i] + time * 11f)
            }
            // Distortion shakes the dots.
            if (rough > 0.05f) r += rough * 13f * sin(dotPhase[i] * 9f + time * 34f) * sin(11f * a - time * 9f)
            r += (116f + (home - 113f) * 0.22f - r) * pull * 0.9f + burst * (12f + dotSize[i] * 22f)
            for (w in 0 until WAVES) {
                val age = waveAge[w]
                if (age >= waveLife[w]) continue
                val from = 108f + age * waveSpeed[w] + 4f * sin(3f * a + wavePhase[w]) - home
                val spread = from * from / waveWidth[w]
                if (spread > 6f) continue
                val z = waveStrength[w] * min(1f, age * 9f) * min(1f, (waveLife[w] - age) * 1.6f) *
                    exp(-spread) * (if (group == 0) 1f else if (group == 1) 0.8f else 0.6f)
                r += from * min(1f, z) * (if (waveWidth[w] > 500f) 0.35f else 0.75f)
                lit = max(lit, z)
            }
            val alpha = min(1f, dotAlpha[i] * (0.75f + level * 0.8f) + lit * 0.4f + pull * 0.3f)
            val size = (dotSize[i] * (1f + level * 0.4f + min(1f, lit) * 0.35f)).dp.toPx()
            drawRect(
                color = if (group == 0) inner else if (group == 1) middle else outer,
                topLeft = Offset(deck.centre.x + r * unit * cos(a), deck.centre.y + r * unit * sin(a)),
                size = Size(size, size),
                alpha = alpha,
            )
            i += step
        }
    }
}

/** What restarts the frame loop. The song and its colours are taken up by the running one. */
private data class VinylWake(
    val playing: Boolean,
    val visible: Boolean,
    val still: Boolean,
    val held: Boolean,
)

/**
 * The vinyl player's artwork: a black record with the cover as its label, an
 * arm whose needle follows the song and can be dragged to move through it, and
 * dots around the record that move with the sound.
 *
 * Turning the record by hand is not part of it: a finger on the record swipes
 * and pulls as it does on a still cover. Only the arm takes a drag of its own.
 */
@Composable
internal fun VinylStage(
    art: PlayerArtwork,
    colors: VinylColors,
    songKey: String,
    isPlaying: Boolean,
    shown: () -> Float,
    scrub: PlayerScrub,
    durationMs: Long,
    controlsLocked: Boolean,
    /** Read off composition: false while a panel, a menu or the mini player has taken over. */
    visible: () -> Boolean,
    onScrub: (Float) -> Unit,
    onScrubFinished: () -> Unit,
    onPlayPause: () -> Unit,
    onBlockedControl: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val motion = remember { VinylMotion() }
    val clock = remember { mutableLongStateOf(0L) }
    var held by remember { mutableStateOf(false) }
    val reduceAnimation by PlayerSettings.reduceAnimation.collectAsStateWithLifecycle()

    val playing by rememberUpdatedState(isPlaying)
    val still by rememberUpdatedState(reduceAnimation)
    val position by rememberUpdatedState(shown)
    val isVisible by rememberUpdatedState(visible)
    val song by rememberUpdatedState(songKey)
    val tones by rememberUpdatedState(colors)
    val duration by rememberUpdatedState(durationMs)
    val locked by rememberUpdatedState(controlsLocked)
    val scrubTo by rememberUpdatedState(onScrub)
    val finishScrub by rememberUpdatedState(onScrubFinished)
    val playPause by rememberUpdatedState(onPlayPause)
    val blocked by rememberUpdatedState(onBlockedControl)

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(motion, lifecycle) {
        val levels = PlayerPlatform.host.soundLevels
        motion.levels = levels
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            // The sound is watched by itself, so that nothing which only restarts
            // the loop ends the reading and begins it again.
            launch {
                try {
                    snapshotFlow { playing && !still && isVisible() }.collect { levels?.setWatched(it) }
                } finally {
                    levels?.setWatched(false)
                }
            }
            suspend fun nextFrame() = withFrameNanos {
                motion.follow(song, tones)
                clock.longValue = it
            }
            try {
                snapshotFlow { VinylWake(playing, isVisible(), still, held) }.collectLatest { wake ->
                    motion.playing = wake.playing
                    motion.still = wake.still
                    motion.held = wake.held
                    if (!wake.visible) {
                        motion.rest()
                    } else if ((wake.playing && !wake.still) || wake.held) {
                        motion.wake()
                        while (true) nextFrame()
                    } else {
                        // Standing still: run until settled, and again whenever the
                        // song, its colours or the playhead change.
                        snapshotFlow { Triple(song, tones, position()) }.collectLatest {
                            motion.wake()
                            do nextFrame() while (!motion.settled)
                            motion.rest()
                        }
                    }
                }
            } finally {
                motion.rest()
            }
        }
    }

    val percent by remember { derivedStateOf { (position().coerceIn(0f, 1f) * 100f).roundToInt() } }
    val description = stringResource(Res.string.vinyl_needle)

    Box(
        modifier = modifier
            .semantics {
                contentDescription = description
                progressBarRangeInfo = ProgressBarRangeInfo(percent / 100f, 0f..1f)
                setProgress { target ->
                    if (locked) {
                        blocked()
                        false
                    } else if (duration <= 0L) {
                        false
                    } else {
                        scrubTo(target.coerceIn(0f, 1f))
                        finishScrub()
                        true
                    }
                }
            }
            .pointerInput(motion) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val deck = Deck(size.width.toFloat(), size.height.toFloat())
                    if (!isVisible() || !deck.isOnArm(down.position, motion.needle, 24.dp.toPx())) {
                        return@awaitEachGesture
                    }
                    // Taken at once, so the swipe, the panels and the sheet leave this finger alone.
                    down.consume()
                    val first = needleAngle(0f)
                    val last = needleAngle(1f)
                    var moved = false
                    var lifted = false
                    held = true
                    motion.held = true
                    fun angleTo(at: Offset): Float = atan2(deck.pivot.x - at.x, at.y - deck.pivot.y) * DEGREES
                    // The grab can be well off the arm, which must not jump to it.
                    val grab = motion.needle - angleTo(down.position)
                    try {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (change.isConsumed) break
                            change.consume()
                            if (!change.pressed) {
                                lifted = true
                                break
                            }
                            if (!moved && (change.position - down.position).getDistance() <= viewConfiguration.touchSlop) {
                                continue
                            }
                            moved = true
                            motion.needle = (angleTo(change.position) + grab).coerceIn(REST_ANGLE - 2f, last)
                            if (motion.needle >= first && !locked && duration > 0L) {
                                scrubTo(((motion.needle - first) / (last - first)).coerceIn(0f, 1f))
                            }
                        }
                    } finally {
                        held = false
                        motion.held = false
                        val onRecord = motion.needle > first - 4f
                        when {
                            !moved -> Unit
                            lifted && locked -> blocked()
                            // Dropped on the record: play from there.
                            lifted && onRecord -> {
                                if (scrub.scrubbing) finishScrub()
                                if (!playing) playPause()
                            }
                            // Lifted off it: pause, and stay where the song was.
                            else -> {
                                scrub.cancel()
                                if (lifted && playing) playPause()
                            }
                        }
                    }
                }
            },
    ) {
        // The dots, behind the record. This layer also moves everything on by a frame.
        Spacer(
            Modifier.fillMaxSize().drawBehind {
                motion.shown = position()
                motion.step(clock.longValue)
                with(motion) { drawDots(deck(size)) }
            },
        )
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                clock.longValue
                val deck = motion.deck(size)
                transformOrigin = TransformOrigin(
                    deck.centre.x / size.width.coerceAtLeast(1f),
                    deck.centre.y / size.height.coerceAtLeast(1f),
                )
                scaleX = motion.swell
                scaleY = motion.swell
            },
        ) {
            Spacer(
                Modifier.fillMaxSize().drawBehind {
                    clock.longValue
                    val deck = motion.deck(size)
                    drawCircle(Color(0xFF141216), deck.radius, deck.centre)
                    drawCircle(Color(0xFF3A363C), deck.radius, deck.centre, style = deck.rimStroke)
                    val played = position()
                    for (groove in 0 until GROOVES) {
                        val share = groove / (GROOVES - 1f)
                        val lit = share <= played
                        drawCircle(
                            color = if (lit) motion.middle else Color.White,
                            radius = deck.radius * (OUTER_GROOVE - (OUTER_GROOVE - INNER_GROOVE) * share),
                            center = deck.centre,
                            alpha = if (lit) 0.42f else 0.1f,
                            style = deck.grooveStroke,
                        )
                    }
                },
            )
            // The cover, as the record's label.
            Box(
                Modifier
                    .fillMaxSize()
                    .layout { measurable, constraints ->
                        val deck = Deck(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
                        val across = (deck.radius * LABEL_RADIUS * 2f).roundToInt()
                        val label = measurable.measure(Constraints.fixed(across, across))
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            label.place(
                                (deck.centre.x - across / 2f).roundToInt(),
                                (deck.centre.y - across / 2f).roundToInt(),
                            )
                        }
                    }
                    .graphicsLayer {
                        clock.longValue
                        rotationZ = motion.angle
                    }
                    .clip(CircleShape),
            ) {
                Crossfade(art, animationSpec = tween(COVER_FADE_MS), label = "vinylLabel") { cover ->
                    AsyncImage(
                        model = cover.request,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
            // The light on the record stays put while it turns, and the spindle.
            Spacer(
                Modifier.fillMaxSize().drawBehind {
                    val deck = motion.deck(size)
                    rotate(-70f, deck.centre) { drawCircle(deck.sheen, deck.radius, deck.centre) }
                    drawCircle(Color(0xFF171217), deck.radius * SPINDLE_RADIUS, deck.centre)
                    drawCircle(Color(0xFFCFC8CF), deck.radius * SPINDLE_RADIUS, deck.centre, style = deck.spindleStroke)
                },
            )
        }
        Spacer(
            Modifier.fillMaxSize().drawBehind {
                clock.longValue
                drawArm(motion.deck(size), motion.needle, motion.middle)
            },
        )
    }
}

/** The tone arm, hung from its pivot and turned [angle] degrees towards the record. */
private fun DrawScope.drawArm(deck: Deck, angle: Float, tip: Color) {
    val unit = deck.radius / UNITS
    val pivot = deck.pivot
    fun part(color: Color, left: Float, top: Float, width: Float, height: Float, corner: Float) {
        drawRoundRect(
            color = color,
            topLeft = Offset(pivot.x + left * unit, pivot.y + top * unit),
            size = Size(width * unit, height * unit),
            cornerRadius = CornerRadius(corner * unit),
        )
    }
    rotate(angle, pivot) {
        drawCircle(Color(0xFF1D1A1F), 16f * unit, pivot)
        drawCircle(Color(0xFF4A464D), 16f * unit, pivot, style = deck.rimStroke)
        part(Color(0xFF575359), -6f, -26f, 12f, 20f, 5f)
        drawLine(Color(0xFFD8D5D8), pivot, Offset(pivot.x, pivot.y + 150f * unit), strokeWidth = 3.5f * unit)
        drawCircle(Color(0xFFBDB9BD), 7f * unit, pivot)
        drawCircle(Color(0xFF242026), 3f * unit, pivot)
        part(Color(0xFF6B676F), -6.5f, 143.5f, 13f, 29f, 5.5f)
        part(Color(0xFF3A373D), -5.5f, 144.5f, 11f, 27f, 4.5f)
        part(tip, -3f, 160f, 6f, 9f, 3f)
    }
}
