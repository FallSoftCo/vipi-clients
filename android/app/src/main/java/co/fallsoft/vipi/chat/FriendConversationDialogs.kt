package co.fallsoft.vipi.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.crypto.SecurityNumberSheet
import co.fallsoft.vipi.immersion.ChatGesturesGuideDialog
import co.fallsoft.vipi.immersion.ChatGesturesGuideStore
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
internal fun FriendConversationDialogs(
    chat: ChatSession,
    peer: UUID,
    messages: List<ChatItem>,
    blocked: Boolean,
    showGesturesGuide: Boolean,
    onDismissGesturesGuide: () -> Unit,
    showSecurityNumber: Boolean,
    onDismissSecurityNumber: () -> Unit,
    chooseCopy: Boolean,
    onDismissCopy: () -> Unit,
    chooseReport: Boolean,
    onSelectReportMessage: (ChatItem) -> Unit,
    onDismissChooseReport: () -> Unit,
    reportedMessage: ChatItem?,
    reportReason: String,
    onReportReasonChange: (String) -> Unit,
    reporting: Boolean,
    onReportingChange: (Boolean) -> Unit,
    onDismissReportedMessage: () -> Unit,
    confirmBlock: Boolean,
    onDismissConfirmBlock: () -> Unit,
    onBlockBusyChange: (Boolean) -> Unit,
    onErrorChange: (String?) -> Unit,
    onRefresh: () -> Unit,
    scope: CoroutineScope,
) {
    val context = LocalContext.current
    if (showGesturesGuide)
        ChatGesturesGuideDialog {
            ChatGesturesGuideStore.dismiss(chat.streakVault)
            onDismissGesturesGuide()
        }
    if (showSecurityNumber) SecurityNumberSheet(chat, peer, dismiss = onDismissSecurityNumber)
    if (chooseCopy)
        MessageOriginalChooser(
            messages.map { MessageChoice(it.id.toString(), it.text) },
            dismiss = onDismissCopy,
        )
    if (chooseReport)
        MessageReportChooser(
            messages
                .filter { !it.outgoing && it.state != "imported" }
                .map { MessageChoice(it.id.toString(), it.text) },
            select = { id -> onSelectReportMessage(messages.single { it.id.toString() == id }) },
            dismiss = onDismissChooseReport,
        )
    reportedMessage?.let { selected ->
        AlertDialog(
            onDismissRequest = { if (!reporting) onDismissReportedMessage() },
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
                                    reportReason == code,
                                    onClick = { onReportReasonChange(code) },
                                    enabled =
                                        !reporting && (savedReason == null || savedReason == code),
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
                    enabled = !reporting && reportReason.isNotEmpty(),
                    onClick = {
                        onReportingChange(true)
                        scope.launch {
                            try {
                                chat.report(selected, reportReason)
                                onDismissReportedMessage()
                                onErrorChange(context.getString(R.string.chat_report_received))
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                onErrorChange(context.getString(R.string.chat_report_unconfirmed))
                            } finally {
                                onReportingChange(false)
                            }
                        }
                    },
                ) {
                    Text(
                        if (reporting) stringResource(R.string.chat_sending_status)
                        else stringResource(R.string.report_send_action)
                    )
                }
            },
            dismissButton = {
                TextButton(enabled = !reporting, onClick = onDismissReportedMessage) {
                    Text(stringResource(R.string.cancel_action))
                }
            },
        )
    }
    if (confirmBlock)
        AlertDialog(
            onDismissRequest = onDismissConfirmBlock,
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
                TextButton(onClick = onDismissConfirmBlock) {
                    Text(stringResource(R.string.cancel_action))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val desired = !blocked
                        onDismissConfirmBlock()
                        onBlockBusyChange(true)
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
                                onBlockBusyChange(false)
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
}
