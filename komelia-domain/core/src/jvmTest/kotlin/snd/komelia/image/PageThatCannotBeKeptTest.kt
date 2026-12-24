// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.image

import coil3.disk.DiskCache
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import okio.Buffer
import okio.FileSystem
import okio.ForwardingFileSystem
import okio.ForwardingSink
import okio.IOException
import okio.Path
import okio.Path.Companion.toOkioPath
import okio.Sink
import snd.komelia.ErrorKind
import snd.komelia.errorKind
import snd.komelia.komga.api.KomgaBookApi
import snd.komga.client.book.KomgaBookId
import java.lang.reflect.Proxy
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PageThatCannotBeKeptTest {
    private val answers = ArrayDeque<String>()
    private val directory = Files.createTempDirectory("komalilly-full")

    private val bookApi = Proxy.newProxyInstance(
        KomgaBookApi::class.java.classLoader, arrayOf(KomgaBookApi::class.java),
    ) { _, _, _ -> answers.removeFirst().toByteArray() } as KomgaBookApi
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
    private val shown = mutableListOf<String>()
    private val decoder = Proxy.newProxyInstance(
        KomeliaImageDecoder::class.java.classLoader, arrayOf(KomeliaImageDecoder::class.java),
    ) { _, _, _ -> null } as KomeliaImageDecoder

    private fun loader(cache: DiskCache) = BookImageLoader(MutableStateFlow(bookApi), decoder, images, cache)

    /** The page has arrived; there's only no room to keep it. */
    @Test
    fun onAFullDevice() = runBlocking {
        val full = object : ForwardingFileSystem(FileSystem.SYSTEM) {
            override fun sink(file: Path, mustCreate: Boolean): Sink {
                val sink = super.sink(file, mustCreate)
                return object : ForwardingSink(sink) {
                    override fun write(source: Buffer, byteCount: Long) {
                        if (!file.name.startsWith("journal")) throw IOException("No space left on device")
                        super.write(source, byteCount)
                    }
                }
            }
        }
        answers += "page"
        val cache = DiskCache.Builder().directory(directory.toOkioPath()).fileSystem(full).maxSizeBytes(1_000_000)
            .build()
        val result = loader(cache).loadReaderImage(KomgaBookId("book"), 1, "v")
        assertTrue(result is ReaderImageResult.Success, "$result")
        assertEquals(listOf("page"), shown)
    }

    /** A sign-in page of the network or of something before the server, answered as if it were the picture. */
    @Test
    fun anAnswerThatIsNoPicture() = runBlocking {
        answers += listOf("<html>sign in to the hotel's Wi-Fi", "page")
        val cache = DiskCache.Builder().directory(directory.toOkioPath()).maxSizeBytes(1_000_000).build()
        loader(cache).loadReaderImage(KomgaBookId("book"), 1, "v")
        loader(cache).loadReaderImage(KomgaBookId("book"), 1, "v")
        assertEquals("page", shown.last())
    }

    /** One kept as the page before that was noticed: asked for again, not shown for good. */
    @Test
    fun aWebPageKeptEarlier() = runBlocking {
        val cache = DiskCache.Builder().directory(directory.toOkioPath()).maxSizeBytes(1_000_000).build()
        val editor = cache.openEditor(ReaderImage.PageId("book", 1, "v").toString())!!
        cache.fileSystem.write(editor.data) { writeUtf8("<!DOCTYPE html><html>sign in to the hotel's Wi-Fi") }
        editor.commit()
        answers += "page"

        val loader = loader(cache)
        repeat(2) { loader.loadReaderImage(KomgaBookId("book"), 1, "v") }
        assertEquals(listOf("page", "page"), shown, "asked for once, and kept")
    }

    @Test
    fun whatIsNoPicture() {
        val web = listOf(
            "", "<html>", "\n  <!DOCTYPE html PUBLIC>", "<!doctype HTML>", "\uFEFF<html lang='en'>",
            "<?xml version='1.0'?><!DOCTYPE html>",
        )
        assertEquals(emptyList(), web.filterNot { isNoPicture(it.toByteArray()) })
        val other = listOf("<svg xmlns='http://www.w3.org/2000/svg'>", "RIFF", "GIF89a<html>", "\u0089PNG", "<")
        assertEquals(emptyList(), other.filter { isNoPicture(it.toByteArray()) })
    }

    /** It is said in the words for an answer that isn't Komga's. */
    @Test
    fun whatIsSaidOfIt() = runBlocking {
        answers += "<html>sign in to the hotel's Wi-Fi"
        val cache = DiskCache.Builder().directory(directory.toOkioPath()).maxSizeBytes(1_000_000).build()
        val result = loader(cache).loadReaderImage(KomgaBookId("book"), 1, "v")
        assertEquals(ErrorKind.UNREADABLE_ANSWER, errorKind((result as ReaderImageResult.Error).throwable))
    }
}
