// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import com.sun.net.httpserver.HttpServer
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.http.URLParserException
import kotlinx.coroutines.runBlocking
import kotlinx.io.IOException
import kotlinx.serialization.SerializationException
import java.net.InetSocketAddress
import kotlin.test.Test
import kotlin.test.assertEquals

/** What an error is said to be: never a request, a server's raw reply or a class name on screen. */
class ErrorKindTest {
    private fun kindOf(status: Int): ErrorKind {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { it.sendResponseHeaders(status, -1); it.close() }
        server.start()
        try {
            val error = runBlocking {
                val client = HttpClient { expectSuccess = true }
                runCatching { client.get("http://127.0.0.1:${server.address.port}/") }.exceptionOrNull()!!
            }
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
    fun otherErrors() {
        assertEquals(ErrorKind.NO_ANSWER, errorKind(IOException("Failed to connect to /10.0.2.2")))
        assertEquals(ErrorKind.UNREADABLE_ANSWER, errorKind(SerializationException("Unexpected JSON token")))
        assertEquals(ErrorKind.BAD_ADDRESS, errorKind(URLParserException("http://:://", Exception())))
        assertEquals(ErrorKind.UNKNOWN, errorKind(IllegalStateException("Book abc is not found")))
        assertEquals(ErrorKind.UNKNOWN, errorKind(RuntimeException()))
        assertEquals(ErrorKind.OWN_WORDS, errorKind(RuntimeException("The folder can't be reached")))
    }
}
