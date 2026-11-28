// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.http

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.get
import io.ktor.http.Url
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlainHttpGuardTest {
    private var allowed = false
    private val client = HttpClient(OkHttp) {
        install(PlainHttpGuard) { isAllowed = { _ -> allowed } }
    }

    @Test
    fun `http address is refused while plain HTTP is off`() = runTest {
        val e = assertFailsWith<PlainHttpNotAllowedException> {
            client.get("http://komga.invalid:25600/api/v1/libraries")
        }
        assertEquals("http://komga.invalid:25600/api/v1/libraries", e.url)
    }

    @Test
    fun `http address goes to the network once plain HTTP is on`() = runTest {
        allowed = true
        // .invalid never resolves: any failure other than the guard's own means the request was let through
        val e = runCatching { client.get("http://komga.invalid:25600/") }.exceptionOrNull()
        assertTrue(e != null && e !is PlainHttpNotAllowedException, "expected a network error, got $e")
    }

    @Test
    fun `https and this device are never refused`() = runTest {
        for (url in listOf("https://komga.invalid/", "http://localhost:1/", "http://127.0.0.1:1/", "http://[::1]:1/")) {
            val e = runCatching { client.get(url) }.exceptionOrNull()
            assertFalse(e is PlainHttpNotAllowedException, "$url was refused")
        }
    }

    @Test
    fun `each server has its own choice, others follow the switch`() {
        var others = false
        val choices = PlainHttpChoices(
            servers = {
                mapOf("http://home.lan:25600" to true, "http://friend.lan:25600/" to false, "http://old.lan" to null)
            },
            others = { others },
        )
        fun allowed(address: String) = choices.isAllowed(Url(address))

        assertTrue(allowed("http://home.lan:25600/api/v1/books"))
        assertTrue(allowed("http://HOME.lan:25600/api/v1/books"))
        assertFalse(allowed("http://friend.lan:25600/api/v1/books"))
        assertFalse(allowed("http://home.lan:8080/"), "another port is another server")
        assertFalse(allowed("http://old.lan/"), "never chosen: as the switch")
        assertFalse(allowed("http://new.lan/"), "being signed in to: as the switch")

        others = true
        assertFalse(allowed("http://friend.lan:25600/"), "its own choice goes before the switch")
        assertTrue(allowed("http://old.lan/"))
        assertTrue(allowed("http://new.lan/"))
    }

    @Test
    fun `needsPlainHttp only for http addresses that leave the device`() {
        assertTrue(needsPlainHttp("http://192.168.1.20:25600"))
        assertTrue(needsPlainHttp("HTTP://komga.example"))
        assertFalse(needsPlainHttp("https://komga.example"))
        assertFalse(needsPlainHttp("http://localhost:25600"))
        assertFalse(needsPlainHttp("http://127.0.0.1:25600"))
        assertFalse(needsPlainHttp(""))
    }
}
