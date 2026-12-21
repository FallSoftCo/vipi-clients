package co.fallsoft.vipi.chat

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FabPosition
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.app.FeedbackInvitation
import co.fallsoft.vipi.app.MamboAccountSheet
import co.fallsoft.vipi.app.Screen
import co.fallsoft.vipi.app.VipiModel
import co.fallsoft.vipi.auth.DeviceRecoveryCard
import co.fallsoft.vipi.auth.ReauthenticationCard
import co.fallsoft.vipi.groups.GroupMessage
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.notifications.EmptyInboxNotificationCard
import co.fallsoft.vipi.notifications.PopulatedInboxNotificationBanner
import co.fallsoft.vipi.ui.ConversationWaterScene
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.WaterClock
import co.fallsoft.vipi.ui.prefersIncreasedContrast
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiAnimateItem
import co.fallsoft.vipi.ui.vipiPressScale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ChatsInbox(
    model: VipiModel,
    listState: LazyListState,
    waterClock: WaterClock,
    searchQuery: String = "",
    onSearchQueryChange: (String) -> Unit = {},
) {
    val chat = model.chat
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var accountSheet by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(model.notificationPrompts) { model.notificationPrompts.refreshAvailability() }
    var requestsSheet by rememberSaveable { mutableStateOf(false) }
    val threads = chat?.threads.orEmpty()
    val acceptedThreads =
        remember(threads, chat?.blockedPeers, chat?.pendingRequestPeers) {
            chat?.acceptedThreads.orEmpty()
        }
    val requestThreads =
        remember(threads, chat?.blockedPeers, chat?.pendingRequestPeers) {
            chat?.messageRequestThreads.orEmpty()
        }
    val groups = chat?.takeIf { it.userID == model.authentication.userID }?.groups
    val activeGroups =
        remember(groups, groups?.groups) {
            if (groups == null) emptyList()
            else groups.groups.filter { it.role(groups.account) != null }
        }
    var summaries by remember(groups) { mutableStateOf(emptyMap<UUID, Pair<GroupMessage?, Int>>()) }
    LaunchedEffect(groups, activeGroups, groups?.revision) {
        if (groups != null && activeGroups.isNotEmpty()) {
            // Older histories build their encrypted summary once, outside the UI thread.
            summaries =
                withContext(Dispatchers.IO) {
                    activeGroups.associate { it.id to groups.store.inboxSummary(it.id) }
                }
        }
    }
    val groupRows =
        remember(activeGroups, summaries) {
            activeGroups.map { group ->
                InboxGroup(group, summaries[group.id]?.first, summaries[group.id]?.second ?: 0)
            }
        }
    val rows =
        remember(acceptedThreads, groupRows) {
            (acceptedThreads.map { InboxEntry.Direct(it) } + groupRows).sortedWith(
                compareByDescending<InboxEntry> { it.time }.thenBy { it.key }
            )
        }
    val matchedKeys =
        rememberInboxMatchedKeys(
            chat = chat,
            groups = groups,
            searchQuery = searchQuery,
            rows = rows,
            acceptedThreads = acceptedThreads,
            activeGroups = activeGroups,
            summaries = summaries,
        )
    val visibleRows =
        remember(rows, searchQuery, matchedKeys) {
            val keys = matchedKeys
            if (searchQuery.isBlank() || keys == null) rows else rows.filter { it.key in keys }
        }
    val groupStreaks =
        streakCounts(chat?.streakVault, true, groupRows.map { it.group.id }, groups?.revision ?: 0)
    val streaks =
        streakCounts(chat?.streakVault, false, acceptedThreads.map { it.peer }, chat?.revision ?: 0)
    val ready = chat?.ready == true
    val needsRecovery = chat?.needsDeviceRecovery == true
    val needsSignIn = chat?.needsReauthentication == true
    val loading =
        model.authentication.userID != null &&
            !needsRecovery &&
            !needsSignIn &&
            (!ready || model.chatError != null)
    val newChat = { model.navigate(Screen.NEW_CHAT) }
    val canCompose =
        ready && !needsRecovery && !needsSignIn && chat.userID == model.authentication.userID
    val canInvite = canCompose && chat.profile != null
    val inviteTitle = stringResource(R.string.nav_invite)
    var inviteBusy by remember { mutableStateOf(false) }
    var inviteError by remember { mutableStateOf(false) }
    fun shareInvite() {
        if (inviteBusy || !canInvite) return
        inviteBusy = true
        scope.launch {
            try {
                val text = model.personalInvitationText(context)
                val intent =
                    Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, text)
                context.startActivity(Intent.createChooser(intent, inviteTitle))
                inviteError = false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                inviteError = true
            } finally {
                inviteBusy = false
            }
        }
    }
    val newChatLabel = stringResource(R.string.nav_new_chat)
    val motionEnabled = rememberVipiMotionEnabled()
    var searchOpen by
        rememberSaveable(model.authentication.userID) { mutableStateOf(searchQuery.isNotEmpty()) }
    val searchActive = searchOpen || searchQuery.isNotEmpty()
    // The action belongs to the conversation pane on expanded/folded widths.
    // The outer canvas still covers the complete edge-to-edge window.
    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        ConversationWaterScene(
            model.immersionMode,
            model.animateConversationBackground,
            Modifier.matchParentSize(),
            waterClock,
            plainBackground = prefersIncreasedContrast(),
            listSurface = true,
        )
        Scaffold(
            modifier = Modifier.widthIn(max = 680.dp).fillMaxSize(),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            floatingActionButtonPosition = FabPosition.End,
            floatingActionButton = {
                if (!searchActive) {
                    InboxComposeFab(
                        canCompose = canCompose,
                        hasRows = rows.isNotEmpty(),
                        ready = ready,
                        newChatLabel = newChatLabel,
                        motionEnabled = motionEnabled,
                        onNewChat = newChat,
                    )
                }
            },
        ) { insets ->
            Box(Modifier.fillMaxSize().padding(insets), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 680.dp).fillMaxSize()) {
                    var showingFeedbackSurvey by remember(chat) { mutableStateOf(false) }
                    InboxHeaderWithSearch(
                        model,
                        canCompose,
                        rows.isNotEmpty(),
                        searchQuery,
                        motionEnabled,
                        onSearchQueryChange,
                        searchOpen = searchOpen,
                        onSearchOpenChange = { searchOpen = it },
                    )
                    if (canCompose)
                        FeedbackInvitation(
                            chat,
                            model.feedbackSession,
                            onVisibilityChanged = { showingFeedbackSurvey = it },
                        )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .65f)
                    )
                    val showPopulatedPrompt =
                        !showingFeedbackSurvey &&
                            requestThreads.isEmpty() &&
                            model.notificationPrompts.shouldShowPopulatedInboxPrompt(
                                signedInReady = canCompose,
                                hasConversations = rows.isNotEmpty(),
                            )
                    AnimatedVisibility(
                        visible = showPopulatedPrompt,
                        enter = VipiMotion.bannerEnter(motionEnabled),
                        exit = VipiMotion.bannerExit(motionEnabled),
                    ) {
                        PopulatedInboxNotificationBanner(
                            coordinator = model.notificationPrompts,
                            onPermissionChanged = model::notificationPermissionChanged,
                        )
                    }
                    // Reserve the complete 56dp FAB +16dp placement gap +16dp
                    // breathing room, so the final row scrolls fully above it.
                    val listBottomPadding =
                        if (!searchActive && (rows.isNotEmpty() || canCompose)) 88.dp else 0.dp
                    InboxLazyListViewport(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        listState = listState,
                        bottomPadding = listBottomPadding,
                    ) { emptyMinHeight ->
                        if (chat != null && needsRecovery)
                            item("recovery") {
                                Box(Modifier.padding(20.dp)) {
                                    DeviceRecoveryCard(chat) {
                                        model.authentication.signIn(
                                            context,
                                            expectedUser = chat.userID,
                                        )
                                    }
                                }
                            }
                        else if (chat != null && needsSignIn)
                            item("authorization") {
                                Box(Modifier.padding(20.dp)) {
                                    ReauthenticationCard(
                                        chat,
                                        model.authentication.busy,
                                        model.authentication.error,
                                    ) { expected ->
                                        model.authentication.signIn(
                                            context,
                                            expectedUser = expected,
                                        )
                                    }
                                }
                            }
                        if (loading)
                            item("loading") {
                                Column(
                                    Modifier.padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (chat?.busy == true)
                                        Text(
                                            stringResource(R.string.inbox_connecting),
                                            style = MaterialTheme.typography.titleMedium,
                                        )
                                    Text(
                                        model.chatError
                                            ?: chat?.notice
                                            ?: stringResource(R.string.conversations_local),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (chat?.busy == true)
                                        CircularProgressIndicator(Modifier.size(24.dp))
                                    else
                                        TextButton(
                                            onClick = { scope.launch { model.activateChats() } }
                                        ) {
                                            Text(stringResource(R.string.inbox_try_again))
                                        }
                                }
                            }
                        else {
                            if (model.waitingForInviter && model.pendingInvitation != null) {
                                item("invitation-waiting") {
                                    Column(
                                        vipiAnimateItem(
                                            motionEnabled,
                                            Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                                        )
                                    ) {
                                        Text(
                                            stringResource(R.string.invitation_waiting_for_friend),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Row {
                                            TextButton(onClick = model::retryInvitation) {
                                                Text(stringResource(R.string.inbox_try_again))
                                            }
                                            TextButton(
                                                onClick = {
                                                    model.dismissInvitationError(discard = true)
                                                }
                                            ) {
                                                Text(
                                                    stringResource(
                                                        R.string.dismiss_friend_invitation
                                                    )
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            if (!needsSignIn && !needsRecovery)
                                chat?.notice?.let { notice ->
                                    item("notice") {
                                        Text(
                                            notice,
                                            vipiAnimateItem(motionEnabled, Modifier.padding(20.dp)),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            if (chat != null && requestThreads.isNotEmpty()) {
                                item("message-requests-banner") {
                                    MessageRequestsBanner(
                                        chat,
                                        requestThreads,
                                        modifier = vipiAnimateItem(motionEnabled),
                                    ) {
                                        requestsSheet = true
                                    }
                                }
                            }
                            if (rows.isNotEmpty() && chat != null) {
                                inboxSearchEmptyItem(searchQuery, matchedKeys, visibleRows)
                                items(visibleRows, key = { it.key }) { row ->
                                    val rowModifier = vipiAnimateItem(motionEnabled)
                                    when (row) {
                                        is InboxEntry.Direct ->
                                            InboxConversationRow(
                                                chat,
                                                row.thread,
                                                streaks[row.thread.peer] ?: 0,
                                                modifier = rowModifier,
                                            ) {
                                                model.openConversation(row.thread.peer)
                                            }
                                        is InboxGroup ->
                                            InboxRow(
                                                row.group.id,
                                                row.group.title,
                                                row.unread,
                                                row.latest?.createdAt,
                                                groupStreaks[row.group.id] ?: 0,
                                                true,
                                                { model.openInboxGroup(row.group.id) },
                                                modifier = rowModifier,
                                            ) {
                                                row.latest?.let { message ->
                                                    InboxMessagePreview(
                                                        chat,
                                                        ConversationRef.Group(row.group.id),
                                                        message.renderID,
                                                        message.text,
                                                        row.unread > 0,
                                                    )
                                                }
                                                    ?: Text(
                                                        stringResource(R.string.groups_title),
                                                        color =
                                                            MaterialTheme.colorScheme
                                                                .onSurfaceVariant,
                                                    )
                                            }
                                    }
                                }
                                if (shouldShowInboxInviteCard(canInvite, searchQuery)) {
                                    item("inbox-invite") {
                                        InboxInviteCard(
                                            busy = inviteBusy,
                                            error = inviteError,
                                            motionEnabled = motionEnabled,
                                            modifier = vipiAnimateItem(motionEnabled),
                                            onInvite = ::shareInvite,
                                        )
                                    }
                                }
                            } else if (model.authentication.userID == null)
                                item("account") {
                                    InboxSignedOutPrompt(
                                        model,
                                        motionEnabled,
                                        minHeight = emptyMinHeight,
                                    ) {
                                        accountSheet = true
                                    }
                                }
                            else if (!needsRecovery && !needsSignIn && requestThreads.isEmpty())
                                item("empty") {
                                    InboxEmptyPrompt(
                                        model,
                                        canCompose = canCompose,
                                        canInvite = canInvite,
                                        inviteBusy = inviteBusy,
                                        inviteError = inviteError,
                                        onInvite = ::shareInvite,
                                        ready = ready,
                                        newChatLabel = newChatLabel,
                                        motionEnabled = motionEnabled,
                                        minHeight = emptyMinHeight,
                                        onNewChat = newChat,
                                    )
                                }
                            else if (!needsRecovery && !needsSignIn && canInvite)
                                item("inbox-invite-requests-only") {
                                    InboxInviteCard(
                                        busy = inviteBusy,
                                        error = inviteError,
                                        motionEnabled = motionEnabled,
                                        modifier = vipiAnimateItem(motionEnabled),
                                        onInvite = ::shareInvite,
                                    )
                                }
                        }
                    }
                }
            }
        }
    }
    if (requestsSheet && chat != null && requestThreads.isNotEmpty())
        MessageRequestsSheet(
            chat,
            requestThreads,
            { peer ->
                requestsSheet = false
                model.openConversation(peer)
            },
        ) {
            requestsSheet = false
        }
    if (accountSheet)
        MamboAccountSheet(model, signIn = true, onDismiss = { accountSheet = false }) {
            accountSheet = false
        }
}

@Composable
private fun InboxLazyListViewport(
    modifier: Modifier,
    listState: LazyListState,
    bottomPadding: androidx.compose.ui.unit.Dp,
    content: androidx.compose.foundation.lazy.LazyListScope.(androidx.compose.ui.unit.Dp) -> Unit,
) {
    BoxWithConstraints(modifier) {
        val emptyMinHeight = (maxHeight - bottomPadding).coerceAtLeast(360.dp)
        LazyColumn(
            Modifier.fillMaxSize().testTag("inbox-list"),
            state = listState,
            contentPadding = PaddingValues(bottom = bottomPadding),
        ) {
            content(emptyMinHeight)
        }
    }
}

@Composable
private fun InboxComposeFab(
    canCompose: Boolean,
    hasRows: Boolean,
    ready: Boolean,
    newChatLabel: String,
    motionEnabled: Boolean,
    onNewChat: () -> Unit,
) {
    if (canCompose) NewChatFab(onNewChat, motionEnabled = motionEnabled)
    else if (hasRows) {
        val fabInteraction = remember { MutableInteractionSource() }
        FloatingActionButton(
            onClick = { if (ready) onNewChat() },
            interactionSource = fabInteraction,
            containerColor =
                if (ready) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceVariant,
            contentColor =
                if (ready) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier =
                Modifier.vipiPressScale(
                        fabInteraction,
                        enabled = ready,
                        motionEnabled = motionEnabled,
                    )
                    .testTag("inbox-compose")
                    .semantics {
                        contentDescription = newChatLabel
                        if (!ready) disabled()
                    },
        ) {
            Icon(Icons.Outlined.Edit, null)
        }
    }
}

internal sealed interface InboxEntry {
    val time: Long?
    val key: String

    data class Direct(val thread: ChatThread) : InboxEntry {
        override val time
            get() = thread.latest?.displayTimeMs

        override val key
            get() = thread.peer.toString()
    }
}

internal data class InboxGroup(
    val group: GroupSnapshot,
    val latest: GroupMessage?,
    val unread: Int,
) : InboxEntry {
    override val time
        get() = latest?.createdAt

    override val key
        get() = "group-${group.id}"
}

@Composable
private fun androidx.compose.foundation.lazy.LazyItemScope.InboxEmptyPrompt(
    model: VipiModel,
    canCompose: Boolean,
    canInvite: Boolean,
    inviteBusy: Boolean,
    inviteError: Boolean,
    onInvite: () -> Unit,
    ready: Boolean,
    newChatLabel: String,
    motionEnabled: Boolean,
    minHeight: androidx.compose.ui.unit.Dp,
    onNewChat: () -> Unit,
) {
    val showNotificationCard =
        model.notificationPrompts.shouldShowEmptyInboxPrompt(
            signedInReady = canCompose,
            isEmpty = true,
        )
    Column(
        (if (showNotificationCard)
                Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 20.dp)
            else Modifier.fillParentMaxWidth().heightIn(min = minHeight).padding(24.dp))
            .testTag("inbox-empty"),
        verticalArrangement = if (showNotificationCard) Arrangement.Top else Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (showNotificationCard) {
            EmptyInboxNotificationCard(
                coordinator = model.notificationPrompts,
                onPermissionChanged = model::notificationPermissionChanged,
                modifier = Modifier.widthIn(max = 380.dp),
            )
            Spacer(Modifier.height(20.dp))
        }
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
            Icon(
                Icons.Outlined.Forum,
                null,
                Modifier.padding(18.dp).size(32.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.height(18.dp))
        Text(
            stringResource(R.string.inbox_find_or_invite),
            textAlign = TextAlign.Center,
            fontSize = 23.sp,
            lineHeight = 29.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            stringResource(R.string.inbox_empty_any_friend),
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (canInvite) {
            Spacer(Modifier.height(20.dp))
            val inviteInteraction = remember { MutableInteractionSource() }
            Button(
                onClick = onInvite,
                enabled = !inviteBusy,
                interactionSource = inviteInteraction,
                shape = RoundedCornerShape(18.dp),
                modifier =
                    Modifier.fillMaxWidth()
                        .widthIn(max = 320.dp)
                        .heightIn(min = 52.dp)
                        .vipiPressScale(
                            inviteInteraction,
                            enabled = !inviteBusy,
                            motionEnabled = motionEnabled,
                        )
                        .testTag("inbox-invite-friend"),
            ) {
                Icon(Icons.Outlined.PersonAdd, null, Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(R.string.nav_invite),
                    style = MaterialTheme.typography.titleMedium,
                )
            }
            AnimatedVisibility(
                visible = inviteError,
                enter = VipiMotion.bannerEnter(motionEnabled),
                exit = VipiMotion.bannerExit(motionEnabled),
            ) {
                Text(
                    stringResource(R.string.invitation_share_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
        if (canCompose) {
            Spacer(Modifier.height(if (canInvite) 10.dp else 20.dp))
            OutlinedButton(
                onClick = onNewChat,
                enabled = ready,
                shape = RoundedCornerShape(18.dp),
                modifier =
                    Modifier.fillMaxWidth()
                        .widthIn(max = 320.dp)
                        .heightIn(min = 48.dp)
                        .testTag("inbox-find-username"),
            ) {
                Icon(Icons.Outlined.Search, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.inbox_find_by_username))
            }
        }
        if (!canCompose) Spacer(Modifier.height(16.dp))
        if (!canCompose) {
            val composeInteraction = remember { MutableInteractionSource() }
            Button(
                onClick = onNewChat,
                enabled = ready,
                interactionSource = composeInteraction,
                modifier =
                    Modifier.heightIn(min = 48.dp)
                        .vipiPressScale(
                            composeInteraction,
                            enabled = ready,
                            motionEnabled = motionEnabled,
                        )
                        .testTag("inbox-compose")
                        .semantics { contentDescription = newChatLabel },
            ) {
                Text(newChatLabel, style = MaterialTheme.typography.titleMedium)
            }
        }
        Spacer(Modifier.height(8.dp))
        TextButton(
            onClick = { model.openGuide() },
            modifier = Modifier.testTag("inbox-empty-tour"),
        ) {
            Text(stringResource(R.string.mambo_reentry))
        }
    }
}
