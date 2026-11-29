// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.library

import snd.komelia.offline.server.ServerConnection.Trouble
import snd.komga.client.library.KomgaLibraryId

/** The libraries whose server isn't answering and that have no book on this device: nothing in them can be read. */
fun librariesWithNothingHere(
    /** Komga's libraries with the address of their server. */
    servers: Map<KomgaLibraryId, String>,
    troubles: Map<String, Trouble>,
    withDownloads: Set<KomgaLibraryId>,
): Set<KomgaLibraryId> =
    servers.filter { (id, url) -> troubles[url] == Trouble.NOT_ANSWERING && id !in withDownloads }.keys
