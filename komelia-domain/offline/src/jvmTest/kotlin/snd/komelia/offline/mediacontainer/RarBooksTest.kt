// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.mediacontainer

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RarBooksTest {
    @Test
    fun komgasRarTypesAreRar() {
        assertTrue(isRarBook("application/x-rar-compressed"))
        assertTrue(isRarBook("application/x-rar-compressed; version=4"))
        assertTrue(isRarBook("application/x-rar-compressed; version=5"))
        assertTrue(isRarBook("application/vnd.rar"))
        assertTrue(isRarBook(" Application/X-RAR-Compressed "))
    }

    @Test
    fun otherTypesAreNot() {
        assertFalse(isRarBook("application/zip"))
        assertFalse(isRarBook("application/pdf"))
        assertFalse(isRarBook("application/epub+zip"))
        assertFalse(isRarBook(""))
        assertFalse(isRarBook(null))
    }
}
