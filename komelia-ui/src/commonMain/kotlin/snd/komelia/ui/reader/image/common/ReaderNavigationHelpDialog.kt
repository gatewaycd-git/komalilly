// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.common

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_help_navigation
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_help_settings
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_help_menus
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_help_key
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_help_description
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_help_wheel
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_help_full_screen
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_help_previous_page
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_help_next_page
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_help_first_page
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_help_last_page
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_help_zoom
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_help_left_to_right
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_help_right_to_left
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_help_top_to_bottom
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_help_cycle_scale
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_help_cycle_layout
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_help_double_page_offset
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_help_stretch
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_help_no_color_correction
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_help_menu
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_help_help
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_help_escape
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_help_to_series
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_help_scroll_up
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_help_scroll_down
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_help_screen_back
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_help_screen_on
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_help_scroll_left
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_help_scroll_right
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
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
    val wheel = stringResource(Res.string.reader_help_wheel)
    KeyDescriptionColumn(
        Res.string.reader_help_navigation,
        mapOf(
            listOf(keys.left) to Res.string.reader_help_previous_page,
            listOf(keys.right) to Res.string.reader_help_next_page,
            listOf("Home") to Res.string.reader_help_first_page,
            listOf("End") to Res.string.reader_help_last_page,
            if (platform == PlatformType.WEB_KOMF) {
                listOf("Shift", wheel) to Res.string.reader_help_zoom
            } else {
                listOf("Ctrl", wheel) to Res.string.reader_help_zoom
            }
        ),
        elementsModifier
    )

    KeyDescriptionColumn(
        Res.string.reader_help_settings,
        mapOf(
            listOf("L") to Res.string.reader_help_left_to_right,
            listOf("R") to Res.string.reader_help_right_to_left,
            listOf("C") to Res.string.reader_help_cycle_scale,
            listOf(keys.pageLayout) to Res.string.reader_help_cycle_layout,
            listOf("O") to Res.string.reader_help_double_page_offset,
            listOf("U") to Res.string.reader_help_stretch,
            listOf("Alt", "C") to Res.string.reader_help_no_color_correction,
        ) + keys.fullScreenHelp(),
        elementsModifier
    )

    KeyDescriptionColumn(
        Res.string.reader_help_menus,
        mapOf(
            listOf(keys.controls) to Res.string.reader_help_menu,
            listOf("H") to Res.string.reader_help_help,
            listOf("Esc") to Res.string.reader_help_escape,
            listOf("Alt", "←") to Res.string.reader_help_to_series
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
    val wheel = stringResource(Res.string.reader_help_wheel)
    val scrollDirection = when (orientation) {
        Vertical -> mapOf(
            listOf("↑") to Res.string.reader_help_scroll_up,
            listOf("↓") to Res.string.reader_help_scroll_down,
            listOf(keys.left) to Res.string.reader_help_screen_back,
            listOf(keys.right) to Res.string.reader_help_screen_on,
        )

        Horizontal -> mapOf(
            listOf(keys.left) to Res.string.reader_help_scroll_left,
            listOf(keys.right) to Res.string.reader_help_scroll_right,
        )
    }
    KeyDescriptionColumn(
        Res.string.reader_help_navigation,
        scrollDirection + mapOf(
            listOf("Home") to Res.string.reader_help_first_page,
            listOf("End") to Res.string.reader_help_last_page,
            if (platform == PlatformType.WEB_KOMF) {
                listOf("Shift", wheel) to Res.string.reader_help_zoom
            } else {
                listOf("Ctrl", wheel) to Res.string.reader_help_zoom
            }
        ),
        elementsModifier
    )

    KeyDescriptionColumn(
        Res.string.reader_help_settings,
        mapOf(
            listOf("V") to Res.string.reader_help_top_to_bottom,
            listOf("L") to Res.string.reader_help_left_to_right,
            listOf("R") to Res.string.reader_help_right_to_left,
            listOf("U") to Res.string.reader_help_stretch,
            listOf("Alt", "C") to Res.string.reader_help_no_color_correction,
        ) + keys.fullScreenHelp(),
        elementsModifier
    )

    KeyDescriptionColumn(
        Res.string.reader_help_menus,
        mapOf(
            listOf(keys.controls) to Res.string.reader_help_menu,
            listOf("H") to Res.string.reader_help_help,
            listOf("Esc") to Res.string.reader_help_escape,
            listOf("Alt", "←") to Res.string.reader_help_to_series
        ),
        elementsModifier
    )
}

/** fork (24 Dec): F11 and Alt+Enter always, and before them the one that Gamer Mode adds. */
private fun ReaderKeys.fullScreenHelp(): Map<List<String>, StringResource> =
    (fullScreen + ReaderKeys().fullScreen).distinct().associateWith { Res.string.reader_help_full_screen }

@Composable
private fun KeyDescriptionColumn(
    title: StringResource,
    keyToDescription: Map<List<String>, StringResource>,
    modifier: Modifier
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier.padding(20.dp),
    ) {
        Text(stringResource(title), style = MaterialTheme.typography.titleLarge)
        Row {
            Text(
                text = stringResource(Res.string.reader_help_key),
                modifier = Modifier.weight(1f)
            )
            Text(
                text = stringResource(Res.string.reader_help_description),
                modifier = Modifier.weight(1f)
            )
        }

        keyToDescription.forEach { (keys, description) ->
            HorizontalDivider()
            Row {

                ShortcutKeys(keys, Modifier.weight(1f))
                Text(stringResource(description), Modifier.weight(1f))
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
            text = keyName(label),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            fontWeight = FontWeight.Bold
        )
    }
}