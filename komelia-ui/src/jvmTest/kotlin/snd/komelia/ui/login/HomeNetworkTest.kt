// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.login

import kotlin.test.Test
import kotlin.test.assertEquals

class HomeNetworkTest {
    @Test
    fun `addresses of a home network are told from those on the internet`() {
        val home = listOf(
            "http://192.168.1.20:25600", "http://10.0.2.2:25601", "https://172.16.0.4", "https://172.31.0.4/komga",
            "http://169.254.3.3", "http://100.100.1.2:25600", "http://nas:25600", "https://komga.local",
            "https://komga.home.arpa/",
            "http://[fd00::12]:25600", "http://[fe80::1]",
        )
        val elsewhere = listOf(
            "https://komga.example.org", "http://8.8.8.8", "https://172.32.0.1", "https://192.169.1.1",
            "http://localhost:25600",
            "http://127.0.0.1:25601", "https://[2001:db8::1]", "https://10.example.org", "", "http://",
        )
        assertEquals(home, home.filter(::isOnHomeNetwork))
        assertEquals(emptyList(), elsewhere.filter(::isOnHomeNetwork))
    }
}
