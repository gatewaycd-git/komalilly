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
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_add_choice
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_add_heading
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_add_how
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_books_deeper
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_books_heading
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_books_images
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_books_names
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_close
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_example_book
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_example_group
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_example_library
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_example_loose
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_example_loose_library
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_example_member
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_example_series
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_files_archives
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_files_epub
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_files_heading
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_files_images
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_files_other
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_files_pdf
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_intro
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_limits_downloads
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_limits_heading
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_limits_overlap
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_many_changes
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_many_heading
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_many_hide
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_many_libraries
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_many_loose
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_many_when
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_one_heading
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_one_loose
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_one_series
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_one_when
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_safe_heading
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_safe_read
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_safe_saved
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_scan
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_scan_heading
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_unreach
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_unreach_heading
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.common.components.TextButton
import snd.komelia.ui.dialogs.AppDialog

/**
 * "How local libraries work": everything about local libraries, for people at home with files but not technical:
 * adding one, the two ways a folder can be set up (with an example tree each), books and pages, rescans, that the
 * files are never changed, unreachable folders, supported files and what can't be added. Opened from the welcome
 * screen and Settings › Accounts & libraries, next to "What's Komga?".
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

                Heading(Res.string.local_help_add_heading)
                BodyText(Res.string.local_help_add_how)
                BodyText(Res.string.local_help_add_choice)

                Heading(Res.string.local_help_one_heading)
                BodyText(Res.string.local_help_one_when)
                ExampleFolder(oneLibrary)
                Bullets(Res.string.local_help_one_series, Res.string.local_help_one_loose)

                Heading(Res.string.local_help_many_heading)
                BodyText(Res.string.local_help_many_when)
                ExampleFolder(libraryPerFolder)
                Bullets(
                    Res.string.local_help_many_libraries,
                    Res.string.local_help_many_loose,
                    Res.string.local_help_many_changes,
                    Res.string.local_help_many_hide,
                )

                Heading(Res.string.local_help_books_heading)
                Bullets(
                    Res.string.local_help_books_images,
                    Res.string.local_help_books_deeper,
                    Res.string.local_help_books_names,
                )

                Heading(Res.string.local_help_scan_heading)
                BodyText(Res.string.local_help_scan)

                Heading(Res.string.local_help_safe_heading)
                Bullets(Res.string.local_help_safe_read, Res.string.local_help_safe_saved)

                Heading(Res.string.local_help_unreach_heading)
                BodyText(Res.string.local_help_unreach)

                Heading(Res.string.local_help_files_heading)
                Bullets(
                    Res.string.local_help_files_archives,
                    Res.string.local_help_files_pdf,
                    Res.string.local_help_files_epub,
                    Res.string.local_help_files_images,
                )
                BodyText(Res.string.local_help_files_other)

                Heading(Res.string.local_help_limits_heading)
                Bullets(Res.string.local_help_limits_downloads, Res.string.local_help_limits_overlap)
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

/** One line of the example: how deep it sits, folder or file, its name, and what it becomes. */
private class ExampleEntry(val depth: Int, val folder: Boolean, val name: String, val becomes: StringResource)

// names of folders and files, as they'd be on the device (not translated)
private val oneLibrary = listOf(
    ExampleEntry(0, true, "Comics", Res.string.local_help_example_library),
    ExampleEntry(1, true, "Saga", Res.string.local_help_example_series),
    ExampleEntry(2, false, "Saga 01.cbz", Res.string.local_help_example_book),
    ExampleEntry(2, false, "Saga 02.cbz", Res.string.local_help_example_book),
    ExampleEntry(1, true, "Paper Girls", Res.string.local_help_example_series),
    ExampleEntry(2, false, "Volume 1.pdf", Res.string.local_help_example_book),
    // straight in the library folder: its own series, named after the library
    ExampleEntry(1, false, "One-off.cbz", Res.string.local_help_example_loose),
)

private val libraryPerFolder = listOf(
    ExampleEntry(0, true, "Books", Res.string.local_help_example_group),
    ExampleEntry(1, true, "Comics", Res.string.local_help_example_member),
    ExampleEntry(2, true, "Saga", Res.string.local_help_example_series),
    ExampleEntry(3, false, "Saga 01.cbz", Res.string.local_help_example_book),
    ExampleEntry(1, true, "Manga", Res.string.local_help_example_member),
    ExampleEntry(2, true, "Akira", Res.string.local_help_example_series),
    // straight in the top folder: a library of its own, named after it
    ExampleEntry(1, false, "Oneshot.cbz", Res.string.local_help_example_loose_library),
)

/** An example folder as a small tree, each line saying what it becomes in the app. */
@Composable
private fun ExampleFolder(example: List<ExampleEntry>) {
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
