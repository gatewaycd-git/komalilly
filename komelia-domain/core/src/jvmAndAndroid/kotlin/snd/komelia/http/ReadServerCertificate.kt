// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.http

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyStore
import java.security.cert.CertificateExpiredException
import java.security.cert.CertificateNotYetValidException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager
import kotlin.time.Instant

private const val WAIT_MS = 8_000
private const val DNS_NAME = 2
private const val IP_ADDRESS = 7

/** Takes any certificate: only for reading what the server shows (see [readServerCertificate]), never for a request. */
private object LooksOnly : X509TrustManager {
    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit

    @Suppress("TrustAllX509TrustManager") // reads the certificate to say what is wrong with it; nothing is sent
    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}

actual suspend fun readServerCertificate(host: String, port: Int): ServerCertificate? = withContext(Dispatchers.IO) {
    val chain = Socket().use { plain ->
        plain.connect(InetSocketAddress(host, port), WAIT_MS)
        plain.soTimeout = WAIT_MS
        val context = SSLContext.getInstance("TLS").apply { init(null, arrayOf(LooksOnly), null) }
        // made with the host's name, so the server is told which name is asked for (SNI)
        (context.socketFactory.createSocket(plain, host, port, true) as SSLSocket).use { secure ->
            secure.startHandshake()
            secure.session.peerCertificates.filterIsInstance<X509Certificate>()
        }
    }
    val leaf = chain.firstOrNull() ?: return@withContext null
    ServerCertificate(
        notBefore = Instant.fromEpochMilliseconds(leaf.notBefore.time),
        notAfter = Instant.fromEpochMilliseconds(leaf.notAfter.time),
        names = namesOf(leaf),
        issuer = partOf(leaf.issuerX500Principal.name, "CN") ?: partOf(leaf.issuerX500Principal.name, "O"),
        selfSigned = leaf.issuerX500Principal == leaf.subjectX500Principal,
        trusted = isTrusted(chain),
    )
}

private fun namesOf(certificate: X509Certificate): List<String> {
    val alternative = runCatching { certificate.subjectAlternativeNames }.getOrNull().orEmpty()
        .filter { it.size >= 2 && (it[0] == DNS_NAME || it[0] == IP_ADDRESS) }
        .mapNotNull { it[1] as? String }
    return alternative.ifEmpty { listOfNotNull(partOf(certificate.subjectX500Principal.name, "CN")) }
}

/** One part of a name like "CN=Komga,O=Home": [key]'s value. */
private fun partOf(name: String, key: String): String? =
    name.split(',').map { it.trim() }.firstOrNull { it.startsWith("$key=", ignoreCase = true) }
        ?.substringAfter('=')?.trim()?.ifBlank { null }

/** Whether this device's trusted authorities (on Android also the ones installed by its owner) vouch for [chain]. */
private fun isTrusted(chain: List<X509Certificate>): Boolean = runCatching {
    val factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
    factory.init(null as KeyStore?)
    val manager = factory.trustManagers.filterIsInstance<X509TrustManager>().first()
    manager.checkServerTrusted(chain.toTypedArray(), "UNKNOWN")
}.fold(
    onSuccess = { true },
    // its dates are said apart: an authority that vouches for it otherwise counts as trusted
    onFailure = { e ->
        generateSequence(e) { it.cause }
            .any { it is CertificateExpiredException || it is CertificateNotYetValidException }
    },
)
