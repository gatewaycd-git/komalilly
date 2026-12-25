// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.common

import snd.komelia.ui.theme.cornerShape
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.Orientation.Horizontal
import androidx.compose.foundation.gestures.Orientation.Vertical
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import snd.komelia.settings.model.ContinuousReadingDirection
import snd.komelia.settings.model.ContinuousReadingDirection.LEFT_TO_RIGHT
import snd.komelia.settings.model.ContinuousReadingDirection.RIGHT_TO_LEFT
import snd.komelia.settings.model.ContinuousReadingDirection.TOP_TO_BOTTOM
import snd.komelia.ui.LocalPlatform
import snd.komelia.ui.LocalWindowWidth
import snd.komelia.ui.dialogs.AppDialog
import snd.komelia.ui.platform.PlatformType
import snd.komelia.ui.platform.WindowSizeClass.COMPACT
import snd.komelia.ui.platform.WindowSizeClass.EXPANDED
import snd.komelia.ui.platform.WindowSizeClass.FULL
import snd.komelia.ui.platform.WindowSizeClass.MEDIUM

@Composable
fun PagedReaderHelpDialog(
    onDismissRequest: () -> Unit,
) {
    AppDialog(
        modifier = Modifier.fillMaxWidth(.9f),
        color = MaterialTheme.colorScheme.surfaceVariant,
        onDismissRequest = onDismissRequest,
        content = {
            when (LocalWindowWidth.current) {
                COMPACT, MEDIUM, EXPANDED -> Column { PagedDialogContent() }
                FULL -> Row { PagedDialogContent(Modifier.weight(1f)) }
            }
        }
    )
}

@Composable
fun ContinuousReaderHelpDialog(
    readingDirection: ContinuousReadingDirection,
    onDismissRequest: () -> Unit,
) {
    val orientation = remember(readingDirection) {
        when (readingDirection) {
            TOP_TO_BOTTOM -> Vertical
            LEFT_TO_RIGHT, RIGHT_TO_LEFT -> Horizontal
        }
    }
    AppDialog(
        modifier = Modifier.fillMaxWidth(.9f),
        color = MaterialTheme.colorScheme.surfaceVariant,
        onDismissRequest = onDismissRequest,
        content = {
            when (LocalWindowWidth.current) {
                COMPACT, MEDIUM, EXPANDED -> Column { ContinuousDialogContent(orientation) }
                FULL -> Row { ContinuousDialogContent(orientation, Modifier.weight(1f)) }
            }
        }
    )
}

@Composable
private fun PagedDialogContent(
    elementsModifier: Modifier = Modifier,
) {
    val platform = LocalPlatform.current
    val keys = LocalReaderKeys.current
    KeyDescriptionColumn(
        "Reader Navigation",
        mapOf(
            listOf(keys.left) to "Previous page",
            listOf(keys.right) to "Next page",
            listOf("Home") to "First page",
            listOf("End") to "Last page",
            if (platform == PlatformType.WEB_KOMF) {
                listOf("Shift", "Scroll Wheel") to "Zoom"
            } else {
                listOf("Ctrl", "Scroll Wheel") to "Zoom"
            }
        ),
        elementsModifier
    )

    KeyDescriptionColumn(
        "Settings",
        mapOf(
            listOf("L") to "Left to right",
            listOf("R") to "Right to left",
            listOf("C") to "Cycle scale",
            listOf(keys.pageLayout) to "Cycle page layout",
            listOf("O") to "Toggle double page offset",
            listOf("U") to "Toggle image stretch to fit",
            listOf("Alt", "C") to "Disable color correction",
        ) + keys.fullScreenHelp(),
        elementsModifier
    )

    KeyDescriptionColumn(
        "Menus",
        mapOf(
            listOf(keys.controls) to "Show/hide menu",
            listOf("H") to "Show/hide help",
            listOf("Esc") to "Close the menu, then leave full screen, then the reader",
            listOf("ALT", "←") to "Return to series screen"
        ),
        elementsModifier
    )
}

@Composable
private fun ContinuousDialogContent(
    orientation: Orientation,
    elementsModifier: Modifier = Modifier,
) {
    val platform = LocalPlatform.current
    val keys = LocalReaderKeys.current
    val scrollDirection = when (orientation) {
        Vertical -> mapOf(
            listOf("↑") to "Scroll up",
            listOf("↓") to "Scroll down",
            listOf(keys.left) to "Back by a screen",
            listOf(keys.right) to "On by a screen",
        )

        Horizontal -> mapOf(
            listOf(keys.left) to "Scroll left",
            listOf(keys.right) to "Scroll right",
        )
    }
    KeyDescriptionColumn(
        "Reader Navigation",
        scrollDirection + mapOf(
            listOf("Home") to "First page",
            listOf("End") to "Last page",
            if (platform == PlatformType.WEB_KOMF) {
                listOf("Shift", "Scroll Wheel") to "Zoom"
            } else {
                listOf("Ctrl", "Scroll Wheel") to "Zoom"
            }
        ),
        elementsModifier
    )

    KeyDescriptionColumn(
        "Settings",
        mapOf(
            listOf("V") to "Top to bottom",
            listOf("L") to "Left to right",
            listOf("R") to "Right to left",
            listOf("U") to "Toggle image stretch to fit",
            listOf("Alt", "C") to "Disable color correction",
        ) + keys.fullScreenHelp(),
        elementsModifier
    )

    KeyDescriptionColumn(
        "Menus",
        mapOf(
            listOf(keys.controls) to "Show/hide menu",
            listOf("H") to "Show/hide help",
            listOf("Esc") to "Close the menu, then leave full screen, then the reader",
            listOf("ALT", "←") to "Return to series screen"
        ),
        elementsModifier
    )
}

/** fork (24 Dec): F11 and Alt+Enter always, and before them the one that Gamer Mode adds. */
private fun ReaderKeys.fullScreenHelp(): Map<List<String>, String> =
    (fullScreen + ReaderKeys().fullScreen).distinct().associateWith { "Enter/exit full screen" }

@Composable
private fun KeyDescriptionColumn(
    title: String,
    keyToDescription: Map<List<String>, String>,
    modifier: Modifier
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier.padding(20.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Row {
            Text(
                text = "Key",
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "Description",
                modifier = Modifier.weight(1f)
            )
        }

        keyToDescription.forEach { (keys, description) ->
            HorizontalDivider()
            Row {

                ShortcutKeys(keys, Modifier.weight(1f))
                Text(description, Modifier.weight(1f))
            }
        }

    }
}

@Composable
private fun ShortcutKeys(keys: List<String>, modifier: Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        ShortcutKey(keys.first())
        keys.drop(1).forEach { key ->
            Text(" + ")
            ShortcutKey(key)
        }
    }
}

@Composable
private fun ShortcutKey(label: String) {
    Card(
        elevation = CardDefaults.cardElevation(defaultElevation = 5.dp),
        shape = cornerShape(2.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            fontWeight = FontWeight.Bold
        )
    }
}