// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.dialogs.filebrowser

import androidx.compose.material3.MaterialTheme
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.error_page_retry
import snd.komelia.ui.settings.server.LocalAdminServer
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.Card
import snd.komelia.ui.common.components.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import snd.komelia.ui.common.components.TextButton
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.library_filebrowser_cancel
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.library_filebrowser_choose
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.library_filebrowser_parent
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.library_filebrowser_root
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.platform.VerticalScrollbar
import snd.komelia.ui.platform.cursorForHand
import snd.komga.client.filesystem.DirectoryListing

@Composable
fun FileBrowserDialogContent(
    onDismissRequest: () -> Unit,
    onDirectoryChoice: (String) -> Unit,
) {
    val viewModelFactory = LocalViewModelFactory.current
    val server = LocalAdminServer.current
    val viewmodel = remember { viewModelFactory.getFileBrowserDialogViewModel(server) }
    LaunchedEffect(Unit) {
        viewmodel.selectDirectory("")
    }

    val coroutineScope = rememberCoroutineScope()
    val directoryListing = viewmodel.directoryListing
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Card(
            modifier = Modifier
                .widthIn(max = 400.dp)
                .fillMaxWidth()
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(
                    stringResource(Res.string.library_filebrowser_root),
                    fontSize = 20.sp,
                    modifier = Modifier.padding(vertical = 10.dp)
                )

                TextField(
                    value = viewmodel.selectedPath,
                    readOnly = true,
                    onValueChange = {},
                    modifier = Modifier.padding(vertical = 10.dp)
                )

                viewmodel.problem?.let { problem ->
                    Text(problem, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = { coroutineScope.launch { viewmodel.tryAgain() } }) {
                        Text(stringResource(Res.string.error_page_retry))
                    }
                }

                val scrollState = rememberScrollState()
                if (directoryListing != null) Box(
                    Modifier
                        .heightIn(min = 100.dp, max = 400.dp)
                ) {
                    DirectoryListing(
                        listing = directoryListing,
                        onDirectoryClick = { coroutineScope.launch { viewmodel.selectDirectory(it) } },
                        scrollState = scrollState
                    )

                    VerticalScrollbar(scrollState, Modifier.align(Alignment.CenterEnd))
                }

                DialogControlButtons(
                    currentPath = viewmodel.selectedPath.takeIf { directoryListing != null },
                    onDismissRequest = onDismissRequest,
                    onDirectoryChoice = onDirectoryChoice,
                )
            }
        }
    }
}

@Composable
internal fun DirectoryListing(
    listing: DirectoryListing,
    onDirectoryClick: (String) -> Unit,
    scrollState: ScrollState
) {
    Column(
        Modifier
            .shadow(1.dp)
            .verticalScroll(scrollState)
    ) {
        val parent = listing.parent
        if (parent != null) {
            DirectoryListingItem(
                icon = Icons.Default.ChevronLeft,
                title = stringResource(Res.string.library_filebrowser_parent),
                onClick = { onDirectoryClick(parent) }
            )
        }

        // fork (24 Dec): these are all folders. Their kind was compared with this app's word for one, "Directory",
        // while Komga says "directory": none was ever listed
        listing.directories.forEach {
            DirectoryListingItem(
                icon = Icons.Default.Folder,
                title = it.name,
                onClick = { onDirectoryClick(it.path) })
        }
    }
}

@Composable
private fun DirectoryListingItem(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit
) {
    Column(
        Modifier
            .clickable { onClick() }
            .cursorForHand()
            .fillMaxWidth()
    ) {
        Row(Modifier.padding(10.dp)) {
            Icon(icon, contentDescription = null, modifier = Modifier.padding(horizontal = 10.dp))
            Text(title)
        }
        HorizontalDivider()
    }
}

@Composable
private fun DialogControlButtons(
    /** Null: no folder could be shown yet, so there is none to choose. */
    currentPath: String?,
    onDismissRequest: () -> Unit,
    onDirectoryChoice: (String) -> Unit,
) {
    Row(modifier = Modifier.padding(top = 20.dp)) {

        Spacer(Modifier.weight(1f))
        TextButton(onClick = onDismissRequest) {
            Text(stringResource(Res.string.library_filebrowser_cancel))
        }
        Spacer(Modifier.size(10.dp))

        FilledTonalButton(
            enabled = !currentPath.isNullOrBlank(),
            onClick = {
                onDirectoryChoice(currentPath.orEmpty())
                onDismissRequest()
            },
        ) {
            Text(stringResource(Res.string.library_filebrowser_choose))
        }
    }
}