// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui

import snd.komelia.ui.login.sameAddress
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SameAddressTest {
    @Test
    fun capitalsSpacesAndASlashAtTheEndDontMatter() {
        assertTrue(sameAddress("http://home.lan:25600", " HTTP://Home.lan:25600/ "))
        assertFalse(sameAddress("http://home.lan:25600", "http://home.lan:25601"))
        assertFalse(sameAddress("http://home.lan", "https://home.lan"))
    }
}
