package co.fallsoft.vipi.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.MarkChatRead
import androidx.compose.material.icons.outlined.MarkChatUnread
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.groups.GroupPreferences
import co.fallsoft.vipi.groups.GroupsSession
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal data class InboxControlStripState(
    val showStrip: Boolean,
    val selectMode: Boolean,
    val hasMainRows: Boolean,
    val filterMode: InboxFilterMode,
    val hasNoAccountChats: Boolean = false,
    val noAccountOnly: Boolean = false,
    val visibleRows: List<InboxEntry>,
    val selectedKeys: Set<String>,
    val selectedCount: Int,
)

@Composable
internal fun InboxControlStripSlot(
    state: InboxControlStripState,
    onFilterChange: (InboxFilterMode) -> Unit,
    onNoAccountOnlyChange: (Boolean) -> Unit = {},
    onEnterSelect: () -> Unit,
    onSelectedKeysChange: (Set<String>) -> Unit,
    onDone: () -> Unit,
) {
    if (!state.showStrip) return
    if (state.selectMode) {
        InboxSelectionHeaderSlot(
            visibleRows = state.visibleRows,
            selectedKeys = state.selectedKeys,
            selectedCount = state.selectedCount,
            onSelectedKeysChange = onSelectedKeysChange,
            onDone = onDone,
        )
    } else if (state.hasMainRows) {
        InboxFilterStripAndSelect(
            filter = state.filterMode,
            hasNoAccountChats = state.hasNoAccountChats,
            noAccountOnly = state.noAccountOnly,
            onFilterChange = {
                onNoAccountOnlyChange(false)
                onFilterChange(it)
            },
            onNoAccountOnlyChange = onNoAccountOnlyChange,
            onEnterSelect = onEnterSelect,
        )
    }
}

@Composable
internal fun InboxSelectionHeaderSlot(
    visibleRows: List<InboxEntry>,
    selectedKeys: Set<String>,
    selectedCount: Int,
    onSelectedKeysChange: (Set<String>) -> Unit,
    onDone: () -> Unit,
) {
    val allVisibleSelected = visibleRows.isNotEmpty() && visibleRows.all { it.key in selectedKeys }
    InboxSelectionHeaderBar(
        selectedCount = selectedCount,
        allVisibleSelected = allVisibleSelected,
        onToggleSelectAll = {
            onSelectedKeysChange(
                if (allVisibleSelected) emptySet()
                else visibleRows.mapTo(LinkedHashSet()) { it.key }
            )
        },
        onDone = onDone,
    )
}

internal data class InboxBulkBarState(
    val selectedCount: Int,
    val isArchivedList: Boolean,
    val allMuted: Boolean,
    val allUnread: Boolean,
    val anyPinned: Boolean = false,
    val hasDirectPeers: Boolean = false,
    val busy: Boolean = false,
)

internal data class InboxManagedBulkCallbacks(
    val onBusyChange: (Boolean) -> Unit,
    val onSelectionCleared: () -> Unit,
    val onDeleteRequest: () -> Unit,
    val onBlockRequest: () -> Unit = {},
    val onActionError: (String) -> Unit = {},
)

@Composable
internal fun InboxManagedBulkBar(
    chat: ChatSession,
    groups: GroupsSession?,
    activeSelected: List<InboxEntry>,
    directPrefs: Map<UUID, ChatListPrefs>,
    groupPrefs: Map<UUID, GroupPreferences>,
    isArchivedList: Boolean,
    busy: Boolean,
    callbacks: InboxManagedBulkCallbacks,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val allMuted =
        activeSelected.isNotEmpty() &&
            activeSelected.all { resolveInboxRowMeta(it, directPrefs, groupPrefs).muted }
    val allUnread =
        activeSelected.isNotEmpty() &&
            activeSelected.all { resolveInboxRowMeta(it, directPrefs, groupPrefs).showsUnread }
    val anyPinned = activeSelected.any { resolveInboxRowMeta(it, directPrefs, groupPrefs).isPinned }
    val hasDirectPeers = activeSelected.any { it is InboxEntry.Direct }
    val runAction: (suspend () -> Unit) -> Unit = { work ->
        callbacks.onBusyChange(true)
        scope.launch {
            try {
                work()
                callbacks.onSelectionCleared()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                callbacks.onActionError(formatBulkTriageError(context, error))
            } finally {
                callbacks.onBusyChange(false)
            }
        }
    }
    InboxBulkActionBar(
        state =
            InboxBulkBarState(
                selectedCount = activeSelected.size,
                isArchivedList = isArchivedList,
                allMuted = allMuted,
                allUnread = allUnread,
                anyPinned = anyPinned,
                hasDirectPeers = hasDirectPeers,
                busy = busy,
            ),
        onUnpin = { runAction { ChatListActions.unpin(chat, groups, activeSelected) } },
        onArchiveToggle = {
            runAction {
                ChatListActions.setArchived(
                    chat,
                    groups,
                    activeSelected,
                    archived = !isArchivedList,
                )
            }
        },
        onMuteToggle = {
            runAction {
                ChatListActions.setMuted(chat, groups, activeSelected, muted = !allMuted)
            }
        },
        onReadToggle = {
            runAction {
                ChatListActions.setUnread(chat, groups, activeSelected, markUnread = !allUnread)
            }
        },
        onBlock = callbacks.onBlockRequest,
        onDelete = callbacks.onDeleteRequest,
    )
}

@Composable
internal fun InboxFilterStripAndSelect(
    filter: InboxFilterMode,
    hasNoAccountChats: Boolean = false,
    noAccountOnly: Boolean = false,
    onFilterChange: (InboxFilterMode) -> Unit,
    onNoAccountOnlyChange: (Boolean) -> Unit = {},
    onEnterSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .testTag("inbox-filter-strip"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FilterChip(
            selected = !noAccountOnly && filter == InboxFilterMode.ALL,
            onClick = { onFilterChange(InboxFilterMode.ALL) },
            label = { Text(stringResource(R.string.inbox_filter_all), maxLines = 1) },
            modifier = Modifier.testTag("inbox-filter-all"),
        )
        FilterChip(
            selected = !noAccountOnly && filter == InboxFilterMode.UNREAD,
            onClick = { onFilterChange(InboxFilterMode.UNREAD) },
            label = { Text(stringResource(R.string.inbox_filter_unread), maxLines = 1) },
            modifier = Modifier.testTag("inbox-filter-unread"),
        )
        FilterChip(
            selected = !noAccountOnly && filter == InboxFilterMode.GROUPS,
            onClick = { onFilterChange(InboxFilterMode.GROUPS) },
            label = { Text(stringResource(R.string.inbox_filter_groups), maxLines = 1) },
            modifier = Modifier.testTag("inbox-filter-groups"),
        )
        if (hasNoAccountChats) {
            FilterChip(
                selected = noAccountOnly,
                onClick = { onNoAccountOnlyChange(!noAccountOnly) },
                leadingIcon = { NoAccountIndicatorIcon(size = 13.dp) },
                label = { Text(stringResource(R.string.inbox_filter_no_account), maxLines = 1) },
                modifier = Modifier.testTag("inbox-filter-no-account"),
            )
        }
        Spacer(Modifier.weight(1f, fill = false))
        TextButton(
            onClick = onEnterSelect,
            modifier = Modifier.heightIn(min = 48.dp).testTag("inbox-select-toggle"),
        ) {
            Text(stringResource(R.string.inbox_select_action), maxLines = 1)
        }
    }
}

@Composable
internal fun SyncInboxSelectionEffect(
    selectMode: Boolean,
    visibleRows: List<InboxEntry>,
    hasAnyRows: Boolean,
    selectedKeys: Set<String>,
    onSelectedKeysChange: (Set<String>) -> Unit,
    onExitSelect: () -> Unit,
) {
    LaunchedEffect(selectMode, visibleRows, hasAnyRows) {
        if (!selectMode) return@LaunchedEffect
        if (!hasAnyRows) {
            onExitSelect()
            return@LaunchedEffect
        }
        val validKeys = visibleRows.mapTo(HashSet()) { it.key }
        val pruned = selectedKeys.filterTo(LinkedHashSet()) { it in validKeys }
        if (pruned.size != selectedKeys.size) {
            onSelectedKeysChange(pruned)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun InboxSelectionHeaderBar(
    selectedCount: Int,
    allVisibleSelected: Boolean,
    onToggleSelectAll: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fontScale = LocalDensity.current.fontScale
    val selectAllLabel =
        stringResource(
            if (allVisibleSelected) R.string.inbox_deselect_all else R.string.inbox_select_all
        )
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
            .heightIn(min = 48.dp)
            .testTag("inbox-selection-header")
    ) {
        val stacked = fontScale >= 1.3f || maxWidth < 380.dp
        if (stacked) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(R.string.inbox_selected_count, selectedCount),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 4.dp),
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalArrangement = Arrangement.Center,
                ) {
                    TextButton(
                        onClick = onToggleSelectAll,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("inbox-select-all"),
                    ) {
                        Text(selectAllLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    TextButton(
                        onClick = onDone,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("inbox-select-done"),
                    ) {
                        Text(
                            stringResource(R.string.inbox_select_done),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        } else {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    stringResource(R.string.inbox_selected_count, selectedCount),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 4.dp),
                )
                TextButton(
                    onClick = onToggleSelectAll,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("inbox-select-all"),
                ) {
                    Text(selectAllLabel, maxLines = 1)
                }
                TextButton(
                    onClick = onDone,
                    modifier = Modifier.heightIn(min = 48.dp).testTag("inbox-select-done"),
                ) {
                    Text(stringResource(R.string.inbox_select_done), maxLines = 1)
                }
            }
        }
    }
}

@Composable
internal fun ArchivedChatsEntryRow(
    count: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .testTag("inbox-archived-row")
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(
            Icons.Outlined.Archive,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
        )
        Text(
            stringResource(R.string.inbox_archived_row, count),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Icon(
            Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun InboxBulkActionBar(
    state: InboxBulkBarState,
    onUnpin: () -> Unit = {},
    onArchiveToggle: () -> Unit,
    onMuteToggle: () -> Unit,
    onReadToggle: () -> Unit,
    onBlock: () -> Unit = {},
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val enabled = state.selectedCount > 0 && !state.busy
    Surface(
        modifier.fillMaxWidth().testTag("inbox-bulk-bar"),
        tonalElevation = 4.dp,
        shadowElevation = 6.dp,
    ) {
        Row(
            Modifier.fillMaxWidth()
                .navigationBarsPadding()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
        ) {
            if (state.anyPinned) {
                BulkBarActionButton(
                    icon = Icons.Outlined.PushPin,
                    label = stringResource(R.string.inbox_action_unpin),
                    enabled = enabled,
                    tag = "inbox-bulk-unpin",
                    onClick = onUnpin,
                )
            }
            BulkBarActionButton(
                icon =
                    if (state.isArchivedList) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                label =
                    stringResource(
                        if (state.isArchivedList) R.string.inbox_action_unarchive
                        else R.string.inbox_action_archive
                    ),
                enabled = enabled,
                tag = "inbox-bulk-archive",
                onClick = onArchiveToggle,
            )
            BulkBarActionButton(
                icon =
                    if (state.allMuted) Icons.Outlined.NotificationsActive
                    else Icons.Outlined.NotificationsOff,
                label =
                    stringResource(
                        if (state.allMuted) R.string.call_action_unmute
                        else R.string.call_action_mute
                    ),
                enabled = enabled,
                tag = "inbox-bulk-mute",
                onClick = onMuteToggle,
            )
            BulkBarActionButton(
                icon =
                    if (state.allUnread) Icons.Outlined.MarkChatRead
                    else Icons.Outlined.MarkChatUnread,
                label =
                    stringResource(
                        if (state.allUnread) R.string.inbox_action_read_short
                        else R.string.inbox_action_unread_short
                    ),
                enabled = enabled,
                tag = "inbox-bulk-read",
                onClick = onReadToggle,
            )
            if (state.hasDirectPeers) {
                BulkBarActionButton(
                    icon = Icons.Outlined.Block,
                    label = stringResource(R.string.chat_block_action),
                    enabled = enabled,
                    destructive = true,
                    tag = "inbox-bulk-block",
                    onClick = onBlock,
                )
            }
            BulkBarActionButton(
                icon = Icons.Outlined.DeleteOutline,
                label = stringResource(R.string.inbox_action_delete_count, state.selectedCount),
                enabled = enabled,
                destructive = true,
                tag = "inbox-bulk-delete",
                onClick = onDelete,
            )
        }
    }
}

@Composable
private fun BulkBarActionButton(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    tag: String,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val tint =
        when {
            !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            destructive -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.onSurface
        }
    Column(
        Modifier.heightIn(min = 52.dp)
            .testTag(tag)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun InboxDeleteConfirmationDialog(
    entries: List<InboxEntry>,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (entries.isEmpty()) return
    val count = entries.size
    val hasGroups = entries.any { it is InboxGroup }
    val title =
        if (count == 1 && !hasGroups) {
            stringResource(R.string.delete_chat_dialog_title)
        } else {
            stringResource(R.string.inbox_bulk_delete_title, count)
        }
    val detail =
        when {
            count == 1 && !hasGroups -> stringResource(R.string.delete_chat_dialog_detail)
            hasGroups -> stringResource(R.string.inbox_bulk_delete_detail)
            else -> stringResource(R.string.inbox_bulk_delete_dm_detail)
        }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(detail, style = MaterialTheme.typography.bodyMedium) },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.testTag("inbox-confirm-delete")) {
                Text(
                    if (count == 1 && !hasGroups) stringResource(R.string.delete_chat_action)
                    else stringResource(R.string.inbox_action_delete_count, count),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel_action)) }
        },
    )
}

@Composable
internal fun InboxBlockConfirmationDialog(
    entries: List<InboxEntry>,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val directCount = entries.count { it is InboxEntry.Direct }
    if (directCount == 0) return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.inbox_bulk_block_title, directCount)) },
        text = {
            Text(
                stringResource(R.string.inbox_bulk_block_detail),
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm, modifier = Modifier.testTag("inbox-confirm-block")) {
                Text(
                    stringResource(R.string.inbox_action_block_count, directCount),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel_action)) }
        },
    )
}

@Composable
internal fun InboxFilterEmptyRow(filter: InboxFilterMode, noAccountOnly: Boolean = false) {
    val label =
        when {
            noAccountOnly -> R.string.inbox_filter_no_account_empty
            filter == InboxFilterMode.UNREAD -> R.string.inbox_filter_unread_empty
            filter == InboxFilterMode.GROUPS -> R.string.inbox_filter_groups_empty
            else -> R.string.inbox_archived_empty
        }
    Column(
        Modifier.fillMaxWidth().padding(32.dp).testTag("inbox-filter-empty"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            stringResource(label),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun InboxGroupLeaveDialog(
    group: co.fallsoft.vipi.groups.GroupSnapshot,
    soleOwnerBlocked: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.group_leave_confirm_title, group.title)) },
        text = {
            Text(
                stringResource(
                    if (soleOwnerBlocked) R.string.group_leave_transfer_first_detail
                    else R.string.group_leave_confirm_detail
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        confirmButton = {
            if (!soleOwnerBlocked) {
                TextButton(
                    onClick = onConfirm,
                    modifier = Modifier.testTag("inbox-confirm-leave"),
                ) {
                    Text(
                        stringResource(R.string.group_leave_action),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel_action)) }
        },
    )
}
