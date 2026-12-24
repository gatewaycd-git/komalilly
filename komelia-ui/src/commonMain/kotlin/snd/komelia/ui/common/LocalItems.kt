// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common

import snd.komga.client.readlist.KomgaReadListId
import snd.komga.client.collection.KomgaCollectionId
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
 * Whether you're an admin on the server [libraryId]'s library is on (several servers, step 7); null: on the one shown.
 * Without knowing who is signed in (the app's tests, the web app) yes, as before.
 */
@Composable
fun isAdminOf(libraryId: KomgaLibraryId?): Boolean {
    val kinds = LocalLibraryKinds.current
    val other = libraryId?.let { kinds.otherServers[it] }
    return if (other != null) other.url in kinds.admins else isAdminOfShown()
}

@Composable
fun isAdminOf(libraryIds: Collection<KomgaLibraryId>): Boolean = libraryIds.distinct().map { isAdminOf(it) }.all { it }

@Composable
fun isAdminOfCollection(id: KomgaCollectionId): Boolean = isAdminOn(LocalLibraryKinds.current.collectionServers[id])

@Composable
fun isAdminOfReadList(id: KomgaReadListId): Boolean = isAdminOn(LocalLibraryKinds.current.readListServers[id])

@Composable
private fun isAdminOn(url: String?): Boolean {
    val kinds = LocalLibraryKinds.current
    return if (url == null || url == kinds.serverUrl) isAdminOfShown() else url in kinds.admins
}

@Composable
private fun isAdminOfShown(): Boolean =
    LocalKomgaState.current.authenticatedUser.collectAsState().value?.roleAdmin() ?: true

/**
 * Whether the edit tools show for something in [libraryId]. Local libraries follow "Hide edit tools for local
 * libraries" (off by default; no server, so no admin role or connection needed). Komga's follow "Hide Komga edit and
 * library tools" (on by default) and need an admin signed in.
 */
@Composable
fun canEdit(libraryId: KomgaLibraryId): Boolean {
    if (isLocalLibrary(libraryId)) return !LocalHideLocalEditTools.current
    val isAdmin = isAdminOf(libraryId)
    val isOffline = LocalOfflineMode.current.collectAsState().value
    return isAdmin && !isOffline && !LocalHideLibraryTools.current
}

/** [canEdit] for things of several libraries: all of them. */
@Composable
fun canEditAll(libraryIds: Collection<KomgaLibraryId>): Boolean = libraryIds.distinct().map { canEdit(it) }.all { it }
