// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.db.offline

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.defaultRequest
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import snd.komelia.heartbeat.HeartbeatState
import snd.komelia.heartbeat.ServerHeartbeat
import snd.komga.client.KomgaClientFactory
import java.net.URI
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * fork (19 Dec, the user: integration tests against a real Komga): the status check (the bud, the down bar) with the
 * app's own ping and HTTP client, its 30 s timeouts made shorter, against a real Komga that goes away the ways servers
 * do: stopped (refused) and frozen (taken, never answered, open connections included). ServerHeartbeatTest has its
 * logic with a made-up ping; this has the real one. Runs only with KOMGA_LIVE_HOST, _USER and _PASSWORD given.
 */
class HeartbeatLiveTest {
    private val host = System.getenv("KOMGA_LIVE_HOST")?.trimEnd('/')
    private val user = System.getenv("KOMGA_LIVE_USER")
    private val password = System.getenv("KOMGA_LIVE_PASSWORD")
    private val given = (host != null && user != null && password != null)
        .also { if (!it) println("HeartbeatLiveTest: no test server given (KOMGA_LIVE_HOST), nothing asked") }

    private val proxy: FaultProxy? = if (given) URI(host!!).let { FaultProxy(it.host, it.port) } else null
    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())

    // as the app's (AndroidAppModule, DesktopAppModule), with its 30 s made 3 s
    private val okHttp = OkHttpClient.Builder()
        .connectTimeout(0, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .build()
    private val httpClient = HttpClient(OkHttp) {
        engine { preconfigured = okHttp }
        expectSuccess = true
        defaultRequest {
            headers.append(
                HttpHeaders.Authorization,
                "Basic " + Base64.getEncoder().encodeToString("$user:$password".toByteArray()),
            )
        }
        install(HttpTimeout) {
            requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
            connectTimeoutMillis = SOCKET_TIMEOUT
            socketTimeoutMillis = SOCKET_TIMEOUT
        }
    }

    @AfterTest
    fun cleanup() {
        scope.cancel()
        httpClient.close()
        proxy?.close()
    }

    private fun heartbeat(): ServerHeartbeat {
        // with the server's path too: a Komga on a sub-path behind a reverse proxy (work/komga-proxy)
        val clients = KomgaClientFactory.Builder().ktor(httpClient).baseUrl { proxy!!.url + URI(host!!).path }.build()
        return ServerHeartbeat(
            ping = { clients.userClient().getMe() },
            isLoggedIn = MutableStateFlow(true),
            isOffline = MutableStateFlow(false),
            unreachableTimeoutSeconds = MutableStateFlow(TIMEOUT_SECONDS),
            scope = scope,
            dropIdleConnections = { okHttp.connectionPool.evictAll() },
        ).also { it.start() }
    }

    private suspend fun ServerHeartbeat.reaches(what: String, within: Duration, check: (HeartbeatState) -> Boolean) {
        val reached = withTimeoutOrNull(within) { state.first { check(it) } }
        assertNotNull(reached, "not $what within $within: ${state.value}")
    }

    @Test
    fun aStoppedServerIsDownInTimeAndUpAgainOnceBack() = runBlocking {
        if (!given) return@runBlocking
        val heartbeat = heartbeat()
        heartbeat.reaches("reachable", 15.seconds) { it.serverReachable == true }

        proxy!!.refuses = true
        heartbeat.reaches("down", DOWN_WITHIN) { it.serverDown }

        proxy.refuses = false
        heartbeat.reaches("up again", UP_WITHIN) { !it.serverDown && it.serverReachable == true }
    }

    @Test
    fun aFrozenServerIsDownInTimeAndUpAgainOnceBack() = runBlocking {
        if (!given) return@runBlocking
        val heartbeat = heartbeat()
        heartbeat.reaches("reachable", 15.seconds) { it.serverReachable == true }

        // the kept-alive connection the pings used goes silent too: the hardest case (see dropIdleConnections)
        proxy!!.silent = true
        heartbeat.reaches("down", DOWN_WITHIN) { it.serverDown }

        proxy.silent = false
        heartbeat.reaches("up again", UP_WITHIN) { !it.serverDown && it.serverReachable == true }
    }

    private companion object {
        const val TIMEOUT_SECONDS = 10
        const val SOCKET_TIMEOUT = 3_000L

        /** The timeout, a ping interval and a ping's own wait. */
        val DOWN_WITHIN = 45.seconds
        val UP_WITHIN = 30.seconds
    }
}
