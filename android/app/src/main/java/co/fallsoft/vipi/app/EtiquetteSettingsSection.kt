package co.fallsoft.vipi.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.LocalRoutineStore
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.crypto.MessageVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Etiquette & Routine privacy controls surfaced inside [PrivacySettingsSection]:
 * 1. `Share routine availability` (default ON for trusted friends, 30-min rounded, zero custom
 *    labels)
 * 2. `Server quiet window` (default OFF, opt-in 60-min UTC rounded push suppression with
 *    disclosure)
 */
@Composable
internal fun EtiquetteSettingsSection(chat: ChatSession, vault: MessageVault) {
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    val scope = rememberCoroutineScope()
    val writeMutex = remember(vault) { Mutex() }

    var loaded by remember(vault) { mutableStateOf(false) }
    var shareRoutine by remember(vault) { mutableStateOf(true) }
    var serverQuietWindow by remember(vault) { mutableStateOf(false) }
    var saveError by remember(vault) { mutableStateOf(false) }
    var showServerQuietDisclosure by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(vault, chat.revision) {
        val config =
            withContext(Dispatchers.IO) {
                suspendRunCatching { LocalRoutineStore.readConfig(vault) }.getOrNull()
            }
        if (config != null) {
            shareRoutine = config.schedule.shareRoutineHint
            serverQuietWindow = config.schedule.serverQuietWindowEnabled
        }
        loaded = true
    }

    Column(Modifier.fillMaxWidth()) {
        EtiquetteToggleRow(
            title = stringResource(R.string.etiquette_settings_share_routine),
            checked = shareRoutine,
            enabled = loaded,
            tag = "settings-share-routine",
        ) { value ->
            if (!loaded) return@EtiquetteToggleRow
            val previous = shareRoutine
            shareRoutine = value
            saveError = false
            scope.launch {
                val ok = writeMutex.withLock {
                    withContext(Dispatchers.IO) {
                        suspendRunCatching {
                            val current = LocalRoutineStore.readConfig(vault)
                            LocalRoutineStore.saveSchedule(
                                vault,
                                current.schedule.copy(shareRoutineHint = value),
                            )
                        }
                            .isSuccess
                    }
                }
                if (ok) chat.bumpRevision()
                else {
                    shareRoutine = previous
                    saveError = true
                }
            }
        }
        Text(
            stringResource(R.string.etiquette_settings_share_routine_detail),
            style = MaterialTheme.typography.bodySmall,
            color = secondary,
        )

        EtiquetteToggleRow(
            title = stringResource(R.string.etiquette_settings_server_quiet),
            checked = serverQuietWindow,
            enabled = loaded,
            tag = "settings-server-quiet-window",
        ) { value ->
            if (!loaded) return@EtiquetteToggleRow
            if (value) {
                showServerQuietDisclosure = true
            } else {
                val previous = serverQuietWindow
                serverQuietWindow = false
                saveError = false
                scope.launch {
                    val ok = writeMutex.withLock { chat.syncServerQuietWindow(false) }
                    if (!ok) {
                        serverQuietWindow = previous
                        saveError = true
                    }
                }
            }
        }
        Text(
            stringResource(R.string.etiquette_settings_server_quiet_detail),
            style = MaterialTheme.typography.bodySmall,
            color = secondary,
        )
        if (saveError) {
            Text(
                stringResource(R.string.settings_save_failed),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }

    if (showServerQuietDisclosure) {
        AlertDialog(
            onDismissRequest = { showServerQuietDisclosure = false },
            title = { Text(stringResource(R.string.etiquette_server_quiet_disclosure_title)) },
            text = { Text(stringResource(R.string.etiquette_server_quiet_disclosure_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showServerQuietDisclosure = false
                        val previous = serverQuietWindow
                        serverQuietWindow = true
                        saveError = false
                        scope.launch {
                            val ok = writeMutex.withLock { chat.syncServerQuietWindow(true) }
                            if (!ok) {
                                serverQuietWindow = previous
                                saveError = true
                            }
                        }
                    },
                    modifier = Modifier.testTag("settings-server-quiet-confirm"),
                ) {
                    Text(stringResource(R.string.etiquette_server_quiet_disclosure_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showServerQuietDisclosure = false }) {
                    Text(stringResource(R.string.cancel_action))
                }
            },
        )
    }
}

@Composable
private fun EtiquetteToggleRow(
    title: String,
    checked: Boolean,
    tag: String,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth()
            .testTag(tag)
            .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 52.dp)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Switch(checked, onCheckedChange = null, enabled = enabled)
    }
}
