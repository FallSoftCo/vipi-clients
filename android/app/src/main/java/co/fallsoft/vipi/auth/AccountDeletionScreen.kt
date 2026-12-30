package co.fallsoft.vipi.auth

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.VipiBrandText
import kotlinx.coroutines.launch

@Composable
internal fun DeleteAccountScreen(isGuest: Boolean = false, onDelete: () -> Unit) {
    val context = LocalContext.current
    var confirm by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    VipiBrandText(
        stringResource(R.string.deletion_action),
        fontSize = 32.sp,
        modifier = Modifier.semantics { heading() },
    )
    VipiBrandText(
        stringResource(
            if (isGuest) R.string.guest_delete_screen_note else R.string.deletion_screen_summary
        )
    )
    if (!isGuest) {
        Text(stringResource(R.string.deletion_fallsoft_retained))
        Text(stringResource(R.string.deletion_other_copies_remain_note))
    }
    Button(
        onClick = { confirm = true },
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
    ) {
        VipiBrandText(stringResource(R.string.deletion_action), useBrandTint = false)
    }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    if (confirm)
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { VipiBrandText(stringResource(R.string.deletion_confirm_title)) },
            text = { VipiBrandText(stringResource(R.string.deletion_confirm_detail)) },
            dismissButton = {
                TextButton(onClick = { confirm = false }) {
                    Text(stringResource(R.string.cancel_action))
                }
            },
            confirmButton = {
                TextButton(
                    modifier = Modifier.testTag("delete-confirm"),
                    onClick = {
                        confirm = false
                        try {
                            onDelete()
                        } catch (_: Exception) {
                            error = context.getString(R.string.deletion_prepare_failed)
                        }
                    },
                ) {
                    VipiBrandText(
                        stringResource(R.string.deletion_action),
                        color = MaterialTheme.colorScheme.error,
                        useBrandTint = false,
                    )
                }
            },
        )
}

@Composable
internal fun AccountDeletionProgress(
    deletion: AccountDeletion,
    authentication: Authentication,
    onFinished: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val record = deletion.pending
    val finished = record?.phase == DeletionRecord.Phase.COMPLETED && record.localErased
    val accepted = record != null && record.phase != DeletionRecord.Phase.PREPARED
    var confirmForceClear by rememberSaveable { mutableStateOf(false) }
    Scaffold(containerColor = MaterialTheme.colorScheme.background) { insets ->
        Column(
            Modifier.fillMaxSize()
                .padding(insets)
                .verticalScroll(rememberScrollState())
                .widthIn(max = 560.dp)
                .padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            VipiBrandText(
                if (finished) stringResource(R.string.deletion_completed_title)
                else if (accepted) stringResource(R.string.deletion_requested_title)
                else stringResource(R.string.deletion_screen_title),
                fontSize = 32.sp,
                modifier = Modifier.semantics { heading() },
            )
            VipiBrandText(
                if (finished) stringResource(R.string.deletion_completed)
                else if (accepted) stringResource(R.string.deletion_accepted)
                else stringResource(R.string.deletion_pending)
            )
            deletion.notice?.let { Text(stringResource(it)) }
            if (deletion.needsSignIn) authentication.error?.let { Text(it) }
            if (deletion.busy) {
                CircularProgressIndicator()
                Text(stringResource(R.string.deletion_checking_status))
            } else if (finished)
                Button(
                    onClick = {
                        deletion.finish()
                        if (!deletion.active) onFinished()
                    }
                ) {
                    Text(stringResource(R.string.action_done))
                }
            else if (!deletion.loadFailed) {
                if (deletion.needsSignIn && record != null) {
                    Button(
                        onClick = { authentication.signIn(context, expectedUser = record.userID) },
                        enabled = !authentication.busy,
                    ) {
                        Text(stringResource(R.string.deletion_sign_in_confirm_action))
                    }
                    if (!accepted) {
                        TextButton(
                            onClick = {
                                deletion.cancelPrepared()
                                if (!deletion.active) onFinished()
                            },
                            enabled = !authentication.busy,
                            modifier = Modifier.testTag("deletion-sign-in-cancel"),
                        ) {
                            Text(stringResource(R.string.cancel_action))
                        }
                    }
                }
                OutlinedButton(onClick = { scope.launch { deletion.resume() } }) {
                    Text(
                        if (accepted) stringResource(R.string.deletion_check_status_action)
                        else stringResource(R.string.deletion_continue_action)
                    )
                }
            }
            if (
                !deletion.busy &&
                    !finished &&
                    (deletion.terminalRecoveryAvailable ||
                        deletion.loadFailed ||
                        (deletion.needsSignIn && accepted))
            ) {
                VipiBrandText(
                    stringResource(R.string.deletion_force_clear_detail),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(
                    onClick = { confirmForceClear = true },
                    modifier = Modifier.testTag("deletion-force-clear"),
                ) {
                    Text(
                        stringResource(R.string.deletion_force_clear_action),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            if (confirmForceClear) {
                AlertDialog(
                    onDismissRequest = { confirmForceClear = false },
                    title = { Text(stringResource(R.string.deletion_force_clear_action)) },
                    text = { VipiBrandText(stringResource(R.string.deletion_force_clear_detail)) },
                    dismissButton = {
                        TextButton(onClick = { confirmForceClear = false }) {
                            Text(stringResource(R.string.cancel_action))
                        }
                    },
                    confirmButton = {
                        TextButton(
                            modifier = Modifier.testTag("deletion-force-clear-confirm"),
                            onClick = {
                                confirmForceClear = false
                                deletion.forceClearDeviceAndSignOut()
                                if (!deletion.active) onFinished()
                            },
                        ) {
                            Text(
                                stringResource(R.string.deletion_force_clear_action),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    },
                )
            }
            Text(
                stringResource(R.string.deletion_fallsoft_retained),
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                stringResource(R.string.deletion_completed_copies_note),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
