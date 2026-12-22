package com.music.bitchord.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import com.music.bitchord.data.model.Song
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.player.playerMenuSurface
import com.music.bitchord.sharedui.resources.*
import com.music.bitchord.ui.player.playerBarSurface
import dev.chrisbanes.haze.HazeState
import org.jetbrains.compose.resources.stringResource

/** A unique queue result, so repeating the same action restarts its lifetime. */
data class QueueActionNotice(
    val id: Int,
    val message: String,
    val likedSong: Song? = null,
)

// The optimistic like can reach composition a frame after the tap.
internal enum class MiniReceipt {
    Pending, Visible;

    fun update(target: Song, current: Song?, liked: Boolean): MiniReceipt? = when {
        current == null || current.videoId != target.videoId || current.localUri != target.localUri -> null
        liked -> Visible
        this == Pending -> Pending
        else -> null
    }
}

/** Only an explicit tap can request a notice. Wait for the state drawn by the pill. */
internal class QueueModeTap(
    val shuffle: Boolean? = null,
    val repeat: Int? = null,
    val autoplay: Boolean? = null,
    val mix: Boolean? = null,
) {
    @Composable
    fun confirmed(shuffled: Boolean, repeatMode: Int, autoplayOn: Boolean, mixOn: Boolean): String? {
        val label = when {
            shuffle == shuffled -> if (shuffled) Res.string.shuffle_on else Res.string.shuffle_off
            repeat == repeatMode -> when (repeatMode) {
                Player.REPEAT_MODE_ONE -> Res.string.repeat_one
                Player.REPEAT_MODE_ALL -> Res.string.repeat_all
                else -> Res.string.repeat_off
            }
            autoplay == autoplayOn -> if (autoplayOn) Res.string.autoplay_on else Res.string.autoplay_off
            mix == mixOn -> if (mixOn) Res.string.queue_automix_on else Res.string.queue_automix_off
            else -> return null
        }
        return stringResource(label)
    }
}

@Composable
internal fun QueueModeLabel(message: String) {
    BasicText(
        text = message,
        style = MaterialTheme.typography.labelLarge.copy(
            color = Color.White, textAlign = TextAlign.Center, lineHeight = 1.15.em,
        ),
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 14.sp, stepSize = 1.sp),
        modifier = Modifier
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 16.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/** Brief queue confirmation shown immediately above the mini player. */
@Composable
fun QueueActionNoticeHost(
    notice: QueueActionNotice?,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    hazeState: HazeState? = null,
) {
    val reduceAnimation by AppSettings.reduceAnimation.collectAsStateWithLifecycle()

    AnimatedContent(
        targetState = notice,
        transitionSpec = {
            if (reduceAnimation || (initialState != null && targetState != null &&
                    (initialState?.likedSong != null || targetState?.likedSong != null))) {
                EnterTransition.None togetherWith ExitTransition.None
            } else {
                (fadeIn() + slideInVertically { height -> height / 2 }) togetherWith
                    (fadeOut() + slideOutVertically { height -> height / 2 })
            }
        },
        contentKey = { it?.id },
        label = "queueActionNotice",
        modifier = modifier.fillMaxWidth(),
    ) { current ->
        if (current != null) {
            // Keep the outgoing notice's appearance while the host moves to the next item.
            val entryHaze = remember(current.id) { hazeState }
            val entryLabel = remember(current.id) { actionLabel }
            val receipt = current.likedSong != null
            val shape = RoundedCornerShape(50)
            Surface(
                color = if (receipt || entryHaze != null) Color.Transparent else Color(0xFF282828),
                contentColor = Color.White,
                shape = if (receipt) shape else RoundedCornerShape(if (entryHaze != null) 16.dp else 5.dp),
                shadowElevation = if (entryHaze != null) 0.dp else 4.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 8.dp)
                    .then(
                        if (receipt) Modifier.playerMenuSurface(shape, entryHaze, slabAlpha = 0.78f)
                        else if (entryHaze != null) Modifier.playerBarSurface(RoundedCornerShape(16.dp), entryHaze)
                        else Modifier,
                    )
                    .semantics { liveRegion = LiveRegionMode.Polite },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = current.message,
                        style = if (receipt) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
                        color = Color.White.copy(alpha = if (!receipt && entryHaze != null) 0.75f else 1f),
                        modifier = Modifier.weight(1f).padding(vertical = 16.dp),
                    )
                    if (entryLabel != null && onAction != null) {
                        TextButton(onClick = onAction, enabled = current.id == notice?.id) {
                            Text(entryLabel, color = Color.White)
                        }
                    }
                }
            }
        }
    }
}
