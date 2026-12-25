package co.fallsoft.vipi.groups

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import co.fallsoft.vipi.chat.CustomSoundPickerSheet
import co.fallsoft.vipi.chat.CustomSoundSheetScope
import co.fallsoft.vipi.etiquette.EtiquettePayload
import co.fallsoft.vipi.etiquette.GroupEtiquettePreference
import co.fallsoft.vipi.etiquette.GroupEtiquettePreferenceMode
import java.util.UUID
import kotlinx.coroutines.launch

@Composable
internal fun GroupV2NotificationsCard(
    group: GroupSnapshot,
    session: GroupsSession,
    chat: ChatSession? = null,
) {
    val scope = rememberCoroutineScope()
    GroupPushLevelCard(
        group = group,
        busy = session.busy,
        onSelect = { level -> scope.launch { session.setPushLevel(group, level) } },
        chat = chat,
        onSelectEtiquette = { pref -> scope.launch { session.setGroupEtiquette(group, pref) } },
    )
}

/**
 * Groups v2 notification push-level selector (`All` / `Mentions & Replies` / `Muted`) synced to
 * `PUT /v1/groups/{id}/push-level`.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GroupPushLevelCard(
    group: GroupSnapshot,
    busy: Boolean,
    onSelect: (GroupPushLevel) -> Unit,
    chat: ChatSession? = null,
    onSelectEtiquette: ((GroupEtiquettePreference) -> Unit)? = null,
) {
    val behavior = group.largeRoomBehavior
    var showSoundSheet by rememberSaveable(group.id) { mutableStateOf(false) }
    OutlinedCard(Modifier.fillMaxWidth().testTag("group-push-level-card")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                stringResource(R.string.group_push_level_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                if (behavior.isLargeGroup) stringResource(R.string.group_push_level_large_hint)
                else stringResource(R.string.group_push_level_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                        GroupPushLevel.ALL to R.string.group_push_level_all,
                        GroupPushLevel.MENTIONS to R.string.group_push_level_mentions,
                        GroupPushLevel.MUTED to R.string.group_push_level_muted,
                    )
                    .forEach { (level, labelRes) ->
                        FilterChip(
                            selected = group.pushLevel == level,
                            enabled = !busy,
                            onClick = { if (group.pushLevel != level) onSelect(level) },
                            label = { Text(stringResource(labelRes)) },
                            modifier = Modifier.testTag("group-push-level-${level.wire}"),
                        )
                    }
            }
            if (
                group.isV2 && onSelectEtiquette != null && group.pushLevel != GroupPushLevel.MUTED
            ) {
                GroupEtiquetteModeControls(
                    preference = group.etiquettePreference,
                    busy = busy,
                    onSelect = onSelectEtiquette,
                )
            }
            if (chat?.streakVault != null) {
                TextButton(
                    onClick = { showSoundSheet = true },
                    modifier = Modifier.testTag("group-custom-sound-action"),
                ) {
                    Text(stringResource(R.string.custom_sound_group_button))
                }
            }
        }
    }
    if (showSoundSheet && chat != null) {
        chat.streakVault?.let { vault ->
            CustomSoundPickerSheet(
                chat = chat,
                vault = vault,
                sheetScope = CustomSoundSheetScope.Group(group.id, group.title),
                onDismiss = { showSoundSheet = false },
            )
        }
    }
}

@Composable
private fun GroupEtiquetteModeControls(
    preference: GroupEtiquettePreference,
    busy: Boolean,
    onSelect: (GroupEtiquettePreference) -> Unit,
) {
    var modeMenuOpen by remember { mutableStateOf(false) }
    var windowMenuOpen by remember { mutableStateOf(false) }
    val modeOptions =
        listOf(
            GroupEtiquettePreferenceMode.DEFAULT to R.string.group_etiquette_mode_default,
            GroupEtiquettePreferenceMode.NEXT_OPEN to R.string.group_etiquette_mode_next_open,
            GroupEtiquettePreferenceMode.HOLD_BURST to R.string.group_etiquette_mode_hold_burst,
            GroupEtiquettePreferenceMode.SILENT to R.string.group_etiquette_mode_silent,
        )
    val selectedModeLabel =
        stringResource(
            modeOptions.firstOrNull { it.first == preference.mode }?.second
                ?: R.string.group_etiquette_mode_default
        )

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        HorizontalDivider(
            modifier = Modifier.padding(vertical = 4.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
        )
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier =
                    Modifier.fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(enabled = !busy, role = Role.Button) { modeMenuOpen = true }
                        .padding(vertical = 8.dp)
                        .testTag("group-etiquette-mode-row"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(R.string.group_etiquette_title),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    text = selectedModeLabel,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DropdownMenu(
                expanded = modeMenuOpen && !busy,
                onDismissRequest = { modeMenuOpen = false },
            ) {
                modeOptions.forEach { (mode, labelRes) ->
                    DropdownMenuItem(
                        text = { Text(stringResource(labelRes)) },
                        onClick = {
                            modeMenuOpen = false
                            if (preference.mode != mode) {
                                val nextHold =
                                    if (mode == GroupEtiquettePreferenceMode.HOLD_BURST) {
                                        preference.effectiveBurstHoldSeconds
                                            ?: EtiquettePayload.DEFAULT_BURST_HOLD_SEC
                                    } else {
                                        null
                                    }
                                onSelect(
                                    GroupEtiquettePreference(
                                            mode = mode,
                                            burstHoldSeconds = nextHold,
                                        )
                                        .normalized()
                                )
                            }
                        },
                        modifier = Modifier.testTag("group-etiquette-mode-${mode.wireName}"),
                    )
                }
            }
        }
        if (preference.mode == GroupEtiquettePreferenceMode.HOLD_BURST) {
            val activeHold =
                preference.effectiveBurstHoldSeconds ?: EtiquettePayload.DEFAULT_BURST_HOLD_SEC
            Box(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier =
                        Modifier.fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clickable(enabled = !busy, role = Role.Button) {
                                windowMenuOpen = true
                            }
                            .padding(vertical = 8.dp)
                            .testTag("group-etiquette-burst-row"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.group_etiquette_burst_window_label),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        text = stringResource(R.string.group_etiquette_burst_seconds, activeHold),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                DropdownMenu(
                    expanded = windowMenuOpen && !busy,
                    onDismissRequest = { windowMenuOpen = false },
                ) {
                    GroupEtiquettePreference.PRESET_BURST_HOLD_SECONDS.forEach { seconds ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(R.string.group_etiquette_burst_seconds, seconds)
                                )
                            },
                            onClick = {
                                windowMenuOpen = false
                                if (activeHold != seconds) {
                                    onSelect(
                                        GroupEtiquettePreference(
                                            mode = GroupEtiquettePreferenceMode.HOLD_BURST,
                                            burstHoldSeconds = seconds,
                                        )
                                    )
                                }
                            },
                            modifier = Modifier.testTag("group-etiquette-burst-${seconds}s"),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Admin batch approval card for pending Groups v2 invite-link join requests (`Approve all (N)` +
 * individual `Decline`).
 */
@Composable
internal fun GroupPendingJoinRequestsCard(
    requests: List<GroupJoinRequest>,
    busy: Boolean,
    displayNameFor: (UUID) -> String,
    onApproveAll: (List<UUID>) -> Unit,
    onDecline: (UUID) -> Unit,
) {
    if (requests.isEmpty()) return
    OutlinedCard(Modifier.fillMaxWidth().testTag("group-join-requests-card")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                stringResource(R.string.group_join_requests_title, requests.size),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                stringResource(R.string.group_join_requests_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = {
                    onApproveAll(requests.take(GroupsV2Api.MAX_JOIN_APPROVAL_BATCH).map { it.id })
                },
                enabled = !busy,
                modifier = Modifier.testTag("group-join-requests-approve-all"),
            ) {
                Text(stringResource(R.string.group_join_requests_approve_all, requests.size))
            }
            requests.take(20).forEach { req ->
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        formatJoinRequestLabel(req, displayNameFor(req.userId)),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = { onApproveAll(listOf(req.id)) },
                        enabled = !busy,
                        modifier = Modifier.testTag("group-join-request-approve-${req.id}"),
                    ) {
                        Text(stringResource(R.string.group_approve_person_action))
                    }
                    TextButton(
                        onClick = { onDecline(req.id) },
                        enabled = !busy,
                        modifier = Modifier.testTag("group-join-request-decline-${req.id}"),
                    ) {
                        Text(
                            stringResource(R.string.group_field_decline),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }
}
