// Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
package snd.komelia.ui.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
) {

    var showAutoLoginError by remember { mutableStateOf(true) }
    if (autoLoginError != null && showAutoLoginError) {
        AutoLoginError(
            autoLoginError = autoLoginError,
            onAutoLoginRetry = onAutoLoginRetry,
            canGoOfflineAsCurrentUser = canGoOfflineAsCurrentUser,
            goOfflineAsCurrentUser = goOfflineAsCurrentUser,
            onErrorDismiss = { showAutoLoginError = false }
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
        placeholder = { Text("localhost:25600") }
    )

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
        Text(errorMessage, style = TextStyle(color = MaterialTheme.colorScheme.error))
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

@Composable
fun AutoLoginError(
    autoLoginError: String,
    onAutoLoginRetry: () -> Unit,
    canGoOfflineAsCurrentUser: Boolean,
    goOfflineAsCurrentUser: () -> Unit,
    onErrorDismiss: () -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (!hasLanPermission()) {
            LanAccessRequestDialog { onAutoLoginRetry() }
        }

        Text(
            autoLoginError,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.error
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(onClick = {
                onErrorDismiss()
            }) { Text(stringResource(Res.string.login_with_another_account)) }
            if (canGoOfflineAsCurrentUser) {
                Button(onClick = goOfflineAsCurrentUser) { Text(stringResource(Res.string.login_go_offline)) }
            }

            Button(onClick = onAutoLoginRetry) { Text(stringResource(Res.string.login_retry)) }
        }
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
