// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_close
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_example
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_example_book
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_example_library
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_example_loose
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_example_series
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_files_archives
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_files_epub
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_files_images
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_files_other
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_files_pdf
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_files_heading
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_intro
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_safe_heading
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_safe_read
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_safe_saved
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_series_deeper
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_series_folder
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_series_heading
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_series_loose
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_title
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.common.components.TextButton
import snd.komelia.ui.dialogs.AppDialog

/**
 * "How local libraries work": what a local library is, how its folders become series and books, and that the files
 * are never changed. Opened from the welcome screen, next to "What's Komga?".
 */
@Composable
fun LocalLibrariesHelpDialog(onDismiss: () -> Unit) {
    AppDialog(
        modifier = Modifier.widthIn(max = 560.dp),
        onDismissRequest = onDismiss,
        header = {
            Text(
                stringResource(Res.string.local_help_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 8.dp),
            )
        },
        content = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(horizontal = 24.dp),
            ) {
                BodyText(Res.string.local_help_intro)

                Heading(Res.string.local_help_series_heading)
                BodyText(Res.string.local_help_series_folder)
                BodyText(Res.string.local_help_series_loose)
                BodyText(Res.string.local_help_series_deeper)
                BodyText(Res.string.local_help_example)
                ExampleFolder()

                Heading(Res.string.local_help_safe_heading)
                BodyText(Res.string.local_help_safe_read)
                BodyText(Res.string.local_help_safe_saved)

                Heading(Res.string.local_help_files_heading)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Bullet(Res.string.local_help_files_archives)
                    Bullet(Res.string.local_help_files_pdf)
                    Bullet(Res.string.local_help_files_epub)
                    Bullet(Res.string.local_help_files_images)
                }
                BodyText(Res.string.local_help_files_other)
            }
        },
        controlButtons = {
            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.CenterEnd) {
                TextButton(onClick = onDismiss) { Text(stringResource(Res.string.local_help_close)) }
            }
        },
    )
}

@Composable
private fun Heading(text: StringResource) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 8.dp),
    )
}

@Composable
private fun BodyText(text: StringResource) {
    Text(stringResource(text), style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun Bullet(text: StringResource) {
    Row {
        Text("•", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(16.dp))
        Text(stringResource(text), style = MaterialTheme.typography.bodyMedium)
    }
}

/** One line of the example: how deep it sits, folder or file, its name, and what it becomes. */
private class ExampleEntry(val depth: Int, val folder: Boolean, val name: String, val becomes: StringResource)

// names of folders and files, as they'd be on the device (not translated)
private val example = listOf(
    ExampleEntry(0, true, "Comics", Res.string.local_help_example_library),
    ExampleEntry(1, true, "Saga", Res.string.local_help_example_series),
    ExampleEntry(2, false, "Saga 01.cbz", Res.string.local_help_example_book),
    ExampleEntry(2, false, "Saga 02.cbz", Res.string.local_help_example_book),
    ExampleEntry(1, true, "Paper Girls", Res.string.local_help_example_series),
    ExampleEntry(2, false, "Volume 1.pdf", Res.string.local_help_example_book),
    // straight in the library folder: its own series, named after the library
    ExampleEntry(1, false, "One-off.cbz", Res.string.local_help_example_loose),
    ExampleEntry(1, false, "Short story.pdf", Res.string.local_help_example_loose),
)

/** The example library as a small folder tree, each line saying what it becomes in the app. */
@Composable
private fun ExampleFolder() {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(12.dp),
        ) {
            for (entry in example) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.width(20.dp * entry.depth))
                    Icon(
                        if (entry.folder) Icons.Outlined.Folder else Icons.AutoMirrored.Outlined.InsertDriveFile,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        entry.name,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "→ " + stringResource(entry.becomes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
