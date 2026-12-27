package co.fallsoft.vipi.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.groups.GroupInvitation
import co.fallsoft.vipi.groups.GroupsSession
import co.fallsoft.vipi.ui.vipiAnimateItem
import co.fallsoft.vipi.ui.vipiPressScale
import kotlinx.coroutines.launch

/**
 * Resolves a human-friendly inviter label (`Display Name (@handle)`, `Display Name`, or `@handle`)
 * for a pending [GroupInvitation] without touching the network.
 */
internal fun formatGroupInviterLabel(profile: ChatProfile?): String? {
    if (profile == null) return null
    val name = profile.displayName.trim().takeIf { it.isNotEmpty() }
    val handle = profile.username.trim().trimStart('@').takeIf { it.isNotEmpty() }
    return when {
        name != null && handle != null -> "$name (@$handle)"
        name != null -> name
        handle != null -> "@$handle"
        else -> null
    }
}

internal fun shouldShowHomeGroupInvitations(
    hasGroupsSession: Boolean,
    invitationCount: Int,
    searchActive: Boolean,
    isGuest: Boolean,
): Boolean = hasGroupsSession && invitationCount > 0 && !searchActive && !isGuest

/**
 * Warm-paper pending group invitations section rendered directly above the inbox chat rows,
 * matching iOS `HomeGroupInvitationsSection` with inviter identity and Accept / Decline actions.
 */
internal fun LazyListScope.homeGroupInvitationsSection(
    groups: GroupsSession?,
    contacts: Map<java.util.UUID, ChatProfile>,
    searchActive: Boolean,
    isGuest: Boolean,
    motionEnabled: Boolean,
) {
    if (
        groups == null ||
            !shouldShowHomeGroupInvitations(true, groups.invitations.size, searchActive, isGuest)
    ) {
        return
    }
    item(key = "home-group-invitations-header") {
        Text(
            stringResource(R.string.groups_invitations_heading),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier =
                vipiAnimateItem(
                    motionEnabled,
                    Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                ),
        )
    }
    groups.notice?.let { notice ->
        item(key = "home-group-invitations-notice") {
            GroupInvitationsNoticeCard(
                notice = notice,
                onRetry = { groups.refresh() },
                modifier =
                    vipiAnimateItem(
                        motionEnabled,
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    ),
            )
        }
    }
    items(groups.invitations, key = { "home-group-invite:${it.id}" }) { invitation ->
        HomeGroupInvitationCard(
            invitation = invitation,
            inviterLabel = formatGroupInviterLabel(contacts[invitation.invitedBy]),
            busy = groups.busy,
            motionEnabled = motionEnabled,
            onAccept = { groups.answer(invitation, accept = true) },
            onDecline = { groups.answer(invitation, accept = false) },
            modifier =
                vipiAnimateItem(
                    motionEnabled,
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                ),
        )
    }
}

@Composable
private fun GroupInvitationsNoticeCard(
    notice: String,
    onRetry: suspend () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    Surface(
        modifier = modifier.testTag("home-group-invite-notice"),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f)),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                notice,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
            )
            TextButton(
                onClick = { scope.launch { onRetry() } },
                modifier = Modifier.heightIn(min = 44.dp).testTag("home-group-invite-retry"),
            ) {
                Text(stringResource(R.string.try_again))
            }
        }
    }
}

@Composable
private fun HomeGroupInvitationCard(
    invitation: GroupInvitation,
    inviterLabel: String?,
    busy: Boolean,
    motionEnabled: Boolean,
    onAccept: suspend () -> Unit,
    onDecline: suspend () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val joinInteraction = remember { MutableInteractionSource() }
    val idSuffix = invitation.id.toString().lowercase()
    Surface(
        modifier = modifier.testTag("home-group-invitation-$idSuffix"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                invitation.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            inviterLabel?.let { label ->
                Text(
                    stringResource(R.string.groups_invited_by_label, label),
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text(
                stringResource(R.string.groups_invitation_detail),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { scope.launch { onAccept() } },
                    enabled = !busy,
                    interactionSource = joinInteraction,
                    modifier =
                        Modifier.heightIn(min = 44.dp)
                            .testTag("home-group-invite-join-$idSuffix")
                            .vipiPressScale(
                                joinInteraction,
                                enabled = !busy,
                                motionEnabled = motionEnabled,
                            ),
                ) {
                    Text(stringResource(R.string.group_field_join))
                }
                OutlinedButton(
                    onClick = { scope.launch { onDecline() } },
                    enabled = !busy,
                    modifier =
                        Modifier.heightIn(min = 44.dp)
                            .testTag("home-group-invite-decline-$idSuffix"),
                ) {
                    Text(stringResource(R.string.group_field_decline))
                }
            }
        }
    }
}
