// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import snd.komelia.offline.server.ServerSignIn
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.seconds
import snd.komelia.komga.api.KomgaLibraryApi
import snd.komelia.komga.api.KomgaUserApi
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.user.KomgaUser

private val logger = KotlinLogging.logger("snd.komelia.KomgaAuthenticationState")

/** How long restoring the sign-in after Android killed the app may take. */
private val RELOAD_WITHIN = 8.seconds

class KomgaAuthenticationState(
    private val userApi: StateFlow<KomgaUserApi>,
    private val libraryApi: StateFlow<KomgaLibraryApi>,
    private val currentUserFlow: MutableStateFlow<KomgaUser?>,
    val serverUrl: StateFlow<String>,
    /** fork (several servers): the sign-in with the server it belongs to */
    private val signInFlow: MutableStateFlow<ServerSignIn?> = MutableStateFlow(null),
) {
    private val _allLibraries = MutableStateFlow<List<KomgaLibrary>>(emptyList())
    private val _hiddenLibraries = MutableStateFlow<Set<KomgaLibraryId>>(emptySet())
    private val _libraries = MutableStateFlow<List<KomgaLibrary>>(emptyList())
    private val _authenticationState = MutableStateFlow<DataState>(DataState.AuthenticationRequired)

    val authenticatedUser = currentUserFlow.asStateFlow()
    val authenticationState = _authenticationState.asStateFlow()

    private val _unconfirmed = MutableStateFlow(false)

    /**
     * fork: the app opened with the account and libraries remembered from the last time ([setRememberedValues]) and the
     * server hasn't confirmed the sign-in yet. Ends with the server's answer ([confirmRemembered]), or with any other
     * sign-in or sign-out.
     */
    val unconfirmed = _unconfirmed.asStateFlow()

    /**
     * fork: the libraries shown in the app (library menu, Home, Browse): every library except the Komga ones switched
     * off in Settings > Accounts & libraries. [allLibraries] still holds those, for that screen and for looking up
     * the library of a series reached some other way.
     */
    val libraries = _libraries.asStateFlow()
    val allLibraries = _allLibraries.asStateFlow()
    val hiddenLibraries = _hiddenLibraries.asStateFlow()

    fun setHiddenLibraries(ids: Set<KomgaLibraryId>) {
        _hiddenLibraries.value = ids
        publishLibraries()
    }

    private fun publishLibraries() {
        val hidden = _hiddenLibraries.value
        _libraries.value = _allLibraries.value.filterNot { it.id in hidden }
    }

    fun setStateValues(user: KomgaUser, libraries: List<KomgaLibrary>) {
        _unconfirmed.value = false
        signInFlow.value = ServerSignIn(serverUrl.value, user)
        currentUserFlow.value = user
        updateLibraries(libraries)
        _authenticationState.value = DataState.Loaded
    }

    /**
     * fork: opens the app at once with what was remembered of the server from the last time; the server is asked
     * afterwards ([confirmRemembered]).
     */
    fun setRememberedValues(user: KomgaUser, libraries: List<KomgaLibrary>) {
        setStateValues(user, libraries)
        _unconfirmed.value = true
    }

    /**
     * fork: asks the server for the account and the libraries after opening with remembered ones: the answer replaces
     * them and is returned (null: the answer came too late, the app signed out or went on without it meanwhile).
     * Throws what asking threw (the server is down, refuses the sign-in); the remembered ones stay then, and the
     * server check (heartbeat) shows what's wrong.
     */
    suspend fun confirmRemembered(): Pair<KomgaUser, List<KomgaLibrary>>? {
        val user = userApi.value.getMe()
        val libraries = libraryApi.value.getLibraries()
        // signed out, switched to the downloads or to another server meanwhile: the answer is no longer wanted
        if (!_unconfirmed.value) return null
        setStateValues(user, libraries)
        return user to libraries
    }

    /** fork: ids of libraries removed since the list was last read, see [knownLibraries]. */
    private val removed = MutableStateFlow<Set<KomgaLibraryId>>(emptySet())

    fun libraryRemoved(id: KomgaLibraryId) = removed.update { it + id }

    /**
     * fork: the libraries listed last for the server shown, for while it doesn't answer. Empty when they aren't this
     * server's (signing in to another one). Holds this device's and the other servers' libraries too.
     */
    fun knownLibraries(): List<KomgaLibrary> =
        if (signInFlow.value?.url != serverUrl.value) emptyList()
        else _allLibraries.value.filterNot { it.id in removed.value }

    private fun updateLibraries(libraries: List<KomgaLibrary>) {
        _allLibraries.value = libraries
        // listed again: there after all (only the device's copy of it was removed)
        removed.update { ids -> ids - libraries.map { it.id }.toSet() }
        publishLibraries()
    }

    /** fork (several servers): the library list again, once signed in; a failure keeps the list there is. */
    suspend fun refreshLibraries() {
        if (_authenticationState.value != DataState.Loaded) return
        try {
            updateLibraries(libraryApi.value.getLibraries())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(e) { "The library list was not refreshed" }
        }
    }

    /**
     * fork (several servers, step 6): for the sign-in form. While the server shown doesn't answer or refuses its
     * sign-in, everything is read from the device; a sign-in has to ask the server, so that ends first (the server
     * check stops with the sign-in). Back on the form signs in to the one used before again.
     */
    fun leaveForSignIn() = reset()

    fun reset() {
        _unconfirmed.value = false
        signInFlow.value = null
        currentUserFlow.value = null
        _allLibraries.value = emptyList()
        _libraries.value = emptyList()
        _authenticationState.value = DataState.AuthenticationRequired
    }

    /**
     * Android restored the app after killing it: the signed-in user and libraries again. Not loaded (no answer in
     * time, refused): stays [DataState.AuthenticationRequired] and the sign-in screen takes over.
     * fork: 8 s, like the other servers' limits (3 s always ran out at round trips over ~0.7 s, so the sign-in form
     * flashed up); a failure is logged; leaving the screen while it runs isn't taken for a failure.
     */
    suspend fun tryReloadState() {
        try {
            withTimeout(RELOAD_WITHIN) {
                val user = userApi.value.getMe()
                val libraries = libraryApi.value.getLibraries()
                setStateValues(user, libraries)
            }
        } catch (e: TimeoutCancellationException) {
            logger.warn(e) { "Sign-in not restored: the server didn't answer within $RELOAD_WITHIN" }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(e) { "Sign-in not restored" }
        }
    }

    sealed interface DataState {
        data object Loaded : DataState
        data object AuthenticationRequired : DataState
    }
}

