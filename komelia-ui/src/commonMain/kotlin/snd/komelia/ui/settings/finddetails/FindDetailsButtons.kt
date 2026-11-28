// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.finddetails

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ManageSearch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.find_details_button
import org.jetbrains.compose.resources.stringResource
import snd.komelia.komga.api.model.KomeliaBook
import snd.komelia.komga.api.model.KomeliaSeries
import snd.komelia.ui.LocalFindDetailsAvailable
import snd.komelia.ui.common.components.RoundIconButton

/**
 * Find details as a round button in the Read button's row on series and one-shot pages: the same window as the
 * series menu's entry, in plain sight. Shown wherever Find details exists; it explains itself when not set up yet.
 */
@Composable
fun FindDetailsSeriesButton(series: KomeliaSeries) {
    if (!LocalFindDetailsAvailable.current) return
    var open by remember { mutableStateOf(false) }
    FindDetailsButton { open = true }
    if (open) FindDetailsSheet(series, onDismiss = { open = false })
}

/** Find details as a round button in the Read button's row on a book page: the book menu's window. */
@Composable
fun FindDetailsBookButton(book: KomeliaBook) {
    if (!LocalFindDetailsAvailable.current) return
    var open by remember { mutableStateOf(false) }
    FindDetailsButton { open = true }
    if (open) FindDetailsBookSheet(book, onDismiss = { open = false })
}

@Composable
private fun FindDetailsButton(onClick: () -> Unit) {
    RoundIconButton(Icons.AutoMirrored.Outlined.ManageSearch, stringResource(Res.string.find_details_button), onClick)
}
