// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.reader.image.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.reader_panels_mode
import org.jetbrains.compose.resources.stringResource
import snd.komelia.settings.model.ReaderType
import snd.komelia.settings.model.ReaderType.CONTINUOUS
import snd.komelia.settings.model.ReaderType.PAGED
import snd.komelia.settings.model.ReaderType.PANELS
import snd.komelia.ui.common.components.SwitchWithLabel

/** The reader types to choose from. Panels mode isn't one: it is a way of reading pages, with its own switch. */
internal val readerTypeChoices = listOf(PAGED, CONTINUOUS)

/** The one of [readerTypeChoices] shown as chosen. */
internal fun chosenReaderType(readerType: ReaderType) = if (readerType == PANELS) PAGED else readerType

@Composable
internal fun PanelsModeSwitch(
    readerType: ReaderType,
    onReaderTypeChange: (ReaderType) -> Unit,
) {
    SwitchWithLabel(
        checked = readerType == PANELS,
        onCheckedChange = { onReaderTypeChange(if (it) PANELS else PAGED) },
        label = { Text(stringResource(Res.string.reader_panels_mode)) },
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 10.dp),
    )
}
