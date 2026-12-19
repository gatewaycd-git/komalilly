// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.http

import io.ktor.http.Url
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * fork (19 Dec, the user): what a server's certificate shows, read without trusting it ([readServerCertificate]), so a
 * secure connection that failed can be said in a few plain words: "The server's certificate expired on 2026-03-14."
 */
class ServerCertificate(
    val notBefore: Instant,
    val notAfter: Instant,
    /** The names it is for: its DNS names and IP addresses, or its common name when it has none. */
    val names: List<String>,
    /** Who issued it, by name, when it says. */
    val issuer: String?,
    val selfSigned: Boolean,
    /** Whether this device's trusted authorities vouch for it (its dates and names aside). */
    val trusted: Boolean,
)

/** Why a secure connection to a server was refused, as far as its certificate tells. */
sealed interface CertificateProblem {
    data class Expired(val on: LocalDate) : CertificateProblem
    data class NotYetValid(val from: LocalDate) : CertificateProblem
    data class WrongName(val names: List<String>, val host: String) : CertificateProblem
    data object SelfSigned : CertificateProblem
    data class Untrusted(val issuer: String?) : CertificateProblem

    /** The certificate couldn't be read (the server stopped answering, say): only that it was refused is known. */
    data object Unknown : CertificateProblem
}

/** What is wrong with [certificate] for [host], the first of: its dates, its names, who vouches for it. */
fun problemOf(
    certificate: ServerCertificate,
    host: String,
    now: Instant = Clock.System.now(),
    zone: TimeZone = TimeZone.currentSystemDefault(),
): CertificateProblem? = when {
    now > certificate.notAfter -> CertificateProblem.Expired(certificate.notAfter.toLocalDateTime(zone).date)
    now < certificate.notBefore -> CertificateProblem.NotYetValid(certificate.notBefore.toLocalDateTime(zone).date)
    !hostMatches(host, certificate.names) -> CertificateProblem.WrongName(certificate.names, host)
    certificate.trusted -> null
    certificate.selfSigned -> CertificateProblem.SelfSigned
    else -> CertificateProblem.Untrusted(certificate.issuer)
}

/** Whether [host] is one of [names]: the same but for capitals, or under a wildcard of one label (*.example.org). */
fun hostMatches(host: String, names: List<String>): Boolean {
    val wanted = host.trim('[', ']').trimEnd('.').lowercase()
    return names.any { name ->
        val given = name.trimEnd('.').lowercase()
        when {
            given == wanted -> true
            given.startsWith("*.") -> {
                val rest = given.removePrefix("*")
                wanted.endsWith(rest) && !wanted.removeSuffix(rest).contains('.') && wanted.length > rest.length
            }

            else -> false
        }
    }
}

/**
 * The certificate the server at [host]:[port] shows, read with a handshake that accepts any (nothing else is sent, and
 * the connection is closed again); null where it can't be read, or on a platform without it.
 */
expect suspend fun readServerCertificate(host: String, port: Int): ServerCertificate?

/**
 * Whether [e] is a refused certificate: expired, for another name, or from an authority this device doesn't trust.
 * Told by the classes and words of the platforms' own errors, anywhere in its causes.
 */
fun isCertificateFailure(e: Throwable): Boolean =
    errorsIn(e).any { error ->
        val name = error::class.simpleName.orEmpty()
        val message = error.message.orEmpty()
        name in CERTIFICATE_CLASSES || CERTIFICATE_WORDS.any { it in message }
    }

/**
 * [e], its causes, and the errors kept with them as suppressed, with theirs. fork (19 Dec, HeartbeatCertificateTest):
 * a server name with two addresses (IPv6 and IPv4) where the first refuses: the client reports that refusal, and the
 * second address's certificate refusal, the one that says why, is only kept as suppressed.
 */
private fun errorsIn(e: Throwable): Sequence<Throwable> = sequence {
    val waiting = ArrayDeque(listOf(e))
    val seen = mutableSetOf<Throwable>()
    while (waiting.isNotEmpty() && seen.size < MAX_CAUSES) {
        val error = waiting.removeFirst()
        if (!seen.add(error)) continue
        yield(error)
        error.cause?.let { waiting.addLast(it) }
        error.suppressedExceptions.forEach { waiting.addLast(it) }
    }
}

/** [isCertificateFailure] for an error kept only as its text, "Class: message". */
fun isCertificateFailureText(text: String): Boolean =
    CERTIFICATE_CLASSES.any { it in text } || CERTIFICATE_WORDS.any { it in text }

private const val MAX_CAUSES = 20
private val CERTIFICATE_CLASSES = setOf(
    "SSLPeerUnverifiedException", "CertificateExpiredException", "CertificateNotYetValidException",
    "CertPathValidatorException", "SunCertPathBuilderException", "CertPathBuilderException",
)
private val CERTIFICATE_WORDS = listOf(
    "Trust anchor for certification path not found", "PKIX path", "unable to find valid certification path",
    "Certificate expired", "certificate expired", "Hostname ", "No subject alternative",
)

/**
 * The certificate problems found, by server ("https://host:port"), for the words on screen. A server's is looked at
 * again whenever a connection to it is refused, and dropped when one goes through.
 */
object CertificateChecks {
    private val found = MutableStateFlow<Map<String, CertificateProblem>>(emptyMap())
    val problems: StateFlow<Map<String, CertificateProblem>> = found.asStateFlow()

    /** Reads the certificate of the server at [url] and says what is wrong with it; never throws. */
    suspend fun check(url: String): CertificateProblem {
        val address = runCatching { Url(url) }.getOrNull()
        val problem = try {
            address?.let { withTimeoutOrNull(READ_WITHIN) { readServerCertificate(it.host, it.port) } }
                ?.let { problemOf(it, address.host) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        } ?: CertificateProblem.Unknown
        address?.let { a -> found.update { it + (originOf(a) to problem) } }
        return problem
    }

    /** The problem last found for [url]'s server, if any. */
    fun of(url: String): CertificateProblem? =
        runCatching { Url(url) }.getOrNull()?.let { found.value[originOf(it)] }

    /** A connection to [url]'s server went through: what was found is gone. */
    fun clear(url: String) {
        val address = runCatching { Url(url) }.getOrNull() ?: return
        if (originOf(address) in found.value) found.update { it - originOf(address) }
    }

    private fun originOf(url: Url) = "${url.protocol.name}://${url.host.lowercase()}:${url.port}"
    private val READ_WITHIN = 10.seconds
}
