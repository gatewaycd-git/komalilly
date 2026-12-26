// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.client.plugins.ResponseException
import io.ktor.http.contentType
import io.ktor.http.plus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import snd.komf.client.toKomfErrorResponse
import snd.komga.client.common.toErrorResponse
import snd.komga.client.common.toViolationResponse
import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.ExperimentalAtomicApi

class AppNotifications {
    /**
     * True while the app already tells the user the server isn't answering (retrying / server-down bars):
     * connection errors then don't also pop up as raw "Failed to connect to ..." messages.
     */
    var serverTroubleShown: () -> Boolean = { false }

    /**
     * A request just failed to reach the server, possibly before the app's own server check noticed (it pings
     * every few seconds): ask it to check now. While this is set, connection errors don't pop up as raw messages;
     * the "Server not responding" bar appears as soon as that check fails instead.
     */
    var onServerUnreachableError: (() -> Unit)? = null

    /** fork: an error in plain words; set by the app, which has the texts. */
    var plainText: suspend (Throwable) -> String = { it.message ?: "Something went wrong" }

    /** fork (1.1): the words for a [Notice]; set by the app, which has the texts. */
    var noticeText: suspend (Notice) -> String = { it.toString() }

    /** What the parts of the app without texts of their own have to say. */
    sealed interface Notice {
        /** The server is silent, so a book opens where this device was. */
        data object DevicesPlace : Notice

        /** The server [name] is older than Komga 1.26.0. */
        data class OldServer(val name: String) : Notice
    }

    suspend fun tell(notice: Notice) = add(AppNotification.Normal(noticeText(notice)))

    private val notifications: MutableStateFlow<Map<Long, AppNotification>> = MutableStateFlow(emptyMap())

    fun getNotifications(): Flow<Collection<AppNotification>> {
        return notifications.map { it.values }
    }

    fun remove(id: Long) {
        notifications.update { current ->
            current.minus(id)
        }
    }

    fun add(notification: AppNotification) {
        // fork: in the log too: gone in seconds from the screen, and what Tools/komalilly-screen-driver reads
        KotlinLogging.logger("snd.komelia.AppNotifications").info { "Notice: ${notification.message}" }
        notifications.update { current ->
            current.plus(notification.id to notification)
        }
    }

    fun <R> runCatchingToNotifications(
        coroutineScope: CoroutineScope,
        onFailure: (exception: Throwable) -> Unit = {},
        onSuccess: (value: R) -> Unit = {},
        block: suspend () -> R,
    ) {
        coroutineScope.launch {
            runCatchingToNotifications { block() }
                .onFailure(onFailure)
                .onSuccess(onSuccess)
        }
    }

    suspend inline fun <R> runCatchingToNotifications(block: () -> R): Result<R> {
        return try {
            Result.success(block())
        } catch (e: CancellationException) {
            KotlinLogging.logger("snd.komelia.AppNotifications").warn(e) {}
            throw e
        } catch (exception: Throwable) {
            addErrorNotification(exception)
            return Result.failure(exception)
        }
    }

    suspend fun addErrorNotification(exception: Throwable) {
        KotlinLogging.logger("snd.komelia.AppNotifications").catching(exception)
        // fork: a refused sign-in too: the server check says so in the bar, with Sign in
        // fork: out of memory is worth saying: it answers, and there is something to do about it
        // fork (23 Dec): so is a full device, which reads like the network's errors (an IOException)
        if (errorKind(exception) in setOf(ErrorKind.SERVER_OUT_OF_MEMORY, ErrorKind.DEVICE_FULL)) {
            return add(AppNotification.Error(plainText(exception)))
        }
        val serverTrouble = snd.komelia.heartbeat.isServerUnreachable(exception) ||
            snd.komelia.heartbeat.isSignInRefused(exception)
        if (serverTrouble) {
            if (serverTroubleShown()) return
            onServerUnreachableError?.let { checkNow -> checkNow(); return }
        }
        when (exception) {
            is CancellationException -> {}
            is ResponseException -> toErrorNotification(exception)
            else -> add(AppNotification.Error(plainText(exception)))
        }
    }

    private suspend fun toErrorNotification(exception: ResponseException) {
        val contentType = exception.response.contentType()
        contentType?.toString()
        val isJson = contentType != null && contentType.contentType == "application" &&
            contentType.contentSubtype == "json"
        val errorMessage =
            // what the server says about a refused change is worth reading; its other replies are said in plain words
            if (isJson && errorKind(exception) == ErrorKind.REFUSED) {
                parseJsonErrorMessage(exception) ?: plainText(exception)
            } else {
                plainText(exception)
            }

        add(AppNotification.Error(errorMessage))
    }
}

private suspend fun parseJsonErrorMessage(exception: ResponseException): String? {
    return exception.toErrorResponse()?.message
        ?: exception.toKomfErrorResponse()?.message
        ?: exception.toViolationResponse()
            ?.violations?.firstOrNull()?.let { "${it.fieldName}: ${it.message}" }
}

@OptIn(ExperimentalAtomicApi::class)
private val nextNotificationId = AtomicLong(1)

@OptIn(ExperimentalAtomicApi::class)
// fork: a number of its own (it was the time in milliseconds: of two messages at once, one was lost)
sealed class AppNotification(val message: String, val id: Long = nextNotificationId.fetchAndAdd(1)) {
    class Success(message: String) : AppNotification(message)
    class Normal(message: String) : AppNotification(message)
    class Error(message: String) : AppNotification(message)
}

