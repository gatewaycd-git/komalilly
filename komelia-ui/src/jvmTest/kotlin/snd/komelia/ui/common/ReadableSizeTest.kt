// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.common

import kotlin.test.Test
import kotlin.test.assertEquals

class ReadableSizeTest {
    @Test
    fun eachSizeInTheUnitThatSuitsIt() {
        assertEquals("0 B", readableSize(0))
        assertEquals("1023 B", readableSize(1023))
        assertEquals("1.0 KiB", readableSize(1024))
        assertEquals("48.0 KiB", readableSize(48 * 1024))
        assertEquals("12.5 MiB", readableSize(12 * 1024 * 1024 + 512 * 1024))
        assertEquals("1.5 GiB", readableSize(3L * 512 * 1024 * 1024))
        assertEquals("2048.0 TiB", readableSize(2048L * 1024 * 1024 * 1024 * 1024))
    }
}
