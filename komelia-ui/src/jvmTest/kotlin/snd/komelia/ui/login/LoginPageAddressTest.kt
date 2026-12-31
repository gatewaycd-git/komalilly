// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.login

import kotlin.test.Test
import kotlin.test.assertEquals

/** fork (27 Dec): the address over a sign-in service's page: whose page it is must be plain. */
class LoginPageAddressTest {
    @Test
    fun theSiteAloneIsShown() {
        assertEquals("team.cloudflareaccess.com", siteOf("https://team.cloudflareaccess.com/cdn-cgi/access/login?x=/"))
        assertEquals("http://sso.home:9091", siteOf("http://sso.home:9091/"))
        assertEquals("evil.example", siteOf("https://komga.home@evil.example/komga.home"))
        assertEquals("evil.example", siteOf("https://evil.example?https://komga.home/"))
    }
}
