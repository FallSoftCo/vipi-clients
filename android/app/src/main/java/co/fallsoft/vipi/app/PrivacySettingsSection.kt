package co.fallsoft.vipi.app

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.CustomSoundSettingsSection
import co.fallsoft.vipi.chat.PaymentProfileSettingsSheet
import co.fallsoft.vipi.chat.PeerLearningContextStore
import co.fallsoft.vipi.chat.PeerPaymentProfileStore
import co.fallsoft.vipi.chat.PeerTimezoneStore
import co.fallsoft.vipi.chat.formatPaymentProfileSummary
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.crypto.MessageVault
import co.fallsoft.vipi.media.VoiceCaptionOptInPrefs
import co.fallsoft.vipi.media.VoiceCaptionsOptInDialog
import co.fallsoft.vipi.media.VoiceTranscriptMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Privacy Settings group extracted from [SettingsScreen] owning encrypted E2EE sharing toggles
 * (`Share my practice language with friends`, `Share local time`, and offline voice captions).
 */
@Composable
internal fun PrivacySettingsSection(chat: ChatSession, vault: MessageVault) {
    val context = LocalContext.current
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    val scope = rememberCoroutineScope()
    val writeMutex = remember(vault) { Mutex() }

    var loadDone by remember(vault) { mutableStateOf(false) }
    var shareLanguage by remember(vault) { mutableStateOf(true) }
    var shareLanguageError by remember(vault) { mutableStateOf(false) }

    var shareLocalTime by remember(vault) { mutableStateOf(true) }
    var shareLocalTimeError by remember(vault) { mutableStateOf(false) }

    LaunchedEffect(vault, chat.revision) {
        val (langEnabled, tzEnabled) =
            withContext(Dispatchers.IO) {
                val l = suspendRunCatching {
                    PeerLearningContextStore.isGlobalSharingEnabled(vault)
                }
                    .getOrDefault(true)
                val t = suspendRunCatching {
                    PeerTimezoneStore.isSharingEnabled(vault)
                }
                    .getOrDefault(true)
                l to t
            }
        shareLanguage = langEnabled
        shareLocalTime = tzEnabled
        loadDone = true
    }

    Column(Modifier.fillMaxWidth()) {
        Text(
            stringResource(R.string.settings_privacy),
            style = MaterialTheme.typography.labelLarge,
            color = secondary,
            modifier = Modifier.padding(bottom = 4.dp).semantics { heading() },
        )
        HorizontalDivider()
        PrivacySwitchRow(
            title = stringResource(R.string.settings_share_learning_language),
            checked = shareLanguage,
            enabled = loadDone,
            tag = "settings-share-learning-language",
        ) { value ->
            if (!loadDone) return@PrivacySwitchRow
            val previous = shareLanguage
            shareLanguage = value
            shareLanguageError = false
            scope.launch {
                val saved = writeMutex.withLock {
                    withContext(Dispatchers.IO) {
                        suspendRunCatching {
                            PeerLearningContextStore.setGlobalSharingEnabled(vault, value)
                        }
                            .isSuccess
                    }
                }
                if (saved) chat.bumpRevision()
                else {
                    shareLanguage = previous
                    shareLanguageError = true
                }
            }
        }
        if (shareLanguageError) {
            Text(
                stringResource(R.string.settings_save_failed),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Text(
            stringResource(R.string.settings_share_learning_language_detail),
            style = MaterialTheme.typography.bodySmall,
            color = secondary,
        )

        PrivacySwitchRow(
            title = stringResource(R.string.settings_share_local_time),
            checked = shareLocalTime,
            enabled = loadDone,
            tag = "settings-share-local-time",
        ) { value ->
            if (!loadDone) return@PrivacySwitchRow
            val previous = shareLocalTime
            shareLocalTime = value
            shareLocalTimeError = false
            scope.launch {
                val saved = writeMutex.withLock {
                    withContext(Dispatchers.IO) {
                        suspendRunCatching { PeerTimezoneStore.setSharingEnabled(vault, value) }
                            .isSuccess
                    }
                }
                if (saved) chat.bumpRevision()
                else {
                    shareLocalTime = previous
                    shareLocalTimeError = true
                }
            }
        }
        if (shareLocalTimeError) {
            Text(
                stringResource(R.string.settings_save_failed),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Text(
            stringResource(R.string.settings_share_local_time_detail),
            style = MaterialTheme.typography.bodySmall,
            color = secondary,
        )

        EtiquetteSettingsSection(chat = chat, vault = vault)
        CustomSoundSettingsSection(chat = chat, vault = vault)

        if (Build.VERSION.SDK_INT >= VoiceTranscriptMetadata.ANDROID_FILE_INPUT_MIN_API) {
            val optInStore = remember(context) { VoiceCaptionOptInPrefs.shared(context) }
            val voiceCaptionsEnabled by optInStore.enabled.collectAsState()
            var showVoiceCaptionsWarning by rememberSaveable { mutableStateOf(false) }
            PrivacySwitchRow(
                title = stringResource(R.string.settings_voice_captions),
                checked = voiceCaptionsEnabled,
                tag = "settings-voice-captions",
            ) { enabled ->
                if (enabled) showVoiceCaptionsWarning = true else optInStore.setEnabled(false)
            }
            Text(
                stringResource(R.string.settings_voice_captions_detail),
                style = MaterialTheme.typography.bodySmall,
                color = secondary,
            )
            if (showVoiceCaptionsWarning) {
                VoiceCaptionsOptInDialog(
                    onConfirm = {
                        optInStore.setEnabled(true)
                        showVoiceCaptionsWarning = false
                    },
                    onDismiss = { showVoiceCaptionsWarning = false },
                )
            }
        }

        var showPaymentHandles by rememberSaveable { mutableStateOf(false) }
        val paymentSummary =
            remember(vault, chat.revision, context) {
                formatPaymentProfileSummary(
                    PeerPaymentProfileStore.readOwnConfig(vault),
                    context.resources,
                )
            }
        SettingsAction(
            title = stringResource(R.string.payment_handles_title),
            modifier = Modifier.testTag("settings-payment-handles"),
            value = paymentSummary,
        ) {
            showPaymentHandles = true
        }
        Text(
            stringResource(R.string.payment_handles_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = secondary,
        )
        if (showPaymentHandles) {
            PaymentProfileSettingsSheet(
                vault = vault,
                onChanged = { chat.bumpRevision() },
                onDismiss = { showPaymentHandles = false },
            )
        }
    }
}

@Composable
private fun PrivacySwitchRow(
    title: String,
    checked: Boolean,
    tag: String,
    enabled: Boolean = true,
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
