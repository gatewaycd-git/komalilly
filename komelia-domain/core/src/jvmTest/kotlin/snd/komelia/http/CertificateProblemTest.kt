// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.http

import kotlinx.datetime.LocalDate
import java.net.ConnectException
import java.security.cert.CertificateExpiredException
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class CertificateProblemTest {
    private val now = Instant.parse("2026-12-19T12:00:00Z")

    private fun certificate(
        from: String = "2026-01-01T00:00:00Z",
        until: String = "2027-01-01T00:00:00Z",
        names: List<String> = listOf("komga.home"),
        selfSigned: Boolean = false,
        trusted: Boolean = true,
        issuer: String? = "Home CA",
    ) = ServerCertificate(Instant.parse(from), Instant.parse(until), names, issuer, selfSigned, trusted)

    private fun problem(c: ServerCertificate, host: String = "komga.home") = problemOf(c, host, now, TimeZone.UTC)

    @Test
    fun aGoodCertificateHasNoProblem() = assertNull(problem(certificate()))

    @Test
    fun anExpiredOneSaysTheDay() =
        assertEquals(
            CertificateProblem.Expired(LocalDate(2026, 3, 14)),
            problem(certificate(until = "2026-03-14T08:00:00Z")),
        )

    @Test
    fun oneNotValidYetSaysFromWhen() =
        assertEquals(
            CertificateProblem.NotYetValid(LocalDate(2027, 2, 1)),
            problem(certificate(from = "2027-02-01T00:00:00Z")),
        )

    @Test
    fun theDatesComeFirst_anExpiredSelfSignedOneIsExpired() =
        assertEquals(
            CertificateProblem.Expired(LocalDate(2025, 1, 1)),
            problem(certificate(until = "2025-01-01T00:00:00Z", selfSigned = true, trusted = false)),
        )

    @Test
    fun oneForAnotherNameSaysItsNames() =
        assertEquals(
            CertificateProblem.WrongName(listOf("nas.local", "10.0.0.5"), "komga.home"),
            problem(certificate(names = listOf("nas.local", "10.0.0.5"))),
        )

    @Test
    fun selfSignedAndNotTrustedIsSelfSigned() =
        assertEquals(CertificateProblem.SelfSigned, problem(certificate(selfSigned = true, trusted = false)))

    @Test
    fun selfSignedButTrustedHere_installedByTheOwner_isFine() =
        assertNull(problem(certificate(selfSigned = true, trusted = true)))

    @Test
    fun anUntrustedAuthorityIsNamed() =
        assertEquals(CertificateProblem.Untrusted("Home CA"), problem(certificate(trusted = false)))

    @Test
    fun namesMatchButForCapitalsAndByWildcardOfOneLabel() {
        assertTrue(hostMatches("Komga.Home", listOf("komga.home")))
        assertTrue(hostMatches("komga.example.org", listOf("*.example.org")))
        assertFalse(hostMatches("a.komga.example.org", listOf("*.example.org")))
        assertFalse(hostMatches("example.org", listOf("*.example.org")))
        assertTrue(hostMatches("10.0.0.5", listOf("10.0.0.5")))
        assertTrue(hostMatches("[::1]", listOf("::1")))
    }

    @Test
    fun theErrorsOfBothPlatformsAreToldApart() {
        val android = SSLHandshakeException(
            "java.security.cert.CertPathValidatorException: Trust anchor for certification path not found."
        )
        val desktop =
            SSLHandshakeException("PKIX path building failed: unable to find valid certification path to the target")
        val name = SSLPeerUnverifiedException("Hostname komga.home not verified")
        val expired = RuntimeException("request failed", CertificateExpiredException("NotAfter: ..."))
        listOf(android, desktop, name, expired).forEach { assertTrue(isCertificateFailure(it), it.toString()) }
        // a dropped connection, or a server that only speaks plain http, isn't one
        assertFalse(isCertificateFailure(SSLHandshakeException("Remote host terminated the handshake")))
        assertFalse(isCertificateFailure(SSLException("Unsupported or unrecognized SSL message")))
        assertFalse(isCertificateFailure(ConnectException("Connection refused")))
        assertTrue(isCertificateFailureText("SSLHandshakeException: PKIX path building failed"))
    }

    @Test
    fun aCertificateRefusalKeptBehindAnotherAddressesRefusalIsFound() {
        // as OkHttp reports a name with two addresses: the first one's refusal, with the second one's kept suppressed
        val second = SSLHandshakeException("(certificate_expired) PKIX path validation failed")
        val first = ConnectException("Connection refused").apply { addSuppressed(second) }
        val reported = ConnectException("Failed to connect to localhost/[::1]:443").apply { initCause(first) }
        assertTrue(isCertificateFailure(reported))
        // only refusals: still no certificate failure
        val both = ConnectException("Failed to connect").apply { addSuppressed(ConnectException("Connection refused")) }
        assertFalse(isCertificateFailure(both))
    }
}
