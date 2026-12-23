// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.sync

import snd.komelia.offline.server.ServerConnection
import io.github.oshai.kotlinlogging.KotlinLogging
import io.github.vinceglb.filekit.PlatformFile
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.append
import io.ktor.http.headers
import io.ktor.utils.io.close
import io.ktor.utils.io.core.String
import io.ktor.utils.io.core.append
import io.ktor.utils.io.core.build
import io.ktor.utils.io.core.discard
import io.ktor.utils.io.core.writePacket
import io.ktor.utils.io.counted
import io.ktor.utils.io.discard
import io.ktor.utils.io.readBuffer
import io.ktor.utils.io.totalBytesRead
import io.ktor.utils.io.writePacket
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.io.IOException
import kotlinx.io.files.Path
import snd.komelia.offline.book.repository.OfflineBookRepository
import snd.komelia.offline.library.actions.LibraryKomgaImportAction
import snd.komelia.offline.server.actions.MediaServerSaveAction
import snd.komelia.offline.sync.model.DownloadEvent
import snd.komelia.offline.sync.model.DownloadEvent.BookDownloadProgress
import snd.komelia.offline.user.actions.UserKomgaImportAction
import snd.komga.client.book.KomgaBook
import snd.komga.client.book.KomgaBookId
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.series.KomgaSeries


private val logger = KotlinLogging.logger("snd.komelia.offline.sync.BookDownloadService")
private const val DEFAULT_BUFFER_SIZE: Int = 64 * 1024

class BookDownloadService(
    private val libraryDownloadPath: Flow<PlatformFile>,
    /** fork (several servers): the connection of the server a book is on */
    private val connectionOf: suspend (KomgaBookId) -> ServerConnection,

    private val saveUserAction: UserKomgaImportAction,
    private val saveServerAction: MediaServerSaveAction,
    private val libraryImportAction: LibraryKomgaImportAction,
    private val offlineBookRepository: OfflineBookRepository,
    /** fork: whether a sign-in is kept for the server at this address (see [signedOutMeanwhile]). */
    private val isSignedIn: suspend (serverUrl: String) -> Boolean = { false },
    /**
     * fork: once a download has written its book and the series' other books: if the server, signed in when the
     * download began, was signed out meanwhile, everything of it but its downloads is forgotten again (the sign-out's
     * own forgetting may have run before these writes). See SavedServers.forgetIfSignedOutSince.
     */
    private val signedOutMeanwhile: suspend (serverUrl: String, wasSignedIn: Boolean) -> Unit = { _, _ -> },
) {

    fun downloadBook(bookId: KomgaBookId): Flow<DownloadEvent> {
        return flow {
            var downloaded: DownloadedFile? = null
            val (connection, signedInAtStart, book) = start(bookId) ?: return@flow
            val clients = connection.clients
            val seriesImportAction = connection.sync.seriesImport
            val bookImportAction = connection.sync.bookImport
            try {
                val user = clients.userClient().getMe()
                val serverUrl = connection.url
                val library = clients.libraryClient().getLibrary(book.libraryId)
                val series = clients.seriesClient().getOneSeries(book.seriesId)
                // an earlier copy may live elsewhere, e.g. in a folder named before ids were added
                val previousFile = offlineBookRepository.find(bookId)?.takeIf { it.fileDownloaded }?.fileDownloadPath

                val bookFile = doDownload(connection, library, series, book).also { downloaded = it }.file

                // fork: saved with the book, all or nothing (CI run 246: signed out right after the series was saved,
                // it was forgotten for having no download, the book couldn't be saved and its file was deleted)
                val seriesCover = seriesImportAction.fetchThumbnail(series)
                bookImportAction.execute(
                    book = book,
                    offlinePath = bookFile,
                    userId = user.id,
                    localFileModifiedDate = book.fileLastModified,
                ) {
                    val offlineServer = saveServerAction.execute(serverUrl)
                    libraryImportAction.execute(library, offlineServer.id)
                    seriesImportAction.save(series, seriesCover)
                    saveUserAction.execute(user, offlineServer.id)
                }
                // the database now points at the new file; remove an old copy at a different location.
                // Never when the location is the same: the new file replaced it in place
                if (previousFile != null && previousFile.locationKey() != bookFile.locationKey()) {
                    try {
                        deleteFile(previousFile)
                    } catch (e: Exception) {
                        currentCoroutineContext().ensureActive()
                        logger.warn(e) { "Failed to delete previous copy $previousFile of book $bookId" }
                    }
                }
                // list the series' other books offline as unavailable; not worth failing the download over
                try {
                    bookImportAction.importSeriesSiblings(book.seriesId, user.id)
                } catch (e: Exception) {
                    currentCoroutineContext().ensureActive()
                    logger.warn(e) { "Failed to import other books of series ${book.seriesId}" }
                }
                forgetIfSignedOutMeanwhile(serverUrl, signedInAtStart)
                // only report completion once the book is usable offline
                emit(DownloadEvent.BookDownloadCompleted(book))
            } catch (e: Exception) {
                // a replaced copy is already the new, complete file; keep it rather than leave the book without one
                downloaded?.takeIf { !it.replacedExisting }?.let { new ->
                    // failing at that too mustn't keep the download's own error from being told
                    runCatching { deleteFile(new.file) }
                        .onFailure { logger.warn(it) { "Can't delete ${new.file}, which couldn't be saved" } }
                }
                currentCoroutineContext().ensureActive()
                logger.catching(e)
                // it may have written the series, or some of its books, before it failed
                forgetIfSignedOutMeanwhile(connection.url, signedInAtStart)
                emit(
                    DownloadEvent.BookDownloadError(
                        bookId = bookId,
                        error = e,
                        book = book
                    )
                )
            }
        }
    }

    private data class Start(val connection: ServerConnection, val signedInAtStart: Boolean, val book: KomgaBook)

    /**
     * The book's server and the book. fork (19 Dec, LiveKomgaTest): a server that can't be reached for this very first
     * question ends the download in an error like any other (it escaped the download, and the desktop's Problems list
     * never heard of it); null then, the error said.
     */
    private suspend fun FlowCollector<DownloadEvent>.start(bookId: KomgaBookId): Start? = try {
        // fork (several servers): everything from the book's own server, whichever the app shows meanwhile
        val connection = connectionOf(bookId)
        // fork: before anything is asked of the server, so a sign-out during the download is seen at its end. Only a
        // server signed in to has a connection while it isn't shown: when it's signed out by now, that happened a
        // moment ago (CI run 242: asking only whether it IS signed in left the series' other books for good)
        val signedInAtStart = !connection.isShown || isSignedIn(connection.url)
        Start(connection, signedInAtStart, connection.clients.bookClient().getOne(bookId))
    } catch (e: Exception) {
        currentCoroutineContext().ensureActive()
        logger.catching(e)
        emit(DownloadEvent.BookDownloadError(bookId = bookId, error = e, book = null))
        null
    }

    /** fork: signed out while this was downloading: the finished book stays, the series' other books go. */
    private suspend fun forgetIfSignedOutMeanwhile(serverUrl: String, wasSignedIn: Boolean) {
        try {
            signedOutMeanwhile(serverUrl, wasSignedIn)
        } catch (e: Exception) {
            currentCoroutineContext().ensureActive()
            logger.warn(e) { "Failed to forget a signed-out server's books; tried again at the next start" }
        }
    }

    private suspend fun FlowCollector<DownloadEvent>.doDownload(
        connection: ServerConnection,
        library: KomgaLibrary,
        series: KomgaSeries,
        book: KomgaBook,
    ): DownloadedFile {
        val url = URLBuilder(connection.url).build()
        val root = libraryDownloadPath.first()
        val target = inDownloadFolder {
            prepareOutput(
                downloadRoot = root,
                serverName = serverDirectoryName(url),
                libraryName = uniqueDirectoryName(library.name, library.id.value),
                seriesName = uniqueDirectoryName(series.name, series.id.value),
                bookFileName = safeFileName(Path(book.url).name),
            )
        }

        val output = target.sink
        try {
            connection.clients.bookClient().getBookFile(book.id) { response ->
                val length = response.headers["Content-Length"]?.toLong() ?: 0L
                emit(BookDownloadProgress(book, length, 0))
                val channel = response.bodyAsChannel().counted()

                while (!channel.isClosedForRead) {
                    // reading fails for the network, writing for the folder (a card taken out in the middle)
                    val piece = channel.readBuffer(DEFAULT_BUFFER_SIZE.toLong())
                    inDownloadFolder { output.writePacket(piece) }
                    emit(BookDownloadProgress(book, length, channel.totalBytesRead))
                }

                // a connection that ends early without an error must not produce a truncated "complete" file
                val expected = if (length > 0) length else book.sizeBytes
                val received = channel.totalBytesRead
                if (expected > 0 && received != expected) {
                    throw IOException("Incomplete download: received $received of $expected bytes")
                }
            }
            val file = inDownloadFolder {
                output.close()
                target.commit()
            }
            return DownloadedFile(file, target.replacesExisting)
        } catch (e: Exception) {
            runCatching { output.close() }
            runCatching { target.discard() }
            throw e
        }
    }

    private class DownloadedFile(val file: PlatformFile, val replacedExisting: Boolean)
}

/**
 * Folder name for a library or series. Komga allows different libraries and series to share a name, and
 * books in same-named series often share file names too (e.g. "Volume 01.cbz"); the id keeps their downloads
 * in separate folders so one can never overwrite another.
 */
internal fun uniqueDirectoryName(name: String, id: String) = "${safeFileName(name)} [$id]"

/**
 * fork (upstream #113): [name] with the characters SD cards, Windows and Android's folder picker refuse replaced by
 * "_", as Android itself does when it creates such a folder. Looking for a folder named "Comics: English" found
 * nothing (the picker had made "Comics_ English"), so every download made another one, and on Windows the
 * download failed outright.
 */
internal fun safeFileName(name: String): String =
    name.map { if (it in UNSAFE_IN_FILE_NAMES || it.code < 32) '_' else it }.joinToString("")

private const val UNSAFE_IN_FILE_NAMES = "\"*/:<>?\\|"

/** fork: the folder for a server's downloads, shared with [DownloadsMover] */
internal fun serverDirectoryName(url: Url): String = buildString {
    append(url.host)
    if (url.specifiedPort != 0) append("_${url.specifiedPort}")
    url.segments.forEach { append("_$it") }
}

internal fun serverDirectoryName(url: String): String = serverDirectoryName(URLBuilder(url).build())

internal expect suspend fun prepareOutput(
    downloadRoot: PlatformFile,
    serverName: String,
    libraryName: String,
    seriesName: String,
    bookFileName: String,
): DownloadTarget

internal expect suspend fun deleteFile(file: PlatformFile)

/** Identifies where a file lives (absolute path or document uri), for deciding whether two files are the same. */
internal expect fun PlatformFile.locationKey(): String