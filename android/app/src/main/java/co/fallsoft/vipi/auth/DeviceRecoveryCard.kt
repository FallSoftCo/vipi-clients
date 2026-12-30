package co.fallsoft.vipi.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ChatSession
import kotlinx.coroutines.launch

@Composable
internal fun DeviceRecoveryCard(chat: ChatSession, signIn: () -> Unit) {
    val scope = rememberCoroutineScope()
    var confirm by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.device_recovery_connect_action),
            style = MaterialTheme.typography.titleLarge,
        )
        Text(chat.notice ?: stringResource(R.string.device_recovery_explanation))
        if (chat.busy) CircularProgressIndicator()
        else if (chat.recoveryNeedsSignIn)
            Button(onClick = signIn) { Text(stringResource(R.string.auth_sign_in_again)) }
        else
            Button(onClick = { confirm = true }) {
                Text(stringResource(R.string.device_recovery_use_this_action))
            }
    }
    if (confirm)
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = {
                co.fallsoft.vipi.ui.VipiBrandText(
                    stringResource(R.string.device_recovery_confirm_title)
                )
            },
            text = {
                Text(
                    stringResource(R.string.device_recovery_confirm_detail),
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirm = false
                        scope.launch { chat.confirmDeviceReplacement() }
                    }
                ) {
                    Text(stringResource(R.string.device_recovery_use_this_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirm = false }) {
                    Text(stringResource(R.string.cancel_action))
                }
            },
        )
}
