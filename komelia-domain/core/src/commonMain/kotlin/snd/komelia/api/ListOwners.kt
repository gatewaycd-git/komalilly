// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.api

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import snd.komga.client.collection.KomgaCollectionId
import snd.komga.client.readlist.KomgaReadListId

/**
 * Which server each collection and read list seen so far is on, by its address (several servers, step 7). They aren't
 * in the Komga copy: this is learned as they are listed, and lost with the app (an unknown one is looked for).
 */
class ListOwners {
    private val mutableCollections = MutableStateFlow<Map<KomgaCollectionId, String>>(emptyMap())
    private val mutableReadLists = MutableStateFlow<Map<KomgaReadListId, String>>(emptyMap())

    val collections: StateFlow<Map<KomgaCollectionId, String>> = mutableCollections.asStateFlow()
    val readLists: StateFlow<Map<KomgaReadListId, String>> = mutableReadLists.asStateFlow()

    fun sawCollections(ids: Collection<KomgaCollectionId>, url: String) =
        mutableCollections.update { known -> known + ids.associateWith { url } }

    fun sawReadLists(ids: Collection<KomgaReadListId>, url: String) =
        mutableReadLists.update { known -> known + ids.associateWith { url } }
}

/** A collection or read list holds one server's series or books; its message is shown as it is. */
class SeveralServersInOneListException(val isCollection: Boolean) :
    RuntimeException("Several servers in one ${if (isCollection) "collection" else "read list"}")
