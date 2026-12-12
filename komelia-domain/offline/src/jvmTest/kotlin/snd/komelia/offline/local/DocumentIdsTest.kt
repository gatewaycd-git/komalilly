// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import kotlin.test.Test
import kotlin.test.assertEquals

class DocumentIdsTest {
    @Test
    fun documentsPickedEitherWayIsOneFolder() {
        assertEquals("primary:Documents/Comics/One", plainDocumentId("home:Comics/One"))
        assertEquals("primary:Documents", plainDocumentId("home:"))
    }

    @Test
    fun otherFoldersStayAsTheyAre() {
        listOf("primary:Documents/Comics", "primary:", "1A2B-3C4D:home/Comics", "1A2B-3C4D:")
            .forEach { assertEquals(it, plainDocumentId(it)) }
    }
}
