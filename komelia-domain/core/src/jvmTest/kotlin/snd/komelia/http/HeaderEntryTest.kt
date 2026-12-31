// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.http

import com.sun.net.httpserver.HttpServer
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import kotlinx.coroutines.runBlocking
import java.net.InetSocketAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HeaderEntryTest {
    @Test
    fun aWholeLineAsTheServiceShowsItFillsInBoth() {
        val pasted = HeaderEntry().withName(" CF-Access-Client-Id: abc.access\n")
        assertEquals(HeaderEntry("CF-Access-Client-Id", "abc.access"), pasted)
        // a value may have a colon of its own
        assertEquals(HeaderEntry("X-Token", "a:b"), HeaderEntry().withName("X-Token: a:b"))
        // typed letter by letter, nothing jumps to the other field, and the value typed already stays
        val byHand = "X-Token: ab".fold(HeaderEntry()) { entry, letter -> entry.withName(entry.name + letter) }
        assertEquals(HeaderEntry("X-Token: ab"), byHand)
        assertEquals(HeaderEntry("X-Token:", "kept"), HeaderEntry("X-Token", "kept").withName("X-Token:"))
    }

    @Test
    fun theServiceIsKnownByItsHeaders() {
        assertEquals(FrontService.NONE, FrontService.of(emptyList()))
        for (service in FrontService.entries) assertEquals(service, FrontService.of(service.emptyHeaders()))
        // as kept, in any order and case
        val kept = listOf(HeaderEntry("cf-access-client-secret", "s"), HeaderEntry("cf-access-client-id", "i"))
        assertEquals(FrontService.CLOUDFLARE, FrontService.of(kept))
        assertEquals(FrontService.OTHER, FrontService.of(kept.take(1)))
        assertEquals(FrontService.OTHER, FrontService.of(kept + HeaderEntry("X-More", "1")))

        fun answered(address: String) = FrontService.thatAnswered(RuntimeException("In response from `$address`"))
        assertEquals(FrontService.CLOUDFLARE, answered("https://a-team.cloudflareaccess.com/cdn-cgi/access/login/x"))
        assertEquals(null, answered("https://auth.example.org/?rd=cloudflareaccess.com"))
    }

    @Test
    fun aLinePastedAsTheValueIsTheValue() {
        val id = HeaderEntry("CF-Access-Client-Id")
        assertEquals("abc.access", id.withValue("CF-Access-Client-Id: abc.access\n").value)
        assertEquals("a:b", id.withValue("a:b").value)
    }

    @Test
    fun whatIsTypedIsTidiedAndEmptyRowsAreNone() {
        val typed = listOf(HeaderEntry(" X-One: ", " 1 "), HeaderEntry(" ", ""), HeaderEntry("X-Two", "2 b"))
        assertEquals(TypedHeaders.Fine(mapOf("X-One" to "1", "X-Two" to "2 b")), checkHeaders(typed))
        assertEquals(TypedHeaders.Fine(emptyMap()), checkHeaders(emptyList()))
    }

    @Test
    fun whatCantBeSentIsSaidBeforeItIsTried() {
        assertEquals(TypedHeaders.Incomplete("X-One"), checkHeaders(listOf(HeaderEntry("X-One", " "))))
        assertEquals(TypedHeaders.Incomplete(""), checkHeaders(listOf(HeaderEntry("", "value"))))
        assertEquals(TypedHeaders.Incomplete("X One"), checkHeaders(listOf(HeaderEntry("X One", "1"))))
        assertEquals(TypedHeaders.Incomplete("X-One"), checkHeaders(listOf(HeaderEntry("X-One", "a\nX-Two: b"))))
        assertEquals(TypedHeaders.Incomplete("X-One"), checkHeaders(listOf(HeaderEntry("X-One", "ключ"))))
        assertEquals(TypedHeaders.Taken("x-api-key"), checkHeaders(listOf(HeaderEntry("x-api-key", "1"))))
        assertEquals(TypedHeaders.Taken("Cookie"), checkHeaders(listOf(HeaderEntry("Cookie", "a=b"))))
    }

    @Test
    fun aTokenInThePasswordsPlaceIsKnown() {
        assertTrue(mapOf("authorization" to "Basic x").takePasswordsPlace())
        assertFalse(mapOf("CF-Access-Client-Id" to "x").takePasswordsPlace())
    }

    @Test
    fun whoRefusedThePasswordIsKnown() {
        assertTrue(takenInFront(401, "text/plain; charset=utf-8"), "Authelia")
        assertFalse(takenInFront(401, "application/json"), "Komga")
        assertFalse(takenInFront(401, "text/html"), "a sign-in page")
        assertFalse(takenInFront(401, null))
        assertFalse(takenInFront(403, "text/plain"))
    }

    private fun takenInFront(status: Int, type: String?): Boolean {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            type?.let { exchange.responseHeaders.add("Content-Type", it) }
            exchange.sendResponseHeaders(status, -1)
            exchange.close()
        }
        server.start()
        try {
            return runBlocking {
                val client = HttpClient { expectSuccess = true }
                val error = runCatching { client.get("http://127.0.0.1:${server.address.port}/") }.exceptionOrNull()
                isPasswordTakenInFront(error!!)
            }
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun nothingTypedEndsUpInALog() {
        val typed = HeaderEntry("X-Token", "secret")
        assertFalse("secret" in "$typed ${checkHeaders(listOf(typed))}")
    }
}
