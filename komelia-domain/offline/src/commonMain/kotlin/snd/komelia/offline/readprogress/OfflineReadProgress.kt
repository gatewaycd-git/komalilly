// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.readprogress

import snd.komga.client.book.KomgaBookId
import snd.komga.client.book.R2Locator
import snd.komga.client.user.KomgaUserId
import kotlin.time.Clock
import kotlin.time.Instant

data class OfflineReadProgress(
    val bookId: KomgaBookId,
    val userId: KomgaUserId,
    val page: Int,
    val completed: Boolean,
    val readDate: Instant = Clock.System.now(),
    val deviceId: String = "",
    val deviceName: String = "",
    val locator: R2Locator? = null,
    val createdDate: Instant = Clock.System.now(),
    val lastModifiedDate: Instant = Clock.System.now(),
    /**
     * fork (23 Dec): Komga has had it: it came from there, or was sent. When Komga has none any more, the book was
     * marked unread there; progress made on this device since is still to be sent.
     */
    val isOnKomga: Boolean = false,
)
