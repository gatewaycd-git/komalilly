// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
// Not implemented offline yet (TODO stubs); the parameters show what the action will need.
@file:Suppress("UnusedParameter")

package snd.komelia.offline.library.actions

import snd.komelia.offline.action.OfflineAction
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.library.KomgaLibraryUpdateRequest

class LibraryPatchAction : OfflineAction {

    suspend fun run(
        libraryId: KomgaLibraryId,
        request: KomgaLibraryUpdateRequest
    ) {
        TODO()
    }
}