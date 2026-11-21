// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.client.plugins.ResponseException
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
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
import kotlin.time.Clock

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
            KotlinLogging.logger {}.warn(e) {}
            throw e
        } catch (exception: Throwable) {
            addErrorNotification(exception)
            return Result.failure(exception)
        }
    }

    suspend fun addErrorNotification(exception: Throwable) {
        KotlinLogging.logger {}.catching(exception)
        if (snd.komelia.heartbeat.isServerUnreachable(exception)) {
            if (serverTroubleShown()) return
            onServerUnreachableError?.let { checkNow -> checkNow(); return }
        }
        when (exception) {
            is CancellationException -> {}
            is ResponseException -> toErrorNotification(exception)
            else -> add(AppNotification.Error(exception.message ?: exception.cause?.message ?: "Unknown error"))
        }
    }

    private suspend fun toErrorNotification(exception: ResponseException) {
        val contentType = exception.response.contentType()
        contentType?.toString()
        val isJson = contentType != null && contentType.contentType == "application" &&
            contentType.contentSubtype == "json"
        val errorMessage =
            if (isJson) {
                parseJsonErrorMessage(exception)
            } else {
                errorMessageFromStatusCode(exception.response.status)
            }

        add(AppNotification.Error(errorMessage))
    }
}

private suspend fun parseJsonErrorMessage(exception: ResponseException): String {
    return exception.toErrorResponse()?.message
        ?: exception.toKomfErrorResponse()?.message
        ?: exception.toViolationResponse()
            ?.violations?.firstOrNull()?.let { "${it.fieldName}: ${it.message}" }
        ?: exception.response.bodyAsText()
}

private fun errorMessageFromStatusCode(statusCode: HttpStatusCode): String {
    return when (statusCode.value) {
        400 -> "Bad Request"
        404 -> "Not Found"
        413 -> "Content Too Large"
        418 -> "I'm a teapot"
        else -> HttpStatusCode.fromValue(statusCode.value).description
    }
}

sealed class AppNotification(val id: Long = Clock.System.now().toEpochMilliseconds()) {
    class Success(val message: String) : AppNotification()
    class Normal(val message: String) : AppNotification()
    class Error(val message: String) : AppNotification()
}

