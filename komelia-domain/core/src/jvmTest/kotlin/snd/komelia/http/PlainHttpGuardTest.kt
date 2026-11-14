// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.http

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.get
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlainHttpGuardTest {
    private var allowed = false
    private val client = HttpClient(OkHttp) {
        install(PlainHttpGuard) { isAllowed = { allowed } }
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
    fun `needsPlainHttp only for http addresses that leave the device`() {
        assertTrue(needsPlainHttp("http://192.168.1.20:25600"))
        assertTrue(needsPlainHttp("HTTP://komga.example"))
        assertFalse(needsPlainHttp("https://komga.example"))
        assertFalse(needsPlainHttp("http://localhost:25600"))
        assertFalse(needsPlainHttp("http://127.0.0.1:25600"))
        assertFalse(needsPlainHttp(""))
    }
}
