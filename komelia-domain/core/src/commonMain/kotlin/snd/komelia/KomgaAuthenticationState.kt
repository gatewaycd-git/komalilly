// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia

import snd.komelia.offline.server.ServerSignIn
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeout
import snd.komelia.komga.api.KomgaLibraryApi
import snd.komelia.komga.api.KomgaUserApi
import snd.komga.client.library.KomgaLibrary
import snd.komga.client.library.KomgaLibraryId
import snd.komga.client.user.KomgaUser

private val logger = KotlinLogging.logger { }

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
        signInFlow.value = ServerSignIn(serverUrl.value, user)
        currentUserFlow.value = user
        _allLibraries.value = libraries
        publishLibraries()
        _authenticationState.value = DataState.Loaded
    }

    fun updateLibraries(libraries: List<KomgaLibrary>) {
        _allLibraries.value = libraries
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

    fun reset() {
        signInFlow.value = null
        currentUserFlow.value = null
        _allLibraries.value = emptyList()
        _libraries.value = emptyList()
        _authenticationState.value = DataState.AuthenticationRequired
    }

    suspend fun tryReloadState() {
        runCatching {
            withTimeout(3000) {
                val user = userApi.value.getMe()
                val libraries = libraryApi.value.getLibraries()
                setStateValues(user, libraries)
            }
        }
    }

    sealed interface DataState {
        data object Loaded : DataState
        data object AuthenticationRequired : DataState
    }
}

