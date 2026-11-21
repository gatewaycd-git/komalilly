// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.user.model

import snd.komelia.offline.server.model.OfflineMediaServerId
import snd.komga.client.user.KomgaUserId

/**
 * The offline account of [server] to use: the one with [id] (the account signed in, or last used offline), else the
 * one whose email is [email] (the name typed at the last sign-in), else the first stored. Two people sharing a
 * device and a server used to get whichever account was stored first, with that account's downloads and progress.
 */
fun List<OfflineUser>.accountOf(
    server: OfflineMediaServerId,
    id: KomgaUserId? = null,
    email: String? = null,
): OfflineUser? {
    val accounts = filter { it.serverId == server }
    return accounts.firstOrNull { id != null && it.id == id }
        ?: accounts.firstOrNull { !email.isNullOrBlank() && it.email.equals(email.trim(), ignoreCase = true) }
        ?: accounts.firstOrNull()
}
