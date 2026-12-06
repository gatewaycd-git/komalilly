// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.remembered

import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import snd.komelia.KomgaAuthenticationState
import snd.komelia.heartbeat.isSignInRefused
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private val logger = KotlinLogging.logger("snd.komelia.remembered.RememberedSignInCheck")

/** After a failed ask, the server is asked again no sooner than this, and only once it answers the server check. */
private val ASK_AGAIN_AFTER = 10.seconds

/**
 * fork: the app opened with the account and libraries remembered from the last time
 * ([KomgaAuthenticationState.setRememberedValues]); this asks the server for them until it answers, and keeps the
 * answer for the next start. A server that refuses the sign-in isn't asked again: the server check (heartbeat) shows
 * "Sign in again" for it. One that doesn't answer is asked again once the server check hears from it. Ends when the
 * sign-in is confirmed, or the app goes on without it (offline, signed out, another server).
 */
class RememberedSignInCheck(
    private val authState: KomgaAuthenticationState,
    private val remembered: RememberedStart?,
    private val serverUrl: suspend () -> String,
    /** the server check's latest answer: true answered, false didn't, null not asked yet */
    private val serverAnswers: Flow<Boolean?> = flowOf(null),
    private val askAgainAfter: Duration = ASK_AGAIN_AFTER,
) {
    suspend fun run() {
        while (authState.unconfirmed.value) {
            try {
                val url = serverUrl()
                val (user, libraries) = authState.confirmRemembered() ?: return
                remembered?.rememberSignIn(url, user, libraries)
                logger.info { "The server confirmed the sign-in the app opened with" }
                return
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (isSignInRefused(e)) {
                    logger.info { "The server refuses the sign-in the app opened with; it asks to sign in again" }
                    return
                }
                logger.info { "The server didn't confirm the sign-in yet (${e::class.simpleName}); asking again later" }
            }
            delay(askAgainAfter)
            combine(authState.unconfirmed, serverAnswers) { unconfirmed, answers -> !unconfirmed || answers == true }
                .first { it }
        }
    }
}
