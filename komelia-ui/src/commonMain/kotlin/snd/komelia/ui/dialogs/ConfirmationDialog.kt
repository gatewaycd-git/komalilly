// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.dialogs

import androidx.compose.material3.contentColorFor
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ButtonDefaults
import snd.komelia.ui.common.components.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import snd.komelia.ui.common.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.dialog_cancel
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.dialog_confirm
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.common.components.CheckboxWithLabel
import snd.komelia.ui.platform.cursorForHand

@Composable
fun ConfirmationDialog(
    body: String,
    title: String? = null,
    confirmText: String? = null,
    buttonCancel: String? = stringResource(Res.string.dialog_cancel),
    buttonConfirm: String = stringResource(Res.string.dialog_confirm),
    buttonAlternate: String? = null,
    buttonConfirmColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    dismissOnConfirm: Boolean = true,
    onDialogConfirm: () -> Unit,
    onDialogConfirmAlternate: () -> Unit = {},
    onDialogDismiss: () -> Unit,
) {
    var confirmed by remember { mutableStateOf(false) }
    AppDialog(
        onDismissRequest = onDialogDismiss,
        modifier = Modifier.widthIn(max = 600.dp),
        // fork: title, text and buttons share one 24 dp edge (they were 10, 30 and 10 dp in)
        header = title?.let {
            { Text(title, fontSize = 20.sp, modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 20.dp)) }
        },
        content = {
            Column(Modifier.padding(horizontal = 24.dp, vertical = 16.dp)) {
                Text(body, modifier = Modifier.padding(bottom = 8.dp))
                if (confirmText != null) {
                    CheckboxWithLabel(
                        checked = confirmed,
                        onCheckedChange = { confirmed = it },
                        label = { Text(confirmText) },
                        // its own 10 dp padding would put the box further in than the text above
                        modifier = Modifier.offset(x = (-10).dp),
                    )
                }
            }
        },
        controlButtons = {
            FlowRow(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
                Spacer(Modifier.weight(1f))
                if (buttonCancel != null) {
                    TextButton(
                        onClick = onDialogDismiss,
                        modifier = Modifier.cursorForHand(),
                    ) {
                        Text(buttonCancel)
                    }
                    Spacer(Modifier.size(10.dp))
                }

                if (buttonAlternate != null) {
                    TextButton(
                        onClick = {
                            onDialogConfirmAlternate()
                            onDialogDismiss()
                        },
                        modifier = Modifier.cursorForHand(),
                    ) {
                        Text(buttonAlternate)
                    }
                    Spacer(Modifier.size(10.dp))
                }

                FilledTonalButton(
                    onClick = {
                        onDialogConfirm()
                        if (dismissOnConfirm) onDialogDismiss()
                    },
                    enabled = confirmText == null || confirmed,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = buttonConfirmColor,
                        // the default keeps its accent-coloured text; other colours (errorContainer for
                        // Log Out and other danger actions) get the text colour made for them, not accent on red
                        contentColor = if (buttonConfirmColor == MaterialTheme.colorScheme.secondaryContainer)
                            MaterialTheme.colorScheme.primary
                        else contentColorFor(buttonConfirmColor)
                    ),
                    modifier = Modifier.cursorForHand(),
                ) {
                    Text(buttonConfirm)
                }
            }
        }
    )
}