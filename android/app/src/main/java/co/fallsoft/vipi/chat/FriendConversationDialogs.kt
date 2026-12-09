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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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

    val overlayOpen: Boolean
        get() =
            options ||
                chooseCopy ||
                chooseReport ||
                showSecurityNumber ||
                confirmBlock ||
                reportedMessage != null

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
    scope: CoroutineScope,
) {
    val context = LocalContext.current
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
            messages.map { MessageChoice(it.id.toString(), it.text) },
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
                                onErrorChange(context.getString(R.string.chat_report_received))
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
}
