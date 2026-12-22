package co.fallsoft.vipi.chat

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.app.VipiModel
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.groups.GroupPreferences
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupsSession
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.vipiAnimateItem
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun rememberInboxGroupData(
    groups: GroupsSession?,
    activeGroups: List<GroupSnapshot>,
): Pair<Map<UUID, Pair<GroupMessage?, Int>>, Map<UUID, GroupPreferences>> {
    var summaries by remember(groups) { mutableStateOf(emptyMap<UUID, Pair<GroupMessage?, Int>>()) }
    LaunchedEffect(groups, activeGroups, groups?.revision) {
        if (groups != null && activeGroups.isNotEmpty()) {
            val startVersion = groups.listPreferencesVersion
            val loaded =
                withContext(Dispatchers.IO) {
                    activeGroups.associate { it.id to groups.store.inboxSummary(it.id) } to
                        groups.store.allPreferences()
                }
            summaries = loaded.first
            groups.replaceListPreferencesIfFresh(loaded.second, startVersion)
        }
    }
    return summaries to groups?.listPreferences.orEmpty()
}

internal class InboxManagementUiState(
    initialFilter: InboxFilterMode = InboxFilterMode.ALL,
    initialShowingArchived: Boolean = false,
) {
    var filterMode by mutableStateOf(initialFilter)
    var noAccountOnly by mutableStateOf(false)
    var showingArchived by mutableStateOf(initialShowingArchived)
    var selectMode by mutableStateOf(false)
    var selectedKeys by mutableStateOf<Set<String>>(emptySet())
    var revealedKey by mutableStateOf<String?>(null)
    var bulkBusy by mutableStateOf(false)
    var pendingDelete by mutableStateOf<List<InboxEntry>>(emptyList())
    var pendingBlock by mutableStateOf<List<InboxEntry>>(emptyList())
    var pendingLeave by mutableStateOf<InboxGroup?>(null)

    fun clearSelection() {
        selectMode = false
        selectedKeys = emptySet()
    }

    fun toggleSelection(key: String) {
        selectedKeys = if (key in selectedKeys) selectedKeys - key else selectedKeys + key
    }
}

@Composable
internal fun rememberInboxManagementUiState(userKey: String?): InboxManagementUiState =
    remember(userKey) { InboxManagementUiState() }

internal fun LazyListScope.inboxManagedRowsSection(
    ctx: InboxRowBindingContext,
    visibleRows: List<InboxEntry>,
    directPrefs: Map<UUID, ChatListPrefs>,
    groupPrefs: Map<UUID, GroupPreferences>,
    searchQuery: String,
    matchedKeys: Set<String>?,
    filterMode: InboxFilterMode,
    noAccountOnly: Boolean = false,
    motionEnabled: Boolean,
) {
    inboxSearchEmptyItem(searchQuery, matchedKeys, visibleRows)
    if (searchQuery.isBlank() && visibleRows.isEmpty()) {
        item("filter-empty") { InboxFilterEmptyRow(filterMode, noAccountOnly) }
    }
    items(visibleRows, key = { it.key }) { row ->
        InboxManagedEntryRow(
            ctx = ctx,
            row = row,
            meta = resolveInboxRowMeta(row, directPrefs, groupPrefs),
            modifier = vipiAnimateItem(motionEnabled),
        )
    }
}

internal data class ArchivedChatsInput(
    val model: VipiModel,
    val chat: ChatSession,
    val groups: GroupsSession?,
    val archivedRows: List<InboxEntry>,
    val directPrefs: Map<UUID, ChatListPrefs>,
    val groupPrefs: Map<UUID, GroupPreferences>,
    val acceptedDirectPeers: Set<UUID>,
    val activeGroupIds: Set<UUID>,
    val streaks: Map<UUID, Int>,
    val groupStreaks: Map<UUID, Int>,
    val motionEnabled: Boolean,
)

/**
 * Dedicated archived chats view hosted inside [ChatsInbox] so navigation and `guestSafeScreens`
 * remain unchanged. Supports unarchive, pin (unarchives + pins within cap), mute, read/unread,
 * delete/leave, and bulk selection.
 */
@Composable
internal fun ArchivedChatsScreen(input: ArchivedChatsInput, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val snackbarHost = remember { SnackbarHostState() }
    val pinLimitMessage = stringResource(R.string.inbox_pin_limit_reached, ChatListRules.MAX_PINNED)
    val ownerSkippedMessage = stringResource(R.string.inbox_bulk_leave_owner_skipped)

    var selectMode by remember { mutableStateOf(false) }
    var selectedKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var revealedKey by remember { mutableStateOf<String?>(null) }
    var bulkBusy by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<List<InboxEntry>>(emptyList()) }
    var pendingBlock by remember { mutableStateOf<List<InboxEntry>>(emptyList()) }
    var pendingLeave by remember { mutableStateOf<InboxGroup?>(null) }

    val activeSelected = pruneAndFilterSelected(input.archivedRows, selectedKeys)
    val clearSelection: () -> Unit = {
        selectMode = false
        selectedKeys = emptySet()
    }
    SyncInboxSelectionEffect(
        selectMode = selectMode,
        visibleRows = input.archivedRows,
        hasAnyRows = input.archivedRows.isNotEmpty(),
        selectedKeys = selectedKeys,
        onSelectedKeysChange = { selectedKeys = it },
        onExitSelect = clearSelection,
    )
    BackHandler { if (selectMode) clearSelection() else onBack() }

    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        Scaffold(
            modifier = Modifier.widthIn(max = 680.dp).fillMaxSize(),
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHost) },
            bottomBar = {
                if (selectMode) {
                    InboxManagedBulkBar(
                        chat = input.chat,
                        groups = input.groups,
                        activeSelected = activeSelected,
                        directPrefs = input.directPrefs,
                        groupPrefs = input.groupPrefs,
                        isArchivedList = true,
                        busy = bulkBusy,
                        callbacks =
                            InboxManagedBulkCallbacks(
                                onBusyChange = { bulkBusy = it },
                                onSelectionCleared = clearSelection,
                                onDeleteRequest = { pendingDelete = activeSelected },
                                onBlockRequest = { pendingBlock = activeSelected },
                                onActionError = { msg ->
                                    scope.launch { snackbarHost.showSnackbar(msg) }
                                },
                            ),
                    )
                }
            },
        ) { insets ->
            Column(Modifier.fillMaxSize().padding(insets)) {
                ArchivedChatsHeader(
                    selectMode = selectMode,
                    hasRows = input.archivedRows.isNotEmpty(),
                    onBack = { if (selectMode) clearSelection() else onBack() },
                    onEnterSelect = {
                        revealedKey = null
                        selectMode = true
                    },
                )
                if (selectMode) {
                    InboxSelectionHeaderSlot(
                        visibleRows = input.archivedRows,
                        selectedKeys = selectedKeys,
                        selectedCount = activeSelected.size,
                        onSelectedKeysChange = { selectedKeys = it },
                        onDone = clearSelection,
                    )
                }
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .65f)
                )
                ArchivedChatsBody(
                    input = input,
                    selectMode = selectMode,
                    selectedKeys = selectedKeys,
                    revealedKey = revealedKey,
                    onRevealedKeyChange = { revealedKey = it },
                    onToggleSelect = { key ->
                        VipiHaptics.selectionTick(view)
                        selectedKeys =
                            if (key in selectedKeys) selectedKeys - key else selectedKeys + key
                    },
                    onPinLimitReached = {
                        VipiHaptics.actionReject(view)
                        scope.launch { snackbarHost.showSnackbar(pinLimitMessage) }
                    },
                    onDeleteRequest = { pendingDelete = listOf(it) },
                    onLeaveGroupRequest = { pendingLeave = it },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            }
        }
    }

    InboxManagedDialogs(
        chat = input.chat,
        groups = input.groups,
        pendingDelete = pendingDelete,
        pendingLeave = pendingLeave,
        pendingBlock = pendingBlock,
        callbacks =
            InboxManagedDialogCallbacks(
                onClearDelete = { pendingDelete = emptyList() },
                onClearLeave = { pendingLeave = null },
                onClearBlock = { pendingBlock = emptyList() },
                onBulkBusyChange = { bulkBusy = it },
                onSelectionCleared = clearSelection,
                onOwnerSkipped = {
                    scope.launch { snackbarHost.showSnackbar(ownerSkippedMessage) }
                },
                onActionError = { msg -> scope.launch { snackbarHost.showSnackbar(msg) } },
            ),
    )
}

@Composable
private fun ArchivedChatsHeader(
    selectMode: Boolean,
    hasRows: Boolean,
    onBack: () -> Unit,
    onEnterSelect: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        IconButton(onClick = onBack, modifier = Modifier.testTag("archived-back")) {
            Icon(
                Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = stringResource(R.string.cancel_action),
            )
        }
        Text(
            stringResource(R.string.inbox_archived_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (hasRows && !selectMode) {
            TextButton(onClick = onEnterSelect, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(stringResource(R.string.inbox_select_action))
            }
        }
    }
}

@Composable
private fun ArchivedChatsBody(
    input: ArchivedChatsInput,
    selectMode: Boolean,
    selectedKeys: Set<String>,
    revealedKey: String?,
    onRevealedKeyChange: (String?) -> Unit,
    onToggleSelect: (String) -> Unit,
    onPinLimitReached: () -> Unit,
    onDeleteRequest: (InboxEntry) -> Unit,
    onLeaveGroupRequest: (InboxGroup) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (input.archivedRows.isEmpty()) {
        Box(modifier.padding(32.dp), contentAlignment = Alignment.Center) {
            Text(
                stringResource(R.string.inbox_archived_empty),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("archived-empty"),
            )
        }
        return
    }
    LazyColumn(modifier.testTag("archived-list")) {
        val rowCtx =
            InboxRowBindingContext(
                model = input.model,
                chat = input.chat,
                groups = input.groups,
                isGuest = false,
                isArchivedList = true,
                acceptedDirectPeers = input.acceptedDirectPeers,
                activeGroupIds = input.activeGroupIds,
                streaks = input.streaks,
                groupStreaks = input.groupStreaks,
                revealedKey = revealedKey,
                onRevealedKeyChange = onRevealedKeyChange,
                selectMode = selectMode,
                selectedKeys = selectedKeys,
                onToggleSelect = onToggleSelect,
                onPinLimitReached = onPinLimitReached,
                onDeleteRequest = onDeleteRequest,
                onLeaveGroupRequest = onLeaveGroupRequest,
            )
        items(input.archivedRows, key = { it.key }) { row ->
            InboxManagedEntryRow(
                ctx = rowCtx,
                row = row,
                meta = resolveInboxRowMeta(row, input.directPrefs, input.groupPrefs),
                modifier = vipiAnimateItem(input.motionEnabled),
            )
        }
    }
}

internal data class InboxRowBindingContext(
    val model: VipiModel,
    val chat: ChatSession,
    val groups: GroupsSession?,
    val isGuest: Boolean,
    val isArchivedList: Boolean,
    val acceptedDirectPeers: Set<UUID>,
    val activeGroupIds: Set<UUID>,
    val streaks: Map<UUID, Int>,
    val groupStreaks: Map<UUID, Int>,
    val revealedKey: String?,
    val onRevealedKeyChange: (String?) -> Unit,
    val selectMode: Boolean,
    val selectedKeys: Set<String>,
    val onToggleSelect: (String) -> Unit,
    val onPinLimitReached: () -> Unit,
    val onDeleteRequest: (InboxEntry) -> Unit,
    val onLeaveGroupRequest: (InboxGroup) -> Unit,
)

@Composable
internal fun InboxManagedEntryRow(
    ctx: InboxRowBindingContext,
    row: InboxEntry,
    meta: InboxRowMeta,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val callbacks =
        InboxRowActionCallbacks(
            onTogglePin =
                if (ctx.isGuest) null
                else {
                    {
                        scope.launch {
                            val result =
                                ChatListActions.togglePin(
                                    chat = ctx.chat,
                                    groups = ctx.groups,
                                    entry = row,
                                    acceptedDirectPeers = ctx.acceptedDirectPeers,
                                    activeGroupIds = ctx.activeGroupIds,
                                )
                            if (result == PinDecision.PIN_LIMIT_REACHED) ctx.onPinLimitReached()
                        }
                    }
                },
            onToggleRead = {
                scope.launch {
                    ChatListActions.setUnread(
                        ctx.chat,
                        ctx.groups,
                        listOf(row),
                        markUnread = !meta.showsUnread,
                    )
                }
            },
            onToggleMute = {
                scope.launch {
                    ChatListActions.setMuted(
                        ctx.chat,
                        ctx.groups,
                        listOf(row),
                        muted = !meta.muted,
                    )
                }
            },
            onToggleArchive =
                if (ctx.isGuest) null
                else {
                    {
                        scope.launch {
                            ChatListActions.setArchived(
                                ctx.chat,
                                ctx.groups,
                                listOf(row),
                                archived = nextArchivedTargetForRow(meta),
                            )
                        }
                    }
                },
            onDeleteOrLeave = {
                if (row is InboxGroup) ctx.onLeaveGroupRequest(row) else ctx.onDeleteRequest(row)
            },
        )
    InboxRowSwipeActions(
        rowKey = row.key,
        isGroup = row is InboxGroup,
        meta = meta,
        revealedKey = ctx.revealedKey,
        onRevealedKeyChange = ctx.onRevealedKeyChange,
        selectionMode = ctx.selectMode,
        actions = callbacks,
        modifier = modifier,
    ) { onLongClick ->
        val onClick: () -> Unit = {
            when {
                ctx.selectMode -> ctx.onToggleSelect(row.key)
                ctx.revealedKey == row.key -> ctx.onRevealedKeyChange(null)
                row is InboxEntry.Direct -> ctx.model.openConversation(row.thread.peer)
                row is InboxGroup -> ctx.model.openInboxGroup(row.group.id)
            }
        }
        when (row) {
            is InboxEntry.Direct ->
                InboxConversationRow(
                    chat = ctx.chat,
                    thread = row.thread,
                    streak = ctx.streaks[row.thread.peer] ?: 0,
                    chrome =
                        InboxRowChrome(
                            pinned = meta.isPinned,
                            muted = meta.muted,
                            archived = meta.archived && !ctx.isArchivedList,
                            manualUnread = meta.manualUnread,
                            selectionMode = ctx.selectMode,
                            selected = row.key in ctx.selectedKeys,
                            isNoAccount = ctx.chat.contacts[row.thread.peer]?.isGuest == true,
                            onLongClick = onLongClick,
                        ),
                    open = onClick,
                )
            is InboxGroup ->
                InboxRow(
                    id = row.group.id,
                    name = row.group.title,
                    unreadCount = row.unread,
                    time = row.latest?.createdAt,
                    streak = ctx.groupStreaks[row.group.id] ?: 0,
                    group = true,
                    open = onClick,
                    chrome =
                        InboxRowChrome(
                            pinned = meta.isPinned,
                            muted = meta.muted,
                            archived = meta.archived && !ctx.isArchivedList,
                            manualUnread = meta.manualUnread,
                            selectionMode = ctx.selectMode,
                            selected = row.key in ctx.selectedKeys,
                            onLongClick = onLongClick,
                        ),
                ) {
                    row.latest?.let { message ->
                        InboxMessagePreview(
                            ctx.chat,
                            ConversationRef.Group(row.group.id),
                            message.renderID,
                            message.text,
                            meta.showsUnread,
                            skipTranslation = message.hasMediaOnlyPlaceholder,
                        )
                    }
                        ?: Text(
                            stringResource(R.string.groups_title),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                }
        }
    }
}

internal data class InboxManagedDialogCallbacks(
    val onClearDelete: () -> Unit,
    val onClearLeave: () -> Unit,
    val onClearBlock: () -> Unit = {},
    val onBulkBusyChange: (Boolean) -> Unit,
    val onSelectionCleared: () -> Unit,
    val onOwnerSkipped: () -> Unit,
    val onActionError: (String) -> Unit = {},
)

@Composable
internal fun InboxManagedDialogs(
    chat: ChatSession,
    groups: GroupsSession?,
    pendingDelete: List<InboxEntry>,
    pendingLeave: InboxGroup?,
    callbacks: InboxManagedDialogCallbacks,
    pendingBlock: List<InboxEntry> = emptyList(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    if (pendingDelete.isNotEmpty()) {
        val targets = pendingDelete
        InboxDeleteConfirmationDialog(
            entries = targets,
            onConfirm = {
                callbacks.onClearDelete()
                callbacks.onBulkBusyChange(true)
                scope.launch {
                    try {
                        val result = ChatListActions.deleteOrLeave(chat, groups, targets)
                        callbacks.onSelectionCleared()
                        if (result.ownerSkippedGroups > 0) callbacks.onOwnerSkipped()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        callbacks.onActionError(formatBulkTriageError(context, error))
                    } finally {
                        callbacks.onBulkBusyChange(false)
                    }
                }
            },
            onDismiss = callbacks.onClearDelete,
        )
    }
    if (pendingBlock.isNotEmpty()) {
        val targets = pendingBlock
        InboxBlockConfirmationDialog(
            entries = targets,
            onConfirm = {
                callbacks.onClearBlock()
                callbacks.onBulkBusyChange(true)
                scope.launch {
                    try {
                        ChatListActions.blockDirectPeers(chat, targets)
                        callbacks.onSelectionCleared()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        callbacks.onActionError(formatBulkTriageError(context, error))
                    } finally {
                        callbacks.onBulkBusyChange(false)
                    }
                }
            },
            onDismiss = callbacks.onClearBlock,
        )
    }
    pendingLeave?.let { target ->
        val account = groups?.account
        val blocked =
            account != null &&
                isGroupSoleOwnerBlockedFromLeave(target.group, account) &&
                groups.isUnbootstrapped(target.group.id) != true
        InboxGroupLeaveDialog(
            group = target.group,
            soleOwnerBlocked = blocked,
            onConfirm = {
                callbacks.onClearLeave()
                scope.launch {
                    try {
                        ChatListActions.deleteOrLeave(chat, groups, listOf(target))
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        callbacks.onActionError(formatBulkTriageError(context, error))
                    }
                }
            },
            onDismiss = callbacks.onClearLeave,
        )
    }
}
