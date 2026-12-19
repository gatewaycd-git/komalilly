// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.http

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.get
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import java.security.KeyStore
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * fork (19 Dec): real HTTPS servers on this computer with bad certificates, made with Java's keytool for the test. The
 * app's own HTTP client is refused by each, and the certificate read afterwards says why. Nothing leaves the computer.
 */
class CertificateServersTest {
    private val folder: File = Files.createTempDirectory("certificates").toFile()
    private val servers = mutableListOf<SSLServerSocket>()
    private val password = "test-only".toCharArray()

    @AfterTest
    fun tearDown() {
        servers.forEach { runCatching { it.close() } }
        folder.deleteRecursively()
    }

    private fun keytool(vararg args: String) {
        val tool = File(System.getProperty("java.home"), "bin/keytool").path
        val run = ProcessBuilder(tool, *args, "-storepass", String(password), "-keypass", String(password))
            .directory(folder).redirectErrorStream(true).start()
        val said = run.inputStream.bufferedReader().readText()
        check(run.waitFor() == 0) { "keytool ${args.toList()}: $said" }
    }

    /** A certificate of its own in [name].p12 for the server, with [more] keytool options. */
    private fun selfSigned(name: String, vararg more: String): File {
        keytool("-genkeypair", "-alias", "server", "-keyalg", "EC", "-keystore", "$name.p12", "-storetype", "PKCS12",
            "-dname", "CN=$name", *more)
        return File(folder, "$name.p12")
    }

    /** Answers on a port of its own with the certificate in [store]; gives that port. */
    private fun serve(store: File): Int {
        val keys = KeyStore.getInstance("PKCS12").apply { store.inputStream().use { load(it, password) } }
        val managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
            .apply { init(keys, password) }
        val context = SSLContext.getInstance("TLS").apply { init(managers.keyManagers, null, null) }
        val server = context.serverSocketFactory.createServerSocket(0) as SSLServerSocket
        servers += server
        thread(isDaemon = true) {
            while (!server.isClosed) runCatching {
                server.accept().use { client ->
                    runCatching { client.getOutputStream().write("HTTP/1.1 204 No Content\r\n\r\n".toByteArray()) }
                }
            }
        }
        return server.localPort
    }

    /** What the app's client gets from https://[host]:[port], and then what the certificate says. */
    private fun refusedBy(port: Int, host: String = "localhost"): CertificateProblem = runBlocking {
        val url = "https://$host:$port"
        val refusal = HttpClient(OkHttp).use { client ->
            runCatching { client.get("$url/api/v2/users/me") }.exceptionOrNull()
        } ?: fail("the client wasn't refused")
        assertTrue(isCertificateFailure(refusal), "a certificate failure: $refusal")
        CertificateChecks.check(url).also { assertEquals(it, CertificateChecks.of(url)) }
    }

    @Test
    fun anExpiredCertificateSaysTheDayItExpired() {
        val port = serve(selfSigned("expired", "-startdate", "-400d", "-validity", "30", "-ext", "san=dns:localhost"))
        assertIs<CertificateProblem.Expired>(refusedBy(port))
    }

    @Test
    fun oneNotValidYetSaysFromWhen() {
        val port = serve(selfSigned("future", "-startdate", "+30d", "-validity", "30", "-ext", "san=dns:localhost"))
        assertIs<CertificateProblem.NotYetValid>(refusedBy(port))
    }

    @Test
    fun oneForAnotherNameSaysItsNames() {
        val port = serve(selfSigned("other", "-validity", "30", "-ext", "san=dns:nas.example,ip:10.9.8.7"))
        assertEquals(CertificateProblem.WrongName(listOf("nas.example", "10.9.8.7"), "localhost"), refusedBy(port))
    }

    @Test
    fun aSelfSignedOneIsSaidSo() {
        val port = serve(selfSigned("self", "-validity", "30", "-ext", "san=dns:localhost,ip:127.0.0.1"))
        assertEquals(CertificateProblem.SelfSigned, refusedBy(port))
        assertEquals(CertificateProblem.SelfSigned, refusedBy(port, host = "127.0.0.1"), "by its IP address too")
    }

    @Test
    fun oneFromAnAuthorityThisDeviceDoesNotTrustNamesIt() {
        // an authority of its own, and the server's certificate signed by it
        keytool("-genkeypair", "-alias", "ca", "-keyalg", "EC", "-keystore", "ca.p12", "-storetype", "PKCS12",
            "-dname", "CN=Home Test Authority", "-ext", "bc:c", "-validity", "60")
        val store = selfSigned("signed", "-validity", "30")
        keytool("-certreq", "-alias", "server", "-keystore", "signed.p12", "-file", "signed.csr")
        keytool("-gencert", "-alias", "ca", "-keystore", "ca.p12", "-infile", "signed.csr", "-outfile", "signed.cer",
            "-ext", "san=dns:localhost", "-validity", "30")
        keytool("-exportcert", "-alias", "ca", "-keystore", "ca.p12", "-file", "ca.cer")
        keytool("-importcert", "-alias", "ca", "-keystore", "signed.p12", "-file", "ca.cer", "-noprompt")
        keytool("-importcert", "-alias", "server", "-keystore", "signed.p12", "-file", "signed.cer")
        assertEquals(CertificateProblem.Untrusted("Home Test Authority"), refusedBy(serve(store)))
    }

    @Test
    fun aServerThatDoesNotAnswerIsNoCertificateProblemButUnknown() = runBlocking {
        val closed = java.net.ServerSocket(0).use { it.localPort }
        assertEquals(CertificateProblem.Unknown, CertificateChecks.check("https://localhost:$closed"))
    }
}
