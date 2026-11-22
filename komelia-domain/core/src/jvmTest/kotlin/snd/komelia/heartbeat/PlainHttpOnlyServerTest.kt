// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.heartbeat

import java.io.IOException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLProtocolException
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Telling "the server only speaks http://" apart from other connection failures, for the sign-in message. */
class PlainHttpOnlyServerTest {

    @Test
    fun androidsReplyFromAPlainHttpServerIsRecognised() {
        val android = SSLProtocolException(
            "Read error: ssl=0x7a: Failure in SSL library, usually a protocol error\n" +
                "error:100000f7:SSL routines:OPENSSL_internal:WRONG_VERSION_NUMBER"
        )
        assertTrue(isPlainHttpOnlyServer(IOException("connect failed", android)))
    }

    @Test
    fun newerAndroidsReplyIsRecognised() {
        // seen on the Android 16 emulator signing in to an http-only Komga with an https:// address
        assertTrue(isPlainHttpOnlyServer(SSLException("Unable to parse TLS packet header")))
    }

    @Test
    fun javasReplyFromAPlainHttpServerIsRecognised() {
        assertTrue(isPlainHttpOnlyServer(SSLException("Unsupported or unrecognized SSL message")))
    }

    @Test
    fun certificateProblemsAndOutagesAreNot() {
        assertFalse(isPlainHttpOnlyServer(SSLHandshakeException("Trust anchor for certification path not found.")))
        assertFalse(isPlainHttpOnlyServer(IOException("failed to connect to /192.168.1.20 (port 25600)")))
    }
}
