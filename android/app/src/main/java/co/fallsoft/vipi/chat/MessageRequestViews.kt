package co.fallsoft.vipi.chat

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.HideImage
import androidx.compose.material.icons.outlined.MarkEmailUnread
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.VideocamOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.mediaLabel
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

internal class MessageRequestDialogState {
    var confirmDeleteChat by mutableStateOf(false)
    var confirmDeleteRequest by mutableStateOf(false)
    var confirmBlockRequest by mutableStateOf(false)
    var busy by mutableStateOf(false)
    val anyOpen: Boolean
        get() = confirmDeleteChat || confirmDeleteRequest || confirmBlockRequest
}

@Composable
internal fun MessageRequestsBanner(
    chat: ChatSession,
    requests: List<ChatThread>,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    val senderSummary =
        remember(requests, chat.contacts, chat.revision) {
            val shown =
                requests.take(2).map { thread ->
                    val name = chat.name(thread.peer)
                    val handle = chat.contacts[thread.peer]?.username
                    if (!handle.isNullOrBlank()) "$name (@$handle)" else name
                }
            val extra = requests.size - shown.size
            if (extra > 0) "${shown.joinToString(", ")} +$extra" else shown.joinToString(", ")
        }
    Column(modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.65f))
                .testTag("message-requests-banner")
                .clickable(role = Role.Button, onClick = onClick)
                .heightIn(min = 66.dp)
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.size(46.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Outlined.MarkEmailUnread,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(R.string.message_requests_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = if (LocalDensity.current.fontScale >= 1.3f) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (senderSummary.isNotBlank()) {
                    Text(
                        senderSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.testTag("message-requests-count"),
                ) {
                    Box(
                        Modifier.defaultMinSize(minWidth = 24.dp, minHeight = 24.dp)
                            .padding(horizontal = 7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        RollingCountText(
                            count = requests.size,
                            style =
                                MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                ),
                            color = MaterialTheme.colorScheme.onPrimary,
                            label = "message-requests-count-text",
                        ) { value ->
                            NumberFormat.getIntegerInstance(locale).format(value)
                        }
                    }
                }
                Icon(
                    Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    }
}

internal object MessageRequestSelectionPersistence {
    val uuidSetSaver: Saver<Set<UUID>, Any> =
        listSaver(save = { encode(it) }, restore = { decode(it) })

    val uuidListSaver: Saver<List<UUID>, Any> =
        listSaver(save = { encode(it) }, restore = { decode(it).toList() })

    fun encode(peers: Collection<UUID>): List<String> = peers.map { it.toString() }.distinct()

    fun decode(rawIds: Collection<String>): Set<UUID> {
        val out = LinkedHashSet<UUID>()
        for (raw in rawIds) {
            parseUuidOrNull(raw)?.let { out += it }
        }
        return out
    }

    fun decodeFilterMode(rawName: String): RequestFilterMode =
        RequestFilterMode.entries.firstOrNull { it.name == rawName } ?: RequestFilterMode.ALL

    fun prunePeers(peers: Collection<UUID>, allowedPeers: Set<UUID>): List<UUID> =
        peers.filter { it in allowedPeers }.distinct()

    fun prunePeerSet(peers: Set<UUID>, allowedPeers: Set<UUID>): Set<UUID> =
        peers.filterTo(LinkedHashSet()) { it in allowedPeers }

    private fun parseUuidOrNull(raw: String): UUID? =
        try {
            UUID.fromString(raw)
        } catch (_: IllegalArgumentException) {
            null
        }
}

internal fun shouldStackBulkRequestActions(maxWidthDp: Float, fontScale: Float): Boolean =
    fontScale >= 1.3f || maxWidthDp / fontScale.coerceAtLeast(1f) < 560f

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MessageRequestsSheet(
    chat: ChatSession,
    requests: List<ChatThread>,
    onSelect: (UUID) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var filterModeName by rememberSaveable { mutableStateOf(RequestFilterMode.ALL.name) }
    val filterMode = MessageRequestSelectionPersistence.decodeFilterMode(filterModeName)
    var selectMode by rememberSaveable { mutableStateOf(false) }
    var selectedPeers by
        rememberSaveable(stateSaver = MessageRequestSelectionPersistence.uuidSetSaver) {
            mutableStateOf(emptySet())
        }
    var bulkBusy by remember { mutableStateOf(false) }
    var bulkError by remember { mutableStateOf<String?>(null) }
    var confirmDeletePeers by
        rememberSaveable(stateSaver = MessageRequestSelectionPersistence.uuidListSaver) {
            mutableStateOf(emptyList())
        }
    var confirmBlockPeers by
        rememberSaveable(stateSaver = MessageRequestSelectionPersistence.uuidListSaver) {
            mutableStateOf(emptyList())
        }

    val hasNoAccountRequests =
        remember(requests, chat.contacts) {
            BulkTriageRules.hasGuestPeers(requests.map { it.peer }, chat.contacts)
        }
    LaunchedEffect(hasNoAccountRequests) {
        if (!hasNoAccountRequests && filterMode == RequestFilterMode.NO_ACCOUNT) {
            filterModeName = RequestFilterMode.ALL.name
        }
    }
    val filteredRequests =
        remember(requests, searchQuery, filterMode, chat.contacts, chat.revision) {
            BulkTriageRules.filterRequestThreads(
                requests = requests,
                query = searchQuery,
                filter = filterMode,
                contacts = chat.contacts,
                nameProvider = chat::name,
            )
        }
    val visiblePeerIds =
        remember(filteredRequests) { filteredRequests.mapTo(HashSet()) { it.peer } }
    val activeSelectedPeers =
        remember(filteredRequests, selectedPeers) {
            filteredRequests.map { it.peer }.filter { it in selectedPeers }
        }
    val activeConfirmDeletePeers =
        remember(confirmDeletePeers, visiblePeerIds) {
            MessageRequestSelectionPersistence.prunePeers(confirmDeletePeers, visiblePeerIds)
        }
    val activeConfirmBlockPeers =
        remember(confirmBlockPeers, visiblePeerIds) {
            MessageRequestSelectionPersistence.prunePeers(confirmBlockPeers, visiblePeerIds)
        }
    LaunchedEffect(selectMode, visiblePeerIds, requests.isEmpty()) {
        if (!selectMode) return@LaunchedEffect
        if (requests.isEmpty()) {
            selectMode = false
            selectedPeers = emptySet()
            confirmDeletePeers = emptyList()
            confirmBlockPeers = emptyList()
            return@LaunchedEffect
        }
        val pruned = MessageRequestSelectionPersistence.prunePeerSet(selectedPeers, visiblePeerIds)
        if (pruned.size != selectedPeers.size) selectedPeers = pruned
        if (activeConfirmDeletePeers.size != confirmDeletePeers.size) {
            confirmDeletePeers = activeConfirmDeletePeers
        }
        if (activeConfirmBlockPeers.size != confirmBlockPeers.size) {
            confirmBlockPeers = activeConfirmBlockPeers
        }
    }
    val clearSelection: () -> Unit = {
        selectMode = false
        selectedPeers = emptySet()
    }
    val runBulk: (suspend () -> Unit) -> Unit = { work ->
        bulkBusy = true
        bulkError = null
        scope.launch {
            try {
                work()
                clearSelection()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                bulkError = formatBulkTriageError(context, error)
            } finally {
                bulkBusy = false
            }
        }
    }
    BackHandler(enabled = selectMode && !bulkBusy) { clearSelection() }

    ModalBottomSheet(
        onDismissRequest = { if (!bulkBusy) onDismiss() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            Modifier.fillMaxWidth()
                .fillMaxHeight(0.95f)
                .navigationBarsPadding()
                .testTag("message-requests-sheet")
        ) {
            MessageRequestsSheetHeader(
                selectMode = selectMode,
                bulkBusy = bulkBusy,
                hasRows = requests.isNotEmpty(),
                selectedCount = activeSelectedPeers.size,
                allVisibleSelected =
                    filteredRequests.isNotEmpty() &&
                        filteredRequests.all { it.peer in selectedPeers },
                onEnterSelect = {
                    bulkError = null
                    selectMode = true
                },
                onToggleSelectAll = {
                    val allSelected =
                        filteredRequests.isNotEmpty() &&
                            filteredRequests.all { it.peer in selectedPeers }
                    selectedPeers =
                        if (allSelected) emptySet()
                        else filteredRequests.mapTo(LinkedHashSet()) { it.peer }
                },
                onDone = clearSelection,
            )
            MessageRequestsControls(
                searchQuery = searchQuery,
                onSearchQueryChange = { searchQuery = it },
                showNoAccountFilter = hasNoAccountRequests,
                filterMode = filterMode,
                onFilterChange = { filterModeName = it.name },
                enabled = !bulkBusy,
            )
            bulkError?.let { errorText ->
                MessageRequestsErrorBanner(errorText) { bulkError = null }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            MessageRequestsSheetList(
                chat = chat,
                filteredRequests = filteredRequests,
                selectMode = selectMode,
                selectedPeers = selectedPeers,
                bulkBusy = bulkBusy,
                onTogglePeer = { peer, isSelected ->
                    selectedPeers = if (isSelected) selectedPeers - peer else selectedPeers + peer
                },
                onSelectPeer = onSelect,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
            if (selectMode) {
                MessageRequestsBulkActionBar(
                    selectedCount = activeSelectedPeers.size,
                    busy = bulkBusy,
                    onAccept = {
                        val targets = activeSelectedPeers.toList()
                        runBulk { MessageRequests.acceptBatchAsync(chat, targets) }
                    },
                    onDelete = { confirmDeletePeers = activeSelectedPeers.toList() },
                    onBlockAndDelete = { confirmBlockPeers = activeSelectedPeers.toList() },
                )
            }
        }
    }
    MessageRequestsBulkDialogs(
        confirmDeletePeers = activeConfirmDeletePeers,
        confirmBlockPeers = activeConfirmBlockPeers,
        onDismissDelete = { confirmDeletePeers = emptyList() },
        onDismissBlock = { confirmBlockPeers = emptyList() },
        onConfirmDelete = { targets ->
            confirmDeletePeers = emptyList()
            runBulk { MessageRequests.deleteConversationsAsync(chat, targets) }
        },
        onConfirmBlock = { targets ->
            confirmBlockPeers = emptyList()
            runBulk { MessageRequests.blockAndDeleteBatch(chat, targets) }
        },
    )
}

@Composable
private fun MessageRequestsSheetList(
    chat: ChatSession,
    filteredRequests: List<ChatThread>,
    selectMode: Boolean,
    selectedPeers: Set<UUID>,
    bulkBusy: Boolean,
    onTogglePeer: (UUID, Boolean) -> Unit,
    onSelectPeer: (UUID) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (filteredRequests.isEmpty()) {
        Box(modifier.padding(32.dp), contentAlignment = Alignment.Center) {
            Text(
                stringResource(R.string.message_requests_filter_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.testTag("message-requests-filter-empty"),
            )
        }
        return
    }
    LazyColumn(modifier, contentPadding = PaddingValues(vertical = 4.dp)) {
        itemsIndexed(filteredRequests, key = { _, thread -> thread.peer }) { index, thread ->
            val isSelected = thread.peer in selectedPeers
            MessageRequestSheetRow(
                chat = chat,
                thread = thread,
                selectionMode = selectMode,
                selected = isSelected,
            ) {
                if (selectMode) {
                    if (!bulkBusy) onTogglePeer(thread.peer, isSelected)
                } else {
                    onSelectPeer(thread.peer)
                }
            }
            if (index < filteredRequests.lastIndex) {
                HorizontalDivider(
                    Modifier.padding(start = 80.dp, end = 20.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                )
            }
        }
    }
}

internal fun formatBulkTriageError(context: android.content.Context, error: Exception): String =
    when {
        BulkTriageRules.isHistoryBusyError(error) ->
            context.getString(R.string.inbox_backup_in_progress)
        else ->
            ChatSession.explanation(context, error).ifBlank {
                context.getString(R.string.inbox_action_failed)
            }
    }

@Composable
private fun MessageRequestsErrorBanner(errorText: String, onDismiss: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(10.dp),
        modifier =
            Modifier.fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .testTag("message-requests-bulk-error"),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                errorText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                Icon(
                    Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.cancel_action),
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MessageRequestsSheetHeader(
    selectMode: Boolean,
    bulkBusy: Boolean,
    hasRows: Boolean,
    selectedCount: Int,
    allVisibleSelected: Boolean,
    onEnterSelect: () -> Unit,
    onToggleSelectAll: () -> Unit,
    onDone: () -> Unit,
) {
    val fontScale = LocalDensity.current.fontScale
    val title =
        if (selectMode) stringResource(R.string.inbox_selected_count, selectedCount)
        else stringResource(R.string.message_requests_title)
    val selectAllLabel =
        stringResource(
            if (allVisibleSelected) R.string.inbox_deselect_all else R.string.inbox_select_all
        )
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) {
        val stacked = selectMode && (fontScale >= 1.3f || maxWidth < 380.dp)
        Column(Modifier.fillMaxWidth()) {
            if (stacked) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalArrangement = Arrangement.Center,
                ) {
                    TextButton(
                        onClick = onToggleSelectAll,
                        enabled = !bulkBusy,
                        modifier =
                            Modifier.heightIn(min = 48.dp).testTag("message-requests-select-all"),
                    ) {
                        Text(selectAllLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    TextButton(
                        onClick = onDone,
                        enabled = !bulkBusy,
                        modifier = Modifier.heightIn(min = 48.dp).testTag("message-requests-done"),
                    ) {
                        Text(
                            stringResource(R.string.inbox_select_done),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            } else {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (selectMode) {
                        TextButton(
                            onClick = onToggleSelectAll,
                            enabled = !bulkBusy,
                            modifier =
                                Modifier.heightIn(min = 48.dp)
                                    .testTag("message-requests-select-all"),
                        ) {
                            Text(selectAllLabel, maxLines = 1)
                        }
                        TextButton(
                            onClick = onDone,
                            enabled = !bulkBusy,
                            modifier =
                                Modifier.heightIn(min = 48.dp).testTag("message-requests-done"),
                        ) {
                            Text(stringResource(R.string.inbox_select_done), maxLines = 1)
                        }
                    } else if (hasRows) {
                        TextButton(
                            onClick = onEnterSelect,
                            modifier =
                                Modifier.heightIn(min = 48.dp).testTag("message-requests-select"),
                        ) {
                            Text(stringResource(R.string.inbox_select_action), maxLines = 1)
                        }
                    }
                }
            }
            if (!selectMode) {
                Text(
                    stringResource(R.string.message_requests_sheet_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun MessageRequestsControls(
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    showNoAccountFilter: Boolean,
    filterMode: RequestFilterMode,
    onFilterChange: (RequestFilterMode) -> Unit,
    enabled: Boolean,
) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            enabled = enabled,
            placeholder = { Text(stringResource(R.string.message_requests_search_hint)) },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { onSearchQueryChange("") }, enabled = enabled) {
                        Icon(
                            Icons.Outlined.Close,
                            contentDescription = stringResource(R.string.cancel_action),
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = co.fallsoft.vipi.ui.vipiTextFieldColors(),
            modifier = Modifier.fillMaxWidth().testTag("message-requests-search"),
        )
        if (showNoAccountFilter) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    selected = filterMode == RequestFilterMode.ALL,
                    onClick = { onFilterChange(RequestFilterMode.ALL) },
                    enabled = enabled,
                    label = { Text(stringResource(R.string.inbox_filter_all), maxLines = 1) },
                    modifier = Modifier.testTag("message-requests-filter-all"),
                )
                FilterChip(
                    selected = filterMode == RequestFilterMode.NO_ACCOUNT,
                    onClick = { onFilterChange(RequestFilterMode.NO_ACCOUNT) },
                    enabled = enabled,
                    leadingIcon = { NoAccountIndicatorIcon(size = 13.dp) },
                    label = {
                        Text(stringResource(R.string.inbox_filter_no_account), maxLines = 1)
                    },
                    modifier = Modifier.testTag("message-requests-filter-no-account"),
                )
            }
        }
    }
}

@Composable
private fun MessageRequestsBulkActionBar(
    selectedCount: Int,
    busy: Boolean,
    onAccept: () -> Unit,
    onDelete: () -> Unit,
    onBlockAndDelete: () -> Unit,
) {
    val enabled = selectedCount > 0 && !busy
    val fontScale = LocalDensity.current.fontScale
    val pillShape = RoundedCornerShape(12.dp)
    val destructiveColors =
        ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.error,
        )
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("message-requests-bulk-bar"),
        tonalElevation = 4.dp,
        shadowElevation = 6.dp,
    ) {
        Column(Modifier.fillMaxWidth()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            if (busy) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement =
                        Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(
                        Modifier.size(18.dp).testTag("message-requests-bulk-progress"),
                        strokeWidth = 2.dp,
                    )
                }
            }
            BoxWithConstraints(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                val stacked = shouldStackBulkRequestActions(maxWidth.value, fontScale)
                if (stacked) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onAccept,
                            enabled = enabled,
                            shape = pillShape,
                            modifier =
                                Modifier.fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("message-requests-bulk-accept"),
                        ) {
                            Text(
                                stringResource(
                                    R.string.message_requests_accept_count,
                                    selectedCount,
                                ),
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        FilledTonalButton(
                            onClick = onDelete,
                            enabled = enabled,
                            shape = pillShape,
                            colors = destructiveColors,
                            modifier =
                                Modifier.fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("message-requests-bulk-delete"),
                        ) {
                            Text(
                                stringResource(R.string.inbox_action_delete_count, selectedCount),
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        FilledTonalButton(
                            onClick = onBlockAndDelete,
                            enabled = enabled,
                            shape = pillShape,
                            colors = destructiveColors,
                            modifier =
                                Modifier.fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("message-requests-bulk-block-delete"),
                        ) {
                            Text(
                                stringResource(
                                    R.string.message_requests_block_and_delete_count,
                                    selectedCount,
                                ),
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                } else {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilledTonalButton(
                            onClick = onBlockAndDelete,
                            enabled = enabled,
                            shape = pillShape,
                            colors = destructiveColors,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier =
                                Modifier.weight(1.5f)
                                    .heightIn(min = 48.dp)
                                    .testTag("message-requests-bulk-block-delete"),
                        ) {
                            Text(
                                stringResource(
                                    R.string.message_requests_block_and_delete_count,
                                    selectedCount,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        FilledTonalButton(
                            onClick = onDelete,
                            enabled = enabled,
                            shape = pillShape,
                            colors = destructiveColors,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier =
                                Modifier.weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("message-requests-bulk-delete"),
                        ) {
                            Text(
                                stringResource(R.string.inbox_action_delete_count, selectedCount),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Button(
                            onClick = onAccept,
                            enabled = enabled,
                            shape = pillShape,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                            modifier =
                                Modifier.weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("message-requests-bulk-accept"),
                        ) {
                            Text(
                                stringResource(
                                    R.string.message_requests_accept_count,
                                    selectedCount,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageRequestsBulkDialogs(
    confirmDeletePeers: List<UUID>,
    confirmBlockPeers: List<UUID>,
    onDismissDelete: () -> Unit,
    onDismissBlock: () -> Unit,
    onConfirmDelete: (List<UUID>) -> Unit,
    onConfirmBlock: (List<UUID>) -> Unit,
) {
    if (confirmDeletePeers.isNotEmpty()) {
        val count = confirmDeletePeers.size
        AlertDialog(
            onDismissRequest = onDismissDelete,
            title = {
                Text(
                    pluralStringResource(R.plurals.message_requests_bulk_delete_title, count, count)
                )
            },
            text = {
                Text(
                    stringResource(
                        if (count == 1) R.string.message_requests_bulk_delete_detail_one
                        else R.string.message_requests_bulk_delete_detail
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { onConfirmDelete(confirmDeletePeers) },
                    modifier = Modifier.testTag("message-requests-confirm-bulk-delete"),
                ) {
                    Text(
                        stringResource(R.string.inbox_action_delete_count, count),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissDelete) {
                    Text(stringResource(R.string.cancel_action))
                }
            },
        )
    }
    if (confirmBlockPeers.isNotEmpty()) {
        val count = confirmBlockPeers.size
        AlertDialog(
            onDismissRequest = onDismissBlock,
            title = {
                Text(
                    pluralStringResource(R.plurals.message_requests_bulk_block_title, count, count)
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        stringResource(
                            if (count == 1) R.string.message_requests_bulk_block_detail_one
                            else R.string.message_requests_bulk_block_detail
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        stringResource(R.string.message_request_block_privacy_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { onConfirmBlock(confirmBlockPeers) },
                    modifier = Modifier.testTag("message-requests-confirm-bulk-block"),
                ) {
                    Text(
                        stringResource(R.string.message_requests_block_and_delete_count, count),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissBlock) {
                    Text(stringResource(R.string.cancel_action))
                }
            },
        )
    }
}

@Composable
private fun MessageRequestSheetRow(
    chat: ChatSession,
    thread: ChatThread,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val contact = chat.contacts[thread.peer]
    val name = chat.name(thread.peer)
    val handle = contact?.username
    val isNoAccount = contact?.isGuest == true
    val latest = thread.latest
    val preview =
        when {
            latest == null -> stringResource(R.string.notification_new_message_request_body)
            latest.attachments.isNotEmpty() ->
                stringResource(latest.attachments.first().kind.mediaLabel())
            else -> latest.text
        }
    val date =
        latest?.createdAt?.let { timestampMs ->
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            val sentDate = Instant.ofEpochMilli(timestampMs).atZone(zone).toLocalDate()
            val flags =
                when {
                    sentDate == today -> DateUtils.FORMAT_SHOW_TIME
                    ChronoUnit.DAYS.between(sentDate, today) in 1..6 ->
                        DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_WEEKDAY
                    else -> DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH
                }
            DateUtils.formatDateTime(context, timestampMs, flags)
        }
    Row(
        Modifier.fillMaxWidth()
            .testTag("message-request-row-${thread.peer}")
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 74.dp)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (selectionMode) {
            Checkbox(
                checked = selected,
                onCheckedChange = null,
                modifier = Modifier.testTag("message-request-check-${thread.peer}"),
            )
        }
        ContactAvatar(name, thread.peer, diameter = 48.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        name,
                        Modifier.weight(1f, fill = false),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight =
                            if (thread.unread > 0) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (isNoAccount) {
                        NoAccountIndicatorIcon(
                            description = stringResource(R.string.no_account_yet_badge),
                            size = 13.dp,
                            modifier = Modifier.testTag("request-no-account-icon-${thread.peer}"),
                        )
                    }
                }
                if (date != null) {
                    Text(
                        date,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (!handle.isNullOrBlank()) {
                Text(
                    "@$handle",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    preview,
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (thread.unread > 0) {
                    val count = NumberFormat.getIntegerInstance(locale).format(thread.unread)
                    val unreadLabel =
                        pluralStringResource(R.plurals.inbox_unread, thread.unread, count)
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.semantics { contentDescription = unreadLabel },
                    ) {
                        Box(
                            Modifier.defaultMinSize(minWidth = 20.dp, minHeight = 20.dp)
                                .padding(horizontal = 5.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                count,
                                Modifier.clearAndSetSemantics {},
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun MessageRequestInfoBanner(
    peer: UUID,
    name: String,
    username: String?,
    sharedGroups: List<String> = emptyList(),
) {
    val trustContext =
        when (sharedGroups.size) {
            0 -> stringResource(R.string.message_request_no_shared_groups)
            1 -> stringResource(R.string.message_request_one_shared_group, sharedGroups.first())
            else -> stringResource(R.string.message_request_many_shared_groups, sharedGroups.size)
        }
    Column(
        Modifier.fillMaxWidth()
            .padding(top = 12.dp, bottom = 4.dp)
            .testTag("message-request-info-banner"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        ContactAvatar(name = name, peer = peer, diameter = 76.dp)
        Spacer(Modifier.height(14.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (!username.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Text(
                    text = "@$username",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = trustContext,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 320.dp).padding(horizontal = 12.dp),
        )
        Spacer(Modifier.height(18.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(R.string.message_request_new_messages_header),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
internal fun MessageRequestMediaPlaceholder(
    kind: AttachmentKind,
    onAccept: (() -> Unit)? = null,
) {
    val icon =
        when (kind) {
            AttachmentKind.VIDEO -> Icons.Outlined.VideocamOff
            AttachmentKind.VOICE -> Icons.Outlined.GraphicEq
            AttachmentKind.PHOTO -> Icons.Outlined.HideImage
            AttachmentKind.FILE -> Icons.Outlined.Description
        }
    val label =
        when (kind) {
            AttachmentKind.VIDEO -> R.string.message_request_video_hidden
            AttachmentKind.VOICE -> R.string.message_request_voice_hidden
            AttachmentKind.PHOTO -> R.string.message_request_photo_hidden
            AttachmentKind.FILE -> R.string.message_request_attachment_hidden
        }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.8f),
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier =
            Modifier.padding(start = 6.dp, end = 6.dp, top = 6.dp)
                .widthIn(min = 216.dp, max = 280.dp)
                .testTag("message-request-media-hidden-${kind.name.lowercase()}"),
    ) {
        Column {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.size(36.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                Text(
                    stringResource(label),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (onAccept != null) {
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                )
                TextButton(
                    onClick = onAccept,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(
                        stringResource(R.string.message_request_accept_to_view),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
internal fun MessageRequestDecisionBar(
    name: String,
    busy: Boolean,
    onAccept: () -> Unit,
    onDelete: () -> Unit,
    onBlock: () -> Unit,
) {
    val fontScale = LocalDensity.current.fontScale
    val nameColor = MaterialTheme.colorScheme.onSurface
    val rawPrompt = stringResource(R.string.message_request_decision_prompt_named, name)
    val styledPrompt =
        remember(rawPrompt, name, nameColor) {
            buildAnnotatedString {
                append(rawPrompt)
                val start = rawPrompt.indexOf(name)
                if (start >= 0 && name.isNotEmpty()) {
                    addStyle(
                        SpanStyle(fontWeight = FontWeight.SemiBold, color = nameColor),
                        start,
                        start + name.length,
                    )
                }
            }
        }
    val pillShape = RoundedCornerShape(12.dp)
    val destructiveColors =
        ButtonDefaults.filledTonalButtonColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.error,
        )
    Column(
        Modifier.fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .navigationBarsPadding()
            .testTag("message-request-decision-bar"),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        Column(
            Modifier.widthIn(max = 644.dp)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = styledPrompt,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 18.sp,
            )
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val stacked = fontScale >= 1.3f || maxWidth < 380.dp
                if (stacked) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onAccept,
                            enabled = !busy,
                            shape = pillShape,
                            modifier =
                                Modifier.fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("message-request-accept"),
                        ) {
                            Text(
                                stringResource(R.string.message_request_accept_action),
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        FilledTonalButton(
                            onClick = onDelete,
                            enabled = !busy,
                            shape = pillShape,
                            colors = destructiveColors,
                            modifier =
                                Modifier.fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("message-request-delete"),
                        ) {
                            Text(
                                stringResource(R.string.message_request_delete_action),
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        FilledTonalButton(
                            onClick = onBlock,
                            enabled = !busy,
                            shape = pillShape,
                            colors = destructiveColors,
                            modifier =
                                Modifier.fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("message-request-block"),
                        ) {
                            Text(
                                stringResource(R.string.chat_block_action),
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                } else {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FilledTonalButton(
                            onClick = onBlock,
                            enabled = !busy,
                            shape = pillShape,
                            colors = destructiveColors,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier =
                                Modifier.weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("message-request-block"),
                        ) {
                            Text(
                                stringResource(R.string.chat_block_action),
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        FilledTonalButton(
                            onClick = onDelete,
                            enabled = !busy,
                            shape = pillShape,
                            colors = destructiveColors,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier =
                                Modifier.weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("message-request-delete"),
                        ) {
                            Text(
                                stringResource(R.string.message_request_delete_action),
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Button(
                            onClick = onAccept,
                            enabled = !busy,
                            shape = pillShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier =
                                Modifier.weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("message-request-accept"),
                        ) {
                            Text(
                                stringResource(R.string.message_request_accept_action),
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
