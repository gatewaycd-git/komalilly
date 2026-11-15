// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import snd.komelia.ui.LocalHideLibraryTools
import snd.komelia.ui.LocalHideLocalEditTools
import snd.komelia.ui.LocalKomgaState
import snd.komelia.ui.LocalOfflineMode
import snd.komelia.ui.library.LocalLibraryKinds
import snd.komga.client.library.KomgaLibraryId

/** Whether a library is local (a folder on this device). */
@Composable
fun isLocalLibrary(libraryId: KomgaLibraryId): Boolean = libraryId in LocalLibraryKinds.current.localIds

/**
 * Whether the edit tools show for something in [libraryId]. Local libraries follow "Hide edit tools for local
 * libraries" (off by default; no server, so no admin role or connection needed). Komga's follow "Hide Komga edit and
 * library tools" (on by default) and need an admin signed in.
 */
@Composable
fun canEdit(libraryId: KomgaLibraryId): Boolean {
    if (isLocalLibrary(libraryId)) return !LocalHideLocalEditTools.current
    val isAdmin = LocalKomgaState.current.authenticatedUser.collectAsState().value?.roleAdmin() ?: true
    val isOffline = LocalOfflineMode.current.collectAsState().value
    return isAdmin && !isOffline && !LocalHideLibraryTools.current
}
