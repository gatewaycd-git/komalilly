// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.image

import coil3.disk.DiskCache
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import okio.Path.Companion.toOkioPath
import snd.komelia.komga.api.KomgaBookApi
import snd.komga.client.book.KomgaBookId
import java.lang.reflect.Proxy
import java.nio.file.Files
import kotlin.io.path.deleteRecursively
import kotlin.io.path.ExperimentalPathApi
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Pages are kept on disk between runs of the app. They were kept by book and page number alone, so a book whose file
 * was replaced went on showing the old file's pages (the ones seen before), mixed with the new one's.
 */
class ReplacedBookPagesTest {
    private val directory = Files.createTempDirectory("komalilly-pages")
    private var fileHolds = "old"
    private var asked = 0

    private val bookApi = Proxy.newProxyInstance(
        KomgaBookApi::class.java.classLoader, arrayOf(KomgaBookApi::class.java),
    ) { _, method, _ ->
        check(method.name.startsWith("getPage")) { "unexpected ${method.name}" }
        asked++
        fileHolds.toByteArray()
    } as KomgaBookApi

    private val shown = mutableListOf<String>()
    private val images = object : ReaderImageFactory {
        override suspend fun getImage(imageSource: ImageSource, pageId: ReaderImage.PageId): ReaderImage {
            shown += when (imageSource) {
                is ImageSource.FilePathSource -> java.io.File(imageSource.path).readText()
                is ImageSource.MemorySource -> imageSource.data.decodeToString()
            }
            imageSource.close()
            return Proxy.newProxyInstance(
                ReaderImage::class.java.classLoader, arrayOf(ReaderImage::class.java),
            ) { _, _, _ -> null } as ReaderImage
        }
    }
    private val decoder = Proxy.newProxyInstance(
        KomeliaImageDecoder::class.java.classLoader, arrayOf(KomeliaImageDecoder::class.java),
    ) { _, _, _ -> null } as KomeliaImageDecoder

    private fun loader(cache: DiskCache) = BookImageLoader(MutableStateFlow(bookApi), decoder, images, cache)
    private fun cache() = DiskCache.Builder().directory(directory.toOkioPath()).maxSizeBytes(1_000_000).build()

    @OptIn(ExperimentalPathApi::class)
    @Test
    fun `a replaced file's pages are the new ones, also after a restart`() = runBlocking {
        val book = KomgaBookId("book")
        val before = cache()
        loader(before).loadReaderImage(book, 1, "version 1")
        loader(before).loadReaderImage(book, 1, "version 1")
        assertEquals(1, asked, "a page seen before comes from the disk")
        before.shutdown()

        fileHolds = "new"
        val after = cache()
        loader(after).loadReaderImage(book, 1, "version 2")
        assertEquals(listOf("old", "old", "new"), shown)
        after.shutdown()
        directory.deleteRecursively()
    }
}
