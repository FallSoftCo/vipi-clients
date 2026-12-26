package co.fallsoft.vipi.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.crypto.SecurityNumberSheet
import co.fallsoft.vipi.immersion.ChatGesturesGuideDialog
import co.fallsoft.vipi.immersion.ChatGesturesGuideStore
import co.fallsoft.vipi.immersion.ConversationRef
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal class FriendConversationDialogState {
    var options by mutableStateOf(false)
    var confirmBlock by mutableStateOf(false)
    var blockBusy by mutableStateOf(false)
    var chooseReport by mutableStateOf(false)
    var chooseCopy by mutableStateOf(false)
    var copyOriginImeVisible by mutableStateOf(false)
    var copyOriginComposerFocused by mutableStateOf(false)
    var reportedMessage by mutableStateOf<ChatItem?>(null)
    var reportReason by mutableStateOf("")
    var reporting by mutableStateOf(false)
    var showSecurityNumber by mutableStateOf(false)
    var showVoiceHelp by mutableStateOf(false)
    var showGesturesGuide by mutableStateOf(false)
    var showContactProfile by mutableStateOf(false)
    var showMediaDrawer by mutableStateOf(false)
    var showCallMeSheet by mutableStateOf(false)
    var showCustomSoundSheet by mutableStateOf(false)
    var showTabSplitSheet by mutableStateOf(false)
    var splitReceiptDraft by mutableStateOf<ParsedReceipt?>(null)
    val plans = CollabPlanSheetState()

    val overlayOpen: Boolean
        get() =
            options ||
                chooseCopy ||
                chooseReport ||
                showSecurityNumber ||
                showContactProfile ||
                showMediaDrawer ||
                showCallMeSheet ||
                showCustomSoundSheet ||
                showTabSplitSheet ||
                plans.anyOpen ||
                confirmBlock ||
                reportedMessage != null

    fun openTabSplit(receipt: ParsedReceipt? = null) {
        splitReceiptDraft = receipt
        showTabSplitSheet = true
    }

    fun openReport(message: ChatItem) {
        reportedMessage = message
        reportReason = ""
        chooseReport = false
    }
}

@Composable
internal fun FriendConversationDialogs(
    chat: ChatSession,
    peer: UUID,
    messages: List<ChatItem>,
    blocked: Boolean,
    dialogs: FriendConversationDialogState,
    onDismissGesturesGuide: () -> Unit,
    onErrorChange: (String?) -> Unit,
    onRefresh: () -> Unit,
    requestDialogs: MessageRequestDialogState = MessageRequestDialogState(),
    onConversationRemoved: () -> Unit = {},
    remindTarget: MessageReminderTarget? = null,
    onDismissRemind: () -> Unit = {},
    scope: CoroutineScope,
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    if (remindTarget != null) {
        RemindMePresetDialog(
            onSelectPreset = { preset ->
                onDismissRemind()
                scheduleMessageReminderWithFeedback(
                    context = context,
                    accountUserId = chat.userID,
                    vault = chat.streakVault,
                    ref = ConversationRef.Direct(peer),
                    target = remindTarget,
                    preset = preset,
                    locale = locale,
                    onChanged = { chat.bumpRevision() },
                )
            },
            onDismiss = onDismissRemind,
        )
    }
    if (dialogs.showGesturesGuide)
        ChatGesturesGuideDialog {
            ChatGesturesGuideStore.dismiss(chat.streakVault)
            dialogs.showGesturesGuide = false
            onDismissGesturesGuide()
        }
    if (dialogs.showSecurityNumber)
        SecurityNumberSheet(chat, peer, dismiss = { dialogs.showSecurityNumber = false })
    if (dialogs.chooseCopy)
        MessageOriginalChooser(
            messages.asReversed().map { MessageChoice(it.id.toString(), it.text) },
            dismiss = { dialogs.chooseCopy = false },
        )
    if (dialogs.chooseReport)
        MessageReportChooser(
            messages
                .filter { !it.outgoing && it.state != "imported" }
                .map { MessageChoice(it.id.toString(), it.text) },
            select = { id -> dialogs.openReport(messages.single { it.id.toString() == id }) },
            dismiss = { dialogs.chooseReport = false },
        )
    dialogs.reportedMessage?.let { selected ->
        AlertDialog(
            onDismissRequest = { if (!dialogs.reporting) dialogs.reportedMessage = null },
            title = { Text(stringResource(R.string.report_dialog_title)) },
            text = {
                Column(
                    Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(stringResource(R.string.report_dialog_explanation))
                    Text(selected.text, style = MaterialTheme.typography.bodyMedium)
                    val savedReason = chat.reportReason(selected)
                    listOf(
                            "spam" to R.string.report_spam,
                            "harassment" to R.string.report_harassment,
                            "harmful" to R.string.report_harmful_content,
                            "other" to R.string.report_other,
                        )
                        .forEach { (code, title) ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(
                                    dialogs.reportReason == code,
                                    onClick = { dialogs.reportReason = code },
                                    enabled =
                                        !dialogs.reporting &&
                                            (savedReason == null || savedReason == code),
                                )
                                Text(stringResource(title))
                            }
                        }
                    if (savedReason != null)
                        Text(
                            stringResource(R.string.report_retry_dedupe_note),
                            style = MaterialTheme.typography.bodySmall,
                        )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !dialogs.reporting && dialogs.reportReason.isNotEmpty(),
                    onClick = {
                        dialogs.reporting = true
                        scope.launch {
                            try {
                                chat.report(selected, dialogs.reportReason)
                                dialogs.reportedMessage = null
                                onErrorChange(null)
                                android.widget.Toast.makeText(
                                        context,
                                        R.string.chat_report_received,
                                        android.widget.Toast.LENGTH_LONG,
                                    )
                                    .show()
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                onErrorChange(context.getString(R.string.chat_report_unconfirmed))
                            } finally {
                                dialogs.reporting = false
                            }
                        }
                    },
                ) {
                    Text(
                        if (dialogs.reporting) stringResource(R.string.chat_sending_status)
                        else stringResource(R.string.report_send_action)
                    )
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !dialogs.reporting,
                    onClick = { dialogs.reportedMessage = null },
                ) {
                    Text(stringResource(R.string.cancel_action))
                }
            },
        )
    }
    if (dialogs.confirmBlock)
        AlertDialog(
            onDismissRequest = { dialogs.confirmBlock = false },
            title = {
                Text(
                    stringResource(
                        if (blocked) R.string.unblock_person_question
                        else R.string.block_person_question,
                        chat.name(peer),
                    )
                )
            },
            text = {
                Text(
                    if (blocked) stringResource(R.string.chat_unblock_detail)
                    else stringResource(R.string.chat_block_detail)
                )
            },
            dismissButton = {
                TextButton(onClick = { dialogs.confirmBlock = false }) {
                    Text(stringResource(R.string.cancel_action))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val desired = !blocked
                        dialogs.confirmBlock = false
                        dialogs.blockBusy = true
                        scope.launch {
                            try {
                                chat.setBlocked(desired, peer)
                                onErrorChange(null)
                                onRefresh()
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                onErrorChange(context.getString(R.string.chat_change_unconfirmed))
                            } finally {
                                dialogs.blockBusy = false
                            }
                        }
                    }
                ) {
                    Text(
                        if (blocked) stringResource(R.string.chat_unblock_action)
                        else stringResource(R.string.chat_block_action)
                    )
                }
            },
        )
    MessageRequestDialogs(
        chat = chat,
        peer = peer,
        messages = messages,
        state = requestDialogs,
        scope = scope,
        onErrorChange = onErrorChange,
        onConversationRemoved = onConversationRemoved,
    )
}

@Composable
internal fun MessageRequestDialogs(
    chat: ChatSession,
    peer: UUID,
    messages: List<ChatItem>,
    state: MessageRequestDialogState,
    scope: CoroutineScope,
    onErrorChange: (String?) -> Unit,
    onConversationRemoved: () -> Unit,
) {
    val context = LocalContext.current
    if (state.confirmDeleteChat) {
        AlertDialog(
            onDismissRequest = { if (!state.busy) state.confirmDeleteChat = false },
            title = { Text(stringResource(R.string.delete_chat_dialog_title)) },
            text = { Text(stringResource(R.string.delete_chat_dialog_detail)) },
            dismissButton = {
                TextButton(enabled = !state.busy, onClick = { state.confirmDeleteChat = false }) {
                    Text(stringResource(R.string.cancel_action))
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !state.busy,
                    onClick = {
                        state.busy = true
                        scope.launch {
                            try {
                                chat.deleteConversationAsync(peer)
                                state.confirmDeleteChat = false
                                onConversationRemoved()
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                onErrorChange(context.getString(R.string.delete_chat_failed_notice))
                            } finally {
                                state.busy = false
                            }
                        }
                    },
                ) {
                    Text(
                        stringResource(R.string.message_request_delete_action),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
        )
    }
    if (state.confirmDeleteRequest) {
        AlertDialog(
            onDismissRequest = { if (!state.busy) state.confirmDeleteRequest = false },
            title = { Text(stringResource(R.string.message_request_delete_title)) },
            text = { Text(stringResource(R.string.message_request_delete_detail)) },
            dismissButton = {
                TextButton(
                    enabled = !state.busy,
                    onClick = { state.confirmDeleteRequest = false },
                ) {
                    Text(stringResource(R.string.cancel_action))
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !state.busy,
                    onClick = {
                        state.busy = true
                        scope.launch {
                            try {
                                chat.deleteConversationAsync(peer)
                                state.confirmDeleteRequest = false
                                onConversationRemoved()
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                onErrorChange(context.getString(R.string.delete_chat_failed_notice))
                            } finally {
                                state.busy = false
                            }
                        }
                    },
                ) {
                    Text(
                        stringResource(R.string.message_request_delete_action),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
        )
    }
    if (state.confirmBlockRequest) {
        val (reportable, hasIncomingMessage) =
            remember(messages) { resolveMessageRequestReportTarget(messages) }
        val savedReason =
            remember(reportable?.id, state.confirmBlockRequest) {
                reportable?.let(chat::reportReason)
            }
        var alsoReport by remember(peer, state.confirmBlockRequest) { mutableStateOf(false) }
        var reason by
            remember(peer, state.confirmBlockRequest, savedReason) {
                mutableStateOf(savedReason ?: "spam")
            }
        var dialogError by
            remember(peer, state.confirmBlockRequest) { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { if (!state.busy) state.confirmBlockRequest = false },
            title = { Text(stringResource(R.string.block_person_question, chat.name(peer))) },
            text = {
                Column(
                    Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(stringResource(R.string.message_request_block_detail))
                    Text(
                        stringResource(R.string.message_request_block_privacy_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (hasIncomingMessage) {
                        Row(
                            Modifier.fillMaxWidth()
                                .clickable(enabled = !state.busy) {
                                    alsoReport = !alsoReport
                                    dialogError = null
                                }
                                .testTag("message-request-block-report-checkbox"),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = alsoReport,
                                onCheckedChange = {
                                    alsoReport = it
                                    dialogError = null
                                },
                                enabled = !state.busy,
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(stringResource(R.string.message_request_also_report))
                        }
                        if (alsoReport) {
                            Text(
                                stringResource(R.string.report_dialog_explanation),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            MessageRequestReportPreviewCard(reportable)
                            listOf(
                                    "spam" to R.string.report_spam,
                                    "harassment" to R.string.report_harassment,
                                    "harmful" to R.string.report_harmful_content,
                                    "other" to R.string.report_other,
                                )
                                .forEach { (code, title) ->
                                    val optionEnabled =
                                        !state.busy && (savedReason == null || savedReason == code)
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
                        }
                    }
                    if (dialogError != null) {
                        Text(
                            requireNotNull(dialogError),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.testTag("message-request-block-error"),
                        )
                    }
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !state.busy,
                    onClick = { state.confirmBlockRequest = false },
                ) {
                    Text(stringResource(R.string.cancel_action))
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !state.busy,
                    onClick = {
                        state.busy = true
                        dialogError = null
                        scope.launch {
                            try {
                                val effectiveReason = savedReason ?: reason
                                chat.blockAndDeleteMessageRequest(
                                    peer = peer,
                                    reportItem = if (alsoReport) reportable else null,
                                    reportReason = if (alsoReport) effectiveReason else null,
                                )
                                state.confirmBlockRequest = false
                                onErrorChange(null)
                                onConversationRemoved()
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                dialogError = context.getString(R.string.chat_change_unconfirmed)
                            } finally {
                                state.busy = false
                            }
                        }
                    },
                ) {
                    if (state.busy) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Text(
                            stringResource(
                                if (alsoReport && hasIncomingMessage)
                                    R.string.message_request_block_and_report_action
                                else R.string.chat_block_action
                            ),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
        )
    }
}

private fun resolveMessageRequestReportTarget(messages: List<ChatItem>): Pair<ChatItem?, Boolean> {
    val reportable = messages.lastOrNull {
        !it.outgoing && it.state != "imported" && it.text.isNotBlank()
    }
    val hasIncoming = messages.any { !it.outgoing && it.state != "imported" }
    return reportable to hasIncoming
}

@Composable
private fun MessageRequestReportPreviewCard(reportable: ChatItem?) {
    if (reportable == null) return
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            reportable.text,
            style = MaterialTheme.typography.bodySmall,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
        )
    }
}
