// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.cards

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import kotlinx.coroutines.channels.Channel
import snd.komelia.ui.platform.PlatformType

/** Null: every card is made at once (previews, tests of a card). */
internal val LocalCardTurns = staticCompositionLocalOf<CardTurns?> { null }

/**
 * fork (the user, 26 Dec): made full screen on a wide monitor, a page shows a few rows of covers it didn't show
 * before. All made in one go they held up the window for a quarter of a second, longer on a busy computer. So only
 * [perFrame] of them are made in each frame; the others are empty cards of the same size until it is their turn.
 */
internal class CardTurns(private val perFrame: Int) {
    class Turn(hasCome: Boolean) {
        var hasCome by mutableStateOf(hasCome)
    }

    private var left = perFrame
    private val waiting = ArrayDeque<Turn>()
    private val asked = Channel<Unit>(Channel.CONFLATED)

    fun ask(): Turn {
        val turn = Turn(hasCome = left > 0)
        if (turn.hasCome) left-- else waiting += turn
        asked.trySend(Unit)
        return turn
    }

    /** The card is gone before its turn came: scrolled away, or the page was left. */
    fun giveUp(turn: Turn) {
        waiting -= turn
    }

    suspend fun giveTurns() {
        for (ask in asked) {
            do {
                withFrameNanos { }
                left = perFrame
                while (left > 0 && waiting.isNotEmpty()) {
                    waiting.removeFirst().hasCome = true
                    left--
                }
            } while (left < perFrame)
        }
    }
}

@Composable
internal fun rememberCardTurns(platform: PlatformType): CardTurns {
    val turns = remember(platform) { CardTurns(if (platform == PlatformType.MOBILE) ON_PHONES else ON_COMPUTERS) }
    LaunchedEffect(turns) { turns.giveTurns() }
    return turns
}

/** [card] when it is its turn, and until then an empty one that takes the same room. */
@Composable
internal fun InTurn(modifier: Modifier, card: @Composable () -> Unit) {
    val turns = LocalCardTurns.current ?: return card()
    val turn = remember(turns) { turns.ask() }
    DisposableEffect(turn) { onDispose { turns.giveUp(turn) } }
    if (turn.hasCome) card()
    else Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant, CoverShape)) {
        Box(Modifier.aspectRatio(COVER_SHAPE))
    }
}

/** More than a phone shows, so that there they are all made at once as ever. */
private const val ON_PHONES = 12
private const val ON_COMPUTERS = 5
