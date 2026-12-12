// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import snd.komelia.offline.book.model.OfflineBook
import snd.komga.client.series.KomgaSeriesId

/** A book file (or folder of images) a scan found where the library had none. */
data class FoundFile(val key: String, val name: String, val size: Long, val modifiedSeconds: Long)

/**
 * Recognises renamed and moved files. A file is known by its place, so one given another name, or put in another
 * series' folder, used to be a new book: its reading place, edits and cover stayed with the old, now missing one.
 *
 * A missing book and a new file are the same when they're the same size to the byte, the same kind of file, and have
 * the same date or the same name: renaming keeps the date; copying to another drive keeps the name but not always the
 * date. Each is matched once, the surest match first (name and date, then date, then name).
 */
object MovedBooks {
    /**
     * [missing] books whose file is no longer where it was, [found] files no book has; [nameOf] a book's file name.
     * Answers each recognised file's key with its book.
     */
    fun match(
        missing: List<OfflineBook>,
        found: List<FoundFile>,
        nameOf: (OfflineBook) -> String,
    ): Map<String, OfflineBook> {
        val names = missing.associateWith(nameOf)
        // books missing for longer come last: of two alike, the one gone just now is the one that was renamed
        val bySize = missing.filter { it.sizeBytes > 0 }.sortedBy { it.deleted }.groupBy { it.sizeBytes }
        val matched = mutableMapOf<String, OfflineBook>()
        val taken = mutableSetOf<OfflineBook>()

        fun sameKind(book: OfflineBook, file: FoundFile) = extension(names.getValue(book)) == extension(file.name)
        fun sameDate(book: OfflineBook, file: FoundFile) =
            book.localFileLastModified.epochSeconds == file.modifiedSeconds

        fun sameName(book: OfflineBook, file: FoundFile) = names.getValue(book).equals(file.name, ignoreCase = true)

        val sure = listOf<(OfflineBook, FoundFile) -> Boolean>(
            { book, file -> sameDate(book, file) && sameName(book, file) },
            ::sameDate,
            ::sameName,
        )
        for (isSame in sure) {
            for (file in found.filter { it.key !in matched }) {
                val alike = bySize[file.size].orEmpty().filter { it !in taken && sameKind(it, file) }
                val book = alike.firstOrNull { isSame(it, file) } ?: continue
                matched[file.key] = book
                taken += book
            }
        }
        return matched
    }

    /**
     * Series folders that were renamed: each of [newFolders] (key to the keys of its files) most of whose files are
     * [matched] books of one series in [missingSeries] (its folder is gone) is that series. Each series once.
     */
    fun renamedSeries(
        newFolders: Map<String, List<String>>,
        matched: Map<String, OfflineBook>,
        missingSeries: Set<KomgaSeriesId>,
    ): Map<String, KomgaSeriesId> {
        val candidates = newFolders.flatMap { (folder, files) ->
            files.mapNotNull { matched[it]?.seriesId }
                .filter { it in missingSeries }
                .groupingBy { it }.eachCount()
                .filter { (_, books) -> books * 2 > files.size }
                .map { (series, books) -> Triple(folder, series, books) }
        }
        val renamed = mutableMapOf<String, KomgaSeriesId>()
        // a series split over two new folders goes with the bigger part
        for ((folder, series, _) in candidates.sortedByDescending { it.third }) {
            if (folder !in renamed && series !in renamed.values) renamed[folder] = series
        }
        return renamed
    }

    private fun extension(name: String) = name.substringAfterLast('.', "").lowercase()
}
