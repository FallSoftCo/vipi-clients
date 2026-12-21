package co.fallsoft.vipi.groups

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.ui.vipiDestructiveTextColor
import kotlinx.coroutines.launch

private fun groupInviteLinkBodyRes(group: GroupSnapshot, activeInstantJoin: Boolean): Int =
    if (group.isV2 && activeInstantJoin) R.string.group_invite_link_body_instant
    else R.string.group_invite_link_body

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun GroupInviteLinkCard(session: GroupsSession, group: GroupSnapshot) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val summary = group.inviteLink
    val localUrl = session.localInviteLinkUrl(group)
    var copied by remember(localUrl) { mutableStateOf(false) }
    var instantJoin by
        remember(group.id, summary?.id, summary?.instantJoin) {
            mutableStateOf(summary?.instantJoin ?: false)
        }
    var pendingResetInstantJoin by remember { mutableStateOf<Boolean?>(null) }
    var confirmReset by remember { mutableStateOf(false) }
    var confirmRevoke by remember { mutableStateOf(false) }

    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(
            Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                stringResource(R.string.group_invite_link_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                stringResource(
                    groupInviteLinkBodyRes(group, summary?.instantJoin ?: instantJoin),
                    group.maxMembers,
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (group.isV2) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            stringResource(R.string.group_invite_link_instant_join_label),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            stringResource(
                                if (summary != null) R.string.group_invite_link_reset_to_change_mode
                                else R.string.group_invite_link_instant_join_detail
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = instantJoin,
                        onCheckedChange = { requested ->
                            if (summary == null) {
                                instantJoin = requested
                            } else {
                                pendingResetInstantJoin = requested
                                confirmReset = true
                            }
                        },
                        enabled = !session.busy,
                        modifier = Modifier.testTag("group-invite-link-instant-join-switch"),
                    )
                }
            }
            if (summary == null) {
                Button(
                    onClick = {
                        scope.launch {
                            session.createOrResetInviteLink(group, instantJoin)?.let { url ->
                                shareGroupInviteLink(context, group.title, url)
                            }
                        }
                    },
                    enabled = !session.busy && group.effectiveMemberCount < group.maxMembers,
                ) {
                    Text(stringResource(R.string.group_invite_link_create))
                }
            } else {
                if (group.isV2) {
                    Text(
                        stringResource(
                            if (summary.instantJoin) R.string.group_invite_link_mode_instant
                            else R.string.group_invite_link_mode_approval
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                if (localUrl != null) {
                    Text(
                        localUrl,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Text(
                        stringResource(R.string.group_invite_link_active_other, summary.useCount),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (copied) {
                    Text(
                        stringResource(R.string.group_invite_link_copied),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (localUrl != null) {
                        Button(
                            onClick = { shareGroupInviteLink(context, group.title, localUrl) },
                            enabled = !session.busy,
                        ) {
                            Text(stringResource(R.string.group_invite_link_share))
                        }
                        OutlinedButton(
                            onClick = {
                                copyGroupInviteLink(context, localUrl)
                                copied = true
                            },
                            enabled = !session.busy,
                        ) {
                            Text(stringResource(R.string.group_invite_link_copy))
                        }
                    } else {
                        Button(
                            onClick = { confirmReset = true },
                            enabled = !session.busy,
                        ) {
                            Text(stringResource(R.string.group_invite_link_reset_and_share))
                        }
                    }
                    if (localUrl != null) {
                        TextButton(
                            onClick = { confirmReset = true },
                            enabled = !session.busy,
                        ) {
                            Text(stringResource(R.string.group_invite_link_reset))
                        }
                    }
                    TextButton(
                        onClick = { confirmRevoke = true },
                        enabled = !session.busy,
                    ) {
                        Text(
                            stringResource(R.string.group_invite_link_revoke),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        }
    }

    if (confirmReset) {
        GroupInviteLinkResetDialog(
            onDismiss = {
                confirmReset = false
                pendingResetInstantJoin = null
            },
            onConfirm = {
                val targetMode = pendingResetInstantJoin ?: instantJoin
                confirmReset = false
                pendingResetInstantJoin = null
                copied = false
                instantJoin = targetMode
                scope.launch {
                    session.createOrResetInviteLink(group, targetMode)?.let { url ->
                        shareGroupInviteLink(context, group.title, url)
                    }
                }
            },
        )
    }

    if (confirmRevoke) {
        AlertDialog(
            onDismissRequest = { confirmRevoke = false },
            title = { Text(stringResource(R.string.group_invite_link_revoke_title)) },
            text = {
                Text(
                    stringResource(R.string.group_invite_link_revoke_detail),
                    style = MaterialTheme.typography.bodyLarge,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmRevoke = false
                        copied = false
                        scope.launch { session.revokeInviteLink(group) }
                    }
                ) {
                    Text(
                        stringResource(R.string.group_invite_link_revoke),
                        color = vipiDestructiveTextColor(),
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmRevoke = false },
                    colors =
                        ButtonDefaults.textButtonColors(
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                ) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun GroupInviteLinkResetDialog(onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.group_invite_link_reset_title)) },
        text = {
            Text(
                stringResource(R.string.group_invite_link_reset_detail),
                style = MaterialTheme.typography.bodyLarge,
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.group_invite_link_reset))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        },
    )
}

internal fun copyGroupInviteLink(context: Context, url: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("Vipi group invite link", url))
}

internal fun shareGroupInviteLink(context: Context, title: String, url: String) {
    val message = context.getString(R.string.group_invite_link_share_message, title, url)
    val intent =
        Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, message)
    context.startActivity(
        Intent.createChooser(intent, context.getString(R.string.group_invite_link_share))
    )
}
