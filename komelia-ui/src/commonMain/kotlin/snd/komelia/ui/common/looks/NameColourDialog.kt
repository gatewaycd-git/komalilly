// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.looks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.dialog_cancel
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.looks_edit_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.looks_save
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.common.components.Button
import snd.komelia.ui.common.components.TextButton
import snd.komelia.ui.dialogs.AppDialog

/**
 * "Name & colour" for something already added (a server, a folder of libraries, a local library): the same
 * picker as when it was added. [currentName] null: nothing named yet ([shownName] is what's shown meanwhile).
 */
@Composable
fun NameColourDialog(
    shownName: String,
    currentName: String?,
    currentColour: Long?,
    /** Its id: with no colour chosen, the colour it's shown in (see [Flowers.fallbackColour]) is where it starts. */
    colourKey: String,
    ownNameSuggestion: String = shownName,
    taken: Collection<TakenLook> = emptyList(),
    onSave: (name: String, colour: Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val state = rememberNameColourState(
        currentName, currentColour ?: Flowers.fallbackColour(colourKey), ownNameSuggestion, taken
    )
    // the app's own dialog, which fits itself above the keyboard: Material's was pushed up and down with every letter
    AppDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.widthIn(max = 560.dp),
        header = {
            Text(
                stringResource(Res.string.looks_edit_title, shownName),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp),
            )
        },
        content = {
            Column(Modifier.padding(horizontal = 24.dp, vertical = 16.dp)) { NameColourPicker(state) }
        },
        controlButtons = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(start = 16.dp, end = 24.dp, bottom = 16.dp),
            ) {
                TextButton(onClick = onDismiss) { Text(stringResource(Res.string.dialog_cancel)) }
                Button(enabled = state.isValid, onClick = { onSave(state.name, state.colour) }) {
                    Text(stringResource(Res.string.looks_save))
                }
            }
        },
    )
}
