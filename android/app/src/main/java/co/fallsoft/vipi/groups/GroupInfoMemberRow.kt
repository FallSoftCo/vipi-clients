package co.fallsoft.vipi.groups

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ContactAvatar
import co.fallsoft.vipi.chat.LearningContextPayload
import co.fallsoft.vipi.ui.vipiDestructiveTextColor

internal const val GROUP_INFO_INITIAL_VISIBLE_MEMBERS = 10

internal data class GroupMemberRowActions(
    val onReviewIdentity: () -> Unit,
    val onReport: () -> Unit,
    val onBlock: () -> Unit,
    val onApprove: () -> Unit,
    val onToggleAdmin: () -> Unit,
    val onTransferOwnership: () -> Unit,
    val onRemove: () -> Unit,
    val onResync: (() -> Unit)? = null,
)

/**
 * Compact single-line group roster row (~64dp tall) replacing giant multi-button cards so
 * 200-member groups remain scannable and Invite / Leave controls stay reachable.
 */
@Composable
internal fun GroupInfoMemberRow(
    member: GroupMember,
    isSelf: Boolean,
    needsApproval: Boolean,
    canManageRoles: Boolean,
    canRemove: Boolean,
    isBlocked: Boolean,
    blockBusy: Boolean,
    learningContext: LearningContextPayload?,
    actions: GroupMemberRowActions,
) {
    val memberKey = member.id.toString().lowercase()
    var menuOpen by remember(member.id) { mutableStateOf(false) }
    val destructiveColor = vipiDestructiveTextColor()

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
        modifier = Modifier.fillMaxWidth().testTag("group-member-row-$memberKey"),
    ) {
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ContactAvatar(member.name, member.id, 40.dp)
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text =
                            if (isSelf)
                                stringResource(R.string.group_member_self_suffix, member.name)
                            else member.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (member.role != GroupRole.MEMBER) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Text(
                                text = member.role.localizedLabel(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                    if (needsApproval) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                        ) {
                            Text(
                                text = stringResource(R.string.group_member_needs_approval_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                Text(
                    text = "@${member.username}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                GroupMemberLanguageTag(payload = learningContext, memberId = memberKey)
            }
            if (!isSelf) {
                Box {
                    IconButton(
                        onClick = { menuOpen = true },
                        modifier = Modifier.testTag("group-member-actions-$memberKey"),
                    ) {
                        Icon(
                            Icons.Outlined.MoreVert,
                            contentDescription = stringResource(R.string.group_member_actions_desc),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.group_encryption_details)) },
                            onClick = {
                                menuOpen = false
                                actions.onReviewIdentity()
                            },
                        )
                        actions.onResync?.let { resync ->
                            DropdownMenuItem(
                                text = {
                                    Text(stringResource(R.string.group_resync_encryption_action))
                                },
                                modifier = Modifier.testTag("group-member-resync-$memberKey"),
                                onClick = {
                                    menuOpen = false
                                    resync()
                                },
                            )
                        }
                        if (needsApproval) {
                            DropdownMenuItem(
                                text = {
                                    Text(stringResource(R.string.group_approve_person_action))
                                },
                                onClick = {
                                    menuOpen = false
                                    actions.onApprove()
                                },
                            )
                        }
                        if (canManageRoles) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (member.role == GroupRole.ADMIN)
                                            stringResource(R.string.group_remove_admin_action)
                                        else stringResource(R.string.group_make_admin_action)
                                    )
                                },
                                onClick = {
                                    menuOpen = false
                                    actions.onToggleAdmin()
                                },
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(stringResource(R.string.group_transfer_ownership_action))
                                },
                                onClick = {
                                    menuOpen = false
                                    actions.onTransferOwnership()
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.group_member_report_action)) },
                            modifier = Modifier.testTag("group-member-report-$memberKey"),
                            onClick = {
                                menuOpen = false
                                actions.onReport()
                            },
                        )
                        if (!isBlocked) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(R.string.chat_block_action),
                                        color = destructiveColor,
                                    )
                                },
                                enabled = !blockBusy,
                                modifier = Modifier.testTag("group-member-block-$memberKey"),
                                onClick = {
                                    menuOpen = false
                                    actions.onBlock()
                                },
                            )
                        }
                        if (canRemove) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(R.string.group_remove_from_group_action),
                                        color = destructiveColor,
                                    )
                                },
                                onClick = {
                                    menuOpen = false
                                    actions.onRemove()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun GroupRole.localizedLabel(): String =
    when (this) {
        GroupRole.OWNER -> stringResource(R.string.group_role_owner)
        GroupRole.ADMIN -> stringResource(R.string.group_role_admin)
        GroupRole.MEMBER -> stringResource(R.string.group_role_member)
    }
