// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common.looks

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import snd.komelia.ui.common.components.Button
import androidx.compose.material3.Text
import snd.komelia.ui.common.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.dialog_cancel
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.looks_edit_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.looks_save
import org.jetbrains.compose.resources.stringResource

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
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.looks_edit_title, shownName)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) { NameColourPicker(state) }
        },
        confirmButton = {
            Button(enabled = state.isValid, onClick = { onSave(state.name, state.colour) }) {
                Text(stringResource(Res.string.looks_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.dialog_cancel)) } },
    )
}
