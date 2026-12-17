package co.fallsoft.vipi.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FrontHand
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupsSession
import co.fallsoft.vipi.immersion.ConversationRef
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Interactive Shared Checklist & Claim List (`"Who's bringing what?"`) sheet (`kind =
 * "checklist"`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SharedChecklistSheet(
    chat: ChatSession,
    vault: VaultStore,
    ref: ConversationRef,
    selfId: UUID,
    checklistId: String?,
    revision: Int,
    author: (UUID) -> String,
    scope: CoroutineScope,
    groupsSession: GroupsSession? = null,
    group: GroupSnapshot? = null,
    onMutated: () -> Unit,
    onError: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var localBump by remember(checklistId) { mutableIntStateOf(0) }
    val wireObj =
        remember(checklistId, revision, localBump, ref) {
            checklistId?.let { VipiCollabStore.get(vault, ref, it) }
        }
    val parsed = remember(wireObj) { wireObj?.let(CollabPlansCodec::parseChecklist) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        if (checklistId == null || wireObj == null || parsed == null) {
            ChecklistCreateContent(
                chat = chat,
                ref = ref,
                selfId = selfId,
                scope = scope,
                groupsSession = groupsSession,
                group = group,
                onCreated = {
                    onMutated()
                    onDismiss()
                },
                onError = onError,
            )
        } else {
            ChecklistDetailContent(
                chat = chat,
                ref = ref,
                selfId = selfId,
                wireObj = wireObj,
                checklist = parsed,
                author = author,
                scope = scope,
                groupsSession = groupsSession,
                group = group,
                onChanged = {
                    localBump++
                    onMutated()
                },
                onError = onError,
            )
        }
    }
}

@Composable
private fun ChecklistCreateContent(
    chat: ChatSession,
    ref: ConversationRef,
    selfId: UUID,
    scope: CoroutineScope,
    groupsSession: GroupsSession?,
    group: GroupSnapshot?,
    onCreated: () -> Unit,
    onError: (String) -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var claimable by remember { mutableStateOf(false) }
    var draftItem by remember { mutableStateOf("") }
    val items = remember { mutableStateListOf<String>() }
    var sending by remember { mutableStateOf(false) }

    fun appendDraftIfPresent() {
        val cleaned = draftItem.trim()
        if (cleaned.isNotEmpty()) {
            items.add(cleaned)
            draftItem = ""
        }
    }

    Column(
        modifier =
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .navigationBarsPadding()
                .testTag("checklist-create-sheet"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            stringResource(R.string.checklist_sheet_create_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = !claimable,
                onClick = { claimable = false },
                label = { Text(stringResource(R.string.checklist_mode_regular)) },
                modifier = Modifier.testTag("checklist-mode-regular"),
            )
            FilterChip(
                selected = claimable,
                onClick = { claimable = true },
                label = { Text(stringResource(R.string.checklist_mode_claimable)) },
                modifier = Modifier.testTag("checklist-mode-claimable"),
            )
        }
        OutlinedTextField(
            value = title,
            onValueChange = { title = it.take(120) },
            label = { Text(stringResource(R.string.checklist_title_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("checklist-title-input"),
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = draftItem,
                onValueChange = { draftItem = it.take(160) },
                placeholder = { Text(stringResource(R.string.checklist_item_hint)) },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = ::appendDraftIfPresent,
                enabled = draftItem.isNotBlank(),
            ) {
                Icon(
                    Icons.Outlined.Add,
                    contentDescription = stringResource(R.string.checklist_add_item_desc),
                )
            }
        }
        items.forEachIndexed { idx, itemText ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "• $itemText",
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyMedium,
                )
                IconButton(onClick = { items.removeAt(idx) }, modifier = Modifier.size(48.dp)) {
                    Icon(
                        Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.checklist_remove_item_desc),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        Button(
            enabled =
                !sending && (title.isNotBlank() || items.isNotEmpty() || draftItem.isNotBlank()),
            onClick = {
                appendDraftIfPresent()
                sending = true
                scope.launch {
                    val prepared = items.map { UUID.randomUUID().toString() to it }
                    val obj =
                        CollabPlansCodec.createChecklist(
                            checklistId = UUID.randomUUID().toString(),
                            title = title,
                            claimable = claimable,
                            initialItems = prepared,
                            actorId = selfId.toString(),
                            nowMs = System.currentTimeMillis(),
                        )
                    val fallback =
                        CollabPlansFormatting.checklistPlainTextFallback(
                            obj.title,
                            claimable,
                            prepared.size,
                        )
                    val ok =
                        CollabPlanDispatcher.sendCollab(
                            chat = chat,
                            ref = ref,
                            obj = obj,
                            fallbackText = fallback,
                            silent = false,
                            groupsSession = groupsSession,
                            group = group,
                            onError = onError,
                        )
                    sending = false
                    if (ok) onCreated()
                }
            },
            modifier = Modifier.fillMaxWidth().testTag("checklist-create-submit"),
        ) {
            Text(stringResource(R.string.checklist_create_action))
        }
        Spacer(Modifier.height(8.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChecklistDetailContent(
    chat: ChatSession,
    ref: ConversationRef,
    selfId: UUID,
    wireObj: CollabWireObject,
    checklist: ChecklistPlanState,
    author: (UUID) -> String,
    scope: CoroutineScope,
    groupsSession: GroupsSession?,
    group: GroupSnapshot?,
    onChanged: () -> Unit,
    onError: (String) -> Unit,
) {
    var newItemText by remember { mutableStateOf("") }
    val selfNorm = selfId.toString().lowercase()

    Column(
        modifier =
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .navigationBarsPadding()
                .testTag("checklist-detail-sheet"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val removeItemDesc = stringResource(R.string.checklist_remove_item_desc)
        val addItemDesc = stringResource(R.string.checklist_add_item_desc)
        Text(
            checklist.title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            checklistProgressLabel(checklist),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (checklist.items.isEmpty()) {
            ChecklistEmptyNotice()
        } else {
            checklist.items.forEach { item ->
                val claimedBySelf = selfNorm in item.claimedBy
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth().testTag("checklist-item-${item.id}"),
                ) {
                    Column(Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Checkbox(
                                checked = item.done,
                                onCheckedChange = { checked ->
                                    scope.launch {
                                        val patch =
                                            CollabPlansCodec.buildToggleChecklistDonePatch(
                                                existing = wireObj,
                                                itemId = item.id,
                                                done = checked,
                                                actorId = selfId.toString(),
                                                nowMs = System.currentTimeMillis(),
                                            )
                                        val statusWord = if (checked) "Checked off" else "Reopened"
                                        if (
                                            CollabPlanDispatcher.sendCollab(
                                                chat,
                                                ref,
                                                patch,
                                                "$statusWord ${item.text} (${checklist.title})",
                                                silent = true,
                                                groupsSession = groupsSession,
                                                group = group,
                                                onError = onError,
                                            )
                                        ) {
                                            onChanged()
                                        }
                                    }
                                },
                            )
                            Text(
                                text = item.text,
                                style = MaterialTheme.typography.bodyMedium,
                                textDecoration =
                                    if (item.done) TextDecoration.LineThrough
                                    else TextDecoration.None,
                                color =
                                    if (item.done) MaterialTheme.colorScheme.onSurfaceVariant
                                    else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        val patch =
                                            CollabPlansCodec.buildDeleteChecklistItemPatch(
                                                existing = wireObj,
                                                itemId = item.id,
                                                actorId = selfId.toString(),
                                                nowMs = System.currentTimeMillis(),
                                            )
                                        if (
                                            CollabPlanDispatcher.sendCollab(
                                                chat,
                                                ref,
                                                patch,
                                                "Removed ${item.text} (${checklist.title})",
                                                silent = true,
                                                groupsSession = groupsSession,
                                                group = group,
                                                onError = onError,
                                            )
                                        ) {
                                            onChanged()
                                        }
                                    }
                                },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    Icons.Outlined.Close,
                                    contentDescription = removeItemDesc,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                        if (checklist.claimable) {
                            FlowRow(
                                modifier = Modifier.padding(start = 12.dp, bottom = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                FilterChip(
                                    selected = claimedBySelf,
                                    onClick = {
                                        scope.launch {
                                            val patch =
                                                CollabPlansCodec.buildToggleChecklistClaimPatch(
                                                    existing = wireObj,
                                                    itemId = item.id,
                                                    actorId = selfId.toString(),
                                                    nowMs = System.currentTimeMillis(),
                                                )
                                            val verb = if (claimedBySelf) "Unclaimed" else "Claimed"
                                            if (
                                                CollabPlanDispatcher.sendCollab(
                                                    chat,
                                                    ref,
                                                    patch,
                                                    "$verb ${item.text} (${checklist.title})",
                                                    silent = true,
                                                    groupsSession = groupsSession,
                                                    group = group,
                                                    onError = onError,
                                                )
                                            ) {
                                                onChanged()
                                            }
                                        }
                                    },
                                    leadingIcon = {
                                        Icon(
                                            if (claimedBySelf) Icons.Outlined.Check
                                            else Icons.Outlined.FrontHand,
                                            null,
                                            Modifier.size(15.dp),
                                        )
                                    },
                                    label = {
                                        Text(
                                            stringResource(
                                                if (claimedBySelf) R.string.checklist_claimed_action
                                                else R.string.checklist_claim_action
                                            )
                                        )
                                    },
                                    modifier = Modifier.testTag("checklist-claim-${item.id}"),
                                )
                                if (item.claimedBy.isNotEmpty()) {
                                    val names =
                                        item.claimedBy.mapNotNull { pidStr ->
                                            runCatching { UUID.fromString(pidStr) }
                                                .getOrNull()
                                                ?.let(author)
                                        }
                                    if (names.isNotEmpty()) {
                                        Text(
                                            names.joinToString(", "),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.align(Alignment.CenterVertically),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        ) {
            OutlinedTextField(
                value = newItemText,
                onValueChange = { newItemText = it.take(160) },
                placeholder = { Text(stringResource(R.string.checklist_item_hint)) },
                singleLine = true,
                modifier = Modifier.weight(1f).testTag("checklist-add-item-input"),
            )
            IconButton(
                enabled = newItemText.isNotBlank(),
                onClick = {
                    val toAdd = newItemText.trim()
                    newItemText = ""
                    val patch =
                        CollabPlansCodec.buildAddChecklistItemPatch(
                            existing = wireObj,
                            itemId = UUID.randomUUID().toString(),
                            text = toAdd,
                            actorId = selfId.toString(),
                            nowMs = System.currentTimeMillis(),
                        )
                    scope.launch {
                        if (
                            CollabPlanDispatcher.sendCollab(
                                chat,
                                ref,
                                patch,
                                "Added $toAdd (${checklist.title})",
                                silent = true,
                                groupsSession = groupsSession,
                                group = group,
                                onError = onError,
                            )
                        ) {
                            onChanged()
                        }
                    }
                },
                modifier = Modifier.testTag("checklist-add-item-button"),
            ) {
                Icon(Icons.Outlined.Add, contentDescription = addItemDesc)
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun ChecklistEmptyNotice() {
    Text(
        stringResource(R.string.checklist_empty),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 8.dp),
    )
}

@Composable
private fun checklistProgressLabel(checklist: ChecklistPlanState): String =
    stringResource(
        R.string.checklist_progress_done,
        checklist.items.count { it.done },
        checklist.items.size,
    )
