package co.fallsoft.vipi.groups

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Report
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ChatSession
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Pure group-safety filtering helpers shared by GroupConversationScreen, GroupInfoScreen, and
 * tests.
 */
internal object GroupSafetyFilter {
    fun visibleMessages(
        messages: List<GroupMessage>,
        blockedPeers: Set<UUID>,
    ): List<GroupMessage> =
        if (blockedPeers.isEmpty()) messages else messages.filter { it.sender !in blockedPeers }

    fun visibleHeldMessages(
        held: List<GroupIncoming>,
        blockedPeers: Set<UUID>,
    ): List<GroupIncoming> =
        if (blockedPeers.isEmpty()) held
        else held.filter { it.routed.envelope.sender !in blockedPeers }

    fun reportableMessages(
        messages: List<GroupMessage>,
        account: UUID,
        blockedPeers: Set<UUID>,
    ): List<GroupMessage> = messages.filter {
        it.sender != account &&
            it.delivery == GroupDelivery.RECEIVED &&
            !it.features.isNonTimelineEvent &&
            it.sender !in blockedPeers &&
            it.text.isNotBlank()
    }

    fun shouldAutoplay(
        message: GroupMessage,
        groupID: UUID,
        blockedPeers: Set<UUID>,
    ): Boolean =
        message.group == groupID &&
            message.sender !in blockedPeers &&
            !message.hasMediaOnlyPlaceholder
}

internal data class GroupMemberBlockTarget(val id: UUID, val name: String)

internal data class GroupReportTarget(
    val peer: UUID,
    val peerName: String,
    val message: GroupMessage? = null,
)

@Composable
internal fun GroupMessageOptionsMenu(
    messageID: UUID,
    senderName: String,
    onReportMessage: () -> Unit,
    onReportPerson: () -> Unit,
    onBlock: () -> Unit,
    saved: Boolean = false,
    onToggleSave: (() -> Unit)? = null,
    onRemindMe: (() -> Unit)? = null,
    onPinDecision: (() -> Unit)? = null,
    onOpenGrammar: (() -> Unit)? = null,
) {
    var expanded by remember(messageID) { mutableStateOf(false) }
    Box {
        IconButton(
            onClick = { expanded = true },
            modifier =
                Modifier.size(48.dp)
                    .testTag("group-message-options-${messageID.toString().lowercase()}"),
        ) {
            Icon(
                imageVector = Icons.Outlined.MoreHoriz,
                contentDescription = stringResource(R.string.group_message_options),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            if (onToggleSave != null) {
                DropdownMenuItem(
                    text = {
                        Text(
                            stringResource(
                                if (saved) R.string.message_unsave_action
                                else R.string.message_save_action
                            )
                        )
                    },
                    leadingIcon = {
                        Icon(
                            if (saved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                            contentDescription = null,
                        )
                    },
                    onClick = {
                        expanded = false
                        onToggleSave()
                    },
                )
            }
            if (onRemindMe != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.message_remind_me_action)) },
                    leadingIcon = { Icon(Icons.Outlined.Alarm, contentDescription = null) },
                    onClick = {
                        expanded = false
                        onRemindMe()
                    },
                )
            }
            if (onPinDecision != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.plans_pin_decision_action)) },
                    leadingIcon = { Icon(Icons.Outlined.PushPin, contentDescription = null) },
                    onClick = {
                        expanded = false
                        onPinDecision()
                    },
                )
            }
            if (onOpenGrammar != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.grammar_menu_action)) },
                    leadingIcon = {
                        Icon(Icons.AutoMirrored.Outlined.MenuBook, contentDescription = null)
                    },
                    onClick = {
                        expanded = false
                        onOpenGrammar()
                    },
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.group_report_message_action)) },
                leadingIcon = { Icon(Icons.Outlined.Flag, contentDescription = null) },
                onClick = {
                    expanded = false
                    onReportMessage()
                },
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.group_report_person_action)) },
                leadingIcon = { Icon(Icons.Outlined.Report, contentDescription = null) },
                onClick = {
                    expanded = false
                    onReportPerson()
                },
            )
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(R.string.group_block_sender_action, senderName),
                        color = MaterialTheme.colorScheme.error,
                    )
                },
                leadingIcon = {
                    Icon(
                        Icons.Outlined.Block,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                    )
                },
                onClick = {
                    expanded = false
                    onBlock()
                },
            )
        }
    }
}

@Composable
internal fun GroupMemberBlockDialogs(
    chat: ChatSession,
    session: GroupsSession,
    target: GroupMemberBlockTarget?,
    busy: Boolean,
    onBusyChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onBlocked: () -> Unit,
    scope: CoroutineScope,
    isV2: Boolean = false,
) {
    val context = LocalContext.current
    var blockError by remember { mutableStateOf<String?>(null) }

    target?.let { person ->
        AlertDialog(
            onDismissRequest = { if (!busy) onDismiss() },
            title = { Text(stringResource(R.string.block_person_question, person.name)) },
            text = {
                Text(
                    stringResource(
                        if (isV2) R.string.group_v2_block_detail else R.string.group_block_detail
                    )
                )
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = onDismiss) {
                    Text(stringResource(R.string.cancel_action))
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !busy,
                    onClick = {
                        if (busy) return@TextButton
                        onDismiss()
                        onBusyChange(true)
                        scope.launch {
                            try {
                                chat.setBlocked(true, person.id)
                                session.refresh(silent = true)
                                if (!isV2) onBlocked()
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                blockError = context.getString(R.string.chat_change_unconfirmed)
                            } finally {
                                onBusyChange(false)
                            }
                        }
                    },
                ) {
                    Text(
                        stringResource(R.string.chat_block_action),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
        )
    }

    blockError?.let { message ->
        AlertDialog(
            onDismissRequest = { blockError = null },
            title = { Text(stringResource(R.string.group_block_failed_title)) },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = { blockError = null }) {
                    Text(stringResource(android.R.string.ok))
                }
            },
        )
    }
}

@Composable
internal fun GroupHumanReportDialog(
    chat: ChatSession,
    target: GroupReportTarget,
    onDismiss: () -> Unit,
    onReported: (String) -> Unit,
    scope: CoroutineScope,
) {
    val context = LocalContext.current
    val savedReason =
        remember(target.message?.id) { target.message?.let { chat.groupReportReason(it) } }
    var reason by remember(target, savedReason) { mutableStateOf(savedReason ?: "") }
    var submitting by remember(target) { mutableStateOf(false) }
    var errorNotice by remember(target) { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!submitting) onDismiss() },
        title = {
            Text(
                stringResource(
                    if (target.message != null) R.string.report_dialog_title
                    else R.string.group_report_person_title
                )
            )
        },
        text = {
            Column(
                Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    stringResource(
                        if (target.message != null) R.string.report_dialog_explanation
                        else R.string.group_report_person_explanation
                    )
                )
                Text(target.peerName, style = MaterialTheme.typography.titleSmall)
                target.message?.let { selected ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            selected.text,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier =
                                Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    .testTag("human-report-original"),
                        )
                    }
                }
                listOf(
                        "spam" to R.string.report_spam,
                        "harassment" to R.string.report_harassment,
                        "harmful" to R.string.report_harmful_content,
                        "other" to R.string.report_other,
                    )
                    .forEach { (code, title) ->
                        val optionEnabled =
                            !submitting && (savedReason == null || savedReason == code)
                        Row(
                            Modifier.fillMaxWidth().clickable(enabled = optionEnabled) {
                                reason = code
                            },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = reason == code,
                                onClick = { reason = code },
                                enabled = optionEnabled,
                            )
                            Text(stringResource(title))
                        }
                    }
                if (savedReason != null) {
                    Text(
                        stringResource(R.string.report_retry_dedupe_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                errorNotice?.let { notice ->
                    Text(
                        notice,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("human-report-notice"),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !submitting && reason.isNotEmpty(),
                modifier = Modifier.testTag("human-report-submit"),
                onClick = {
                    submitting = true
                    errorNotice = null
                    scope.launch {
                        try {
                            val selectedMessage = target.message
                            if (selectedMessage != null) {
                                chat.reportGroupMessage(target.peer, selectedMessage, reason)
                            } else {
                                chat.reportPerson(target.peer, reason)
                            }
                            onDismiss()
                            onReported(context.getString(R.string.group_report_received))
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            errorNotice = context.getString(R.string.chat_report_unconfirmed)
                        } finally {
                            submitting = false
                        }
                    }
                },
            ) {
                Text(
                    if (submitting) stringResource(R.string.chat_sending_status)
                    else stringResource(R.string.report_send_action)
                )
            }
        },
        dismissButton = {
            TextButton(enabled = !submitting, onClick = onDismiss) {
                Text(stringResource(R.string.cancel_action))
            }
        },
    )
}
