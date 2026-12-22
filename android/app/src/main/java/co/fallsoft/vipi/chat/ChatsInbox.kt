package co.fallsoft.vipi.chat

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FabPosition
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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
import co.fallsoft.vipi.notifications.OemBatteryGuidanceBanner
import co.fallsoft.vipi.notifications.OemBatteryOptimization
import co.fallsoft.vipi.notifications.OemBatteryRecoveryTracker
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
private fun GuestInboxMeterSlot(
    model: VipiModel,
    chat: ChatSession?,
    needsRecovery: Boolean,
    needsSignIn: Boolean,
) {
    val isGuest = model.authentication.isGuest || chat?.isGuest == true
    if (!isGuest || needsRecovery || needsSignIn || chat?.guestExpired == true) return
    GuestMessageMeterStrip(
        count = chat?.guestOutboundCount ?: 0,
        cap = chat?.guestOutboundCap ?: co.fallsoft.vipi.auth.GuestProtocol.OUTBOUND_MESSAGE_CAP,
        onSaveAccount = { model.showGuestClaimSheet = true },
    )
}

@Composable
private fun GuestInboxExpiredSlot(
    model: VipiModel,
    scope: kotlinx.coroutines.CoroutineScope,
) {
    GuestExpiredRecoveryCard(
        onStartFresh = {
            scope.launch {
                co.fallsoft.vipi.app.startFreshAfterGuestExpired(model, openSignIn = false)
            }
        },
        onSignIn = {
            scope.launch {
                co.fallsoft.vipi.app.startFreshAfterGuestExpired(model, openSignIn = true)
            }
        },
    )
}

private fun isInboxLoading(
    userID: String?,
    needsRecovery: Boolean,
    needsSignIn: Boolean,
    chat: ChatSession?,
    ready: Boolean,
    chatError: String?,
): Boolean =
    userID != null &&
        !needsRecovery &&
        !needsSignIn &&
        chat?.guestExpired != true &&
        (!ready || chatError != null)

@Composable
private fun rememberInboxGroupRows(
    activeGroups: List<GroupSnapshot>,
    summaries: Map<UUID, Pair<GroupMessage?, Int>>,
): List<InboxGroup> =
    remember(activeGroups, summaries) {
        activeGroups.map { group ->
            InboxGroup(group, summaries[group.id]?.first, summaries[group.id]?.second ?: 0)
        }
    }

@Composable
private fun rememberSortedInboxRows(
    acceptedThreads: List<ChatThread>,
    groupRows: List<InboxGroup>,
): List<InboxEntry> =
    remember(acceptedThreads, groupRows) {
        (acceptedThreads.map { InboxEntry.Direct(it) } + groupRows).sortedWith(
            compareByDescending<InboxEntry> { it.time }.thenBy { it.key }
        )
    }

@Composable
private fun rememberInboxVisibleRows(
    rows: List<InboxEntry>,
    searchQuery: String,
    matchedKeys: Set<String>?,
): List<InboxEntry> =
    remember(rows, searchQuery, matchedKeys) {
        if (searchQuery.isBlank() || matchedKeys == null) rows
        else rows.filter { it.key in matchedKeys }
    }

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
    val groupRows = rememberInboxGroupRows(activeGroups, summaries)
    val rows = rememberSortedInboxRows(acceptedThreads, groupRows)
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
    val visibleRows = rememberInboxVisibleRows(rows, searchQuery, matchedKeys)
    val groupIds = remember(groupRows) { groupRows.map { it.group.id } }
    val acceptedPeerIds = remember(acceptedThreads) { acceptedThreads.map { it.peer } }
    val groupStreaks = streakCounts(chat?.streakVault, true, groupIds, groups?.revision ?: 0)
    val streaks = streakCounts(chat?.streakVault, false, acceptedPeerIds, chat?.revision ?: 0)
    val ready = chat?.ready == true
    val needsRecovery = chat?.needsDeviceRecovery == true
    val needsSignIn = chat?.needsReauthentication == true
    val isGuest = model.authentication.isGuest || chat?.isGuest == true
    val loading =
        isInboxLoading(
            model.authentication.userID,
            needsRecovery,
            needsSignIn,
            chat,
            ready,
            model.chatError,
        )
    val newChat: () -> Unit = {
        if (isGuest) model.showGuestClaimSheet = true else model.navigate(Screen.NEW_CHAT)
    }
    val canCompose =
        ready &&
            !needsRecovery &&
            !needsSignIn &&
            !isGuest &&
            chat.userID == model.authentication.userID
    val canInvite = canCompose && chat.profile != null
    val inviteTitle = stringResource(R.string.nav_invite)
    var inviteBusy by remember { mutableStateOf(false) }
    var inviteError by remember { mutableStateOf(false) }
    val batteryTracker = remember(context) { OemBatteryRecoveryTracker(context) }
    val originActive = canCompose && !model.replayingGuide && !accountSheet && !requestsSheet
    val devChat =
        rememberDeveloperContactLauncher(
            model,
            chat,
            enabled = canCompose,
            isOriginActive = { originActive },
        )
    InboxDeveloperChatEffect(model, chat, originActive, devChat.start)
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
    val inviteCardEndPadding =
        inboxInviteCardEndPaddingDp(
                screenHeightDp = LocalConfiguration.current.screenHeightDp,
                fabVisible = !searchActive && (canCompose || rows.isNotEmpty()),
            )
            .dp
    InboxInitialTopAnchorEffect(
        resetKey = model.authentication.userID to groups,
        listState = listState,
        rows = rows,
        searchActive = searchActive,
    )
    // The action belongs to the conversation pane on expanded/folded widths.
    // The outer canvas still covers the complete edge-to-edge window.
    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.TopCenter,
    ) {
        ConversationWaterScene(
            deep = model.immersionMode == co.fallsoft.vipi.immersion.ImmersionMode.FULL_MESSAGES,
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
                    GuestInboxMeterSlot(model, chat, needsRecovery, needsSignIn)
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .65f)
                    )
                    InboxTopPromptBannerSlot(
                        model = model,
                        canCompose = canCompose,
                        hasRows = rows.isNotEmpty(),
                        suppressed = showingFeedbackSurvey || requestThreads.isNotEmpty(),
                        searchActive = searchActive,
                        batteryTracker = batteryTracker,
                        developerError = devChat.error,
                        onDismissDeveloperError = devChat.clearError,
                        motionEnabled = motionEnabled,
                    )
                    // Reserve the complete 56dp FAB +16dp placement gap +16dp
                    // breathing room, so the final row scrolls fully above it.
                    val listBottomPadding =
                        if (!searchActive && (rows.isNotEmpty() || canCompose)) 88.dp else 0.dp
                    InboxLazyListViewport(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        listState = listState,
                        bottomPadding = listBottomPadding,
                    ) { emptyMinHeight ->
                        if (chat != null && chat.guestExpired)
                            item("guest-expired") { GuestInboxExpiredSlot(model, scope) }
                        else if (chat != null && needsRecovery)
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
                                        onSignOut = { model.signOutFromOnboarding() },
                                        signOutEnabled =
                                            !model.signingOut && !model.authentication.busy,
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
                                InboxLoadingItem(
                                    model = model,
                                    chat = chat,
                                    onRetry = { scope.launch { model.activateChats() } },
                                )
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
                                                        skipTranslation =
                                                            message.hasMediaOnlyPlaceholder,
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
                                            endPadding = inviteCardEndPadding,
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
                                        emptyInboxState(
                                            canCompose,
                                            canInvite,
                                            inviteBusy,
                                            inviteError,
                                            devChat,
                                            ready,
                                            newChatLabel,
                                            motionEnabled,
                                            emptyMinHeight,
                                        ),
                                        EmptyInboxActions(
                                            ::shareInvite,
                                            devChat.start,
                                            { model.openGroups(create = true, query = "") },
                                            newChat,
                                        ),
                                    )
                                }
                            else if (!needsRecovery && !needsSignIn && canInvite)
                                item("inbox-invite-requests-only") {
                                    InboxInviteCard(
                                        busy = inviteBusy,
                                        error = inviteError,
                                        motionEnabled = motionEnabled,
                                        modifier = vipiAnimateItem(motionEnabled),
                                        endPadding = inviteCardEndPadding,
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
    InboxAccountSheetSlot(accountSheet, model) { accountSheet = false }
}

@Composable
private fun InboxAccountSheetSlot(
    visible: Boolean,
    model: VipiModel,
    onClose: () -> Unit,
) {
    if (!visible) return
    val closeAndGuard: () -> Unit = {
        onClose()
        if (model.authentication.userID == null) model.pendingDeveloperChat = false
    }
    MamboAccountSheet(
        model,
        signIn = true,
        onDismiss = closeAndGuard,
        onContinueWithoutAccount = closeAndGuard,
    )
}

@Composable
private fun InboxDeveloperChatEffect(
    model: VipiModel,
    chat: ChatSession?,
    readyToConsume: Boolean,
    startLookup: () -> Unit,
) {
    LaunchedEffect(model.pendingDeveloperChat, readyToConsume, chat, model.screen) {
        consumePendingDeveloperChat(
            model = model,
            chat = chat,
            readyToConsume = readyToConsume,
            hasPendingInvitation = hasActiveFriendInvitation(model),
            startLookup = startLookup,
        )
    }
}

private fun emptyInboxState(
    canCompose: Boolean,
    canInvite: Boolean,
    inviteBusy: Boolean,
    inviteError: Boolean,
    devChat: DeveloperContactLauncher,
    ready: Boolean,
    newChatLabel: String,
    motionEnabled: Boolean,
    minHeight: androidx.compose.ui.unit.Dp,
) =
    EmptyInboxUiState(
        canCompose,
        canInvite,
        inviteBusy,
        inviteError,
        devChat.busy,
        devChat.error,
        ready,
        newChatLabel,
        motionEnabled,
        minHeight,
    )

@Composable
private fun InboxTopPromptBannerSlot(
    model: VipiModel,
    canCompose: Boolean,
    hasRows: Boolean,
    suppressed: Boolean,
    searchActive: Boolean,
    batteryTracker: OemBatteryRecoveryTracker,
    developerError: String?,
    onDismissDeveloperError: () -> Unit,
    motionEnabled: Boolean,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var resumeTick by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val showPopulatedPrompt =
        !suppressed &&
            model.notificationPrompts.shouldShowPopulatedInboxPrompt(
                signedInReady = canCompose,
                hasConversations = hasRows,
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
    val batteryCandidate = canCompose && !searchActive && !suppressed && !showPopulatedPrompt
    val notificationsAllowed = model.notificationPrompts.notificationsAllowed
    var showBattery by remember { mutableStateOf(false) }
    LaunchedEffect(
        context,
        batteryTracker,
        batteryCandidate,
        notificationsAllowed,
        batteryTracker.revision,
        resumeTick,
    ) {
        showBattery =
            if (!batteryCandidate || !notificationsAllowed) {
                false
            } else {
                withContext(Dispatchers.IO) {
                    batteryTracker.shouldShow(
                        notificationsAllowed = true,
                        ignoringBatteryOptimizations =
                            OemBatteryOptimization.isIgnoringBatteryOptimizations(context),
                    )
                }
            }
    }
    AnimatedVisibility(
        visible = showBattery,
        enter = VipiMotion.bannerEnter(motionEnabled),
        exit = VipiMotion.bannerExit(motionEnabled),
    ) {
        OemBatteryGuidanceBanner(onDismiss = { batteryTracker.dismiss() })
    }
    AnimatedVisibility(
        visible = shouldShowPopulatedDeveloperError(hasRows, developerError),
        enter = VipiMotion.bannerEnter(motionEnabled),
        exit = VipiMotion.bannerExit(motionEnabled),
    ) {
        developerError?.let { message ->
            DeveloperContactErrorBanner(message = message, onDismiss = onDismissDeveloperError)
        }
    }
}

internal fun shouldShowInboxErrorSignOut(
    userID: String?,
    chatError: String?,
    chatNotice: String?,
    chatBusy: Boolean,
): Boolean = userID != null && !chatBusy && (chatError != null || chatNotice != null)

@Composable
private fun InboxLoadingItem(model: VipiModel, chat: ChatSession?, onRetry: () -> Unit) {
    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (chat?.busy == true)
            Text(
                stringResource(R.string.inbox_connecting),
                style = MaterialTheme.typography.titleMedium,
            )
        Text(
            model.chatError ?: chat?.notice ?: stringResource(R.string.conversations_local),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (chat?.busy == true) {
            CircularProgressIndicator(Modifier.size(24.dp))
        } else {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TextButton(onClick = onRetry) { Text(stringResource(R.string.inbox_try_again)) }
                if (
                    shouldShowInboxErrorSignOut(
                        userID = model.authentication.userID,
                        chatError = model.chatError,
                        chatNotice = chat?.notice,
                        chatBusy = chat?.busy == true,
                    )
                ) {
                    TextButton(
                        onClick = { model.signOutFromOnboarding() },
                        enabled = !model.signingOut && !model.authentication.busy,
                        modifier = Modifier.testTag("inbox-sign-out"),
                    ) {
                        Text(stringResource(R.string.auth_sign_out_action))
                    }
                }
            }
        }
    }
}

internal fun consumePendingDeveloperChat(
    model: VipiModel,
    chat: ChatSession?,
    readyToConsume: Boolean,
    hasPendingInvitation: Boolean = hasActiveFriendInvitation(model),
    startLookup: () -> Unit,
) {
    if (!model.pendingDeveloperChat || !readyToConsume || model.screen != Screen.HOME) return
    model.pendingDeveloperChat = false
    if (DeveloperContactPolicy.shouldShow(chat, hasPendingInvitation = hasPendingInvitation)) {
        startLookup()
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
