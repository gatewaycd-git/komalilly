// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.login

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
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_android_lan_access_dialog
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_cancel
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_go_offline
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_login
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_offline_mode
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_password
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_password_hide
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_password_show
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_retry
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_title
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_url
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_username
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_with_another_account
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource
import snd.komelia.ui.common.components.OutlinedHttpTextField
import snd.komelia.http.needsPlainHttp
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.material3.TextFieldDefaults
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_allow_plain_http_desc
import androidx.compose.ui.semantics.Role
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.login_plain_http_hint
import io.github.snd_r.komelia.ui.komelia_ui.generated.resources.settings_allow_plain_http
import snd.komelia.ui.common.components.withTextFieldNavigation
import snd.komelia.ui.dialogs.ConfirmationDialog
import snd.komelia.ui.dialogs.permissions.AccessLocalNetworkRequestDialog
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
    allowPlainHttp: Boolean = false,
    onAllowPlainHttpChange: (Boolean) -> Unit = {},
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
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(Res.string.login_title))
            LoginForm(
                url = url,
                onUrlChange = onUrlChange,
                user = user,
                onUserChange = onUserChange,
                password = password,
                onPasswordChange = onPasswordChange,
                errorMessage = userLoginError,
                onLogin = onLogin,
                offlineIsAvailable = offlineIsAvailable,
                onOfflineSelect = onOfflineSelect,
                allowPlainHttp = allowPlainHttp,
                onAllowPlainHttpChange = onAllowPlainHttpChange,
            )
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
    offlineIsAvailable: Boolean,
    onOfflineSelect: () -> Unit,
    allowPlainHttp: Boolean = false,
    onAllowPlainHttpChange: (Boolean) -> Unit = {},
) {
    val hasLanPermission = hasLanPermission()
    var showLanPermissionRequest by remember { mutableStateOf(false) }
    val (first, second, third) = remember { FocusRequester.createRefs() }

    OutlinedHttpTextField(
        value = url,
        onValueChange = onUrlChange,
        label = { Text(stringResource(Res.string.login_url)) },
        modifier = Modifier
            .withTextFieldNavigation()
            .focusRequester(first)
            .focusProperties { next = second },
        placeholder = { Text("localhost:25600") },
        supportingText = if (needsPlainHttp(url) && !allowPlainHttp) {
            { Text(stringResource(Res.string.login_plain_http_hint)) }
        } else null,
    )
    PlainHttpSwitch(allowPlainHttp, onAllowPlainHttpChange)

    OutlinedTextField(
        value = user,
        onValueChange = onUserChange,
        label = { Text(stringResource(Res.string.login_username)) },
        modifier = Modifier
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
            .withTextFieldNavigation(
                onEnterPress = {
                    if (hasLanPermission) onLogin()
                    else showLanPermissionRequest = true
                }
            )
            .focusRequester(third),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
    )

    if (errorMessage != null) {
        Text(
            errorMessage,
            style = TextStyle(color = MaterialTheme.colorScheme.error),
            modifier = Modifier.width(TextFieldDefaults.MinWidth).padding(vertical = 4.dp),
        )
    }

    Row(horizontalArrangement = Arrangement.spacedBy(50.dp)) {
        if (offlineIsAvailable) {
            TextButton(onClick = onOfflineSelect) { Text(stringResource(Res.string.login_offline_mode)) }
        }
        Button(onClick = {
            if (hasLanPermission) onLogin()
            else showLanPermissionRequest = true
        }) { Text(stringResource(Res.string.login_login)) }
    }

    if (showLanPermissionRequest) {
        LanAccessRequestDialog {
            showLanPermissionRequest = false
            onLogin()
        }
    }
    Spacer(Modifier.imePadding())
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
    if (!hasLanPermission()) {
        LanAccessRequestDialog { onAutoLoginRetry() }
    }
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
                canGoOfflineAsCurrentUser -> stringResource(Res.string.login_startup_unreachable_body, host)
                else -> stringResource(Res.string.login_startup_unreachable_body_no_downloads, host)
            },
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))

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

/** "Allow plain HTTP" under the address: off by default; http:// addresses are refused until it's on. */
@Composable
fun PlainHttpSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        // as wide as the text fields above and below it
        modifier = Modifier
            .width(TextFieldDefaults.MinWidth)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(Res.string.settings_allow_plain_http), style = MaterialTheme.typography.bodyLarge)
            Text(
                stringResource(Res.string.login_allow_plain_http_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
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

@Composable
private fun LanAccessRequestDialog(onComplete: () -> Unit) {
    var showLanAccessExplanation by remember { mutableStateOf(true) }
    var showLanAccessRequest by remember { mutableStateOf(false) }
    if (showLanAccessExplanation) {
        ConfirmationDialog(
            body = stringResource(Res.string.login_android_lan_access_dialog),
            onDialogConfirm = {
                showLanAccessExplanation = false
                showLanAccessRequest = true
            },
            buttonCancel = null,
            onDialogDismiss = {}

        )
    }
    if (showLanAccessRequest) {
        AccessLocalNetworkRequestDialog { onComplete() }
    }
}
