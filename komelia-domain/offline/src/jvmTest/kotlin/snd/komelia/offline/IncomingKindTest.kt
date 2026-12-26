// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline

import snd.komelia.offline.local.LocalBookKind
import snd.komelia.offline.opened.incomingKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class IncomingKindTest {
    private val zip = "PK\u0003\u0004".toByteArray() + ByteArray(40)
    private val epub = "PK\u0003\u0004".toByteArray() + ByteArray(26) + "mimetypeapplication/epub+zip".toByteArray()
    private val anything = "application/octet-stream"

    @Test
    fun whatIsInItCountsBeforeItsName() {
        assertEquals(LocalBookKind.RAR, incomingKind("Saga.cbz", "application/x-cbz", "Rar!\u001A".toByteArray()))
        assertEquals(LocalBookKind.ZIP, incomingKind("Saga.cbr", anything, zip))
        assertEquals(LocalBookKind.PDF, incomingKind("1234", null, "\r\n%PDF-1.7".toByteArray()))
        val sevenZip = "7z\u00BC\u00AF\u0027\u001C".toByteArray(Charsets.ISO_8859_1)
        assertEquals(LocalBookKind.SEVEN_ZIP, incomingKind("Saga.cbz", anything, sevenZip))
        assertEquals(LocalBookKind.TAR, incomingKind("1234", anything, ByteArray(257) + "ustar".toByteArray()))
        assertEquals(LocalBookKind.TAR, incomingKind("1234", "application/x-cbt", ByteArray(300)))
        assertEquals(LocalBookKind.EPUB, incomingKind("1234", anything, epub))
    }

    @Test
    fun anEpubPackedInAnotherOrderIsKnownByNameOrType() {
        assertEquals(LocalBookKind.EPUB, incomingKind("Emma.EPUB", anything, zip))
        assertEquals(LocalBookKind.EPUB, incomingKind("1234", "application/epub+zip; charset=binary", zip))
    }

    @Test
    fun aDamagedBookIsStillOne() {
        assertEquals(LocalBookKind.PDF, incomingKind("Saga.pdf", null, ByteArray(0)))
        assertEquals(LocalBookKind.ZIP, incomingKind("Saga.cbz", null, "7z".toByteArray()))
    }

    @Test
    fun othersAreNone() {
        assertNull(incomingKind("photo.jpg", "image/jpeg", "\u00FF\u00D8".toByteArray()))
        assertNull(incomingKind("photo.jpg", "application/pdf", "\u00FF\u00D8".toByteArray()))
        assertNull(incomingKind("", null, ByteArray(0)))
    }
}
