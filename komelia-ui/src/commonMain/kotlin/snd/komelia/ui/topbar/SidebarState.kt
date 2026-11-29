// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.topbar

import snd.komelia.offline.server.ServerConnection.Trouble

/** The desktop sidebar's servers and folders: what there is to say about each server, by address, and what's folded. */
class SidebarState(
    val troubles: Map<String, Trouble>,
    val folded: Set<String>,
    val onFold: (key: String) -> Unit,
    val onTryAgain: () -> Unit,
    val onSignIn: (serverUrl: String) -> Unit,
)
