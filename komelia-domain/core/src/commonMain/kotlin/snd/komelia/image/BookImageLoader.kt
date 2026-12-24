// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.image

import coil3.disk.DiskCache
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.StateFlow
import okio.FileSystem
import okio.Path.Companion.toPath
import snd.komelia.komga.api.KomgaBookApi
import snd.komga.client.book.KomgaBookId

private val logger = KotlinLogging.logger("snd.komelia.image.BookImageLoader")

class BookImageLoader(
    private val bookClient: StateFlow<KomgaBookApi>,
    private val imageDecoder: KomeliaImageDecoder,
    private val readerImageFactory: ReaderImageFactory,
    //TODO consider non coil disk cache implementation?
    val diskCache: DiskCache?,
    // fork: PDF books' pages drawn on the device, where the platform can
    private val pdfPages: PdfPages? = null,
) {
    val fileSystem = diskCache?.fileSystem

    /** fork: [fileVersion] tells versions of the book's file apart: pages kept on disk are one version's. */
    suspend fun loadReaderImage(bookId: KomgaBookId, page: Int, fileVersion: String = ""): ReaderImageResult {
        return try {
            val pageId = ReaderImage.PageId(bookId.value, page, fileVersion)
            val source = doLoad(bookId, pageId)
            ReaderImageResult.Success(readerImageFactory.getImage(source, pageId))
        } catch (e: Throwable) {
            currentCoroutineContext().ensureActive()
            logger.catching(e)
            ReaderImageResult.Error(e)
        }
    }

    // TODO remove
    suspend fun loadImage(bookId: KomgaBookId, page: Int, fileVersion: String = ""): ImageResult {
        return try {
            doLoad(bookId, ReaderImage.PageId(bookId.value, page, fileVersion)).use { source ->
                val image = when (source) {
                    is ImageSource.FilePathSource -> {
                        val fileSystem = checkNotNull(fileSystem)
                        imageDecoder.decode(fileSystem.read(source.path.toPath()) { readByteArray() })
                    }

                    is ImageSource.MemorySource -> imageDecoder.decode(source.data)
                }
                ImageResult.Success(image)
            }
        } catch (e: Throwable) {
            currentCoroutineContext().ensureActive()
            logger.catching(e)
            ImageResult.Error(e)
        }
    }

    private suspend fun doLoad(bookId: KomgaBookId, pageId: ReaderImage.PageId): ImageSource {
        val page = pageId.pageNumber
        if (diskCache == null) {
            val bytes = fetchPicture(bookId, page)
            return ImageSource.MemorySource(bytes)
        }

        val fileSystem = diskCache.fileSystem
        val existingSnapshot = keptPage(diskCache, pageId.toString())
        if (existingSnapshot != null) {
            return ImageSource.FilePathSource(existingSnapshot)
        }

        val bytes = fetchPicture(bookId, page)
        val newSnapshot = writeToDiskCache(
            fileSystem = fileSystem,
            cacheKey = pageId.toString(),
            bytes = bytes
        )

        return newSnapshot?.let { ImageSource.FilePathSource(it) }
            ?: ImageSource.MemorySource(bytes)
    }

    private suspend fun fetchPicture(bookId: KomgaBookId, page: Int): ByteArray {
        val fetched = bookClient.value.getPage(bookId, page)
        val picture = pdfPages?.pictureOf(bookId, fetched) { bookClient.value.getPage(bookId, page) } ?: fetched
        // fork (24 Dec): a Wi-Fi's sign-in page was kept on disk as the book's page, and shown at every try after that
        if (isNoPicture(picture)) throw NotAPictureException("page $page of book $bookId: the answer is no picture")
        return picture
    }

    /** fork: the page as kept on disk; null when it isn't, can't be read, or is a web page kept before 24 December. */
    private fun keptPage(diskCache: DiskCache, cacheKey: String): DiskCache.Snapshot? {
        var kept: DiskCache.Snapshot? = null
        return try {
            kept = diskCache.openSnapshot(cacheKey) ?: return null
            val start = diskCache.fileSystem.read(kept.data) {
                request(WEB_PAGE_START.toLong())
                readByteArray(minOf(buffer.size, WEB_PAGE_START.toLong()))
            }
            if (!isNoPicture(start)) return kept
            kept.close()
            diskCache.remove(cacheKey)
            null
        } catch (e: Exception) {
            logger.warn(e) { "a page kept on disk can't be read; it is asked for again" }
            runCatching { kept?.close() }
            null
        }
    }

    /** The page as kept on disk now; null when it can't be kept: it is shown all the same. */
    private fun writeToDiskCache(
        fileSystem: FileSystem,
        cacheKey: String,
        bytes: ByteArray,
    ): DiskCache.Snapshot? {
        var editor: DiskCache.Editor? = null
        return try {
            editor = diskCache?.openEditor(cacheKey) ?: return null
            fileSystem.write(editor.data) { this.write(bytes) }
            editor.commitAndOpenSnapshot()
        } catch (e: Exception) {
            // fork (24 Dec): with the device's storage full no page could be read online, though each had arrived
            logger.warn(e) { "a page can't be kept on disk; it is shown without" }
            runCatching { editor?.abort() }
            null
        }
    }
}

sealed interface ReaderImageResult {
    val image: ReaderImage?

    data class Success(override val image: ReaderImage) : ReaderImageResult
    data class Error(val throwable: Throwable) : ReaderImageResult {
        override val image: ReaderImage? = null
    }
}

sealed interface ImageResult {
    val image: KomeliaImage?

    data class Success(override val image: KomeliaImage) : ImageResult
    data class Error(val throwable: Throwable) : ImageResult {
        override val image: KomeliaImage? = null
    }
}

sealed interface ImageSource : AutoCloseable {
    class MemorySource(val data: ByteArray) : ImageSource {
        override fun close() = Unit
    }

    class FilePathSource(
        val path: String,
        private val cacheLock: DiskCache.Snapshot?
    ) : ImageSource {
        constructor(snapshot: DiskCache.Snapshot) : this(path = snapshot.data.toString(), cacheLock = snapshot)

        override fun close() {
            cacheLock?.close()
        }
    }
}