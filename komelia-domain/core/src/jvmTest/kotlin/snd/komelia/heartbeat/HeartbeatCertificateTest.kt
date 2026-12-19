// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.heartbeat

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.get
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import snd.komelia.http.CertificateChecks
import snd.komelia.http.CertificateProblem
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.file.Files
import java.security.KeyStore
import java.security.cert.X509Certificate
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * fork (19 Dec, the user: integration tests): a server's certificate that goes bad while the app is running (renewal
 * forgotten: it expires) is seen by the status check, with a real TLS handshake and the app's HTTP client, and said for
 * what it is: the bud's row says the certificate expired, not that the server can't be reached. A good one again
 * clears it.
 */
class HeartbeatCertificateTest {
    private val folder: File = Files.createTempDirectory("heartbeat-certificates").toFile()
    private val password = "test-only".toCharArray()
    private val server = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
    private val url = "https://localhost:${server.localPort}"
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    @AfterTest
    fun tearDown() {
        scope.cancel()
        runCatching { server.close() }
        CertificateChecks.clear(url)
        folder.deleteRecursively()
    }

    private fun keytool(vararg args: String) {
        val tool = File(System.getProperty("java.home"), "bin/keytool").path
        val run = ProcessBuilder(tool, *args, "-storepass", String(password), "-keypass", String(password))
            .directory(folder).redirectErrorStream(true).start()
        val said = run.inputStream.bufferedReader().readText()
        check(run.waitFor() == 0) { "keytool ${args.toList()}: $said" }
    }

    private fun load(name: String) =
        KeyStore.getInstance("PKCS12").apply { File(folder, "$name.p12").inputStream().use { load(it, password) } }

    /** The home server's own authority, trusted on this device (a trusted root's own dates aren't checked). */
    private val authority = run {
        keytool("-genkeypair", "-alias", "ca", "-keyalg", "EC", "-keystore", "ca.p12", "-storetype", "PKCS12",
            "-dname", "CN=Home Test Authority", "-ext", "bc:c", "-validity", "3650", "-startdate", "-1000d")
        load("ca")
    }

    /** A server certificate from [authority], with [dates] keytool options. */
    private fun signed(name: String, vararg dates: String): KeyStore {
        keytool("-genkeypair", "-alias", "server", "-keyalg", "EC", "-keystore", "$name.p12", "-storetype", "PKCS12",
            "-dname", "CN=$name")
        keytool("-certreq", "-alias", "server", "-keystore", "$name.p12", "-file", "$name.csr")
        keytool("-gencert", "-alias", "ca", "-keystore", "ca.p12", "-infile", "$name.csr", "-outfile", "$name.crt",
            "-ext", "san=dns:localhost", *dates)
        keytool("-importcert", "-noprompt", "-alias", "ca", "-keystore", "$name.p12", "-file", "ca.crt")
        keytool("-importcert", "-alias", "server", "-keystore", "$name.p12", "-file", "$name.crt")
        return load(name)
    }

    private val good: KeyStore
    private val expired: KeyStore

    init {
        keytool("-exportcert", "-alias", "ca", "-keystore", "ca.p12", "-file", "ca.crt")
        good = signed("good", "-validity", "30")
        expired = signed("expired", "-startdate", "-400d", "-validity", "30")
    }

    /** The certificate the server shows from its next connection on. */
    @Volatile private var showing: KeyStore = good

    private fun contextOf(keys: KeyStore) = SSLContext.getInstance("TLS").apply {
        val managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
            .apply { init(keys, password) }
        init(managers.keyManagers, null, null)
    }

    init {
        thread(isDaemon = true) {
            // "localhost" is IPv6 first, where nothing listens: the certificate's refusal comes from the second address
            while (!server.isClosed) {
                val plain = runCatching { server.accept() }.getOrNull() ?: break
                thread(isDaemon = true) {
                    runCatching {
                        val tls = contextOf(showing).socketFactory
                            .createSocket(plain, null, plain.port, true) as SSLSocket
                        tls.useClientMode = false
                        tls.use { s ->
                            s.startHandshake()
                            val answer = "HTTP/1.1 204 No Content\r\nConnection: close\r\n\r\n"
                            s.getOutputStream().write(answer.toByteArray())
                        }
                    }
                }
            }
        }
    }

    /** This device trusts the home authority, as one with it installed in the device's settings does. */
    private val trust: X509TrustManager = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        .apply {
            val trusted = KeyStore.getInstance("PKCS12").apply { load(null, null) }
            trusted.setCertificateEntry("ca", authority.getCertificate("ca") as X509Certificate)
            init(trusted)
        }.trustManagers.filterIsInstance<X509TrustManager>().first()

    private val okHttp = OkHttpClient.Builder()
        .sslSocketFactory(SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }.socketFactory, trust)
        .build()
    private val client = HttpClient(OkHttp) {
        engine { preconfigured = okHttp }
        expectSuccess = true
    }

    private fun heartbeat() = ServerHeartbeat(
        ping = { client.get(url) },
        isLoggedIn = MutableStateFlow(true),
        isOffline = MutableStateFlow(false),
        unreachableTimeoutSeconds = MutableStateFlow(TIMEOUT_SECONDS),
        scope = scope,
        dropIdleConnections = { okHttp.connectionPool.evictAll() },
    ).also { it.start() }

    private suspend fun ServerHeartbeat.reaches(what: String, within: Duration, check: (HeartbeatState) -> Boolean) {
        val reached = withTimeoutOrNull(within) { state.first { check(it) } }
        assertNotNull(reached, "not $what within $within: ${state.value}")
    }

    @Test
    fun aCertificateThatExpiresWhileRunningIsSaidSoAndClearsWhenRenewed() = runBlocking {
        val heartbeat = heartbeat()
        heartbeat.reaches("reachable", 15.seconds) { it.serverReachable == true }

        showing = expired
        okHttp.connectionPool.evictAll()
        heartbeat.reaches("refused for its certificate", 45.seconds) { it.certificateRefused }
        // what the bud's row says (RefusedCertificates reads it in the app)
        assertIs<CertificateProblem.Expired>(CertificateChecks.check(url))

        showing = good
        heartbeat.reaches("fine again", 45.seconds) { !it.certificateRefused && it.serverReachable == true }
    }

    private companion object {
        const val TIMEOUT_SECONDS = 10
    }
}
