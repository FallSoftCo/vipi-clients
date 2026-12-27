package co.fallsoft.vipi.chat

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.app.Screen
import co.fallsoft.vipi.app.VipiModel
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.LanguageChoiceMenu
import co.fallsoft.vipi.immersion.rememberPracticeLanguageSwitcher
import co.fallsoft.vipi.immersion.rememberPracticeOptions
import co.fallsoft.vipi.ui.VipiMark
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID

@Composable
internal fun InboxSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onClose: () -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(60L)
        co.fallsoft.vipi.core.suspendRunCatching { focusRequester.requestFocus() }
    }
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        placeholder = { Text(stringResource(R.string.inbox_search_prompt)) },
        leadingIcon = { Icon(Icons.Outlined.Search, null) },
        trailingIcon = {
            IconButton(onClick = { if (query.isNotEmpty()) onQueryChange("") else onClose() }) {
                Icon(Icons.Outlined.Close, stringResource(R.string.cancel_action))
            }
        },
        singleLine = true,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
        colors = co.fallsoft.vipi.ui.vipiTextFieldColors(),
        modifier =
            Modifier.fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .focusRequester(focusRequester)
                .testTag("inbox-search-input"),
    )
}

@Composable
internal fun InboxHeaderWithSearch(
    model: VipiModel,
    canCompose: Boolean,
    hasRows: Boolean,
    searchQuery: String,
    motionEnabled: Boolean,
    onSearchQueryChange: (String) -> Unit,
    searchOpen: Boolean = false,
    onSearchOpenChange: ((Boolean) -> Unit)? = null,
    suppressTopSearchButton: Boolean = false,
) {
    var localSearchOpen by
        rememberSaveable(model.authentication.userID) { mutableStateOf(searchQuery.isNotEmpty()) }
    val effectiveOpen = if (onSearchOpenChange != null) searchOpen else localSearchOpen
    val setOpen: (Boolean) -> Unit = onSearchOpenChange ?: { localSearchOpen = it }
    val showSearchToggle =
        !suppressTopSearchButton &&
            canCompose &&
            (hasRows || searchQuery.isNotEmpty() || effectiveOpen)
    ChatsHeader(model, showSearchButton = showSearchToggle) {
        if (effectiveOpen) onSearchQueryChange("")
        setOpen(!effectiveOpen)
    }
    AnimatedVisibility(
        visible = showSearchToggle && effectiveOpen,
        enter = VipiMotion.bannerEnter(motionEnabled),
        exit = VipiMotion.bannerExit(motionEnabled),
    ) {
        InboxSearchField(searchQuery, onSearchQueryChange) { setOpen(false) }
    }
}

internal fun androidx.compose.foundation.lazy.LazyListScope.inboxSearchEmptyItem(
    searchQuery: String,
    matchedKeys: Set<String>?,
    visibleRows: List<InboxEntry>,
) {
    if (shouldShowInboxSearchEmpty(searchQuery, matchedKeys, visibleRows)) {
        item("search-empty") { InboxSearchEmptyRow(searchQuery) }
    }
}

@Composable
internal fun rememberInboxMatchedKeys(
    chat: ChatSession?,
    groups: co.fallsoft.vipi.groups.GroupsSession?,
    searchQuery: String,
    rows: List<InboxEntry>,
    acceptedThreads: List<ChatThread>,
    activeGroups: List<co.fallsoft.vipi.groups.GroupSnapshot>,
    summaries: Map<UUID, Pair<co.fallsoft.vipi.groups.GroupMessage?, Int>>,
): Set<String>? {
    var matchedKeys by
        androidx.compose.runtime.remember(chat, groups) {
            mutableStateOf<Set<String>?>(null)
        }
    androidx.compose.runtime.LaunchedEffect(searchQuery, rows, chat?.revision, groups?.revision) {
        val activeChat = chat
        if (searchQuery.isBlank() || activeChat == null) {
            matchedKeys = null
        } else {
            kotlinx.coroutines.delay(200)
            matchedKeys =
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    LocalMessageSearch.filterInboxEntriesSuspend(
                        chat = activeChat,
                        groups = groups,
                        query = searchQuery,
                        rows = rows,
                        acceptedThreads = acceptedThreads,
                        activeGroups = activeGroups,
                        summaries = summaries,
                    )
                }
        }
    }
    return matchedKeys
}

internal fun shouldShowInboxSearchEmpty(
    searchQuery: String,
    matchedKeys: Set<String>?,
    visibleRows: List<InboxEntry>,
): Boolean = searchQuery.isNotBlank() && matchedKeys != null && visibleRows.isEmpty()

internal fun shouldShowInboxInviteCard(canInvite: Boolean, searchQuery: String): Boolean =
    canInvite && searchQuery.isBlank()

internal fun nextPinnedAtTop(
    currentlyPinnedAtTop: Boolean,
    scrolling: Boolean,
    firstVisibleItemIndex: Int,
    firstVisibleItemScrollOffset: Int,
    firstVisibleKey: Any?,
    previousTopKey: String?,
): Boolean =
    when {
        firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0 -> true
        scrolling -> false
        else ->
            currentlyPinnedAtTop &&
                firstVisibleItemScrollOffset == 0 &&
                firstVisibleKey != null &&
                firstVisibleKey == previousTopKey
    }

internal fun shouldScrollInboxToTopOnPrepend(
    previousTopKey: String?,
    currentTopKey: String?,
    previousTopStillPresent: Boolean,
    pinnedAtTop: Boolean,
    scrollInProgress: Boolean,
    searchActive: Boolean,
): Boolean =
    pinnedAtTop &&
        !searchActive &&
        !scrollInProgress &&
        previousTopKey != null &&
        currentTopKey != null &&
        currentTopKey != previousTopKey &&
        previousTopStillPresent

private data class InboxScrollAnchorSnapshot(
    val scrolling: Boolean,
    val firstVisibleItemIndex: Int,
    val firstVisibleItemScrollOffset: Int,
    val firstVisibleKey: Any?,
)

/**
 * Hoisted across `HOME ↔ CONVERSATION / ME / SETTINGS` alongside [LazyListState] so returning to
 * Floor `0` after a thread jumps to row `0` while `ChatsInbox` was offscreen still scrolls back to
 * index `0` instead of leaving the newly promoted row clipped above the viewport.
 */
internal class InboxTopAnchorState {
    var resetKey: Any? = null
    var pinnedAtTop: Boolean = true
    var previousTopKey: String? = null

    fun syncResetKey(nextResetKey: Any?, atZeroZero: Boolean) {
        if (resetKey != nextResetKey) {
            resetKey = nextResetKey
            pinnedAtTop = atZeroZero
            previousTopKey = null
        }
    }
}

/**
 * Keeps index 0 visible whenever async summaries or incoming messages prepend a newer row above the
 * anchored top item while pinned at the top, without ever fighting manual or programmatic scroll
 * away from top.
 */
@Composable
internal fun InboxInitialTopAnchorEffect(
    resetKey: Any?,
    listState: LazyListState,
    rows: List<InboxEntry>,
    searchActive: Boolean,
    anchorState: InboxTopAnchorState = remember(resetKey) { InboxTopAnchorState() },
) {
    anchorState.syncResetKey(
        nextResetKey = resetKey,
        atZeroZero =
            listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0,
    )
    LaunchedEffect(listState, resetKey, anchorState) {
        snapshotFlow {
            InboxScrollAnchorSnapshot(
                scrolling = listState.isScrollInProgress,
                firstVisibleItemIndex = listState.firstVisibleItemIndex,
                firstVisibleItemScrollOffset = listState.firstVisibleItemScrollOffset,
                firstVisibleKey = listState.layoutInfo.visibleItemsInfo.firstOrNull()?.key,
            )
        }
            .collect { snap ->
                anchorState.pinnedAtTop =
                    nextPinnedAtTop(
                        currentlyPinnedAtTop = anchorState.pinnedAtTop,
                        scrolling = snap.scrolling,
                        firstVisibleItemIndex = snap.firstVisibleItemIndex,
                        firstVisibleItemScrollOffset = snap.firstVisibleItemScrollOffset,
                        firstVisibleKey = snap.firstVisibleKey,
                        previousTopKey = anchorState.previousTopKey,
                    )
            }
    }
    LaunchedEffect(rows, searchActive, resetKey, anchorState) {
        val currentTopKey = rows.firstOrNull()?.key
        if (
            shouldScrollInboxToTopOnPrepend(
                previousTopKey = anchorState.previousTopKey,
                currentTopKey = currentTopKey,
                previousTopStillPresent =
                    anchorState.previousTopKey != null &&
                        rows.any { it.key == anchorState.previousTopKey },
                pinnedAtTop = anchorState.pinnedAtTop,
                scrollInProgress = listState.isScrollInProgress,
                searchActive = searchActive,
            )
        ) {
            listState.scrollToItem(0)
        }
        if (anchorState.previousTopKey == null || currentTopKey != anchorState.previousTopKey) {
            anchorState.previousTopKey = currentTopKey
        }
    }
}

@Composable
internal fun InboxSearchEmptyRow(query: String) {
    Column(
        Modifier.fillMaxWidth().padding(32.dp).testTag("inbox-search-empty"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            stringResource(R.string.inbox_search_empty, query.trim()),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
internal fun ChatsHeader(
    model: VipiModel,
    showSearchButton: Boolean = false,
    onToggleSearch: (() -> Unit)? = null,
) {
    val locale = LocalConfiguration.current.locales[0]
    val practice =
        Locale.forLanguageTag(model.targetLanguage).getDisplayLanguage(locale).replaceFirstChar {
            it.titlecase(locale)
        }
    val chatsLabel = stringResource(R.string.nav_chats)
    val settingsLabel = stringResource(R.string.nav_settings)
    val changeLanguage = stringResource(R.string.chats_practice_language)
    val textStyle = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
    val measurer = rememberTextMeasurer()
    val textWidth =
        with(LocalDensity.current) {
            (measurer.measure(practice, textStyle, softWrap = false).size.width + 1).toDp()
        }
    val capsulePadding = 14.dp
    val chevron = 18.dp
    val gap = 4.dp
    val labelWidth = textWidth + capsulePadding * 2 + gap + chevron
    var choosingLanguage by rememberSaveable { mutableStateOf(false) }
    val switcher =
        rememberPracticeLanguageSwitcher(
            source = model.knownLanguage,
            enabled = model.translationFactory == null,
            translation = model.chat?.translations,
        )
    val motionEnabled = rememberVipiMotionEnabled()
    val colors = MaterialTheme.colorScheme
    val languageControl: @Composable () -> Unit = {
        Box(contentAlignment = Alignment.Center) {
            Surface(
                shape = CircleShape,
                color = colors.primary.copy(alpha = .10f).compositeOver(colors.surface),
                contentColor = colors.primary,
                border = BorderStroke(1.dp, colors.primary.copy(alpha = .32f)),
            ) {
                Row(
                    Modifier.testTag("inbox-practice-language")
                        .clickable(role = Role.Button, onClickLabel = changeLanguage) {
                            choosingLanguage = true
                        }
                        .semantics {
                            contentDescription = changeLanguage
                            stateDescription = practice
                        }
                        .heightIn(min = 48.dp)
                        .padding(horizontal = capsulePadding, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(gap),
                ) {
                    Text(
                        practice,
                        Modifier.weight(1f, fill = false)
                            .width(textWidth)
                            .testTag("inbox-practice-text"),
                        style = textStyle,
                        textAlign = TextAlign.Center,
                    )
                    Icon(Icons.Outlined.ExpandMore, null, Modifier.size(chevron))
                }
            }
            if (choosingLanguage)
                LanguageChoiceMenu(
                    true,
                    model.targetLanguage,
                    rememberPracticeOptions().targets(model.knownLanguage, model.targetLanguage),
                    { choosingLanguage = false },
                    { selected ->
                        switcher.switchLanguage(selected) { model.selectTarget(selected) }
                    },
                )
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        // Reserve the larger flank on both sides of the actual center, including the gap.
        val flank = if (showSearchButton && onToggleSearch != null) 104.dp else 68.dp
        val inlineWidth = maxWidth - flank * 2
        val inline = labelWidth <= inlineWidth
        val searchLabel = stringResource(R.string.inbox_search_prompt)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().heightIn(min = if (inline) 72.dp else 60.dp)) {
                Box(
                    Modifier.align(Alignment.CenterStart)
                        .testTag("inbox-wordmark")
                        .clearAndSetSemantics {
                            contentDescription = "Vipi, $chatsLabel"
                            heading()
                        }
                ) {
                    VipiMark(size = 60)
                }
                Row(
                    Modifier.align(Alignment.CenterEnd),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (showSearchButton && onToggleSearch != null) {
                        IconButton(
                            onClick = onToggleSearch,
                            modifier =
                                Modifier.testTag("inbox-search-toggle").semantics {
                                    contentDescription = searchLabel
                                },
                        ) {
                            Icon(Icons.Outlined.Search, null)
                        }
                    }
                    IconButton(
                        onClick = { model.navigate(Screen.SETTINGS) },
                        modifier = Modifier.semantics { contentDescription = settingsLabel },
                    ) {
                        val profile = model.chat?.profile
                        if (profile != null)
                            ContactAvatar(
                                profile.displayName.ifBlank { profile.username },
                                profile.id,
                            )
                        else Icon(Icons.Outlined.AccountCircle, null)
                    }
                }
                if (inline)
                    Box(Modifier.align(Alignment.Center).widthIn(max = inlineWidth)) {
                        languageControl()
                    }
            }
            if (!inline) Box(Modifier.padding(bottom = 8.dp)) { languageControl() }
            var lastDownloading by remember { mutableStateOf<String?>(null) }
            switcher.downloadingNames?.let { lastDownloading = it }
            AnimatedVisibility(
                visible = switcher.downloadingNames != null,
                enter = VipiMotion.bannerEnter(motionEnabled),
                exit = VipiMotion.bannerExit(motionEnabled),
            ) {
                lastDownloading?.let { names ->
                    Row(
                        Modifier.padding(bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                        Text(
                            stringResource(R.string.downloading_named_languages, names),
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                }
            }
            var lastErrorNotice by remember { mutableStateOf<String?>(null) }
            switcher.errorNotice?.let { lastErrorNotice = it }
            AnimatedVisibility(
                visible = switcher.errorNotice != null,
                enter = VipiMotion.bannerEnter(motionEnabled),
                exit = VipiMotion.bannerExit(motionEnabled),
            ) {
                lastErrorNotice?.let { notice ->
                    TextButton(
                        onClick = {
                            switcher.requestModels(setOf(model.knownLanguage, model.targetLanguage))
                        }
                    ) {
                        Text(
                            notice,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.error,
                        )
                    }
                }
            }
        }
    }
}

internal data class InboxRowChrome(
    val pinned: Boolean = false,
    val muted: Boolean = false,
    val archived: Boolean = false,
    val manualUnread: Boolean = false,
    val selectionMode: Boolean = false,
    val selected: Boolean = false,
    val isNoAccount: Boolean = false,
    val onLongClick: (() -> Unit)? = null,
)

@Composable
internal fun InboxConversationRow(
    chat: ChatSession,
    thread: ChatThread,
    streak: Int,
    modifier: Modifier = Modifier,
    chrome: InboxRowChrome = InboxRowChrome(),
    open: () -> Unit,
) {
    val activeCallMe =
        remember(chat.revision, thread.peer) {
            val now = System.currentTimeMillis()
            chat.streakVault
                ?.let { CallMeStore.activeForPeer(it, thread.peer, now) }
                ?.takeIf { CallMeStateMachine.isInboxBadgeVisible(it, now) }
        }
    val isUnread = ChatListRules.showsUnread(thread.unread, chrome.manualUnread)
    InboxRow(
        thread.peer,
        chat.name(thread.peer),
        thread.unread,
        thread.latest?.createdAt,
        streak,
        false,
        open,
        modifier = modifier,
        chrome = chrome,
    ) {
        if (activeCallMe != null) {
            CallMeInboxBadge(activeCallMe)
        } else {
            val latest = thread.latest
            if (latest == null) Text(stringResource(R.string.invitation_empty_thread))
            else {
                if (latest.outgoing) ChatDeliveryIcon(latest.state, deliveryLabel(latest.state))
                HomeTranslationPreview(chat, thread.peer, latest, isUnread)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun InboxRow(
    id: UUID,
    name: String,
    unreadCount: Int,
    time: Long?,
    streak: Int,
    group: Boolean,
    open: () -> Unit,
    modifier: Modifier = Modifier,
    chrome: InboxRowChrome = InboxRowChrome(),
    preview: @Composable () -> Unit,
) {
    val unread = ChatListRules.showsUnread(unreadCount, chrome.manualUnread)
    val motionEnabled = rememberVipiMotionEnabled()
    val largeText = LocalDensity.current.fontScale >= 1.5f
    val context = LocalContext.current
    val date = time?.let { timestampMs ->
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val sentDate = Instant.ofEpochMilli(timestampMs).atZone(zone).toLocalDate()
        val dateFlags =
            when {
                sentDate == today -> DateUtils.FORMAT_SHOW_TIME
                ChronoUnit.DAYS.between(sentDate, today) in 1..6 ->
                    DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_WEEKDAY
                else ->
                    DateUtils.FORMAT_SHOW_DATE or
                        DateUtils.FORMAT_ABBREV_MONTH or
                        (if (sentDate.year == today.year) DateUtils.FORMAT_NO_YEAR
                        else DateUtils.FORMAT_SHOW_YEAR)
            }
        DateUtils.formatDateTime(context, timestampMs, dateFlags)
    }
    val clickModifier =
        if (chrome.onLongClick != null) {
            Modifier.combinedClickable(
                role = Role.Button,
                onClick = open,
                onLongClick = chrome.onLongClick,
            )
        } else {
            Modifier.clickable(role = Role.Button, onClick = open)
        }
    Row(
        modifier
            .fillMaxWidth()
            .testTag(if (group) "inbox-group-row-$id" else "inbox-row-$id")
            .then(clickModifier)
            .heightIn(min = 80.dp)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (chrome.selectionMode) {
            Checkbox(
                checked = chrome.selected,
                onCheckedChange = null,
                modifier = Modifier.testTag("inbox-select-check-$id"),
            )
        }
        if (group)
            Surface(
                Modifier.size(54.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Forum, stringResource(R.string.groups_title))
                }
            }
        else ContactAvatar(name, id, diameter = 54.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            val timestamp: @Composable () -> Unit = {
                if (date != null)
                    Text(
                        date,
                        Modifier.testTag("inbox-date-$id"),
                        maxLines = 1,
                        style = MaterialTheme.typography.labelMedium,
                        fontSize = 13.sp,
                        color =
                            if (unread && !chrome.muted) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        name,
                        Modifier.weight(1f, fill = false),
                        fontSize = 18.sp,
                        lineHeight = 23.sp,
                        fontWeight = if (unread) FontWeight.Bold else FontWeight.Medium,
                        maxLines = if (largeText) 2 else 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (chrome.isNoAccount) {
                        NoAccountIndicatorIcon(
                            description = stringResource(R.string.no_account_yet_badge),
                            size = 13.dp,
                            modifier = Modifier.testTag("inbox-no-account-icon-$id"),
                        )
                    }
                    if (chrome.pinned) {
                        Icon(
                            Icons.Outlined.PushPin,
                            contentDescription = stringResource(R.string.inbox_badge_pinned),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp).testTag("inbox-pin-icon-$id"),
                        )
                    }
                    if (chrome.muted) {
                        Icon(
                            Icons.Outlined.NotificationsOff,
                            contentDescription = stringResource(R.string.inbox_badge_muted),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp).testTag("inbox-mute-icon-$id"),
                        )
                    }
                    if (chrome.archived) {
                        Icon(
                            Icons.Outlined.Archive,
                            contentDescription = stringResource(R.string.decision_archived_badge),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp).testTag("inbox-archive-icon-$id"),
                        )
                    }
                    ChatStreakBadge(streak, group = group)
                }
                if (!largeText) timestamp()
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Row(
                    Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    preview()
                }
                InboxUnreadBadge(
                    id,
                    unreadCount,
                    motionEnabled = motionEnabled,
                    muted = chrome.muted,
                    manualUnread = chrome.manualUnread,
                )
            }
            if (largeText) timestamp()
        }
    }
}

/**
 * Demand only previews intersecting the clipped window. Each row resolves its own conversation
 * language, while the encrypted owner is shared by pair.
 */
@Composable
internal fun HomeTranslationPreview(
    chat: ChatSession,
    peer: UUID,
    message: ChatItem,
    unread: Boolean,
) {
    InboxMessagePreview(
        chat,
        ConversationRef.Direct(peer),
        message.id.toString(),
        message.text,
        unread,
        skipTranslation =
            message.hasMediaOnlyPlaceholder || shouldBypassImmersionForCallMe(message.features),
    )
}

@Composable
internal fun InboxMessagePreview(
    chat: ChatSession,
    ref: ConversationRef,
    id: String,
    text: String,
    unread: Boolean,
    skipTranslation: Boolean = false,
) {
    if (skipTranslation) {
        Box(Modifier.fillMaxWidth()) {
            AnimatedInboxPreviewText(messageId = id, preview = text, unread = unread)
        }
        return
    }
    val owner = chat.translationFor(ref)
    var visible by remember(owner, id, text) { mutableStateOf(false) }
    DisposableEffect(owner, id, text, visible) {
        if (visible && owner != null) {
            owner.retain(id, text)
            owner.enqueue(id, text)
        }
        onDispose { if (visible) owner?.release(id, text) }
    }
    val state = owner?.state(id, text)
    val value = state?.value
    val preview = value?.let { it.practiceReading ?: it.practiceText } ?: text
    Box(
        Modifier.fillMaxWidth().onGloballyPositioned {
            val bounds = it.boundsInWindow()
            visible = bounds.width > 0f && bounds.height > 0f
        }
    ) {
        AnimatedInboxPreviewText(messageId = id, preview = preview, unread = unread)
    }
}
