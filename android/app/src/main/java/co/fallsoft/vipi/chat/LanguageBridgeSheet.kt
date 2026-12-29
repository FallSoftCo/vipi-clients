package co.fallsoft.vipi.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.languageName
import co.fallsoft.vipi.immersion.translationCodes
import co.fallsoft.vipi.ui.vipiPalette
import java.util.Locale

internal data class LanguageBridgeSharingControls(
    val globalSharingEnabled: Boolean,
    val chatSharingEnabled: Boolean,
    val onToggleChatSharing: (Boolean) -> Unit,
    val allowGentleRecasts: Boolean = false,
    val onToggleAllowGentleRecasts: ((Boolean) -> Unit)? = null,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LanguageBridgeSheet(
    peerName: String,
    youKnown: String,
    youPractice: String,
    youMode: ImmersionMode,
    peerContext: LearningContextPayload?,
    sharing: LanguageBridgeSharingControls,
    peerLocalTime: PeerLocalTimeStatus? = null,
    onMatchPeerLanguage: ((String) -> Unit)?,
    mediaCounts: DrawerCountsState? = null,
    onOpenMediaDrawer: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val palette = vipiPalette()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val relationship = classifyLearningRelationship(youKnown, youPractice, peerContext)
    val yourModeLabel = learningModeLabel(context, youMode).orEmpty()
    val yourSummary =
        stringResource(
            R.string.language_bridge_you_summary,
            youKnown.uppercase(Locale.ROOT),
            youPractice.uppercase(Locale.ROOT),
            yourModeLabel,
        )
    val peerPractice = peerContext?.practice
    val peerSummary =
        if (peerPractice != null) {
            val peerModeLabel = learningModeLabel(context, peerContext.mode)
            val peerKnown = peerContext.known
            when {
                peerKnown != null && peerModeLabel != null ->
                    stringResource(
                        R.string.language_bridge_peer_pair_mode,
                        peerKnown.uppercase(Locale.ROOT),
                        peerPractice.uppercase(Locale.ROOT),
                        peerModeLabel,
                    )
                peerKnown != null ->
                    stringResource(
                        R.string.language_bridge_peer_pair,
                        peerKnown.uppercase(Locale.ROOT),
                        peerPractice.uppercase(Locale.ROOT),
                    )
                peerModeLabel != null ->
                    stringResource(
                        R.string.language_bridge_peer_practicing_mode,
                        languageName(peerPractice),
                        peerModeLabel,
                    )
                else ->
                    stringResource(
                        R.string.language_bridge_peer_practicing,
                        languageName(peerPractice),
                    )
            }
        } else {
            stringResource(R.string.language_bridge_peer_unshared)
        }
    val explanation =
        when (relationship) {
            LearningRelationship.TANDEM ->
                stringResource(
                    R.string.language_bridge_explain_tandem,
                    languageName(youPractice),
                    languageName(requireNotNull(peerPractice)),
                    peerName,
                )
            LearningRelationship.SHARED_TARGET ->
                stringResource(R.string.language_bridge_explain_shared, languageName(youPractice))
            LearningRelationship.ONE_WAY ->
                stringResource(
                    R.string.language_bridge_explain_one_way,
                    languageName(youPractice),
                    peerName,
                    languageName(requireNotNull(peerPractice)),
                )
            LearningRelationship.UNSHARED ->
                stringResource(
                    R.string.language_bridge_explain_unshared,
                    languageName(youPractice),
                    peerName,
                )
        }
    val canMatchPeer =
        relationship != LearningRelationship.TANDEM &&
            peerPractice != null &&
            peerPractice != youPractice &&
            peerPractice != youKnown &&
            peerPractice in translationCodes &&
            onMatchPeerLanguage != null

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            Modifier.fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 24.dp)
                .testTag("language-bridge-sheet"),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = stringResource(R.string.language_bridge_title),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
            }
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, palette.separator.copy(alpha = 0.7f)),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    BridgeParticipantRow(
                        label = stringResource(R.string.language_bridge_you_label),
                        summary = yourSummary,
                        accent = true,
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        HorizontalDivider(
                            Modifier.weight(1f),
                            color = palette.separator.copy(alpha = 0.7f),
                        )
                        Icon(
                            imageVector =
                                if (relationship == LearningRelationship.TANDEM)
                                    Icons.Outlined.SwapHoriz
                                else Icons.Outlined.Translate,
                            contentDescription = null,
                            tint = palette.action,
                            modifier = Modifier.size(18.dp),
                        )
                        HorizontalDivider(
                            Modifier.weight(1f),
                            color = palette.separator.copy(alpha = 0.7f),
                        )
                    }
                    BridgeParticipantRow(
                        label = peerName,
                        summary = peerSummary,
                        accent = peerPractice != null,
                    )
                    if (peerContext?.allowGentleRecasts == true) {
                        Text(
                            text = stringResource(R.string.language_bridge_peer_recasts_open),
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.action,
                            modifier = Modifier.testTag("language-bridge-peer-recasts-badge"),
                        )
                    }
                }
            }
            Text(
                text = explanation,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (canMatchPeer) {
                val targetCode = peerPractice
                FilledTonalButton(
                    onClick = {
                        onMatchPeerLanguage(targetCode)
                        onDismiss()
                    },
                    modifier =
                        Modifier.fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("language-bridge-match"),
                ) {
                    Text(
                        stringResource(
                            R.string.language_bridge_match_action,
                            peerName,
                            languageName(targetCode),
                        )
                    )
                }
            }
            if (peerLocalTime != null) {
                LanguageBridgeLocalTimeRow(status = peerLocalTime, peerName = peerName)
            }
            if (onOpenMediaDrawer != null) {
                DrawerSummaryCardRow(
                    title = stringResource(R.string.drawer_title_direct),
                    counts = mediaCounts,
                    isGroup = false,
                    onClick = {
                        onDismiss()
                        onOpenMediaDrawer()
                    },
                    modifier = Modifier.testTag("language-bridge-media-drawer"),
                )
            }
            HorizontalDivider(color = palette.separator.copy(alpha = 0.55f))
            LanguageBridgeSharingSection(peerName = peerName, sharing = sharing)
            Spacer(Modifier.height(2.dp))
        }
    }
}

@Composable
private fun LanguageBridgeSharingSection(
    peerName: String,
    sharing: LanguageBridgeSharingControls,
) {
    val effectiveSharing = sharing.globalSharingEnabled && sharing.chatSharingEnabled
    val toggleDetail =
        when {
            !sharing.globalSharingEnabled ->
                stringResource(R.string.language_bridge_share_global_off_detail)
            sharing.chatSharingEnabled ->
                stringResource(R.string.language_bridge_share_on_detail, peerName)
            else -> stringResource(R.string.language_bridge_share_paused_detail, peerName)
        }
    Row(
        Modifier.fillMaxWidth()
            .testTag("language-bridge-share-toggle")
            .toggleable(
                value = effectiveSharing,
                enabled = sharing.globalSharingEnabled,
                role = Role.Switch,
                onValueChange = sharing.onToggleChatSharing,
            )
            .heightIn(min = 52.dp)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = stringResource(R.string.language_bridge_share_toggle),
                style = MaterialTheme.typography.bodyLarge,
                color =
                    if (sharing.globalSharingEnabled) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            )
            Text(
                text = toggleDetail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = effectiveSharing,
            onCheckedChange = null,
            enabled = sharing.globalSharingEnabled,
        )
    }
    val onToggleRecasts = sharing.onToggleAllowGentleRecasts
    if (onToggleRecasts != null) {
        val effectiveRecasts = effectiveSharing && sharing.allowGentleRecasts
        val recastsDetail =
            if (effectiveSharing) {
                stringResource(R.string.language_bridge_recasts_detail, peerName)
            } else {
                stringResource(R.string.language_bridge_recasts_disabled_detail)
            }
        Row(
            Modifier.fillMaxWidth()
                .testTag("language-bridge-recasts-toggle")
                .toggleable(
                    value = effectiveRecasts,
                    enabled = effectiveSharing,
                    role = Role.Switch,
                    onValueChange = onToggleRecasts,
                )
                .heightIn(min = 52.dp)
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.language_bridge_recasts_toggle),
                    style = MaterialTheme.typography.bodyLarge,
                    color =
                        if (effectiveSharing) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                )
                Text(
                    text = recastsDetail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = effectiveRecasts,
                onCheckedChange = null,
                enabled = effectiveSharing,
            )
        }
    }
}

@Composable
private fun BridgeParticipantRow(label: String, summary: String, accent: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = summary,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Medium,
            color =
                if (accent) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
