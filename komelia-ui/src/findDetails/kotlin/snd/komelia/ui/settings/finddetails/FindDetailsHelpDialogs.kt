// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.settings.finddetails

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.theme.cornerShape
import snd.komelia.ui.common.components.Button
import snd.komelia.ui.common.components.TextButton
import snd.komelia.ui.dialogs.AppDialog

private const val COMICVINE_API_PAGE = "https://comicvine.gamespot.com/api/"

/** "What is Find details?": how it works, where the details come from, and why it's safe to try. */
@Composable
fun FindDetailsHelpDialog(onDismiss: () -> Unit, onHowToGetKey: () -> Unit) {
    AppDialog(
        modifier = Modifier.widthIn(max = 560.dp),
        onDismissRequest = onDismiss,
        header = { Title(Res.string.find_details_help_title) },
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(horizontal = 24.dp)) {
                Body(Res.string.find_details_help_intro)
                Heading(Res.string.find_details_help_how)
                Numbered(
                    Res.string.find_details_help_step1,
                    Res.string.find_details_help_step2,
                    Res.string.find_details_help_step3,
                    Res.string.find_details_help_step4,
                    Res.string.find_details_help_step5,
                )
                Heading(Res.string.find_details_help_where)
                Bullets(Res.string.find_details_help_where_manga, Res.string.find_details_help_where_comics)
                TextButton(onClick = onHowToGetKey) { Text(stringResource(Res.string.find_details_help_key_link)) }
                Heading(Res.string.find_details_help_safe)
                Bullets(
                    Res.string.find_details_help_safe_save,
                    Res.string.find_details_help_safe_files,
                    Res.string.find_details_help_safe_sent,
                    Res.string.find_details_help_safe_admin,
                    Res.string.find_details_help_safe_undo,
                )
            }
        },
        controlButtons = {
            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.CenterEnd) {
                TextButton(onClick = onDismiss) { Text(stringResource(Res.string.find_details_help_close)) }
            }
        },
    )
}

/**
 * "Getting a ComicVine key": step by step, reached only from "How do I get a key?" (Settings) and the explainer,
 * with a button that opens ComicVine's API page in the browser.
 */
@Composable
fun ComicVineKeyHelpDialog(onDismiss: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    AppDialog(
        modifier = Modifier.widthIn(max = 560.dp),
        onDismissRequest = onDismiss,
        header = { Title(Res.string.find_details_key_help_title) },
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(horizontal = 24.dp)) {
                Body(Res.string.find_details_key_help_intro)
                Text(
                    stringResource(Res.string.find_details_key_help_others),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Heading(Res.string.find_details_key_help_steps)
                Numbered(
                    Res.string.find_details_key_help_step1,
                    Res.string.find_details_key_help_step2,
                    Res.string.find_details_key_help_step3,
                    Res.string.find_details_key_help_step4,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                        .background(MaterialTheme.colorScheme.secondaryContainer, cornerShape(14.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Icon(
                        Icons.Outlined.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        stringResource(Res.string.find_details_key_help_safe),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
        },
        controlButtons = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(16.dp),
            ) {
                TextButton(onClick = onDismiss) { Text(stringResource(Res.string.find_details_key_help_back)) }
                Button(onClick = { uriHandler.openUri(COMICVINE_API_PAGE) }) {
                    Text(stringResource(Res.string.find_details_key_help_open))
                    Icon(
                        Icons.AutoMirrored.Outlined.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.padding(start = 8.dp).size(16.dp),
                    )
                }
            }
        },
    )
}

@Composable
private fun Title(text: StringResource) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.headlineSmall,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 8.dp),
    )
}

@Composable
private fun Heading(text: StringResource) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 4.dp),
    )
}

@Composable
private fun Body(text: StringResource) {
    Text(stringResource(text), style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun Bullets(vararg texts: StringResource) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        texts.forEach { text ->
            Row {
                Text("•", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(16.dp))
                Text(stringResource(text), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** Numbered steps, each number in a small round badge. */
@Composable
private fun Numbered(vararg texts: StringResource) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        texts.forEachIndexed { i, text ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(24.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                ) {
                    Text(
                        "${i + 1}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                Text(stringResource(text), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
