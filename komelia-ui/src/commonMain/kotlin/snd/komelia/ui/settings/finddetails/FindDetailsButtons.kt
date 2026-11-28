// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.finddetails

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.TravelExplore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.find_details_button
import org.jetbrains.compose.resources.stringResource
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komelia.ui.LocalFindDetailsAvailable
import snd.komelia.ui.common.components.ElevatedButton
import snd.komelia.ui.platform.cursorForHand

/**
 * "Find details" beside the Download button on series and one-shot pages: the same window as the series menu's
 * entry, in plain sight. Shown wherever Find details exists; it explains itself when it isn't set up yet.
 */
@Composable
fun FindDetailsSeriesButton(series: KomeliaSeries) {
    if (!LocalFindDetailsAvailable.current) return
    var open by remember { mutableStateOf(false) }
    FindDetailsButton { open = true }
    if (open) FindDetailsSheet(series, onDismiss = { open = false })
}

/** "Find details" beside the Download button on a book page: the book menu's window. */
@Composable
fun FindDetailsBookButton(book: KomeliaBook) {
    if (!LocalFindDetailsAvailable.current) return
    var open by remember { mutableStateOf(false) }
    FindDetailsButton { open = true }
    if (open) FindDetailsBookSheet(book, onDismiss = { open = false })
}

@Composable
private fun FindDetailsButton(onClick: () -> Unit) {
    ElevatedButton(onClick = onClick, modifier = Modifier.cursorForHand()) {
        Icon(Icons.Outlined.TravelExplore, contentDescription = null)
        Spacer(Modifier.width(6.dp))
        Text(stringResource(Res.string.find_details_button))
    }
}
