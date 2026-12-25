package co.fallsoft.vipi.groups

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.CustomSoundPickerSheet
import co.fallsoft.vipi.chat.CustomSoundSheetScope
import java.util.UUID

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
