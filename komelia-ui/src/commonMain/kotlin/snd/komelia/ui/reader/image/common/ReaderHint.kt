// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.common

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.button_full_screen
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.button_leave_full_screen
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.experimental_gamer_mode
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.keys_or
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_hint_click_left
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_hint_click_middle
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_hint_click_right
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_hint_controls
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_hint_double_click
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_hint_or_press
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_hint_start
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.LocalWindowState
import snd.komelia.ui.common.components.Button
import snd.komelia.ui.common.components.OutlinedButton

private val behindTheHint = Color(0xD6090E0B)

/** fork (the user, 23 Dec): the explanation over the first book ever read on this computer. */
@Stable
class ReaderHint {
    var isShown by mutableStateOf(false)
        private set
    private var closedWith: Key? = null

    fun show() {
        isShown = true
    }

    fun close() {
        isShown = false
    }

    /**
     * A key closes it, and does nothing else, neither when it is let go. The key that opened the book may only come up
     * now: that one doesn't count. Full screen can be tried out while it is shown. Whether the key was meant for the
     * hint.
     */
    fun onKey(event: KeyEvent, keys: ReaderKeys = ReaderKeys()): Boolean {
        val isDown = event.type == KeyEventType.KeyDown
        return when {
            isShown && keys.isFullScreen(event) -> false
            isShown && isDown && event.key !in leftAlone -> {
                close()
                closedWith = event.key
                true
            }

            // with F11 the window fills the screen, with Alt and Tab another program comes
            isShown -> event.key !in leftAlone
            event.key == closedWith -> {
                if (!isDown) closedWith = null
                true
            }

            else -> false
        }
    }

    private companion object {
        val leftAlone = setOf(
            Key.AltLeft, Key.AltRight, Key.CtrlLeft, Key.CtrlRight, Key.MetaLeft, Key.MetaRight,
            Key.ShiftLeft, Key.ShiftRight, Key.F11, Key.PrintScreen,
        )
    }
}

/** The hint, shown when it is due ([pageTurning] null: never, not a computer). */
@Composable
internal fun rememberReaderHint(pageTurning: PageTurning?): ReaderHint {
    val hint = remember { ReaderHint() }
    LaunchedEffect(pageTurning) {
        // Gamer Mode can be switched on in the main window while this book is open in one of its own
        pageTurning?.gamerMode?.collect { if (pageTurning.isToBeExplained(it)) hint.show() }
    }
    return hint
}

/** How pages turn and where the controls are, each over the part of the page it is about. */
@Composable
internal fun ReaderHintOverlay(hint: ReaderHint, way: ReadingWay) {
    if (!hint.isShown) return
    val keys = LocalReaderKeys.current
    val byDoubleClick = LocalReaderGestures.current.controlsByDoubleTap
    val (left, right) = when (way.direction) {
        LayoutDirection.Ltr -> way.words.back to way.words.on
        LayoutDirection.Rtl -> way.words.on to way.words.back
    }
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(behindTheHint)
            .pointerInput(hint) { detectTapGestures { hint.close() } }
    ) {
        val isSmall = maxHeight < 480.dp || maxWidth < 640.dp
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxSize().padding(vertical = if (isSmall) 12.dp else 26.dp),
        ) {
            if (keys.gamerMode) Text(
                stringResource(Res.string.experimental_gamer_mode),
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.titleLarge,
            )
            // left is left, whatever way the app's language is read
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Row(Modifier.weight(1f)) {
                    HintPart(
                        Icons.Rounded.ChevronLeft, stringResource(left),
                        stringResource(Res.string.reader_hint_click_left), keys.left, isSmall, Modifier.weight(1f),
                    )
                    HintPart(
                        Icons.Rounded.Tune, stringResource(Res.string.reader_hint_controls),
                        stringResource(
                            if (byDoubleClick) Res.string.reader_hint_double_click
                            else Res.string.reader_hint_click_middle
                        ),
                        keys.controls, isSmall, Modifier.weight(1f),
                    )
                    HintPart(
                        Icons.Rounded.ChevronRight, stringResource(right),
                        stringResource(Res.string.reader_hint_click_right), keys.right, isSmall, Modifier.weight(1f),
                    )
                }
            }
            FullScreenHint(keys, isSmall)
            Button(onClick = hint::close) { Text(stringResource(Res.string.reader_hint_start)) }
        }
    }
}

/** fork (the user, 24 Dec): the button for full screen, and the keys that do the same. */
@Composable
private fun FullScreenHint(keys: ReaderKeys, isSmall: Boolean) {
    val window = LocalWindowState.current
    val isFullScreen = window.isFullscreen.collectAsState(false).value
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(bottom = if (isSmall) 8.dp else 22.dp),
    ) {
        OutlinedButton(onClick = { window.setFullscreen(!isFullScreen) }) {
            Icon(
                if (isFullScreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.padding(end = 8.dp).size(20.dp),
            )
            Text(
                stringResource(
                    if (isFullScreen) Res.string.button_leave_full_screen else Res.string.button_full_screen
                ),
                color = Color.White,
            )
        }
        Text(
            stringResource(Res.string.reader_hint_or_press),
            color = Color.White,
            style = MaterialTheme.typography.bodyMedium,
        )
        FullScreenKeyCaps(keys)
    }
}

/** F11 or Alt + Enter, each key drawn as one. */
@Composable
internal fun FullScreenKeyCaps(keys: ReaderKeys, color: Color = Color.White) {
    keys.fullScreen.forEachIndexed { index, together ->
        if (index > 0) Text(
            stringResource(Res.string.keys_or),
            color = color,
            style = MaterialTheme.typography.bodyMedium,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            together.forEachIndexed { place, key ->
                if (place > 0) Text("+", color = color, style = MaterialTheme.typography.bodyMedium)
                KeyCap(key, color)
            }
        }
    }
}

@Composable
private fun HintPart(
    icon: ImageVector,
    title: String,
    click: String,
    key: String,
    isSmall: Boolean,
    modifier: Modifier,
) {
    val typography = MaterialTheme.typography
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(if (isSmall) 8.dp else 14.dp, Alignment.CenterVertically),
        modifier = modifier.fillMaxHeight().padding(horizontal = 12.dp),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(if (isSmall) 44.dp else 72.dp)
                .background(MaterialTheme.colorScheme.primary, CircleShape),
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(if (isSmall) 26.dp else 40.dp),
            )
        }
        Text(
            title,
            color = Color.White,
            textAlign = TextAlign.Center,
            style = if (isSmall) typography.titleMedium else typography.headlineSmall,
        )
        Text(
            click,
            color = Color.White,
            textAlign = TextAlign.Center,
            style = typography.bodyMedium,
            modifier = Modifier.widthIn(max = 240.dp),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                stringResource(Res.string.reader_hint_or_press),
                color = Color.White,
                style = typography.bodyMedium,
            )
            KeyCap(key)
        }
    }
}
