// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.library

import snd.komelia.ui.LocalHideLibraryTools
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.library_add_new
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.library_actions
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.library_all_libraries
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.LocalKomgaState
import snd.komelia.ui.LocalLibraries
import snd.komelia.ui.LocalOfflineMode
import snd.komelia.ui.common.menus.LibraryActionsMenu
import snd.komelia.ui.common.menus.LibraryMenuActions
import snd.komelia.ui.dialogs.libraryedit.LibraryEditDialogs
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.library.KomgaLibraryId

/** Opens the library picker (the libraries drawer); provided by MainScreen. */
val LocalOpenLibrariesMenu = staticCompositionLocalOf<(() -> Unit)?> { null }

/** Switches Browse to a library (null = all libraries); provided by MainScreen. */
val LocalSelectLibrary = staticCompositionLocalOf<((KomgaLibraryId?) -> Unit)?> { null }

/** Above this many libraries the full drawer is easier to scan than a dropdown. */
private const val DROPDOWN_MAX_LIBRARIES = 6

/** Hamburger that opens the libraries drawer (servers with many libraries). */
@Composable
fun LibrariesMenuButton() {
    val openMenu = LocalOpenLibrariesMenu.current ?: return
    IconButton(onClick = openMenu) { Icon(Icons.Rounded.Menu, contentDescription = null) }
}

/**
 * Browse header: the library name is the picker. Tapping it opens a small dropdown with the libraries
 * ("All libraries" when there are several) and, for admins or offline, the library's actions and "Add library".
 * With many libraries it falls back to the hamburger + drawer.
 */
@Composable
fun LibraryPicker(
    library: KomgaLibrary?,
    label: String,
    actions: LibraryMenuActions,
    maxLabelWidth: Dp,
) {
    val libraries = LocalLibraries.current.collectAsState().value
    val select = LocalSelectLibrary.current
    if (libraries.size > DROPDOWN_MAX_LIBRARIES || select == null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LibrariesMenuButton()
            Text(
                label, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = maxLabelWidth).padding(end = 10.dp)
            )
        }
        return
    }

    val isAdmin = LocalKomgaState.current.authenticatedUser.collectAsState().value?.roleAdmin() ?: true
    val isOffline = LocalOfflineMode.current.collectAsState().value
    var expanded by remember { mutableStateOf(false) }
    var showActions by remember { mutableStateOf(false) }
    var showAddLibrary by remember { mutableStateOf(false) }
    if (showAddLibrary) LibraryEditDialogs(library = null, onDismissRequest = { showAddLibrary = false })

    Box(Modifier.padding(start = 8.dp, end = 10.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .clickable { expanded = true }
                .padding(start = 8.dp, top = 6.dp, bottom = 6.dp, end = 2.dp),
        ) {
            Text(
                label,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = maxLabelWidth),
            )
            Icon(Icons.Rounded.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (libraries.size > 1) {
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.library_all_libraries)) },
                    trailingIcon = { if (library == null) Icon(Icons.Default.Check, null) },
                    onClick = { expanded = false; select(null) },
                )
            }
            libraries.forEach { lib ->
                DropdownMenuItem(
                    text = { Text(lib.name) },
                    trailingIcon = { if (lib.id == library?.id) Icon(Icons.Default.Check, null) },
                    onClick = { expanded = false; if (lib.id != library?.id) select(lib.id) },
                )
            }
            // fork: library maintenance (scan, analyze, refresh, empty trash) and adding libraries follow
            // Settings > Library & browsing > Hide edit and library tools; offline the menu only manages downloads
            val hideTools = LocalHideLibraryTools.current
            if (library != null && ((isAdmin && !hideTools) || isOffline)) {
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.library_actions)) },
                    leadingIcon = { Icon(Icons.Default.Settings, null) },
                    onClick = { expanded = false; showActions = true },
                )
            }
            if (isAdmin && !isOffline && !hideTools) {
                DropdownMenuItem(
                    text = { Text(stringResource(Res.string.library_add_new)) },
                    leadingIcon = { Icon(Icons.Default.Add, null) },
                    onClick = { expanded = false; showAddLibrary = true },
                )
            }
        }
        // the existing actions menu (scan, refresh metadata, ...) opens in the same place
        if (library != null) {
            LibraryActionsMenu(
                library = library,
                actions = actions,
                expanded = showActions,
                onDismissRequest = { showActions = false },
            )
        }
    }
}
