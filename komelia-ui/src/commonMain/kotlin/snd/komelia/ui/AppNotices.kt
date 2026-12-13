// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.dialog_close
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import snd.komelia.AppNotification
import snd.komelia.AppNotifications
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** How high the main screen's bottom bar is, in pixels with Android's own bar under it; 0 where there is none. */
val LocalBottomBarHeight = staticCompositionLocalOf<MutableIntState> { mutableIntStateOf(0) }

/**
 * The short messages at the bottom of the screen, over dialogs too. Their window is only as large as they are: one
 * that covers the screen, as the library this replaced had, hides the whole page from screen readers while it is there.
 */
@Composable
fun AppNotices(notifications: AppNotifications) {
    val all by remember(notifications) { notifications.getNotifications() }.collectAsState(emptyList())
    if (all.isEmpty()) return

    // the popup begins at the edge of the screen: it goes above Android's bar, and the app's own, so that Browse, Home
    // and Settings can be tapped while a message is there
    val systemBar = WindowInsets.navigationBars.getBottom(LocalDensity.current)
    val above = maxOf(systemBar, LocalBottomBarHeight.current.intValue)
    Popup(alignment = Alignment.BottomCenter, offset = IntOffset(0, -above)) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // the others wait until there is room, and only then is their time counted
            all.take(MOST_NOTICES).forEach { notice ->
                key(notice.id) { Notice(notice, onGone = { notifications.remove(notice.id) }) }
            }
        }
    }
}

@Composable
private fun Notice(notice: AppNotification, onGone: () -> Unit) {
    LaunchedEffect(notice.id) {
        delay(notice.staysFor())
        onGone()
    }
    val colors = MaterialTheme.colorScheme
    val (background, content) = when (notice) {
        is AppNotification.Error -> colors.errorContainer to colors.onErrorContainer
        is AppNotification.Success -> colors.primaryContainer to colors.onPrimaryContainer
        is AppNotification.Normal -> colors.surfaceContainerHighest to colors.onSurface
    }
    Surface(
        modifier = Modifier.widthIn(max = 500.dp).semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(12.dp),
        color = background,
        contentColor = content,
        border = BorderStroke(1.dp, colors.outlineVariant),
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.heightIn(min = 48.dp).padding(start = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                notice.message,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f, fill = false).padding(vertical = 12.dp),
            )
            IconButton(onClick = onGone) { Icon(Icons.Rounded.Close, stringResource(Res.string.dialog_close)) }
        }
    }
}

private fun AppNotification.staysFor(): Duration {
    val atLeast = when (this) {
        is AppNotification.Error -> 5.seconds
        is AppNotification.Success -> 4.seconds
        is AppNotification.Normal -> 3.seconds
    }
    return maxOf(atLeast, timeToRead(message))
}

/** Long enough to notice and read it: two sentences were gone after 3 seconds like two words were. */
internal fun timeToRead(text: String): Duration =
    (NOTICING + PER_CHARACTER * text.length).coerceAtMost(LONGEST)

private const val MOST_NOTICES = 3
private val NOTICING = 1.5.seconds
private val PER_CHARACTER = 70.milliseconds
private val LONGEST = 10.seconds
