// Added in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.vm

import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.SaveableStateHolder
import cafe.adriel.voyager.core.annotation.InternalVoyagerApi
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.NavigatorDisposeBehavior
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import snd.komelia.AppNotifications
import snd.komelia.KomgaAuthenticationState
import snd.komelia.db.TransactionTemplate
import snd.komelia.komga.api.KomgaBookApi
import snd.komelia.komga.api.KomgaLibraryApi
import snd.komelia.komga.api.KomgaSeriesApi
import snd.komelia.komga.api.KomgaUserApi
import snd.komelia.offline.server.SavedServers
import snd.komelia.offline.server.actions.MediaServerSaveAction
import snd.komelia.offline.settings.OfflineSettingsRepository
import snd.komelia.offline.user.model.OfflineUser
import snd.komelia.settings.CommonSettingsRepository
import snd.komelia.ui.MainScreen
import snd.komelia.ui.fake
import snd.komelia.ui.login.LoginScreen
import snd.komelia.ui.platform.PlatformType
import snd.komelia.ui.settings.hub.SettingsReset
import snd.komelia.ui.settings.navigation.SettingsNavigationViewModel
import snd.komga.client.user.KomgaUserId
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** Signing out in Settings: the app stays open, on another server or on what is on this device (the user, 22 Dec). */
@OptIn(ExperimentalCoroutinesApi::class, InternalVoyagerApi::class)
class SignOutTest {
    private val settings = Store<CommonSettingsRepository>(mapOf("ServerUrl" to HOME))
    private val offline = Store<OfflineSettingsRepository>(mapOf("UserId" to KomgaUserId("before")))
    private val servers = Servers()
    private val forgotten = mutableListOf<String>()
    private val switchedTo = mutableListOf<String>()
    private val navigator = Navigator(
        screens = listOf(MainScreen()),
        key = "test",
        stateHolder = object : SaveableStateHolder {
            @Composable
            override fun SaveableStateProvider(key: Any, content: @Composable () -> Unit) = content()
            override fun removeState(key: Any) {}
        },
        disposeBehavior = NavigatorDisposeBehavior(),
    )

    private suspend fun TestScope.signOut(vararg signedIn: String, accountHere: KomgaUserId? = null) {
        Dispatchers.setMain(UnconfinedTestDispatcher(testScheduler))
        val saved = SavedServers(servers, MediaServerSaveAction(servers, TransactionTemplate.NONE), backgroundScope)
        signedIn.forEach { saved.signedIn(it, "ann@example.org") }
        val vm = fresh {
            SettingsNavigationViewModel(
                rootNavigator = navigator,
                appNotifications = AppNotifications(),
                userApi = fake<KomgaUserApi>(),
                komgaSharedState = KomgaAuthenticationState(
                    MutableStateFlow(fake<KomgaUserApi>()), MutableStateFlow(fake<KomgaLibraryApi>()),
                    MutableStateFlow(null), MutableStateFlow(HOME),
                ),
                forgetSignIn = { forgotten += it },
                offlineSettingsRepository = offline.repo,
                isOffline = MutableStateFlow(false),
                currentServerUrl = settings.repo.getServerUrl(),
                bookApi = fake<KomgaBookApi>(),
                seriesApi = fake<KomgaSeriesApi>(),
                platformType = PlatformType.MOBILE,
                user = MutableStateFlow(null),
                komfEnabled = flowOf(false),
                settingsRepository = settings.repo,
                savedServers = saved,
                switchServer = { url, _ -> switchedTo += url },
                settingsReset = SettingsReset(settings.repo, fake(), fake(), fake(), offline.repo),
                offlineAccountOn = { accountHere },
            )
        }
        vm.logout()
        advanceUntilIdle()
    }

    @AfterTest
    fun tearDown() {
        disposeTestModels()
        Dispatchers.resetMain()
    }

    private suspend fun isOffline() = offline.repo.getOfflineMode().first()

    /** The sign-in page passes on by itself when the app is offline; its form is for when it isn't. */
    private fun assertOnItsWayBack() = assertIs<LoginScreen>(navigator.lastItem)

    @Test
    fun `out of the last server the app goes on with this device, without an account`() = runTest {
        signOut(HOME)

        assertEquals(true, isOffline())
        assertEquals(OfflineUser.ROOT.value, offline.value<Any>("UserId").idText())
        assertEquals(listOf(HOME), forgotten)
        assertOnItsWayBack()
    }

    @Test
    fun `its downloads stay with the account they were read as`() = runTest {
        signOut(HOME, accountHere = KomgaUserId("ann"))

        assertEquals(true, isOffline())
        assertEquals("ann", offline.value<Any>("UserId").idText())
    }

    @Test
    fun `with another server signed in to it goes on with that one, online`() = runTest {
        signOut(HOME, "https://other")

        assertEquals(false, isOffline())
        assertEquals(listOf("https://other"), switchedTo)
        assertOnItsWayBack()
    }

    // a value class put in the store comes back unwrapped
    private fun Any.idText() = if (this is KomgaUserId) value else toString()

    private companion object {
        const val HOME = "https://komga.home"
    }
}
