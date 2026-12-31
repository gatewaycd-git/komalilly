// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.webview.compose

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** fork (27 Dec): what a sign-in service's page may do, the same in every browser. */
class SignInPageWatchTest {
    private val loaded = mutableListOf<String>()
    private val events = mutableListOf<SignInPageEvent>()
    private fun watch(address: String = "https://komga.home") = SignInPageWatch(address, loaded::add, events::add)

    @Test
    fun onlyThePagesOfTheServerItselfCount() {
        val watch = watch()
        assertFalse(watch.shown("https://sso.home/login?to=https://komga.home/"))
        assertFalse(watch.shown("https://komga.home.evil.example/"))
        assertFalse(watch.shown("https://komga.home@evil.example/"))
        assertFalse(watch.shown("about:blank"))
        assertTrue(watch.shown("https://komga.home/callback"))
        assertEquals(
            setOf("https://sso.home", "https://komga.home.evil.example", "https://evil.example"), watch.portals
        )
    }

    /** Browsers leave out the usual port, and write names small. */
    @Test
    fun theSameAddressWrittenAnotherWay() {
        assertTrue(watch("https://Komga.Home:443/komga").shown("https://komga.home/komga/"))
        assertTrue(watch("http://10.0.0.2:25600").shown("http://10.0.0.2:25600/"))
        assertFalse(watch("http://10.0.0.2:25600").shown("http://10.0.0.2/"))
    }

    @Test
    fun aSecureServersPageDoesNotGoOnUnencrypted() {
        val watch = watch()
        assertTrue(watch.mayOpen("https://sso.home/login"))
        assertFalse(watch.mayOpen("http://sso.home/login"))
        assertEquals<List<Any>>(listOf(SignInPageEvent.Failed), events)
        assertTrue(watch("http://komga.home").mayOpen("http://sso.home/login"))
    }

    @Test
    fun anotherAppIsNotOpened() {
        assertFalse(watch().mayOpen("otherapp://sign-in"))
        assertEquals(emptyList(), events)
    }

    /** Once by itself, or it would go round and round. */
    @Test
    fun anAnswerWithoutAPageStartsOverOnce() {
        val watch = watch()
        watch.empty()
        assertEquals(listOf("https://komga.home"), loaded)
        assertEquals(emptyList(), events)
        watch.empty()
        assertEquals(1, loaded.size)
        assertEquals<List<Any>>(listOf(SignInPageEvent.Failed), events)
    }

    @Test
    fun theCertificateOfAPictureIsLeftOut() {
        val watch = watch()
        watch.mayOpen("https://sso.home/login")
        watch.certificateRefused("https://pictures.example/logo.png")
        assertEquals(emptyList(), events)
        watch.certificateRefused("https://sso.home/login")
        assertEquals<List<Any>>(listOf(SignInPageEvent.CertificateRefused), events)
    }

    @Test
    fun cookiesKeepWhatIsInThem() {
        assertEquals(mapOf("a" to "b+c/d==", "e" to ""), cookiesOf("a=b+c/d==; e=; "))
        assertEquals(emptyMap(), cookiesOf(null))
    }
}
