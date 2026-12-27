// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import com.sun.net.httpserver.HttpServer
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.http.URLParserException
import kotlinx.coroutines.runBlocking
import kotlinx.io.IOException
import kotlinx.serialization.SerializationException
import java.net.InetSocketAddress
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** What an error is said to be: never a request, a server's raw reply or a class name on screen. */
class ErrorKindTest {
    private fun kindOf(
        status: Int,
        answer: String = "",
        contentType: String? = null,
        header: Pair<String, String>? = null,
    ): ErrorKind {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val body = answer.encodeToByteArray()
            contentType?.let { exchange.responseHeaders.add("Content-Type", it) }
            header?.let { (name, value) -> exchange.responseHeaders.add(name, value) }
            exchange.sendResponseHeaders(status, if (body.isEmpty()) -1 else body.size.toLong())
            if (body.isNotEmpty()) exchange.responseBody.write(body)
            exchange.close()
        }
        server.start()
        try {
            val error = runBlocking {
                val client = HttpClient { expectSuccess = true }
                runCatching { client.get("http://127.0.0.1:${server.address.port}/") }.exceptionOrNull()!!
            }
            // fork: read back from its text as the download and sync log keeps it, both ways it's written there
            assertEquals(errorKind(error), errorKindOfText("$error"), "from: $error")
            assertEquals(errorKind(error), errorKindOfText("${error::class.simpleName}: ${error.message}"))
            return errorKind(error)
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun eachAnswerOfAServerHasItsMeaning() {
        assertEquals(ErrorKind.REFUSED, kindOf(400))
        assertEquals(ErrorKind.SIGN_IN_REFUSED, kindOf(401))
        assertEquals(ErrorKind.NOT_ALLOWED, kindOf(403))
        assertEquals(ErrorKind.NOT_FOUND, kindOf(404))
        assertEquals(ErrorKind.TOO_LARGE, kindOf(413))
        assertEquals(ErrorKind.TOO_MANY_REQUESTS, kindOf(429))
        assertEquals(ErrorKind.NO_ANSWER, kindOf(500))
        assertEquals(ErrorKind.NO_ANSWER, kindOf(503))
    }

    @Test
    fun aServerOutOfMemoryIsToldFromOneThatsDown() {
        val komga = """{"timestamp":"2026-11-28T12:00:00","status":500,"error":"Internal Server Error",
            "message":"Handler dispatch failed: java.lang.OutOfMemoryError: Java heap space"}"""
        assertEquals(ErrorKind.SERVER_OUT_OF_MEMORY, kindOf(500, komga))
        assertEquals(ErrorKind.SERVER_OUT_OF_MEMORY, kindOf(500, """{"message":"Java heap space"}"""))
        assertEquals(ErrorKind.NO_ANSWER, kindOf(500, """{"message":"Something else"}"""))
        assertEquals(ErrorKind.NOT_FOUND, kindOf(404, """{"message":"No book named Java heap space"}"""))
    }

    @Test
    fun otherErrors() {
        assertEquals(ErrorKind.NO_ANSWER, errorKind(IOException("Failed to connect to /10.0.2.2")))
        assertEquals(ErrorKind.UNREADABLE_ANSWER, errorKind(SerializationException("Unexpected JSON token")))
        assertEquals(ErrorKind.BAD_ADDRESS, errorKind(URLParserException("http://:://", Exception())))
        assertEquals(ErrorKind.UNKNOWN, errorKind(IllegalStateException("Book abc is not found")))
        assertEquals(ErrorKind.UNKNOWN, errorKind(RuntimeException()))
        assertEquals(ErrorKind.OWN_WORDS, errorKind(RuntimeException("The folder can't be reached")))
    }

    @Test
    fun aFullDeviceAndDamagedSavedDataAreToldApart() {
        val full = java.sql.SQLException("[SQLITE_FULL] Insertion failed because database is full")
        assertEquals(ErrorKind.DEVICE_FULL, errorKind(IllegalStateException("write failed", full)))
        assertEquals(ErrorKind.DEVICE_FULL, errorKind(IOException("No space left on device")))
        val malformed = java.sql.SQLException("[SQLITE_CORRUPT] The database disk image is malformed")
        assertEquals(ErrorKind.DAMAGED_DATA, errorKind(IllegalStateException("read failed", malformed)))
        val notADatabase = java.sql.SQLException("[SQLITE_NOTADB] File opened that is not a database file")
        assertEquals(ErrorKind.DAMAGED_DATA, errorKind(notADatabase))
        val stored = "ExposedSQLException: org.sqlite.SQLiteException: [SQLITE_CORRUPT] The database disk image is " +
            "malformed"
        assertEquals(ErrorKind.DAMAGED_DATA, errorKindOfText(stored))
        assertEquals(ErrorKind.DEVICE_FULL, errorKindOfText("IOException: No space left on device"))
    }

    @Test
    fun aSignInPageInFrontIsNoRefusedSignIn() {
        val page = "<!DOCTYPE html><html><head><title>Sign in</title></head><body>Sign in first</body></html>"
        assertEquals(ErrorKind.SIGN_IN_PAGE, kindOf(401, page, "text/html; charset=utf-8"))
        assertEquals(ErrorKind.SIGN_IN_PAGE, kindOf(403, page, "text/html"))
        // Komga's own refusal is JSON: still a refused sign-in
        val komga = """{"status":401,"error":"Unauthorized","message":"Unauthorized","path":"/api/v2/users/me"}"""
        assertEquals(ErrorKind.SIGN_IN_REFUSED, kindOf(401, komga, "application/json"))
        assertEquals(ErrorKind.NOT_ALLOWED, kindOf(403, komga, "application/json"))
        // so is Cloudflare Access's of a token that is wrong or has run out, as it was on 27 Dec
        val access = """{"message":"Unauthorized. You don't have permission to view this. Please contact your """ +
            """system administrator.","status_code":401,"aud":"c5d9","ray_id":"a70a","ip_address":"192.0.2.1"}"""
        assertEquals(ErrorKind.SIGN_IN_PAGE, kindOf(401, access, "application/json", "Cf-Access-Aud" to "c5d9"))

        // sent away from the API to a sign-in page, as kept in the log
        val sentAway = "NoTransformationFoundException: Expected response body of the type 'class KomgaUser' but was " +
            "'class SourceByteReadChannel'\nIn response from `https://books.example/sso/login?rd=/api/v2/users/me`" +
            "\nResponse status `200 OK`\nResponse header `ContentType: text/html; charset=utf-8`"
        assertEquals(ErrorKind.SIGN_IN_PAGE, errorKindOfText(sentAway))
        // a page at the API's own address isn't one: something else answers there (a wrong address)
        val notKomga = sentAway.replace("/sso/login?rd=/api/v2/users/me", "/komga/api/v2/users/me")
        assertEquals(ErrorKind.UNREADABLE_ANSWER, errorKindOfText(notKomga))
    }

    /** Reads are sent on to the page by the client, writes stop at the redirect. */
    @Test
    fun aWriteSentAwayToASignInPageIsSaidAsSuch() {
        assertEquals(ErrorKind.SIGN_IN_PAGE, kindOfWriteSentTo("https://auth.example/authorize/?to=/api/v1"))
        assertEquals(ErrorKind.SIGN_IN_PAGE, kindOfWriteSentTo("/login"))
        // the same place, only asked for with https
        assertNotEquals(ErrorKind.SIGN_IN_PAGE, kindOfWriteSentTo("https://books.example/api/v1/books/1/read-progress"))
        assertNotEquals(ErrorKind.SIGN_IN_PAGE, kindOfWriteSentTo(null))
    }

    private fun kindOfWriteSentTo(address: String?): ErrorKind {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            address?.let { exchange.responseHeaders.add("Location", it) }
            exchange.sendResponseHeaders(302, -1)
            exchange.close()
        }
        server.start()
        try {
            return runBlocking {
                val client = HttpClient { expectSuccess = true }
                errorKind(runCatching { client.patch("http://127.0.0.1:${server.address.port}/") }.exceptionOrNull()!!)
            }
        } finally {
            server.stop(0)
        }
    }

    @Test
    fun otherErrorsFromTheirText() {
        assertEquals(ErrorKind.NO_ANSWER, errorKindOfText("java.net.ConnectException: Failed to connect to /10.0.2.2"))
        assertEquals(ErrorKind.NO_ANSWER, errorKindOfText("HttpRequestTimeoutException: Request timeout has expired"))
        assertEquals(ErrorKind.UNKNOWN, errorKindOfText("IllegalStateException: Book abc is not found"))
        assertEquals(ErrorKind.UNKNOWN, errorKindOfText("RuntimeException"))
        assertEquals(ErrorKind.OWN_WORDS, errorKindOfText("RuntimeException: The folder can't be reached"))
        // a port in the address isn't a status
        assertEquals(
            ErrorKind.OWN_WORDS,
            errorKindOfText("IllegalArgumentException2: Couldn't open http://nas:25600/api: try later"),
        )
    }
}
