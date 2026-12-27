// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.login

import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.startup_waiting
import snd.komelia.ui.common.components.StartupMark
import snd.komelia.ui.platform.BackPressHandler
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import snd.komelia.ui.settings.local.AddLocalLibraryFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import snd.komelia.offline.server.model.OfflineMediaServer
import snd.komelia.ui.dialogs.ConfirmationDialog
import kotlin.jvm.Transient
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_switch_account_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_switch_account_body
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_switch_account_confirm
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import cafe.adriel.voyager.core.annotation.InternalVoyagerApi
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.screen.Screen
import cafe.adriel.voyager.core.screen.ScreenKey
import cafe.adriel.voyager.core.screen.uniqueScreenKey
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.Navigator
import cafe.adriel.voyager.navigator.currentOrThrow
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_title
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.LoadState.Error
import snd.komelia.ui.LoadState.Loading
import snd.komelia.ui.LoadState.Success
import snd.komelia.ui.LoadState.Uninitialized
import snd.komelia.ui.LocalOfflineMode
import snd.komelia.ui.LocalPlatform
import snd.komelia.ui.LocalViewModelFactory
import snd.komelia.ui.MainScreen
import snd.komelia.ui.login.offline.OfflineLoginScreen
import snd.komelia.ui.platform.PlatformTitleBar
import snd.komelia.ui.platform.PlatformType
import snd.komelia.ui.platform.PlatformType.DESKTOP
import snd.komelia.ui.platform.PlatformType.MOBILE
import snd.komelia.ui.platform.PlatformType.WEB_KOMF
import snd.komelia.ui.platform.hasLanPermission
import snd.komelia.ui.settings.MobileSettingsScreen
import snd.komelia.ui.settings.SettingsScreen
import snd.komelia.ui.settings.SettingsScreenContainer
import snd.komelia.ui.settings.hub.SettingsSection

/**
 * [addingServer] (fork, several servers): "Add another Komga server" from Settings: the form starts empty, and Back
 * returns to the server used before, which stays signed in. [signInTo]: the server to sign in to again.
 */
class LoginScreen(
    private val addingServer: Boolean = false,
    @Transient
    private val signInTo: OfflineMediaServer? = null,
    /** fork: signed in, Accounts & libraries opens again (logged out there, or Sign in on a card there). */
    private val reopenAccounts: Boolean = false,
) : Screen {
    // fork: each its own key. Voyager's default is the class name, so a sign-in page opened later took over the
    // saved state of an earlier one ("show the welcome page"): adding a server opened the welcome page instead of
    // the form, and Back from the form ended there too
    override val key: ScreenKey = uniqueScreenKey

    @Composable
    override fun Content() {
        val rootNavigator = LocalNavigator.currentOrThrow.parent ?: LocalNavigator.currentOrThrow
        val platform = LocalPlatform.current
        val viewModelFactory = LocalViewModelFactory.current
        // followed, not read once: the view model is made again when offline mode changes
        val isOffline = LocalOfflineMode.current.collectAsState().value
        // fork: not while adding a server: signing in leaves offline mode, and what was typed would go
        val vmKey = if (addingServer) "adding" else isOffline.toString()
        val vm = rememberScreenModel(vmKey) { viewModelFactory.getLoginViewModel() }
        val hasLanPermission = hasLanPermission()

        // fork: each view model is started, also the one made when offline mode changes: "Add a local library" on a
        // fresh install turned it on and was left on the waiting screen for good, its new view model never started
        LaunchedEffect(vm) { vm.initialize(hasLanPermission, addingServer, signInTo) }
        Column {
            PlatformTitleBar { }
            when (platform) {
                MOBILE, DESKTOP ->
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) { ScreenContent(vm, rootNavigator) }

                WEB_KOMF -> SettingsScreenContainer(title = stringResource(Res.string.login_title)) {
                    ScreenContent(vm, rootNavigator)
                }
            }
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.systemBars))
        }
    }

    @Composable
    private fun ScreenContent(
        viewModel: LoginViewModel,
        rootNavigator: Navigator
    ) {
        val state = viewModel.state.collectAsState()
        val platform = LocalPlatform.current
        // no saved login (first launch, or logged out of the last account): welcome page before the login form
        var showWelcome by rememberSaveable { mutableStateOf(!addingServer) }
        // fork (25 Dec): a message brings up the form instead ("you weren't kept signed in", at every such start).
        // Typing takes the message away, and the form went with it at the first letter of the password
        val formMessage = viewModel.userLoginError.collectAsState().value
        LaunchedEffect(formMessage) { if (formMessage != null) showWelcome = false }
        // fork: adding a local library from here opens the app on this device's libraries
        var addingLocal by remember { mutableStateOf(false) }
        val addLocal: (() -> Unit)? = viewModel.localLibraries?.let { { addingLocal = true } }
        // fork: the local libraries there are, opened without a server
        val openLocal: (() -> Unit)? =
            if (viewModel.hasLocalLibraries.collectAsState().value) viewModel::useThisDevice else null
        // fork: back from the sign-in form to the welcome page, also with the phone's Back. A failed sign-in's
        // message kept the form up (the welcome page shows only without one), so Back did nothing after an error
        val returnTo = viewModel.addingFrom.collectAsState().value
        // fork (19 Dec, the user): opened from inside the app (adding a server, signing in again, signed out in
        // Settings), the form is about Komga only: local libraries are offered where it was opened from
        val fromInsideApp = addingServer || returnTo != null || reopenAccounts
        val formAddLocal = addLocal.takeUnless { fromInsideApp }
        val formOpenLocal = openLocal.takeUnless { fromInsideApp }
        val backToWelcome = {
            viewModel.userLoginError.value = null
            // fork (several servers): adding a server, Back returns to the one used before
            if (returnTo != null) viewModel.cancelAdding() else showWelcome = true
        }
        viewModel.localLibraries?.let { libraries ->
            if (addingLocal) {
                AddLocalLibraryFlow(
                    libraries = libraries,
                    onAdded = { addingLocal = false; viewModel.useThisDevice() },
                    onCancel = { addingLocal = false },
                )
            }
        }

        // fork (several servers, step 1): signed in to a new server: name it before the app opens
        val naming = viewModel.namingServer.collectAsState().value
        if (naming != null) {
            ServerNamingContent(
                server = naming,
                taken = viewModel.takenServerLooks.collectAsState().value,
                onUse = viewModel::finishNaming,
            )
            return
        }

        // fork (27 Dec): the page of a sign-in service in front of the server
        viewModel.page.shown.collectAsState().value?.let { page ->
            LoginPageContent(
                page = page,
                checking = viewModel.page.checking.collectAsState().value,
                onEvent = viewModel::onPageEvent,
                onClose = viewModel.page::close,
            )
            return
        }

        // fork (several servers, step 6): one account per server: switch to the one typed?
        viewModel.switchingAccount.collectAsState().value?.let { server ->
            ConfirmationDialog(
                title = stringResource(Res.string.login_switch_account_title),
                body = stringResource(
                    Res.string.login_switch_account_body,
                    server.name ?: server.url,
                    server.username.orEmpty(),
                    viewModel.user.collectAsState().value,
                ),
                buttonConfirm = stringResource(Res.string.login_switch_account_confirm),
                onDialogConfirm = { viewModel.switchAccount(true) },
                onDialogDismiss = { viewModel.switchAccount(false) },
            )
        }

        // fork (several servers, step 1): the other servers still signed in, one tap to switch to
        val stillSignedIn = viewModel.signedInElsewhere.collectAsState().value
        val otherServers: (@Composable () -> Unit)? = if (stillSignedIn.isEmpty()) null else {
            { SignedInServers(stillSignedIn, viewModel::switchTo) }
        }

        when (state.value) {
            // fork: the lily bud breathing in the splash's place, with words, then what to try (was a spinner)
            Uninitialized, Loading -> if (!viewModel.startupWait.collectAsState().value) {
                LoginLoadingContent(viewModel::cancel)
            } else StartupWaitingContent(
                serverUrl = viewModel.url.collectAsState().value,
                attempt = viewModel.waitAttempt.collectAsState().value,
                canReadDownloads = viewModel.offlineIsAvailable.collectAsState().value,
                onTryAgain = viewModel::restartAutoLogin,
                onReadDownloads = { viewModel.readDownloads { rootNavigator.replaceAll(OfflineLoginScreen()) } },
                onOtherAccount = viewModel::cancel,
            )

            is Error -> {
                val autoLoginError = viewModel.autoLoginError.collectAsState().value
                when {
                    platform != WEB_KOMF && showWelcome && autoLoginError == null &&
                            formMessage == null -> FadeInFromBud {
                        WelcomeContent(
                            offlineIsAvailable = viewModel.offlineIsAvailable.collectAsState().value,
                            onConnect = { showWelcome = false },
                            onUseOffline = {
                                viewModel.readDownloads { rootNavigator.replaceAll(OfflineLoginScreen()) }
                            },
                            onAddLocalLibrary = addLocal,
                            onOpenLocalLibraries = openLocal,
                            otherServers = otherServers,
                        )
                    }

                    platform == MOBILE || platform == DESKTOP -> {
                        // fork: also with the welcome page set to show (a message keeps the form up): Back did
                        // nothing then
                        if (viewModel.autoLoginError.collectAsState().value == null) {
                            BackPressHandler(backToWelcome)
                        }
                        LoginContent(
                        url = viewModel.url.collectAsState().value,
                        onUrlChange = viewModel::addressChanged,
                        user = viewModel.user.collectAsState().value,
                        onUserChange = { viewModel.user.value = it; viewModel.fieldChanged() },
                        password = viewModel.password.collectAsState().value,
                        onPasswordChange = { viewModel.password.value = it; viewModel.fieldChanged() },
                        userLoginError = viewModel.userLoginError.collectAsState().value,
                        autoLoginError = viewModel.autoLoginError.collectAsState().value,
                        onAutoLoginRetry = viewModel::retryAutoLogin,
                        keepsSignIns = viewModel.keepsSignIns,
                        keepSignedIn = viewModel.keepSignedIn.collectAsState().value,
                        onKeepSignedInChange = { viewModel.keepSignedIn.value = it },
                        // fork (19 Dec): signing in with an API key instead, from the same form
                        onLogin = {
                            if (viewModel.useApiKey.value) viewModel.loginWithApiKey()
                            else viewModel.loginWithCredentials()
                        },
                        apiKeySignIn = ApiKeySignIn(
                            use = viewModel.useApiKey.collectAsState().value,
                            onUseChange = viewModel::setUseApiKey,
                            key = viewModel.apiKey.collectAsState().value,
                            onKeyChange = { viewModel.apiKey.value = it; viewModel.fieldChanged() },
                        ),
                        onOpenPage = (viewModel::openPage).takeIf { viewModel.page.offered.collectAsState().value },
                        extraHeaders = ExtraHeaders(
                            entries = viewModel.headers.entries.collectAsState().value,
                            onChange = { viewModel.headers.entries.value = it; viewModel.fieldChanged() },
                        ),
                        offlineIsAvailable = viewModel.offlineIsAvailable.collectAsState().value,
                        onOfflineSelect = {
                            viewModel.readDownloads { rootNavigator.replaceAll(OfflineLoginScreen()) }
                        },
                        canGoOfflineAsCurrentUser = viewModel.canGoOfflineAsCurrentUser.collectAsState(false).value,
                        goOfflineAsCurrentUser = viewModel::offlineLogin,
                        autoLoginUnreachable = viewModel.autoLoginUnreachable.collectAsState().value,
                        isSigningIn = viewModel.isSigningIn.collectAsState().value,
                        userLoginUnreachable = viewModel.userLoginUnreachable.collectAsState().value,
                        allowPlainHttp = viewModel.allowPlainHttp.collectAsState().value,
                        onAllowPlainHttpChange = viewModel::setAllowPlainHttp,
                        // from inside the app, the X does the same
                        onBack = backToWelcome.takeIf { platform != WEB_KOMF && returnTo == null },
                        // without libraries of its own (the web version) there is no app to go into
                        onClose = { viewModel.closeForm() }
                            .takeIf { platform != WEB_KOMF && (viewModel.localLibraries != null || returnTo != null) },
                        onAddLocalLibrary = formAddLocal,
                        onOpenLocalLibraries = formOpenLocal,
                        otherServers = otherServers,
                        )
                    }

                    else -> KomfLoginContent(
                        url = viewModel.url.collectAsState().value,
                        onUrlChange = { viewModel.url.value = it; viewModel.fieldChanged() },
                        apiKey = viewModel.apiKey.collectAsState().value,
                        onApiKeyChange = { viewModel.apiKey.value = it; viewModel.fieldChanged() },
                        userLoginError = viewModel.userLoginError.collectAsState().value,
                        autoLoginError = viewModel.autoLoginError.collectAsState().value,
                        onAutoLoginRetry = viewModel::retryAutoLogin,
                        onLogin = viewModel::loginWithApiKey,
                        keepKey = viewModel.keepSignedIn.collectAsState().value,
                        onKeepKeyChange = { viewModel.keepSignedIn.value = it },
                    )
                }
            }

            is Success -> {
                // fork: the bud while the app's pages are set up (a third of a second blank after naming a server)
                StartupMark(contentDescription = stringResource(Res.string.startup_waiting))
                rootNavigator.replaceAll(screensAfterSignIn(platform, reopenAccounts))

                @OptIn(InternalVoyagerApi::class)
                rootNavigator.dispose(this)
            }
        }

    }
}

/**
 * fork (the user, 6 Dec): where a sign-in lands. Home; or, when logging out of the server shown went on with another
 * one, Accounts & libraries again, where it was logged out of (landing on Home was jarring), with Settings under it.
 * Phones and tablets: in the Settings tab (10 Dec), as if opened from the bottom bar; desktop: over the app.
 */
internal fun screensAfterSignIn(platform: PlatformType, reopenAccounts: Boolean): List<Screen> =
    if (!reopenAccounts) listOf(MainScreen())
    else when (platform) {
        MOBILE -> listOf(MainScreen(MobileSettingsScreen(initialSection = SettingsSection.ACCOUNT)))
        DESKTOP, WEB_KOMF -> listOf(MainScreen(), SettingsScreen(initialSection = SettingsSection.ACCOUNT))
    }
