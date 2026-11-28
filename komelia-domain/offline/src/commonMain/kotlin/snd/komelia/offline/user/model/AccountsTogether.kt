// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.user.model

import snd.komga.client.user.KomgaUserId

/**
 * Several accounts, one per server, whose libraries and reading progress are read as one list (several servers,
 * step 4). The offline lists take one user id, so the accounts travel in it, with their ids joined; only lists read
 * from the device get such an id, and nothing is ever saved under it.
 */
object AccountsTogether {
    private const val MARK = "together:"
    private const val SEPARATOR = ","

    fun idOf(accounts: List<KomgaUserId>): KomgaUserId {
        val distinct = accounts.distinct()
        return when (distinct.size) {
            0 -> OfflineUser.ROOT
            1 -> distinct.single()
            else -> KomgaUserId(MARK + distinct.joinToString(SEPARATOR) { it.value })
        }
    }

    /** The accounts in [id]: those put together in it, or just itself. */
    fun accountsIn(id: KomgaUserId): List<KomgaUserId> =
        if (id.value.startsWith(MARK)) id.value.removePrefix(MARK).split(SEPARATOR).map { KomgaUserId(it) }
        else listOf(id)
}
