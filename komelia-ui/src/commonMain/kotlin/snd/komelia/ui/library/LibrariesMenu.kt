// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.library

import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import snd.komelia.ui.LocalKomgaState
import snd.komelia.ui.LocalOfflineMode
import snd.komelia.ui.common.menus.LibraryActionsMenu
import snd.komelia.ui.common.menus.LibraryMenuActions
import snd.komga.client.library.KomgaLibrary

/** Opens the library picker (the libraries drawer); provided by MainScreen. */
val LocalOpenLibrariesMenu = staticCompositionLocalOf<(() -> Unit)?> { null }

/** Hamburger at the top of Browse that picks the library. */
@Composable
fun LibrariesMenuButton() {
    val openMenu = LocalOpenLibrariesMenu.current ?: return
    IconButton(onClick = openMenu) { Icon(Icons.Rounded.Menu, contentDescription = null) }
}

/** The library's actions (scan, refresh metadata, ...), shown next to the page size selector. */
@Composable
fun LibraryActionsMenuButton(library: KomgaLibrary?, actions: LibraryMenuActions) {
    val isAdmin = LocalKomgaState.current.authenticatedUser.collectAsState().value?.roleAdmin() ?: true
    val isOffline = LocalOfflineMode.current.collectAsState().value
    if (library == null || !(isAdmin || isOffline)) return

    var showOptionsMenu by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { showOptionsMenu = true }) {
            Icon(Icons.Rounded.MoreVert, contentDescription = null)
        }
        LibraryActionsMenu(
            library = library,
            actions = actions,
            expanded = showOptionsMenu,
            onDismissRequest = { showOptionsMenu = false }
        )
    }
}
