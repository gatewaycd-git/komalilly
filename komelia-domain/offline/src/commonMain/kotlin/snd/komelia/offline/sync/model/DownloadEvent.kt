// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.sync.model

import snd.komga.client.book.KomgaBook
import snd.komga.client.book.KomgaBookId

sealed interface DownloadEvent {
    val bookId: KomgaBookId

    /** Requested but not started yet, e.g. waiting for Wi-Fi or for another download to finish. */
    data class BookDownloadQueued(
        override val bookId: KomgaBookId,
    ) : DownloadEvent

    data class BookDownloadProgress(
        val book: KomgaBook,
        val total: Long,
        val completed: Long,
    ) : DownloadEvent {
        override val bookId: KomgaBookId = book.id

    }

    data class BookDownloadError(
        override val bookId: KomgaBookId,
        val error: Throwable,
        val book: KomgaBook?=null,
        /** fork: it was only interrupted, and is tried again by itself */
        val willRetry: Boolean = false,
    ) : DownloadEvent

    data class BookDownloadCompleted(
        val book: KomgaBook,
    ) : DownloadEvent {
        override val bookId: KomgaBookId = book.id
    }
}
