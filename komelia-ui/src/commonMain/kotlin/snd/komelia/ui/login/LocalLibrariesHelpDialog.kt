// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_add_heading
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_add_how
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_add_not_download
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_add_not_twice
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_add_pick
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_close
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_example_book
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_example_empty_series
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_example_group
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_example_library
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_example_loose
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_example_loose_library
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_example_member
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_example_page_1
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_example_page_2
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_example_page_3
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_example_picture_book
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_example_row
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_example_row_inside
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_example_series
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_example_skipped
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_example_too_deep
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_files_books
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_files_comics
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_files_images
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_files_work
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_gone
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_intro
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_intro_where
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_many_changes
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_many_heading
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_many_when
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_missing_check
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_missing_heading
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_one_heading
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_one_when
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_red
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_red_heading
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_safe_heading
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_safe_read
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_safe_remove
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_safe_saved
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_scan
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_setup_choice
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_setup_heading
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_setup_names
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_too_high
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.local_help_too_high_instead
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.LocalTheme
import snd.komelia.ui.common.components.TextButton
import snd.komelia.ui.dialogs.AppDialog

/**
 * "How local libraries work": a short manual for people at home with files but not technical. Four example folders
 * show what each file and folder becomes: the two ways a folder can be set up, a book made of pictures, and what
 * happens when a folder one level too high is picked. Opened from the welcome screen and Settings › Accounts &
 * libraries, next to "What's Komga?".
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
                AddAFolder()
                WhichSetup()
                MissingBooks()

                Heading(Res.string.local_help_red_heading)
                BodyText(Res.string.local_help_red)

                Heading(Res.string.local_help_safe_heading)
                BodyText(Res.string.local_help_safe_read)
                BodyText(Res.string.local_help_safe_remove)
                BodyText(Res.string.local_help_safe_saved)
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
private fun AddAFolder() {
    BodyText(Res.string.local_help_intro)
    BodyText(Res.string.local_help_intro_where)

    Heading(Res.string.local_help_add_heading)
    BodyText(Res.string.local_help_add_how)
    BodyText(Res.string.local_help_add_pick)
    BodyText(Res.string.local_help_add_not_download)
    BodyText(Res.string.local_help_add_not_twice)
}

@Composable
private fun WhichSetup() {
    Heading(Res.string.local_help_setup_heading)
    BodyText(Res.string.local_help_setup_choice)
    BodyText(Res.string.local_help_setup_names)

    SmallHeading(Res.string.local_help_one_heading)
    BodyText(Res.string.local_help_one_when)
    ExampleFolder(oneLibrary)

    SmallHeading(Res.string.local_help_many_heading)
    BodyText(Res.string.local_help_many_when)
    ExampleFolder(libraryPerFolder)
    BodyText(Res.string.local_help_many_changes)
}

@Composable
private fun MissingBooks() {
    Heading(Res.string.local_help_missing_heading)
    BodyText(Res.string.local_help_missing_check)
    ExampleFolder(bookOfPictures)
    BodyText(Res.string.local_help_files_work)
    Bullets(
        Res.string.local_help_files_comics,
        Res.string.local_help_files_books,
        Res.string.local_help_files_images,
    )
    BodyText(Res.string.local_help_too_high)
    ExampleFolder(oneFolderTooHigh)
    BodyText(Res.string.local_help_too_high_instead)
    BodyText(Res.string.local_help_scan)
    BodyText(Res.string.local_help_gone)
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
private fun SmallHeading(text: StringResource) {
    Text(
        stringResource(text),
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 4.dp),
    )
}

@Composable
private fun BodyText(text: StringResource) {
    Text(withBold(stringResource(text)), style = MaterialTheme.typography.bodyMedium)
}

/** The text with what stands between two pairs of stars in bold: the names of buttons and settings. */
internal fun withBold(text: String): AnnotatedString = buildAnnotatedString {
    text.split("**").forEachIndexed { index, part ->
        if (index % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(part) }
        else append(part)
    }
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

/** What a line of an example is; its icon. */
private enum class ExampleKind(val icon: ImageVector) {
    FOLDER(Icons.Outlined.Folder),
    FILE(Icons.AutoMirrored.Outlined.InsertDriveFile),
    PICTURE(Icons.Outlined.Image),
}

/** One line of an example: how deep it sits, what it is, its name, and what it becomes. */
private class ExampleEntry(
    val depth: Int,
    val kind: ExampleKind,
    val name: String,
    val becomes: StringResource,
    /** The folder that is picked. */
    val picked: Boolean = false,
)

// names of folders and files, as they'd be on the device (not translated); the series are made up
private val oneLibrary = listOf(
    ExampleEntry(0, ExampleKind.FOLDER, "Comics", Res.string.local_help_example_library, picked = true),
    ExampleEntry(1, ExampleKind.FOLDER, "Luma", Res.string.local_help_example_series),
    ExampleEntry(2, ExampleKind.FILE, "1.cbz", Res.string.local_help_example_book),
    ExampleEntry(2, ExampleKind.FILE, "2.cbz", Res.string.local_help_example_book),
    ExampleEntry(1, ExampleKind.FOLDER, "Rill", Res.string.local_help_example_series),
    ExampleEntry(2, ExampleKind.FILE, "1.pdf", Res.string.local_help_example_book),
    // straight in the library folder: its own series, named after the library
    ExampleEntry(1, ExampleKind.FILE, "Solo.cbz", Res.string.local_help_example_loose),
)

private val libraryPerFolder = listOf(
    ExampleEntry(0, ExampleKind.FOLDER, "Books", Res.string.local_help_example_group, picked = true),
    ExampleEntry(1, ExampleKind.FOLDER, "Comics", Res.string.local_help_example_member),
    ExampleEntry(2, ExampleKind.FOLDER, "Luma", Res.string.local_help_example_series),
    ExampleEntry(3, ExampleKind.FILE, "1.cbz", Res.string.local_help_example_book),
    ExampleEntry(2, ExampleKind.FOLDER, "Rill", Res.string.local_help_example_series),
    ExampleEntry(1, ExampleKind.FOLDER, "Manga", Res.string.local_help_example_member),
    ExampleEntry(2, ExampleKind.FOLDER, "Nori", Res.string.local_help_example_series),
    ExampleEntry(3, ExampleKind.FILE, "1.cbz", Res.string.local_help_example_book),
    // straight in the top folder: a library of its own, named after it
    ExampleEntry(1, ExampleKind.FILE, "Solo.cbz", Res.string.local_help_example_loose_library),
)

private val bookOfPictures = listOf(
    ExampleEntry(0, ExampleKind.FOLDER, "Luma", Res.string.local_help_example_series),
    ExampleEntry(1, ExampleKind.FOLDER, "Vol 1", Res.string.local_help_example_picture_book),
    ExampleEntry(2, ExampleKind.PICTURE, "1.jpg", Res.string.local_help_example_page_1),
    ExampleEntry(2, ExampleKind.PICTURE, "2.jpg", Res.string.local_help_example_page_2),
    ExampleEntry(2, ExampleKind.PICTURE, "10.jpg", Res.string.local_help_example_page_3),
    ExampleEntry(2, ExampleKind.FOLDER, "Extras", Res.string.local_help_example_skipped),
    ExampleEntry(1, ExampleKind.PICTURE, "Loose.jpg", Res.string.local_help_example_skipped),
)

private val oneFolderTooHigh = listOf(
    ExampleEntry(0, ExampleKind.FOLDER, "Books", Res.string.local_help_example_library, picked = true),
    ExampleEntry(1, ExampleKind.FOLDER, "Comics", Res.string.local_help_example_empty_series),
    ExampleEntry(2, ExampleKind.FOLDER, "Luma", Res.string.local_help_example_too_deep),
    ExampleEntry(3, ExampleKind.FILE, "1.cbz", Res.string.local_help_example_skipped),
)

/** An example folder as a small tree, each line saying what it becomes in the app. */
@Composable
private fun ExampleFolder(example: List<ExampleEntry>) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(12.dp),
        ) {
            example.forEachIndexed { index, entry ->
                val parent = example.take(index).lastOrNull { it.depth < entry.depth }
                ExampleRow(entry, parent?.name)
            }
        }
    }
}

/** One line; what it becomes goes below the name where there's no room beside it. Read aloud with its folder's name. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExampleRow(entry: ExampleEntry, parent: String?) {
    val becomes = stringResource(entry.becomes)
    val spoken =
        if (parent == null) stringResource(Res.string.local_help_example_row, entry.name, becomes)
        else stringResource(Res.string.local_help_example_row_inside, parent, entry.name, becomes)
    Row(Modifier.clearAndSetSemantics { contentDescription = spoken }) {
        Spacer(Modifier.width(20.dp * entry.depth))
        Icon(
            entry.kind.icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 1.dp).size(18.dp),
        )
        Spacer(Modifier.width(6.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                entry.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (entry.picked) FontWeight.Bold else null,
            )
            Becomes(entry.becomes)
        }
    }
}

@Composable
private fun Becomes(what: StringResource) {
    val mark = when (what) {
        Res.string.local_help_example_skipped -> Icons.Outlined.Block
        Res.string.local_help_example_too_deep -> Icons.Outlined.WarningAmber
        else -> Icons.AutoMirrored.Outlined.ArrowForward
    }
    val color = when (what) {
        Res.string.local_help_example_skipped -> MaterialTheme.colorScheme.onSurfaceVariant
        Res.string.local_help_example_too_deep -> LocalTheme.current.colors.warning
        // the accent itself is too faint for text this small
        else -> lerp(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onSecondaryContainer, 0.5f)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(mark, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text(stringResource(what), style = MaterialTheme.typography.bodySmall, color = color)
    }
}
