// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.login

import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.ScrollState
import androidx.compose.material.icons.filled.Close
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_close
import snd.komelia.ui.common.components.RoundIconButton
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.BorderStroke
import snd.komelia.ui.theme.cornerShape
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.welcome_add_local_library
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_no_server_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_no_server
import androidx.compose.material.icons.filled.Folder
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.ui.draw.clip
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.komalilly_mark
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_back
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_heading
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_read_offline
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_server_address
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_subtitle
import org.jetbrains.compose.resources.painterResource
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.automirrored.filled.MenuBook
import snd.komelia.ui.common.components.OutlinedButton
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.text.style.TextAlign
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_startup_unreachable_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_startup_unreachable_body
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_startup_unreachable_body_no_downloads
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_startup_error_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_startup_read_downloads
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_startup_try_again
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_startup_other_account
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.text.KeyboardOptions
import snd.komelia.ui.common.components.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import snd.komelia.ui.common.components.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.unit.dp
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.Res
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.no_password_store
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_network_allow
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.home_network_startup
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_keep_signed_in
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_keep_signed_in_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_keep_signed_in_key_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_cancel
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_login
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_signing_in
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_page_open
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_password
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_password_hide
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_password_show
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_url
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_username
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_apikey
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_api_key_hint
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_way_api_key
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_way_password
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SegmentedButton
import snd.komelia.ui.platform.cursorForHand
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.common.components.OutlinedHttpTextField
import snd.komelia.http.HeaderEntry
import snd.komelia.http.needsPlainHttp
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.ui.semantics.Role
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_plain_http_hint
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_allow_plain_http
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_local_libraries
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_local_libraries_desc
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_open_local_libraries
import snd.komelia.ui.common.components.withTextFieldNavigation
import snd.komelia.ui.dialogs.ConfirmationDialog
import snd.komelia.ui.common.components.AgreeRow
import snd.komelia.ui.platform.hasLanPermission
import kotlin.time.Duration.Companion.seconds


@Composable
fun LoginContent(
    url: String,
    onUrlChange: (String) -> Unit,
    user: String,
    onUserChange: (String) -> Unit,
    password: String,
    onPasswordChange: (String) -> Unit,
    userLoginError: String?,
    autoLoginError: String?,
    onAutoLoginRetry: () -> Unit,
    onLogin: () -> Unit,
    offlineIsAvailable: Boolean,
    onOfflineSelect: () -> Unit,
    canGoOfflineAsCurrentUser: Boolean,
    goOfflineAsCurrentUser: () -> Unit,
    autoLoginUnreachable: Boolean = false,
    userLoginUnreachable: Boolean = false,
    isSigningIn: Boolean = false,
    allowPlainHttp: Boolean = false,
    onAllowPlainHttpChange: (Boolean) -> Unit = {},
    onBack: (() -> Unit)? = null,
    /** fork (27 Dec, the user): the X at the top right: into the app without signing in */
    onClose: (() -> Unit)? = null,
    /** fork: "No server? Add a local library"; null where local libraries aren't available. */
    onAddLocalLibrary: (() -> Unit)? = null,
    /** fork: opens the app on this device's local libraries; null when there are none */
    onOpenLocalLibraries: (() -> Unit)? = null,
    /** fork (several servers, step 1): the other servers still signed in, one tap to switch to */
    otherServers: (@Composable () -> Unit)? = null,
    /** fork: false: a sign-in lasts until the app is closed */
    keepsSignIns: Boolean = true,
    keepSignedIn: Boolean = false,
    onKeepSignedInChange: (Boolean) -> Unit = {},
    /** fork (19 Dec): an API key instead of a username and password; null: the form offers no key */
    apiKeySignIn: ApiKeySignIn? = null,
    /** fork (27 Dec): the token of a sign-in service in front of the server; null: the form has no Advanced */
    extraHeaders: ExtraHeaders? = null,
    /** fork (27 Dec): opens the page of the sign-in service the sign-in stopped at */
    onOpenPage: (() -> Unit)? = null,
) {

    var showAutoLoginError by remember { mutableStateOf(true) }
    if (autoLoginError != null && showAutoLoginError) {
        AutoLoginError(
            autoLoginError = autoLoginError,
            onAutoLoginRetry = onAutoLoginRetry,
            canGoOfflineAsCurrentUser = canGoOfflineAsCurrentUser,
            goOfflineAsCurrentUser = goOfflineAsCurrentUser,
            onErrorDismiss = { showAutoLoginError = false },
            serverUnreachable = autoLoginUnreachable,
            serverUrl = url,
        )
    } else {
        LoginLayout(
            onBack = onBack,
            onClose = onClose,
            offlineIsAvailable = offlineIsAvailable,
            onOfflineSelect = onOfflineSelect,
            onAddLocalLibrary = onAddLocalLibrary,
            onOpenLocalLibraries = onOpenLocalLibraries,
            otherServers = otherServers,
        ) {
            LoginForm(
                url = url,
                onUrlChange = onUrlChange,
                user = user,
                onUserChange = onUserChange,
                password = password,
                onPasswordChange = onPasswordChange,
                errorMessage = userLoginError,
                onLogin = onLogin,
                allowPlainHttp = allowPlainHttp,
                serverUnreachable = userLoginUnreachable,
                isSigningIn = isSigningIn,
                onAllowPlainHttpChange = onAllowPlainHttpChange,
                keepSignedIn = keepSignedIn.takeIf { keepsSignIns },
                onKeepSignedInChange = onKeepSignedInChange,
                apiKeySignIn = apiKeySignIn,
                extraHeaders = extraHeaders,
                onOpenPage = onOpenPage,
            )
            if (!keepsSignIns) Text(
                stringResource(Res.string.no_password_store),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * The login page, in the welcome page's style: the mark, a heading and a line of explanation, then the form in a
 * rounded card, with Back and offline reading as links under it. On wide screens the heading sits beside the card.
 */
@Composable
private fun LoginLayout(
    onBack: (() -> Unit)?,
    onClose: (() -> Unit)?,
    offlineIsAvailable: Boolean,
    onOfflineSelect: () -> Unit,
    onAddLocalLibrary: (() -> Unit)?,
    onOpenLocalLibraries: (() -> Unit)? = null,
    otherServers: (@Composable () -> Unit)? = null,
    form: @Composable ColumnScope.() -> Unit,
) {
    // the keyboard's room comes off what scrolls, not into it: the field typed in is then scrolled up above it
    // so does the room of Android's navigation buttons: on a low screen the message was brought into view behind them
    BoxWithConstraints(
        Modifier.fillMaxSize().navigationBarsPadding().imePadding(),
        contentAlignment = Alignment.Center,
    ) {
        val wide = maxWidth >= 840.dp
        val scroll = rememberScrollState()
        // the X has the corner to itself: where the form reaches under it, the form starts below it
        val besideForm = (maxWidth - if (wide) WIDE_FORM else NARROW_FORM) / 2
        val aboveForm = if (onClose != null && besideForm < CLOSE_ROOM) CLOSE_ROOM else 0.dp
        if (wide) {
            Row(
                modifier = Modifier.padding(top = aboveForm).softTop(scroll, aboveForm > 0.dp)
                    .verticalScroll(scroll).padding(24.dp),
                horizontalArrangement = Arrangement.spacedBy(48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.width(340.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    LoginHeading(centered = false)
                    LoginLinks(onBack, offlineIsAvailable, onOfflineSelect)
                    otherServers?.invoke()
                    onAddLocalLibrary?.let { NoServerStrip(it, onOpenLocalLibraries) }
                }
                LoginCard(Modifier.width(440.dp), form)
            }
        } else {
            Column(
                modifier = Modifier
                    .padding(top = aboveForm)
                    .widthIn(max = NARROW_FORM)
                    .fillMaxWidth()
                    .softTop(scroll, aboveForm > 0.dp)
                    .verticalScroll(scroll)
                    .padding(start = 16.dp, end = 16.dp, top = if (aboveForm > 0.dp) 0.dp else 24.dp, bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                LoginHeading(centered = true)
                LoginCard(Modifier.fillMaxWidth(), form)
                LoginLinks(onBack, offlineIsAvailable, onOfflineSelect)
                otherServers?.invoke()
                onAddLocalLibrary?.let { NoServerStrip(it, onOpenLocalLibraries) }
            }
        }
        if (onClose != null) RoundIconButton(
            Icons.Default.Close,
            stringResource(Res.string.login_close),
            onClose,
            Modifier.align(Alignment.TopEnd).padding(12.dp),
        )
    }
}

/** The sizes of [LoginLayout]: its columns with their edges, and the X with its own. */
private val WIDE_FORM = 876.dp
private val NARROW_FORM = 460.dp
private val CLOSE_ROOM = 64.dp

/** What is scrolled up under the X's row fades out there; cut off, the title looked broken with the keyboard open. */
private fun Modifier.softTop(scroll: ScrollState, isUnderClose: Boolean): Modifier =
    if (!isUnderClose) this
    else graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val height = minOf(24.dp.toPx(), scroll.value.toFloat())
        if (height > 0f) drawRect(
            Brush.verticalGradient(listOf(Color.Transparent, Color.Black), startY = 0f, endY = height),
            size = size.copy(height = height),
            blendMode = BlendMode.DstIn,
        )
    }

/**
 * fork: for reading without a server: a strip that adds a local library (a folder on this device), or opens the ones
 * there are ([onOpen]).
 */
@Composable
internal fun NoServerStrip(onAddLocalLibrary: () -> Unit, onOpen: (() -> Unit)?) {
    val button = @Composable {
        if (onOpen != null) TextButton(onClick = onOpen) { Text(stringResource(Res.string.login_open_local_libraries)) }
        else TextButton(onClick = onAddLocalLibrary) { Text(stringResource(Res.string.welcome_add_local_library)) }
    }
    // fork (19 Dec, seen on Ubuntu at the default window size): beside the text only where there is room; a narrow
    // strip squeezed the text into a column a few words wide, so there the button goes under it
    BoxWithConstraints(
        Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.secondaryContainer, cornerShape(16.dp))
            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
    ) {
        if (maxWidth >= 440.dp) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(Icons.Default.Folder, null, tint = MaterialTheme.colorScheme.primary)
                NoServerStripText(onOpen != null, Modifier.weight(1f))
                button()
            }
        } else {
            Column(horizontalAlignment = Alignment.End) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(end = 12.dp, top = 6.dp),
                ) {
                    Icon(Icons.Default.Folder, null, tint = MaterialTheme.colorScheme.primary)
                    NoServerStripText(onOpen != null, Modifier.weight(1f))
                }
                button()
            }
        }
    }
}

@Composable
private fun NoServerStripText(hasLibraries: Boolean, modifier: Modifier) {
    Column(modifier) {
        Text(
            stringResource(if (hasLibraries) Res.string.login_local_libraries else Res.string.login_no_server),
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            stringResource(
                if (hasLibraries) Res.string.login_local_libraries_desc else Res.string.login_no_server_desc
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LoginHeading(centered: Boolean) {
    val align = if (centered) TextAlign.Center else TextAlign.Start
    Column(
        horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // the Komalilly mark, as on the welcome page
        Box(Modifier.size(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary)) {
            Icon(
                painterResource(Res.drawable.komalilly_mark),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.background,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Text(
            stringResource(Res.string.login_heading),
            style = MaterialTheme.typography.headlineMedium,
            textAlign = align,
        )
        Text(
            stringResource(Res.string.login_subtitle),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = align,
        )
    }
}

@Composable
private fun LoginCard(modifier: Modifier, form: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = form)
    }
}

@Composable
private fun LoginLinks(onBack: (() -> Unit)?, offlineIsAvailable: Boolean, onOfflineSelect: () -> Unit) {
    if (onBack == null && !offlineIsAvailable) return
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) TextButton(onClick = onBack) { Text(stringResource(Res.string.login_back)) }
        if (offlineIsAvailable) {
            TextButton(onClick = onOfflineSelect) { Text(stringResource(Res.string.login_read_offline)) }
        }
    }
}

@Composable
fun ColumnScope.LoginForm(
    url: String,
    onUrlChange: (String) -> Unit,
    user: String,
    onUserChange: (String) -> Unit,
    password: String,
    onPasswordChange: (String) -> Unit,
    errorMessage: String?,
    onLogin: () -> Unit,
    allowPlainHttp: Boolean = false,
    onAllowPlainHttpChange: (Boolean) -> Unit = {},
    serverUnreachable: Boolean = false,
    isSigningIn: Boolean = false,
    /** fork: null: there is nowhere to keep it */
    keepSignedIn: Boolean? = null,
    onKeepSignedInChange: (Boolean) -> Unit = {},
    apiKeySignIn: ApiKeySignIn? = null,
    extraHeaders: ExtraHeaders? = null,
    onOpenPage: (() -> Unit)? = null,
) {
    val hasLanPermission = hasLanPermission()
    var showLanPermissionRequest by remember { mutableStateOf(false) }
    var lanRefused by remember { mutableStateOf(false) }
    val (first, second, third) = remember { FocusRequester.createRefs() }
    val fieldShape = MaterialTheme.shapes.large
    val login = {
        // fork: asked only for a server on the home network, as one on the internet doesn't need it; a name that leads
        // there without looking like it is asked about at the next try, once it couldn't be reached
        lanRefused = false
        if (hasLanPermission || !(isOnHomeNetwork(url) || serverUnreachable)) onLogin()
        else showLanPermissionRequest = true
    }

    OutlinedHttpTextField(
        value = url,
        onValueChange = onUrlChange,
        label = { Text(stringResource(Res.string.login_server_address)) },
        modifier = Modifier
            .fillMaxWidth()
            .withTextFieldNavigation()
            .focusRequester(first)
            .focusProperties { next = second },
        placeholder = { Text("localhost:25600") },
        defaultHttps = !allowPlainHttp,
        warnInsecure = true,
        supportingText = if (needsPlainHttp(url) && !allowPlainHttp) {
            { Text(stringResource(Res.string.login_plain_http_hint)) }
        } else null,
        shape = fieldShape,
    )
    // fork: the address's scheme follows the switch: off is https:// (locked), on is http://
    PlainHttpSwitch(allowPlainHttp) { allowed ->
        onAllowPlainHttpChange(allowed)
        val host = url.removePrefix("https://").removePrefix("http://")
        if (host.isNotEmpty()) onUrlChange((if (allowed) "http://" else "https://") + host)
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

    // fork (19 Dec, the user): two tabs, a username and password or an API key
    if (apiKeySignIn != null) SignInWayTabs(apiKeySignIn)
    if (apiKeySignIn?.use == true) {
        ApiKeyField(apiKeySignIn, onEnter = login, modifier = Modifier.focusRequester(second))
    } else {
        OutlinedTextField(
            value = user,
            onValueChange = onUserChange,
            label = { Text(stringResource(Res.string.login_username)) },
            shape = fieldShape,
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .withTextFieldNavigation()
                .focusRequester(second)
                .focusProperties { next = third }
        )

        var passwordVisible by remember { mutableStateOf(false) }
        OutlinedTextField(
            value = password,
            onValueChange = onPasswordChange,
            visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
            label = { Text(stringResource(Res.string.login_password)) },
            shape = fieldShape,
            singleLine = true,
            trailingIcon = {
                IconButton(onClick = { passwordVisible = !passwordVisible }) {
                    Icon(
                        imageVector = if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = stringResource(
                            if (passwordVisible) Res.string.login_password_hide else Res.string.login_password_show
                        )
                    )
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .withTextFieldNavigation(onEnterPress = login)
                .focusRequester(third),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
        )
    }

    if (extraHeaders != null) LoginAdvanced(extraHeaders)

    if (keepSignedIn != null) AgreeRow(
        text = stringResource(Res.string.login_keep_signed_in),
        checked = keepSignedIn,
        onCheckedChange = onKeepSignedInChange,
        // fork (19 Dec): with a key, the key is what is kept, not a sign-in the server gave back
        description = stringResource(
            if (apiKeySignIn?.use == true) Res.string.login_keep_signed_in_key_desc
            else Res.string.login_keep_signed_in_desc
        ),
    )

    if (lanRefused && !hasLanPermission) HomeNetworkRefused()
    else if (errorMessage != null) {
        SignInError(errorMessage, extraHeaders?.entries?.isNotEmpty() == true, onOpenPage)
    }

    // fork: says that it is trying: a server that doesn't answer took a quarter of a minute in which nothing showed
    Button(
        onClick = login,
        enabled = !isSigningIn,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
    ) {
        Text(stringResource(if (isSigningIn) Res.string.login_signing_in else Res.string.login_login))
    }

    if (showLanPermissionRequest) {
        HomeNetworkRequest(
            onAnswer = { granted ->
                showLanPermissionRequest = false
                lanRefused = !granted
                // one that only may be on the home network is tried all the same
                if (granted || !isOnHomeNetwork(url)) onLogin()
            },
            onDismiss = { showLanPermissionRequest = false },
        )
    }
}

/**
 * What went wrong, scrolled into view: it is under the fields, and Advanced opening by itself ([formGrows]) pushed it
 * off the screen (27 Dec). With it the way on, if there is one: the service's page ([onOpenPage]).
 */
@Composable
private fun SignInError(message: String, formGrows: Boolean, onOpenPage: (() -> Unit)?) {
    val view = remember { BringIntoViewRequester() }
    LaunchedEffect(message, formGrows, onOpenPage != null) {
        // once the form has its new height
        repeat(2) { withFrameNanos { } }
        view.bringIntoView()
    }
    Column(Modifier.bringIntoViewRequester(view), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
        )
        if (onOpenPage != null) OutlinedButton(onOpenPage, Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.login_page_open))
        }
    }
}

/** fork (19 Dec): what the form needs to offer signing in with an API key. */
class ApiKeySignIn(
    val use: Boolean,
    val onUseChange: (Boolean) -> Unit,
    val key: String,
    val onKeyChange: (String) -> Unit,
)

/** fork (27 Dec): what the form needs to offer extra headers. */
class ExtraHeaders(
    val entries: List<HeaderEntry>,
    val onChange: (List<HeaderEntry>) -> Unit,
)

/** fork (19 Dec): which way to sign in: "Password" or "API key", the whole width of the form. */
@Composable
private fun SignInWayTabs(signIn: ApiKeySignIn) {
    val ways = listOf(false to Res.string.login_way_password, true to Res.string.login_way_api_key)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        ways.forEachIndexed { index, (useKey, label) ->
            SegmentedButton(
                selected = signIn.use == useKey,
                onClick = { if (signIn.use != useKey) signIn.onUseChange(useKey) },
                shape = SegmentedButtonDefaults.itemShape(index, ways.size),
                modifier = Modifier.cursorForHand(),
            ) { Text(stringResource(label)) }
        }
    }
}

/** fork (19 Dec): the API key, hidden like a password unless shown, with where Komga makes keys under it. */
@Composable
private fun ApiKeyField(signIn: ApiKeySignIn, onEnter: () -> Unit, modifier: Modifier) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = signIn.key,
        onValueChange = signIn.onKeyChange,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        label = { Text(stringResource(Res.string.login_apikey)) },
        supportingText = { Text(stringResource(Res.string.login_api_key_hint)) },
        shape = MaterialTheme.shapes.large,
        singleLine = true,
        trailingIcon = {
            IconButton(onClick = { visible = !visible }) {
                Icon(
                    imageVector = if (visible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    contentDescription = stringResource(
                        if (visible) Res.string.login_password_hide else Res.string.login_password_show
                    )
                )
            }
        },
        modifier = modifier.fillMaxWidth().withTextFieldNavigation(onEnterPress = onEnter),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
    )
}

/**
 * Shown when the saved login can't connect at startup. A calm page (same look as the in-app "can't reach the
 * server" pages): what happened in plain words, one clear main action, and the less common ones below it.
 */
@Composable
fun AutoLoginError(
    autoLoginError: String,
    onAutoLoginRetry: () -> Unit,
    canGoOfflineAsCurrentUser: Boolean,
    goOfflineAsCurrentUser: () -> Unit,
    onErrorDismiss: () -> Unit,
    serverUnreachable: Boolean = false,
    serverUrl: String = "",
) {
    // fork: Android 17 can be what keeps the server away. It was asked at each try, in a dialog without a way out, so
    // whoever had refused couldn't get to their downloads; now it's one of the things to do on this page
    val blocked = serverUnreachable && !hasLanPermission()
    var askingForLan by remember { mutableStateOf(false) }
    var lanRefused by remember { mutableStateOf(false) }
    if (askingForLan) HomeNetworkRequest(
        onAnswer = { granted ->
            askingForLan = false
            lanRefused = !granted
            if (granted) onAutoLoginRetry()
        },
        onDismiss = { askingForLan = false },
    )
    Column(
        modifier = Modifier.widthIn(max = 520.dp).padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            if (serverUnreachable) Icons.Default.CloudOff else Icons.Default.ErrorOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(44.dp),
        )
        Spacer(Modifier.height(16.dp))
        Text(
            stringResource(
                if (serverUnreachable) Res.string.login_startup_unreachable_title
                else Res.string.login_startup_error_title
            ),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        val host = serverUrl.removePrefix("https://").removePrefix("http://").trimEnd('/')
        Text(
            when {
                !serverUnreachable -> autoLoginError
                blocked -> stringResource(Res.string.home_network_startup, host)
                canGoOfflineAsCurrentUser -> stringResource(Res.string.login_startup_unreachable_body, host)
                else -> stringResource(Res.string.login_startup_unreachable_body_no_downloads, host)
            },
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        if (blocked && lanRefused) {
            HomeNetworkRefused()
            Spacer(Modifier.height(10.dp))
        } else if (blocked) {
            Button(onClick = { askingForLan = true }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(Res.string.home_network_allow))
            }
            Spacer(Modifier.height(10.dp))
        }

        // the main action: reading what's on the device; otherwise trying again is the main action
        if (canGoOfflineAsCurrentUser) {
            Button(onClick = goOfflineAsCurrentUser, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.AutoMirrored.Filled.MenuBook, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(Res.string.login_startup_read_downloads))
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = onAutoLoginRetry, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Refresh, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(Res.string.login_startup_try_again))
            }
        } else {
            Button(onClick = onAutoLoginRetry, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Default.Refresh, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(Res.string.login_startup_try_again))
            }
        }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onErrorDismiss) {
            Text(stringResource(Res.string.login_startup_other_account))
        }
    }
}

/**
 * "Allow plain HTTP" under the address, in a tinted box: off by default; http:// addresses are refused until
 * it's on.
 */
@Composable
fun PlainHttpSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // fork: no description line (user): the red http:// on the address already says what this means
        Text(
            stringResource(Res.string.settings_allow_plain_http),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
fun LoginLoadingContent(onCancel: () -> Unit) {

    var showCancelButton by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(5.seconds)
        showCancelButton = true
    }
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CircularProgressIndicator()
        if (showCancelButton) {
            Spacer(Modifier.height(100.dp))
            Button(onClick = onCancel) { Text(stringResource(Res.string.login_cancel)) }
        }
    }
}
