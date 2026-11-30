// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.offline.local

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WholePathTest {
    @Test
    fun placesThatSayWhereTheyAre() {
        val places = listOf(
            "X:\\Comics\\Bone 01.cbz", "c:/Comics/Bone 01.cbz", "/storage/emulated/0/Books/Bone 01.cbz",
            "\\\\nas\\comics\\Bone 01.cbz",
            "content://com.android.externalstorage.documents/tree/primary%3ABooks",
        )
        for (place in places) assertTrue(isWholePath(place), place)
    }

    @Test
    fun namesAlone() {
        val names = listOf("Bone 01.cbz", "Bone/Bone 01.cbz", "", "Bone: the start.cbz")
        for (place in names) assertFalse(isWholePath(place), place)
    }
}
