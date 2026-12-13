// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import snd.komelia.api.OpenedBooks
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.offline.opened.OpenedFiles
import snd.komelia.offline.opened.OpenedFilesSource
import snd.komga.client.book.KomgaBookId
import snd.komga.client.series.KomgaSeriesId

/** The readers ask for an opened file's book as for any other one; here it goes to where those are kept. */
internal class OpenedBooksApi(private val files: OpenedFilesSource) : OpenedBooks {
    override suspend fun ofBook(id: KomgaBookId): KomgaBookApi? =
        if (OpenedFiles.isOne(id)) files.get().bookApi else null

    override suspend fun ofSeries(id: KomgaSeriesId): KomgaSeriesApi? =
        if (OpenedFiles.isOne(id)) files.get().seriesApi else null
}
