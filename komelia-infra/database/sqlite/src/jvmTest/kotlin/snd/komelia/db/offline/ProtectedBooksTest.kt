// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.runBlocking
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.apache.pdfbox.pdmodel.encryption.AccessPermission
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import org.junit.Assume.assumeTrue
import snd.komelia.komga.api.model.LocalBookTrouble
import snd.komelia.offline.book.model.OfflineBook
import snd.komelia.offline.local.LocalLibraries.AddResult
import snd.komga.client.book.KomgaMediaStatus
import java.io.File
import java.io.IOException
import kotlin.io.path.createTempDirectory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Books protected with a password, in a library of this device. The password of these is lily. */
class ProtectedBooksTest {
    private val env = OfflineTestEnvironment()
    private val repos = env.repositories
    private val local = env.offline.localLibraries!!
    private val comics: File = createTempDirectory("komalilly-protected").toFile()

    @BeforeTest
    fun onlyWithTheLibrary() = assumeTrue(
        "no komelia_rar for this computer",
        File(System.getProperty("java.library.path")).list().orEmpty().isNotEmpty(),
    )

    @AfterTest
    fun cleanup() {
        env.close()
        comics.deleteRecursively()
    }

    private fun protected(name: String) = comics.resolve(name).also { file ->
        file.parentFile.mkdirs()
        val sample = assertNotNull(javaClass.getResourceAsStream("/rar/comic_rar5_password.cbr"))
        file.writeBytes(sample.use { it.readBytes() })
    }

    private fun books(): List<OfflineBook> = runBlocking {
        repos.bookRepository.findAllDownloaded().sortedBy { it.name }
    }

    private fun media(book: OfflineBook) = runBlocking { repos.mediaRepository.get(book.id) }

    private fun added(): List<OfflineBook> = runBlocking {
        assertIs<AddResult.Added>(local.add(PlatformFile(comics), "Comics"))
        env.eventually("the books are found") { books().isNotEmpty() && local.scans.value.isEmpty() }
        books()
    }

    @Test
    fun theRightPasswordOpensItAndTheOthersWithIt() = runBlocking {
        protected("Bone/1.cbr")
        protected("Saga/1.cbr")
        val (first, second) = added()
        assertEquals(LocalBookTrouble.NEEDS_PASSWORD, media(first).comment)

        assertFalse(local.unlock(first.id, "rose", kept = true))
        assertEquals(KomgaMediaStatus.ERROR, media(first).status)

        assertTrue(local.unlock(first.id, "lily", kept = true))
        assertEquals(KomgaMediaStatus.READY, media(first).status)
        assertEquals(3, media(first).pageCount)
        assertContentEquals("image 10".toByteArray(), env.offline.komgaApi.bookApi.getPage(first.id, 3))
        env.eventually("the other one is read too") { media(second).status == KomgaMediaStatus.READY }
        assertContentEquals("image 1".toByteArray(), env.offline.komgaApi.bookApi.getPage(second.id, 1))
    }

    @Test
    fun aBookThatComesLaterOpensByItself() = runBlocking {
        protected("Bone/1.cbr")
        assertTrue(local.unlock(added().single().id, "lily", kept = true))
        protected("Bone/2.cbr")
        local.checkQuietly()
        assertEquals(listOf(KomgaMediaStatus.READY, KomgaMediaStatus.READY), books().map { media(it).status })
    }

    /** One password opens all of them, whatever kind they are. */
    @Test
    fun aCbzAndAPdfAskForItToo() = runBlocking {
        comics.resolve("Bone").mkdirs()
        val zip = File("../../rar/src/jvmTest/resources/zip/password-aes.cbz")
        zip.copyTo(comics.resolve("Bone/1.cbz"))
        PDDocument().use { document ->
            repeat(4) { document.addPage(PDPage()) }
            document.protect(StandardProtectionPolicy("owner", "lily", AccessPermission()))
            document.save(comics.resolve("Bone/2.pdf"))
        }
        val (comic, pdf) = added()
        assertEquals(List(2) { LocalBookTrouble.NEEDS_PASSWORD }, listOf(comic, pdf).map { media(it).comment })

        assertFalse(local.unlock(pdf.id, "rose", kept = true))
        assertTrue(local.unlock(pdf.id, "lily", kept = true))
        assertEquals(4, media(pdf).pageCount)
        env.eventually("the CBZ is read too") { media(comic).status == KomgaMediaStatus.READY }
        assertContentEquals("page 2 ".repeat(60).toByteArray(), env.offline.komgaApi.bookApi.getPage(comic.id, 2))
        assertTrue(env.offline.komgaApi.bookApi.getPage(pdf.id, 4).isNotEmpty())
    }

    /** Each book that opened with it asks again after the next start, also one that was only read along. */
    @Test
    fun aPasswordThatIsNotToBeKeptIsAskedForAtTheNextStart() = runBlocking {
        protected("Bone/1.cbr")
        protected("Saga/1.cbr")
        val (first, second) = added()
        assertTrue(local.unlock(first.id, "lily", kept = false))
        env.eventually("the other one is read too") { media(second).status == KomgaMediaStatus.READY }

        env.close(keepFiles = true)
        val restarted = OfflineTestEnvironment(folder = env.folder, komga = env.komga)
        val now = { book: OfflineBook -> runBlocking { restarted.repositories.mediaRepository.get(book.id) } }
        try {
            restarted.eventually("both ask again") {
                listOf(first, second).all {
                    now(it).status == KomgaMediaStatus.ERROR && now(it).comment == LocalBookTrouble.NEEDS_PASSWORD
                }
            }
            assertTrue(restarted.offline.localLibraries!!.unlock(first.id, "lily", kept = true))
            restarted.eventually("both are open") { now(second).status == KomgaMediaStatus.READY }
            assertEquals(listOf(null, null), listOf(first, second).map { now(it).comment?.ifEmpty { null } })
        } finally {
            restarted.close(keepFiles = true)
        }
    }

    @Test
    fun forgottenPasswordsAreAskedForAgain() = runBlocking {
        protected("Bone/1.cbr")
        PDDocument().use { document ->
            document.addPage(PDPage())
            document.save(comics.resolve("Bone/2.pdf")) // needs none: stays as it is
        }
        PDDocument().use { document ->
            repeat(2) { document.addPage(PDPage()) }
            document.protect(StandardProtectionPolicy("owner", "lily", AccessPermission()))
            document.save(comics.resolve("Bone/3.pdf"))
        }
        val (comic, plain, pdf) = added()
        assertTrue(local.unlock(comic.id, "lily", kept = true))
        env.eventually("the PDF is read too") { media(pdf).status == KomgaMediaStatus.READY }
        assertEquals(1, local.rememberedPasswords())

        local.forgetPasswords()
        assertEquals(0, local.rememberedPasswords())
        env.eventually("they ask again") {
            listOf(comic, pdf).all { media(it).comment == LocalBookTrouble.NEEDS_PASSWORD }
        }
        assertEquals(KomgaMediaStatus.READY, media(plain).status)
        assertEquals(listOf(comic.id, plain.id, pdf.id), books().map { it.id })
        assertTrue(local.unlock(pdf.id, "lily", kept = true))
    }

    /** An earlier version took a protected CBZ for readable: looking for books again puts that right. */
    @Test
    fun oneThatWasTakenForReadableIsLookedAtAgain() = runBlocking {
        val file = comics.resolve("Bone/1.cbz")
        File("../../rar/src/jvmTest/resources/zip/password-aes.cbz").copyTo(file)
        val book = added().single()
        repos.mediaRepository.save(media(book).copy(status = KomgaMediaStatus.READY, pageCount = 2, comment = ""))
        local.rescan(book.libraryId).join()
        assertEquals(KomgaMediaStatus.ERROR, media(book).status)
        assertEquals(LocalBookTrouble.NEEDS_PASSWORD, media(book).comment)
    }

    @Test
    fun aFileThatIsGoneIsNoWrongPassword() = runBlocking {
        val file = protected("Bone/1.cbr")
        val book = added().single()
        assertTrue(file.delete())
        assertFailsWith<IOException> { local.unlock(book.id, "lily", kept = true) }
        Unit
    }
}
