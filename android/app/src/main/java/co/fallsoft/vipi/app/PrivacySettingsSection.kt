package co.fallsoft.vipi.app

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import co.fallsoft.vipi.ui.vipiPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Tactile card-based Privacy & Encrypted Sharing studio owning E2EE sharing toggles (`Share my
 * practice language with friends`, `Share local time`, offline voice captions, payment handles, and
 * optionally inline [EtiquetteSettingsSection] / [CustomSoundSettingsSection]).
 */
@Composable
internal fun PrivacySettingsSection(
    chat: ChatSession,
    vault: MessageVault,
    includeEtiquette: Boolean = true,
    includeCustomSounds: Boolean = true,
) {
    val context = LocalContext.current
    val palette = vipiPalette()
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

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier =
                    Modifier.size(28.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(palette.practiceFill),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.Shield,
                    contentDescription = null,
                    tint = palette.practiceInk,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                stringResource(R.string.settings_privacy),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = palette.ink,
                modifier = Modifier.semantics { heading() },
            )
        }

        PrivacyToggleCard(
            icon = Icons.Outlined.Translate,
            accent = palette.action,
            title = stringResource(R.string.settings_share_learning_language),
            subtitle = stringResource(R.string.settings_share_learning_language_detail),
            checked = shareLanguage,
            enabled = loadDone,
            tag = "settings-share-learning-language",
            errorMessage =
                if (shareLanguageError) stringResource(R.string.settings_save_failed) else null,
        ) { value ->
            if (!loadDone) return@PrivacyToggleCard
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

        PrivacyToggleCard(
            icon = Icons.Outlined.Schedule,
            accent = Color(0xFFE08C79),
            title = stringResource(R.string.settings_share_local_time),
            subtitle = stringResource(R.string.settings_share_local_time_detail),
            checked = shareLocalTime,
            enabled = loadDone,
            tag = "settings-share-local-time",
            errorMessage =
                if (shareLocalTimeError) stringResource(R.string.settings_save_failed) else null,
        ) { value ->
            if (!loadDone) return@PrivacyToggleCard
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

        if (includeEtiquette) {
            EtiquetteSettingsSection(
                chat = chat,
                vault = vault,
                meStore = co.fallsoft.vipi.mebot.MeSpaceStore.activeInstanceOrNull(),
            )
        }

        if (includeCustomSounds) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.separator),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                    CustomSoundSettingsSection(chat = chat, vault = vault)
                }
            }
        }

        if (Build.VERSION.SDK_INT >= VoiceTranscriptMetadata.ANDROID_FILE_INPUT_MIN_API) {
            val optInStore = remember(context) { VoiceCaptionOptInPrefs.shared(context) }
            val voiceCaptionsEnabled by optInStore.enabled.collectAsState()
            var showVoiceCaptionsWarning by rememberSaveable { mutableStateOf(false) }
            PrivacyToggleCard(
                icon = Icons.Outlined.GraphicEq,
                accent = palette.read,
                title = stringResource(R.string.settings_voice_captions),
                subtitle = stringResource(R.string.settings_voice_captions_detail),
                checked = voiceCaptionsEnabled,
                enabled = true,
                tag = "settings-voice-captions",
            ) { enabled ->
                if (enabled) showVoiceCaptionsWarning = true else optInStore.setEnabled(false)
            }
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

        PaymentHandlesCard(chat = chat, vault = vault)
    }
}

@Composable
private fun PaymentHandlesCard(chat: ChatSession, vault: MessageVault) {
    val context = LocalContext.current
    val palette = vipiPalette()
    var showPaymentHandles by rememberSaveable { mutableStateOf(false) }
    val paymentSummary =
        remember(vault, chat.revision, context) {
            formatPaymentProfileSummary(
                PeerPaymentProfileStore.readOwnConfig(vault),
                context.resources,
            )
        }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = palette.surface,
        border = BorderStroke(1.dp, palette.separator),
        modifier =
            Modifier.fillMaxWidth().testTag("settings-payment-handles").clickable(
                role = Role.Button
            ) {
                showPaymentHandles = true
            },
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier =
                    Modifier.size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFFF6B756).copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Outlined.Payments,
                    contentDescription = null,
                    tint = palette.ink,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(R.string.payment_handles_title),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = palette.ink,
                )
                Text(
                    stringResource(R.string.payment_handles_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.secondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Surface(shape = RoundedCornerShape(10.dp), color = palette.subdued) {
                Text(
                    paymentSummary,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.secondary,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Icon(
                Icons.AutoMirrored.Outlined.ArrowForward,
                contentDescription = null,
                tint = palette.secondary,
                modifier = Modifier.size(16.dp),
            )
        }
    }
    if (showPaymentHandles) {
        PaymentProfileSettingsSheet(
            vault = vault,
            onChanged = { chat.bumpRevision() },
            onDismiss = { showPaymentHandles = false },
        )
    }
}

@Composable
private fun PrivacyToggleCard(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    tag: String,
    errorMessage: String? = null,
    onChange: (Boolean) -> Unit,
) {
    val palette = vipiPalette()
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (checked) accent.copy(alpha = 0.08f) else palette.surface,
        border = BorderStroke(1.dp, if (checked) accent.copy(alpha = 0.38f) else palette.separator),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth()
                    .testTag(tag)
                    .toggleable(
                        checked,
                        enabled = enabled,
                        role = Role.Switch,
                        onValueChange = onChange,
                    )
                    .heightIn(min = 60.dp)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier =
                        Modifier.size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(accent.copy(alpha = 0.20f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, null, tint = palette.ink, modifier = Modifier.size(20.dp))
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = palette.ink,
                    )
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.secondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Switch(checked, onCheckedChange = null, enabled = enabled)
            }
            if (errorMessage != null) {
                Text(
                    errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.failed,
                    modifier = Modifier.padding(start = 64.dp, end = 14.dp, bottom = 10.dp),
                )
            }
        }
    }
}
