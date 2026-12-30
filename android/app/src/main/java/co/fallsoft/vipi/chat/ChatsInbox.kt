package co.fallsoft.vipi.chat

import android.content.Intent
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FabPosition
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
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
import co.fallsoft.vipi.immersion.ImmersionTrendAdvisorCard
import co.fallsoft.vipi.notifications.NotificationPromptSurface
import co.fallsoft.vipi.notifications.OemBatteryGuidanceBanner
import co.fallsoft.vipi.notifications.OemBatteryOptimization
import co.fallsoft.vipi.notifications.OemBatteryRecoveryTracker
import co.fallsoft.vipi.quota.TrendPromptResponse
import co.fallsoft.vipi.ui.ConversationWallpaperBackdrop
import co.fallsoft.vipi.ui.VipiHaptics
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.WaterClock
import co.fallsoft.vipi.ui.prefersIncreasedContrast
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiAnimateItem
import co.fallsoft.vipi.ui.vipiPalette
import co.fallsoft.vipi.ui.vipiPressScale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun InboxCalmPromptsSlot(
    model: VipiModel,
    chat: ChatSession,
    showingFeedbackSurvey: Boolean,
    motionEnabled: Boolean,
    onFeedbackVisibilityChanged: (Boolean) -> Unit,
) {
    FeedbackInvitation(
        chat,
        model.feedbackSession,
        onVisibilityChanged = onFeedbackVisibilityChanged,
    )
    ImmersionTrendAdvisorSlot(
        model = model,
        chat = chat,
        showingFeedbackSurvey = showingFeedbackSurvey,
        motionEnabled = motionEnabled,
    )
}

@Composable
private fun ImmersionTrendAdvisorSlot(
    model: VipiModel,
    chat: ChatSession,
    showingFeedbackSurvey: Boolean,
    motionEnabled: Boolean,
) {
    val quota = chat.immersionQuota
    LaunchedEffect(
        chat,
        model.feedbackSession,
        showingFeedbackSurvey,
        model.authentication.userID,
        model.deletion.active,
    ) {
        if (showingFeedbackSurvey) return@LaunchedEffect
        val returned = chat.takeTrendAdvisorReturn()
        if (!returned) return@LaunchedEffect
        kotlinx.coroutines.delay(700L)
        quota.evaluateCalmInboxPrompt(
            sessionId = model.feedbackSession,
            isSignedIn = model.authentication.userID != null,
            isGuest = model.authentication.isGuest || chat.isGuest,
            isCalmIdleBreak = !showingFeedbackSurvey,
            isMidConversation = false,
            isDowntimeOrAloneTimeActive = chat.isDowntimeActiveNow(),
            isOnboardingActive = model.replayingGuide,
            isAccountDeletionInProgress = model.deletion.active,
        )
    }
    AnimatedVisibility(
        visible = quota.calmTrendPromptVisible && !showingFeedbackSurvey,
        enter = VipiMotion.bannerEnter(motionEnabled),
        exit = VipiMotion.bannerExit(motionEnabled),
    ) {
        ImmersionTrendAdvisorCard(
            onSeeUnlimited = {
                quota.respondToCalmPrompt(
                    TrendPromptResponse.SEE_UNLIMITED,
                    model.feedbackSession,
                )
            },
            onNotNow = {
                quota.respondToCalmPrompt(TrendPromptResponse.NOT_NOW, model.feedbackSession)
            },
            onDontAskAgain = {
                quota.respondToCalmPrompt(
                    TrendPromptResponse.DONT_ASK_AGAIN,
                    model.feedbackSession,
                )
            },
        )
    }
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
private fun rememberInboxFilteredRows(
    mainRows: List<InboxEntry>,
    archivedRows: List<InboxEntry>,
    filterMode: InboxFilterMode,
    noAccountOnly: Boolean,
    contacts: Map<UUID, ChatProfile>,
    directPrefs: Map<UUID, ChatListPrefs>,
    groupPrefs: Map<UUID, co.fallsoft.vipi.groups.GroupPreferences>,
    searchQuery: String,
): List<InboxEntry> =
    remember(
        mainRows,
        archivedRows,
        filterMode,
        noAccountOnly,
        contacts,
        directPrefs,
        groupPrefs,
        searchQuery,
    ) {
        if (searchQuery.isNotBlank()) inboxSearchCandidateRows(mainRows, archivedRows, searchQuery)
        else if (noAccountOnly) {
            mainRows.filter { entry ->
                entry is InboxEntry.Direct && contacts[entry.thread.peer]?.isGuest == true
            }
        } else
            ChatListRules.filterEntries(
                items = mainRows,
                filter = filterMode,
                isGroup = { it is InboxGroup },
                realUnread = { resolveInboxRowMeta(it, directPrefs, groupPrefs).realUnread },
                manualUnread = { resolveInboxRowMeta(it, directPrefs, groupPrefs).manualUnread },
                archived = { resolveInboxRowMeta(it, directPrefs, groupPrefs).archived },
            )
    }

private fun androidx.compose.foundation.lazy.LazyListScope.inboxStatusItems(
    model: VipiModel,
    chat: ChatSession?,
    context: android.content.Context,
    scope: kotlinx.coroutines.CoroutineScope,
    needsRecovery: Boolean,
    needsSignIn: Boolean,
    loading: Boolean,
    motionEnabled: Boolean,
) {
    if (chat != null && chat.guestExpired) {
        item("guest-expired") { GuestInboxExpiredSlot(model, scope) }
    } else if (chat != null && needsRecovery) {
        item("recovery") {
            Box(Modifier.padding(20.dp)) {
                DeviceRecoveryCard(chat) {
                    model.authentication.signIn(context, expectedUser = chat.userID)
                }
            }
        }
    } else if (chat != null && needsSignIn) {
        item("authorization") {
            Box(Modifier.padding(20.dp)) {
                ReauthenticationCard(
                    chat,
                    model.authentication.busy,
                    model.authentication.error,
                    onSignOut = { model.signOutFromOnboarding() },
                    signOutEnabled = !model.signingOut && !model.authentication.busy,
                ) { expected ->
                    model.authentication.signIn(context, expectedUser = expected)
                }
            }
        }
    }
    if (loading) {
        item("loading") {
            InboxLoadingItem(model, chat) { scope.launch { model.activateChats() } }
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.inboxTopBannerItems(
    model: VipiModel,
    chat: ChatSession?,
    needsSignIn: Boolean,
    needsRecovery: Boolean,
    requestThreads: List<ChatThread>,
    motionEnabled: Boolean,
    onOpenRequests: () -> Unit,
) {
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
                    TextButton(onClick = { model.dismissInvitationError(discard = true) }) {
                        Text(stringResource(R.string.dismiss_friend_invitation))
                    }
                }
            }
        }
    }
    if (!needsSignIn && !needsRecovery) {
        chat?.notice?.let { notice ->
            item("notice") {
                Text(
                    notice,
                    vipiAnimateItem(motionEnabled, Modifier.padding(20.dp)),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    if (chat != null && requestThreads.isNotEmpty()) {
        item("message-requests-banner") {
            MessageRequestsBanner(chat, requestThreads, vipiAnimateItem(motionEnabled)) {
                onOpenRequests()
            }
        }
    }
}

private fun launchPersonalInviteShare(
    model: VipiModel,
    context: android.content.Context,
    scope: kotlinx.coroutines.CoroutineScope,
    inviteTitle: String,
    onBusy: (Boolean) -> Unit,
    onError: (Boolean) -> Unit,
) {
    onBusy(true)
    scope.launch {
        try {
            val text = model.personalInvitationText(context)
            val intent =
                Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
            context.startActivity(Intent.createChooser(intent, inviteTitle))
            onError(false)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            onError(true)
        } finally {
            onBusy(false)
        }
    }
}

private fun androidx.compose.foundation.lazy.LazyListScope.inboxFallbackItems(
    model: VipiModel,
    needsRecovery: Boolean,
    needsSignIn: Boolean,
    requestThreads: List<ChatThread>,
    emptyState: EmptyInboxUiState,
    emptyActions: EmptyInboxActions,
    onOpenAccount: () -> Unit,
    emptyMinHeight: androidx.compose.ui.unit.Dp,
    motionEnabled: Boolean,
) {
    if (model.authentication.userID == null) {
        item("account") {
            InboxSignedOutPrompt(model, motionEnabled, minHeight = emptyMinHeight) {
                onOpenAccount()
            }
        }
    } else if (!needsRecovery && !needsSignIn && requestThreads.isEmpty()) {
        item("empty") { InboxEmptyPrompt(model, emptyState, emptyActions) }
    } else if (!needsRecovery && !needsSignIn) {
        item("inbox-requests-helper-rows") {
            InboxEmptyPrompt(model, emptyState, emptyActions)
        }
    }
}

private data class InboxRowSets(
    val acceptedThreads: List<ChatThread>,
    val requestThreads: List<ChatThread>,
    val activeGroups: List<GroupSnapshot>,
    val groupRows: List<InboxGroup>,
    val baseRows: List<InboxEntry>,
    val mainRows: List<InboxEntry>,
    val archivedRows: List<InboxEntry>,
    val directPrefs: Map<UUID, ChatListPrefs>,
    val groupPrefs: Map<UUID, co.fallsoft.vipi.groups.GroupPreferences>,
    val summaries: Map<UUID, Pair<GroupMessage?, Int>>,
)

@Composable
private fun rememberInboxDerivedState(
    model: VipiModel,
    chat: ChatSession?,
    groups: co.fallsoft.vipi.groups.GroupsSession?,
    sets: InboxRowSets,
    mgmt: InboxManagementUiState,
    searchQuery: String,
): InboxDerivedState {
    val matchedKeys =
        rememberInboxMatchedKeys(
            chat,
            groups,
            searchQuery,
            sets.baseRows,
            sets.acceptedThreads,
            sets.activeGroups,
            sets.summaries,
        )
    val acceptedPeerIds = remember(sets.acceptedThreads) { sets.acceptedThreads.map { it.peer } }
    val contacts = chat?.contacts.orEmpty()
    val hasNoAccountChats =
        remember(sets.mainRows, contacts) { hasMainInboxGuestPeers(sets.mainRows, contacts) }
    LaunchedEffect(hasNoAccountChats) { if (!hasNoAccountChats) mgmt.noAccountOnly = false }
    val filteredRows =
        rememberInboxFilteredRows(
            sets.mainRows,
            sets.archivedRows,
            mgmt.filterMode,
            mgmt.noAccountOnly,
            contacts,
            sets.directPrefs,
            sets.groupPrefs,
            searchQuery,
        )
    val visibleRows = rememberInboxVisibleRows(filteredRows, searchQuery, matchedKeys)
    val groupIds = remember(sets.groupRows) { sets.groupRows.map { it.group.id } }
    return InboxDerivedState(
        matchedKeys = matchedKeys,
        hasNoAccountChats = hasNoAccountChats,
        visibleRows = visibleRows,
        activeGroupIds = remember(groupIds) { groupIds.toSet() },
        acceptedPeerSet = remember(acceptedPeerIds) { acceptedPeerIds.toSet() },
        groupStreaks = streakCounts(chat?.streakVault, true, groupIds, groups?.revision ?: 0),
        streaks = streakCounts(chat?.streakVault, false, acceptedPeerIds, chat?.revision ?: 0),
    )
}

private data class InboxDerivedState(
    val matchedKeys: Set<String>?,
    val hasNoAccountChats: Boolean,
    val visibleRows: List<InboxEntry>,
    val activeGroupIds: Set<UUID>,
    val acceptedPeerSet: Set<UUID>,
    val groupStreaks: Map<UUID, Int>,
    val streaks: Map<UUID, Int>,
)

@Composable
private fun rememberInboxRowSets(
    chat: ChatSession?,
    groups: co.fallsoft.vipi.groups.GroupsSession?,
): InboxRowSets {
    val threads = chat?.threads.orEmpty()
    val accepted =
        remember(
            chat,
            threads,
            chat?.blockedPeers,
            chat?.acceptedPeers,
            chat?.pendingRequestPeers,
        ) {
            chat?.acceptedThreads.orEmpty()
        }
    val requests =
        remember(
            chat,
            threads,
            chat?.blockedPeers,
            chat?.acceptedPeers,
            chat?.pendingRequestPeers,
        ) {
            chat?.messageRequestThreads.orEmpty()
        }
    val activeGroups =
        remember(groups, groups?.groups) {
            if (groups == null) emptyList()
            else groups.groups.filter { it.role(groups.account) != null }
        }
    val (summaries, groupPrefs) = rememberInboxGroupData(groups, activeGroups)
    val directPrefs = chat?.directListPrefs.orEmpty()
    val groupRows = rememberInboxGroupRows(activeGroups, summaries)
    val baseRows = rememberSortedInboxRows(accepted, groupRows)
    val (mainRows, archivedRows) =
        remember(baseRows, directPrefs, groupPrefs) {
            sortAndPartitionInboxRows(baseRows, directPrefs, groupPrefs)
        }
    return InboxRowSets(
        accepted,
        requests,
        activeGroups,
        groupRows,
        baseRows,
        mainRows,
        archivedRows,
        directPrefs,
        groupPrefs,
        summaries,
    )
}

internal data class ChatsInboxSpatialHooks(
    val active: Boolean = false,
    val nestedScrollConnection: NestedScrollConnection? = null,
    val topHorizonSlot: (@Composable () -> Unit)? = null,
    val bottomOmnibarSlot: (@Composable () -> Unit)? = null,
    val hasCustomizedProfile: Boolean = false,
    val onOpenProfileSetup: (() -> Unit)? = null,
)

private data class InboxSearchState(
    val open: Boolean,
    val setOpen: (Boolean) -> Unit,
    val active: Boolean,
)

@Composable
private fun rememberInboxSearchState(
    userId: String?,
    spatialActive: Boolean,
    searchQuery: String,
): InboxSearchState {
    var searchOpen by rememberSaveable(userId) { mutableStateOf(searchQuery.isNotEmpty()) }
    LaunchedEffect(spatialActive, searchQuery) {
        if (spatialActive && searchQuery.isEmpty()) searchOpen = false
    }
    return InboxSearchState(
        open = searchOpen,
        setOpen = { searchOpen = it },
        active = HomeHorizonHeaderPolicy.isSearchActive(spatialActive, searchOpen, searchQuery),
    )
}

private data class InboxScaffoldChrome(
    val fullBleedHorizon: Boolean,
    val showFallbackHeader: Boolean,
    val scaffoldInsets: WindowInsets,
)

@Composable
private fun rememberInboxScaffoldChrome(
    spatialActive: Boolean,
    searchActive: Boolean,
    selectMode: Boolean,
): InboxScaffoldChrome {
    val fullBleed =
        HomeHorizonHeaderPolicy.shouldUseFullBleedHeader(spatialActive, searchActive, selectMode)
    val fallbackHeader = rememberShowFallbackHeader(spatialActive, searchActive)
    val insets =
        if (fullBleed) WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)
        else WindowInsets.safeDrawing
    return InboxScaffoldChrome(fullBleed, fallbackHeader, insets)
}

@Composable
private fun rememberShowFallbackHeader(spatialActive: Boolean, searchActive: Boolean): Boolean {
    val compactLandscape = LocalConfiguration.current.screenHeightDp < 480
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    return HomeHorizonHeaderPolicy.shouldShowFallbackHeader(
        spatialActive,
        searchActive,
        compactLandscape,
        imeVisible,
    )
}

@Composable
private fun InboxHeaderChrome(
    fullBleedHorizon: Boolean,
    showFallbackHeader: Boolean,
    spatialHooks: ChatsInboxSpatialHooks,
    selectMode: Boolean,
    model: VipiModel,
    canCompose: Boolean,
    hasChats: Boolean,
    searchQuery: String,
    motionEnabled: Boolean,
    onSearchQueryChange: (String) -> Unit,
    searchState: InboxSearchState,
) {
    InboxHeaderSlot(
        fullBleedHorizon,
        showFallbackHeader,
        spatialHooks,
        searchState.active,
        selectMode,
    ) {
        InboxHeaderWithSearch(
            model,
            canCompose,
            hasChats,
            searchQuery,
            motionEnabled,
            onSearchQueryChange,
            searchState.open,
            searchState.setOpen,
            spatialHooks.active,
        )
    }
}

@Composable
private fun ClearRevealOnScroll(listState: LazyListState, mgmt: InboxManagementUiState) {
    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) mgmt.revealedKey = null
    }
}

@Composable
internal fun ChatsInbox(
    model: VipiModel,
    listState: LazyListState,
    waterClock: WaterClock,
    searchQuery: String = "",
    onSearchQueryChange: (String) -> Unit = {},
    spatialHooks: ChatsInboxSpatialHooks = ChatsInboxSpatialHooks(),
    topAnchorState: InboxTopAnchorState =
        remember(model.authentication.userID) {
            InboxTopAnchorState()
        },
) {
    val chat = model.chat
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var accountSheet by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(model.notificationPrompts) { model.notificationPrompts.refreshAvailability() }
    var requestsSheet by rememberSaveable { mutableStateOf(false) }
    val groups = chat?.takeIf { it.userID == model.authentication.userID }?.groups
    val sets = rememberInboxRowSets(chat, groups)
    val acceptedThreads = sets.acceptedThreads
    val requestThreads = sets.requestThreads
    val activeGroups = sets.activeGroups
    val groupRows = sets.groupRows
    val baseRows = sets.baseRows
    val mainRows = sets.mainRows
    val archivedRows = sets.archivedRows
    val directPrefs = sets.directPrefs
    val groupPrefs = sets.groupPrefs
    val mgmt = rememberInboxManagementUiState(model.authentication.userID)
    val rows = mainRows
    val (
        matchedKeys,
        hasNoAccountChats,
        visibleRows,
        activeGroupIds,
        acceptedPeerSet,
        groupStreaks,
        streaks) =
        rememberInboxDerivedState(model, chat, groups, sets, mgmt, searchQuery)
    val ready = chat?.ready == true
    val needsRecovery = chat?.needsDeviceRecovery == true
    val needsSignIn = chat?.needsReauthentication == true
    val isGuest = model.authentication.isGuest || chat?.isGuest == true
    val motionEnabled = rememberVipiMotionEnabled()
    if (mgmt.showingArchived && chat != null && !isGuest) {
        val archivedInput =
            ArchivedChatsInput(
                model,
                chat,
                groups,
                archivedRows,
                directPrefs,
                groupPrefs,
                acceptedPeerSet,
                activeGroupIds,
                streaks,
                groupStreaks,
                motionEnabled,
            )
        ArchivedChatsScreen(archivedInput) { mgmt.showingArchived = false }
        return
    }
    val isActiveFloor = co.fallsoft.vipi.ui.LocalIsActiveSpatialFloor.current
    BackHandler(enabled = isActiveFloor && mgmt.selectMode) { mgmt.clearSelection() }
    val view = LocalView.current
    val snackbarHost = remember { SnackbarHostState() }
    var callMePeer by remember(chat) { mutableStateOf<UUID?>(null) }
    val walkieHooks = rememberInboxWalkieHooks(chat, scope, snackbarHost) { callMePeer = it }
    ClearRevealOnScroll(listState, mgmt)
    val pinLimitMessage = stringResource(R.string.inbox_pin_limit_reached, ChatListRules.MAX_PINNED)
    val ownerSkippedMessage = stringResource(R.string.inbox_bulk_leave_owner_skipped)
    val activeSelected = pruneAndFilterSelected(visibleRows, mgmt.selectedKeys)
    SyncInboxSelectionEffect(
        mgmt.selectMode,
        visibleRows,
        mainRows.isNotEmpty(),
        mgmt.selectedKeys,
        { mgmt.selectedKeys = it },
        mgmt::clearSelection,
    )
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
    var developerRowDismissed by
        remember(model.authentication.userID) {
            mutableStateOf(model.prefs.getBoolean(PREF_DEVELOPER_ROW_DISMISSED, false))
        }
    var profileRowDismissed by
        remember(model.authentication.userID) {
            mutableStateOf(model.prefs.getBoolean(PREF_PROFILE_ROW_DISMISSED, false))
        }
    val dismissDeveloperRow: () -> Unit = {
        developerRowDismissed = true
        model.prefs.edit().putBoolean(PREF_DEVELOPER_ROW_DISMISSED, true).apply()
    }
    val dismissProfileRow: () -> Unit = {
        profileRowDismissed = true
        model.prefs.edit().putBoolean(PREF_PROFILE_ROW_DISMISSED, true).apply()
    }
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
        launchPersonalInviteShare(
            model,
            context,
            scope,
            inviteTitle,
            { inviteBusy = it },
            { inviteError = it },
        )
    }
    val newChatLabel = stringResource(R.string.nav_new_chat)
    val searchState =
        rememberInboxSearchState(model.authentication.userID, spatialHooks.active, searchQuery)
    val (searchOpen, setSearchOpen, searchActive) = searchState
    val inviteCardEndPadding =
        inboxInviteCardEndPaddingDp(
                screenHeightDp = LocalConfiguration.current.screenHeightDp,
                fabVisible = !searchActive && !mgmt.selectMode && (canCompose || rows.isNotEmpty()),
            )
            .dp
    InboxInitialTopAnchorEffect(
        listOf(model.authentication.userID, groups, mgmt.filterMode, mgmt.noAccountOnly),
        listState,
        visibleRows,
        searchActive || mgmt.selectMode,
        topAnchorState,
    )
    val (fullBleedHorizon, showFallbackHeader, scaffoldInsets) =
        rememberInboxScaffoldChrome(spatialHooks.active, searchActive, mgmt.selectMode)
    val videoCircleOverlayHost = remember { ActiveVideoCircleOverlayState() }
    val palette = vipiPalette()
    // The action belongs to the conversation pane on expanded/folded widths.
    // The outer canvas still covers the complete edge-to-edge window.
    CompositionLocalProvider(LocalVideoCircleOverlayHost provides videoCircleOverlayHost) {
        Box(
            Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.TopCenter,
        ) {
            ConversationWallpaperBackdrop(
                deep =
                    model.immersionMode == co.fallsoft.vipi.immersion.ImmersionMode.FULL_MESSAGES,
                model.animateConversationBackground,
                Modifier.matchParentSize(),
                waterClock,
                plainBackground = prefersIncreasedContrast(),
                listSurface = true,
            )
            Scaffold(
                modifier =
                    if (fullBleedHorizon) Modifier.fillMaxSize()
                    else Modifier.widthIn(max = 680.dp).fillMaxSize(),
                containerColor = Color.Transparent,
                contentWindowInsets = scaffoldInsets,
                snackbarHost = {
                    SnackbarHost(
                        snackbarHost,
                        modifier = Modifier.horizontalSafeDrawingIf(fullBleedHorizon),
                    )
                },
                bottomBar = {
                    InboxScaffoldBottomBarHost(
                        mgmt,
                        chat,
                        groups,
                        isGuest,
                        activeSelected,
                        directPrefs,
                        groupPrefs,
                        snackbarHost,
                        spatialHooks,
                    )
                },
                floatingActionButtonPosition = FabPosition.End,
                floatingActionButton = {
                    if (!searchActive && !mgmt.selectMode) {
                        InboxComposeFab(
                            canCompose,
                            rows.isNotEmpty(),
                            ready,
                            newChatLabel,
                            motionEnabled,
                            newChat,
                            Modifier.horizontalSafeDrawingIf(fullBleedHorizon),
                        )
                    }
                },
            ) { insets ->
                Column(
                    Modifier.fillMaxSize().padding(insets).withSpatialScroll(spatialHooks),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    var showingFeedbackSurvey by remember(chat) { mutableStateOf(false) }
                    val developerEligible =
                        DeveloperContactPolicy.shouldShow(
                            chat,
                            hasPendingInvitation = hasActiveFriendInvitation(model),
                        )
                    val showDeveloperRow =
                        InboxPromptVisibilityPolicy.shouldShowDeveloperRow(
                            canCompose = canCompose,
                            dismissed = developerRowDismissed,
                            developerEligible = developerEligible,
                            searchActive = searchActive,
                            selectMode = mgmt.selectMode,
                        )
                    val showProfileSetupRow =
                        InboxPromptVisibilityPolicy.shouldShowProfileSetupRow(
                            canCompose = canCompose,
                            dismissed = profileRowDismissed,
                            hasCustomizedProfile = spatialHooks.hasCustomizedProfile,
                            hasProfileDestination = spatialHooks.onOpenProfileSetup != null,
                            searchActive = searchActive,
                            selectMode = mgmt.selectMode,
                        )
                    val (showEmptyNotificationRow, showPopulatedNotificationRow) =
                        computeInboxNotificationPrompts(
                            model = model,
                            showingFeedbackSurvey = showingFeedbackSurvey,
                            requestThreadsEmpty = requestThreads.isEmpty(),
                            canCompose = canCompose,
                            rowsEmpty = rows.isEmpty(),
                            searchActive = searchActive,
                            selectMode = mgmt.selectMode,
                        )
                    val topPrompt =
                        rememberTopPromptBannerState(
                            model,
                            batteryTracker,
                            canCompose,
                            rows.isNotEmpty(),
                            showingFeedbackSurvey || requestThreads.isNotEmpty(),
                            showPopulatedNotificationRow,
                            searchActive,
                            if (showDeveloperRow) null else devChat.error,
                        )
                    InboxHeaderChrome(
                        fullBleedHorizon,
                        showFallbackHeader,
                        spatialHooks,
                        mgmt.selectMode,
                        model,
                        canCompose,
                        baseRows.isNotEmpty(),
                        searchQuery,
                        motionEnabled,
                        onSearchQueryChange,
                        searchState,
                    )
                    Column(
                        Modifier.widthIn(max = 680.dp)
                            .weight(1f)
                            .fillMaxWidth()
                            .horizontalSafeDrawingIf(fullBleedHorizon)
                    ) {
                        InboxTopBannersRow(
                            canCompose,
                            model,
                            chat,
                            showingFeedbackSurvey,
                            motionEnabled,
                            fullBleedHorizon,
                            showFallbackHeader,
                        ) {
                            showingFeedbackSurvey = it
                        }
                        InboxControlStripHost(
                            isGuest,
                            baseRows,
                            loading,
                            searchActive,
                            mgmt,
                            mainRows,
                            hasNoAccountChats,
                            visibleRows,
                            activeSelected.size,
                        )
                        // Reserve the complete 56dp FAB +16dp placement gap +16dp
                        // breathing room, so the final row scrolls fully above it.
                        val compactLandscape = LocalConfiguration.current.screenHeightDp < 480
                        val listBottomPadding =
                            when {
                                searchActive || mgmt.selectMode -> 0.dp
                                spatialHooks.active && compactLandscape -> 96.dp
                                rows.isNotEmpty() || canCompose -> 88.dp
                                else -> 0.dp
                            }
                        val mainContentInput =
                            InboxMainContentInput(
                                model,
                                chat,
                                groups,
                                rows,
                                archivedRows,
                                visibleRows,
                                directPrefs,
                                groupPrefs,
                                matchedKeys,
                                acceptedPeerSet,
                                activeGroupIds,
                                streaks,
                                groupStreaks,
                                mgmt,
                                walkieHooks,
                                searchQuery,
                                searchActive,
                                isGuest,
                                canCompose,
                                canInvite,
                                inviteBusy,
                                inviteError,
                                inviteCardEndPadding,
                                needsRecovery,
                                needsSignIn,
                                requestThreads,
                                devChat,
                                showDeveloperRow,
                                showProfileSetupRow,
                                showEmptyNotificationRow,
                                showPopulatedNotificationRow,
                                dismissDeveloperRow,
                                dismissProfileRow,
                                spatialHooks.onOpenProfileSetup,
                                ready,
                                newChatLabel,
                                motionEnabled,
                                emptyMinHeight = 0.dp,
                                view = view,
                                onPinLimit = {
                                    scope.launch { snackbarHost.showSnackbar(pinLimitMessage) }
                                },
                                onShareInvite = ::shareInvite,
                                onNewChat = newChat,
                                onOpenAccount = { accountSheet = true },
                            )
                        InboxListViewportHost(
                            InboxListViewportInput(
                                modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds(),
                                listState = listState,
                                bottomPadding = listBottomPadding,
                                model = model,
                                chat = chat,
                                groups = groups,
                                needsRecovery = needsRecovery,
                                needsSignIn = needsSignIn,
                                loading = loading,
                                searchActive = searchActive,
                                isGuest = isGuest,
                                motionEnabled = motionEnabled,
                                topPrompt = topPrompt,
                                batteryTracker = batteryTracker,
                                devChat = devChat,
                                requestThreads = requestThreads,
                                mainContentInput = mainContentInput,
                                onOpenRequests = { requestsSheet = true },
                            )
                        )
                    }
                }
            }
            FullScreenCenteredVideoCircleOverlayHost(videoCircleOverlayHost, palette)
        }
    }
    InboxTrailingOverlays(
        InboxTrailingOverlaysState(
            requestsSheet,
            chat,
            groups,
            requestThreads,
            mgmt,
            snackbarHost,
            ownerSkippedMessage,
            callMePeer,
            scope,
            accountSheet,
            model,
            { requestsSheet = false },
            { peer ->
                requestsSheet = false
                model.openConversation(peer)
            },
            { callMePeer = null },
            { accountSheet = false },
        )
    )
}

private data class InboxTrailingOverlaysState(
    val requestsSheet: Boolean,
    val chat: ChatSession?,
    val groups: co.fallsoft.vipi.groups.GroupsSession?,
    val requestThreads: List<ChatThread>,
    val mgmt: InboxManagementUiState,
    val snackbarHost: SnackbarHostState,
    val ownerSkippedMessage: String,
    val callMePeer: UUID?,
    val scope: kotlinx.coroutines.CoroutineScope,
    val accountSheet: Boolean,
    val model: VipiModel,
    val onDismissRequests: () -> Unit,
    val onOpenPeerFromRequest: (UUID) -> Unit,
    val onClearCallMePeer: () -> Unit,
    val onDismissAccountSheet: () -> Unit,
)

@Composable
private fun InboxTrailingOverlays(state: InboxTrailingOverlaysState) {
    if (state.requestsSheet && state.chat != null && state.requestThreads.isNotEmpty()) {
        MessageRequestsSheet(
            state.chat,
            state.requestThreads,
            state.onOpenPeerFromRequest,
            state.onDismissRequests,
        )
    }
    InboxCallMeSheetHost(
        state.chat,
        state.callMePeer,
        state.scope,
        state.snackbarHost,
        state.onClearCallMePeer,
    )
    InboxDialogsSlot(
        state.chat,
        state.groups,
        state.mgmt,
        state.snackbarHost,
        state.ownerSkippedMessage,
    )
    InboxAccountSheetSlot(state.accountSheet, state.model, state.onDismissAccountSheet)
}

private fun computeInboxNotificationPrompts(
    model: VipiModel,
    showingFeedbackSurvey: Boolean,
    requestThreadsEmpty: Boolean,
    canCompose: Boolean,
    rowsEmpty: Boolean,
    searchActive: Boolean,
    selectMode: Boolean,
): Pair<Boolean, Boolean> {
    if (showingFeedbackSurvey || !requestThreadsEmpty) return false to false
    val empty =
        InboxPromptVisibilityPolicy.shouldShowNotificationRow(
            notificationEligible =
                model.notificationPrompts.shouldShowEmptyInboxPrompt(
                    signedInReady = canCompose,
                    isEmpty = rowsEmpty,
                ),
            searchActive = searchActive,
            selectMode = selectMode,
        )
    val populated =
        InboxPromptVisibilityPolicy.shouldShowNotificationRow(
            notificationEligible =
                model.notificationPrompts.shouldShowPopulatedInboxPrompt(
                    signedInReady = canCompose,
                    hasConversations = !rowsEmpty,
                ),
            searchActive = searchActive,
            selectMode = selectMode,
        )
    return empty to populated
}

private data class InboxListViewportInput(
    val modifier: Modifier,
    val listState: LazyListState,
    val bottomPadding: androidx.compose.ui.unit.Dp,
    val model: VipiModel,
    val chat: ChatSession?,
    val groups: co.fallsoft.vipi.groups.GroupsSession?,
    val needsRecovery: Boolean,
    val needsSignIn: Boolean,
    val loading: Boolean,
    val searchActive: Boolean,
    val isGuest: Boolean,
    val motionEnabled: Boolean,
    val topPrompt: TopPromptBannerState,
    val batteryTracker: OemBatteryRecoveryTracker,
    val devChat: DeveloperContactLauncher,
    val requestThreads: List<ChatThread>,
    val mainContentInput: InboxMainContentInput,
    val onOpenRequests: () -> Unit,
)

@Composable
private fun InboxListViewportHost(input: InboxListViewportInput) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    InboxLazyListViewport(
        modifier = input.modifier,
        listState = input.listState,
        bottomPadding = input.bottomPadding,
    ) { emptyMinHeight ->
        inboxStatusItems(
            input.model,
            input.chat,
            context,
            scope,
            input.needsRecovery,
            input.needsSignIn,
            input.loading,
            input.motionEnabled,
        )
        if (!input.loading) {
            inboxTopBannerItems(
                input.model,
                input.chat,
                input.needsSignIn,
                input.needsRecovery,
                input.requestThreads,
                input.motionEnabled,
                input.onOpenRequests,
            )
            homeGroupInvitationsSection(
                input.groups,
                input.chat?.contacts.orEmpty(),
                input.searchActive,
                input.isGuest,
                input.motionEnabled,
            )
            inboxTopPromptBannerItem(
                input.model,
                input.topPrompt,
                input.batteryTracker,
                input.devChat.error,
                input.devChat.clearError,
                input.motionEnabled,
            )
            inboxMainContentSection(input.mainContentInput.copy(emptyMinHeight = emptyMinHeight))
        }
    }
}

private data class InboxMainContentInput(
    val model: VipiModel,
    val chat: ChatSession?,
    val groups: co.fallsoft.vipi.groups.GroupsSession?,
    val rows: List<InboxEntry>,
    val archivedRows: List<InboxEntry>,
    val visibleRows: List<InboxEntry>,
    val directPrefs: Map<UUID, ChatListPrefs>,
    val groupPrefs: Map<UUID, co.fallsoft.vipi.groups.GroupPreferences>,
    val matchedKeys: Set<String>?,
    val acceptedPeerSet: Set<UUID>,
    val activeGroupIds: Set<UUID>,
    val streaks: Map<UUID, Int>,
    val groupStreaks: Map<UUID, Int>,
    val mgmt: InboxManagementUiState,
    val walkieHooks: InboxWalkieHooks,
    val searchQuery: String,
    val searchActive: Boolean,
    val isGuest: Boolean,
    val canCompose: Boolean,
    val canInvite: Boolean,
    val inviteBusy: Boolean,
    val inviteError: Boolean,
    val inviteCardEndPadding: androidx.compose.ui.unit.Dp,
    val needsRecovery: Boolean,
    val needsSignIn: Boolean,
    val requestThreads: List<ChatThread>,
    val devChat: DeveloperContactLauncher,
    val showDeveloperRow: Boolean,
    val showProfileSetupRow: Boolean,
    val showEmptyNotificationRow: Boolean,
    val showPopulatedNotificationRow: Boolean,
    val onDismissDeveloperRow: () -> Unit,
    val onDismissProfileRow: () -> Unit,
    val onOpenProfileSetup: (() -> Unit)?,
    val ready: Boolean,
    val newChatLabel: String,
    val motionEnabled: Boolean,
    val emptyMinHeight: androidx.compose.ui.unit.Dp,
    val view: android.view.View,
    val onPinLimit: () -> Unit,
    val onShareInvite: () -> Unit,
    val onNewChat: () -> Unit,
    val onOpenAccount: () -> Unit,
)

private fun LazyListScope.inboxMainContentSection(input: InboxMainContentInput) {
    val showArchivedRow =
        input.chat != null &&
            !input.isGuest &&
            !input.searchActive &&
            !input.mgmt.selectMode &&
            input.archivedRows.isNotEmpty()
    val showMyPhoneRow =
        input.model.myPhoneAi.availability.showsInInbox &&
            !input.mgmt.selectMode &&
            (!input.searchActive ||
                co.fallsoft.vipi.mebot.MyPhoneAiPromptPolicy.matchesSearchQuery(
                    input.searchQuery,
                    input.model.myPhoneAi.messages,
                ))
    if (showMyPhoneRow) {
        item(key = "my-phone-local-ai", contentType = "my-phone") {
            MyPhoneAiInboxRow(
                store = input.model.myPhoneAi,
                onOpen = { input.model.openMyPhoneConversation() },
                modifier = vipiAnimateItem(input.motionEnabled),
            )
        }
    }
    if (
        shouldRenderInboxRowsSection(input.rows, input.archivedRows, input.searchQuery) &&
            input.chat != null
    ) {
        val rowCtx =
            buildInboxRowBindingContext(
                    input.model,
                    input.chat,
                    input.groups,
                    input.isGuest,
                    input.acceptedPeerSet,
                    input.activeGroupIds,
                    input.streaks,
                    input.groupStreaks,
                    input.mgmt,
                    input.view,
                    input.onPinLimit,
                )
                .withWalkie(input.walkieHooks)
        inboxManagedRowsSection(
            rowCtx,
            input.visibleRows,
            input.directPrefs,
            input.groupPrefs,
            input.searchQuery,
            input.matchedKeys,
            input.mgmt.filterMode,
            input.mgmt.noAccountOnly,
            input.motionEnabled,
        )
        inboxHelperPromptRowsSection(input)
        inboxArchivedEntryItem(showArchivedRow, input.archivedRows.size, input.motionEnabled) {
            input.mgmt.showingArchived = true
        }
        inboxInviteRowIfVisible(
            visible =
                shouldShowInboxInviteCard(input.canInvite, input.searchQuery) &&
                    !input.mgmt.selectMode,
            busy = input.inviteBusy,
            error = input.inviteError,
            motionEnabled = input.motionEnabled,
            endPadding = input.inviteCardEndPadding,
            onShare = input.onShareInvite,
        )
    } else if (input.archivedRows.isNotEmpty() && input.chat != null && !input.isGuest) {
        inboxArchivedEntryItem(showArchivedRow, input.archivedRows.size, input.motionEnabled) {
            input.mgmt.showingArchived = true
        }
    } else {
        inboxFallbackItems(
            input.model,
            input.needsRecovery,
            input.needsSignIn,
            input.requestThreads,
            EmptyInboxUiState(
                canCompose = input.canCompose,
                developerBusy = input.devChat.busy,
                developerError = input.devChat.error,
                showDeveloperRow = input.showDeveloperRow,
                showProfileSetupRow = input.showProfileSetupRow,
                showNotificationRow = input.showEmptyNotificationRow,
                ready = input.ready,
                newChatLabel = input.newChatLabel,
            ),
            EmptyInboxActions(
                onNewChat = input.onNewChat,
                onStartDeveloperChat = input.devChat.start,
                onDismissDeveloperRow = input.onDismissDeveloperRow,
                onOpenProfileSetup = input.onOpenProfileSetup,
                onDismissProfileRow = input.onDismissProfileRow,
            ),
            input.onOpenAccount,
            input.emptyMinHeight,
            input.motionEnabled,
        )
    }
}

private fun LazyListScope.inboxHelperPromptRowsSection(input: InboxMainContentInput) {
    if (input.showPopulatedNotificationRow) {
        item("inbox-notification-row") {
            InboxNotificationRow(
                coordinator = input.model.notificationPrompts,
                surface = NotificationPromptSurface.POPULATED_INBOX,
                onPermissionChanged = input.model::notificationPermissionChanged,
                modifier = vipiAnimateItem(input.motionEnabled),
            )
        }
    }
    if (input.showDeveloperRow) {
        item("inbox-developer-row") {
            InboxDeveloperRow(
                busy = input.devChat.busy,
                errorMessage = input.devChat.error,
                onStartChat = input.devChat.start,
                onDismiss = input.onDismissDeveloperRow,
                modifier = vipiAnimateItem(input.motionEnabled),
            )
        }
    }
    val openProfile = input.onOpenProfileSetup
    if (input.showProfileSetupRow && openProfile != null) {
        item("inbox-profile-setup-row") {
            InboxProfileSetupRow(
                onOpenProfileSetup = openProfile,
                onDismiss = input.onDismissProfileRow,
                modifier = vipiAnimateItem(input.motionEnabled),
            )
        }
    }
}

private fun InboxRowBindingContext.withWalkie(hooks: InboxWalkieHooks) = copy(walkieHooks = hooks)

private fun LazyListScope.inboxInviteRowIfVisible(
    visible: Boolean,
    busy: Boolean,
    error: Boolean,
    motionEnabled: Boolean,
    endPadding: androidx.compose.ui.unit.Dp,
    onShare: () -> Unit,
) {
    if (!visible) return
    item("inbox-invite") {
        InboxInviteCard(
            busy,
            error,
            motionEnabled,
            vipiAnimateItem(motionEnabled),
            endPadding,
            onShare,
        )
    }
}

private fun buildInboxRowBindingContext(
    model: VipiModel,
    chat: ChatSession,
    groups: co.fallsoft.vipi.groups.GroupsSession?,
    isGuest: Boolean,
    acceptedPeerSet: Set<UUID>,
    activeGroupIds: Set<UUID>,
    streaks: Map<UUID, Int>,
    groupStreaks: Map<UUID, Int>,
    mgmt: InboxManagementUiState,
    view: android.view.View,
    onPinLimit: () -> Unit,
): InboxRowBindingContext =
    InboxRowBindingContext(
        model,
        chat,
        groups,
        isGuest,
        false,
        acceptedPeerSet,
        activeGroupIds,
        streaks,
        groupStreaks,
        mgmt.revealedKey,
        { mgmt.revealedKey = it },
        mgmt.selectMode,
        mgmt.selectedKeys,
        {
            VipiHaptics.selectionTick(view)
            mgmt.toggleSelection(it)
        },
        {
            VipiHaptics.actionReject(view)
            onPinLimit()
        },
        { mgmt.pendingDelete = listOf(it) },
        { mgmt.pendingLeave = it },
    )

private fun Modifier.withSpatialScroll(hooks: ChatsInboxSpatialHooks): Modifier {
    val conn = hooks.nestedScrollConnection
    return if (hooks.active && conn != null) nestedScroll(conn) else this
}

@Composable
private fun Modifier.horizontalSafeDrawingIf(enabled: Boolean): Modifier =
    if (enabled) windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
    else this

@Composable
private fun InboxControlStripHost(
    isGuest: Boolean,
    baseRows: List<InboxEntry>,
    loading: Boolean,
    searchActive: Boolean,
    mgmt: InboxManagementUiState,
    mainRows: List<InboxEntry>,
    hasNoAccountChats: Boolean,
    visibleRows: List<InboxEntry>,
    selectedCount: Int,
) {
    InboxControlStripSlot(
        buildInboxControlStripState(
            isGuest,
            baseRows,
            loading,
            searchActive,
            mgmt,
            mainRows,
            hasNoAccountChats,
            visibleRows,
            selectedCount,
        ),
        { mgmt.filterMode = it },
        { enabled ->
            mgmt.noAccountOnly = enabled
            if (!enabled) mgmt.filterMode = InboxFilterMode.ALL
        },
        {
            mgmt.revealedKey = null
            mgmt.selectMode = true
        },
        { mgmt.selectedKeys = it },
        mgmt::clearSelection,
    )
}

@Composable
private fun InboxTopBannersRow(
    canCompose: Boolean,
    model: VipiModel,
    chat: ChatSession?,
    showingFeedbackSurvey: Boolean,
    motionEnabled: Boolean,
    fullBleedHorizon: Boolean,
    showFallbackHeader: Boolean,
    onFeedbackVisibilityChanged: (Boolean) -> Unit,
) {
    if (canCompose && chat != null)
        InboxCalmPromptsSlot(
            model,
            chat,
            showingFeedbackSurvey,
            motionEnabled,
            onFeedbackVisibilityChanged,
        )
    if (!fullBleedHorizon && showFallbackHeader) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .65f))
    }
}

@Composable
private fun InboxHeaderSlot(
    fullBleedHorizon: Boolean,
    showFallbackHeader: Boolean,
    spatialHooks: ChatsInboxSpatialHooks,
    searchActive: Boolean,
    selectMode: Boolean,
    fallbackHeader: @Composable () -> Unit,
) {
    if (fullBleedHorizon) {
        InboxSpatialHorizonSlot(spatialHooks, searchActive, selectMode)
    } else if (showFallbackHeader) {
        Box(Modifier.widthIn(max = 680.dp).fillMaxWidth()) { fallbackHeader() }
    }
}

@Composable
private fun InboxScaffoldBottomBarHost(
    mgmt: InboxManagementUiState,
    chat: ChatSession?,
    groups: co.fallsoft.vipi.groups.GroupsSession?,
    isGuest: Boolean,
    activeSelected: List<InboxEntry>,
    directPrefs: Map<UUID, ChatListPrefs>,
    groupPrefs: Map<UUID, co.fallsoft.vipi.groups.GroupPreferences>,
    snackbarHost: SnackbarHostState,
    spatialHooks: ChatsInboxSpatialHooks,
) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(Modifier.widthIn(max = 680.dp).fillMaxWidth()) {
            InboxScaffoldBottomBarSlot(
                mgmt,
                chat,
                groups,
                isGuest,
                activeSelected,
                directPrefs,
                groupPrefs,
                snackbarHost,
                spatialHooks,
            )
        }
    }
}

@Composable
private fun InboxSpatialHorizonSlot(
    hooks: ChatsInboxSpatialHooks,
    searchActive: Boolean,
    selectMode: Boolean,
) {
    if (hooks.active && !searchActive && !selectMode) {
        hooks.topHorizonSlot?.invoke()
    }
}

@Composable
private fun InboxScaffoldBottomBarSlot(
    mgmt: InboxManagementUiState,
    chat: ChatSession?,
    groups: co.fallsoft.vipi.groups.GroupsSession?,
    isGuest: Boolean,
    activeSelected: List<InboxEntry>,
    directPrefs: Map<UUID, ChatListPrefs>,
    groupPrefs: Map<UUID, co.fallsoft.vipi.groups.GroupPreferences>,
    snackbarHost: SnackbarHostState,
    spatialHooks: ChatsInboxSpatialHooks,
) {
    if (mgmt.selectMode) {
        InboxMainBulkBarSlot(
            mgmt = mgmt,
            chat = chat,
            groups = groups,
            isGuest = isGuest,
            activeSelected = activeSelected,
            directPrefs = directPrefs,
            groupPrefs = groupPrefs,
            snackbarHost = snackbarHost,
        )
    } else if (spatialHooks.active) {
        spatialHooks.bottomOmnibarSlot?.invoke()
    }
}

@Composable
private fun InboxMainBulkBarSlot(
    mgmt: InboxManagementUiState,
    chat: ChatSession?,
    groups: co.fallsoft.vipi.groups.GroupsSession?,
    isGuest: Boolean,
    activeSelected: List<InboxEntry>,
    directPrefs: Map<UUID, ChatListPrefs>,
    groupPrefs: Map<UUID, co.fallsoft.vipi.groups.GroupPreferences>,
    snackbarHost: SnackbarHostState,
) {
    if (!mgmt.selectMode || chat == null || isGuest) return
    val scope = rememberCoroutineScope()
    InboxManagedBulkBar(
        chat,
        groups,
        activeSelected,
        directPrefs,
        groupPrefs,
        false,
        mgmt.bulkBusy,
        InboxManagedBulkCallbacks(
            { mgmt.bulkBusy = it },
            mgmt::clearSelection,
            { mgmt.pendingDelete = activeSelected },
            { mgmt.pendingBlock = activeSelected },
            { msg -> scope.launch { snackbarHost.showSnackbar(msg) } },
        ),
    )
}

@Composable
private fun InboxDialogsSlot(
    chat: ChatSession?,
    groups: co.fallsoft.vipi.groups.GroupsSession?,
    mgmt: InboxManagementUiState,
    snackbarHost: SnackbarHostState,
    ownerSkippedMessage: String,
) {
    if (chat == null) return
    val scope = rememberCoroutineScope()
    InboxManagedDialogs(
        chat,
        groups,
        mgmt.pendingDelete,
        mgmt.pendingLeave,
        InboxManagedDialogCallbacks(
            { mgmt.pendingDelete = emptyList() },
            { mgmt.pendingLeave = null },
            { mgmt.pendingBlock = emptyList() },
            { mgmt.bulkBusy = it },
            mgmt::clearSelection,
            { scope.launch { snackbarHost.showSnackbar(ownerSkippedMessage) } },
            { msg -> scope.launch { snackbarHost.showSnackbar(msg) } },
        ),
        mgmt.pendingBlock,
    )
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

private fun buildInboxControlStripState(
    isGuest: Boolean,
    baseRows: List<InboxEntry>,
    loading: Boolean,
    searchActive: Boolean,
    mgmt: InboxManagementUiState,
    mainRows: List<InboxEntry>,
    hasNoAccountChats: Boolean,
    visibleRows: List<InboxEntry>,
    selectedCount: Int,
) =
    InboxControlStripState(
        !isGuest && baseRows.isNotEmpty() && !loading && !searchActive,
        mgmt.selectMode,
        mainRows.isNotEmpty(),
        mgmt.filterMode,
        !isGuest && hasNoAccountChats,
        mgmt.noAccountOnly,
        visibleRows,
        mgmt.selectedKeys,
        selectedCount,
    )

private data class TopPromptBannerState(
    val showBatteryPrompt: Boolean,
    val showDevErrorPrompt: Boolean,
) {
    val anyVisible: Boolean
        get() = showBatteryPrompt || showDevErrorPrompt
}

private fun LazyListScope.inboxTopPromptBannerItem(
    model: VipiModel,
    state: TopPromptBannerState,
    batteryTracker: OemBatteryRecoveryTracker,
    developerError: String?,
    onDismissDeveloperError: () -> Unit,
    motionEnabled: Boolean,
) {
    if (!state.anyVisible) return
    item(key = "inbox-top-prompt-banners") {
        InboxTopPromptBannerSlot(
            state.showBatteryPrompt,
            batteryTracker,
            if (state.showDevErrorPrompt) developerError else null,
            onDismissDeveloperError,
            motionEnabled,
        )
    }
}

@Composable
private fun rememberTopPromptBannerState(
    model: VipiModel,
    batteryTracker: OemBatteryRecoveryTracker,
    canCompose: Boolean,
    hasRows: Boolean,
    suppressed: Boolean,
    notificationRowVisible: Boolean,
    searchActive: Boolean,
    developerError: String?,
): TopPromptBannerState {
    val showBatteryPrompt =
        rememberShowOemBatteryBanner(
            batteryTracker = batteryTracker,
            candidate = canCompose && !searchActive && !suppressed && !notificationRowVisible,
            notificationsAllowed = model.notificationPrompts.notificationsAllowed,
        )
    return TopPromptBannerState(
        showBatteryPrompt = showBatteryPrompt,
        showDevErrorPrompt = shouldShowPopulatedDeveloperError(hasRows, developerError),
    )
}

@Composable
private fun rememberShowOemBatteryBanner(
    batteryTracker: OemBatteryRecoveryTracker,
    candidate: Boolean,
    notificationsAllowed: Boolean,
): Boolean {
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
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(
        context,
        batteryTracker,
        candidate,
        notificationsAllowed,
        batteryTracker.revision,
        resumeTick,
    ) {
        show =
            if (!candidate || !notificationsAllowed) false
            else
                withContext(Dispatchers.IO) {
                    batteryTracker.shouldShow(
                        notificationsAllowed = true,
                        ignoringBatteryOptimizations =
                            OemBatteryOptimization.isIgnoringBatteryOptimizations(context),
                    )
                }
    }
    return show
}

@Composable
private fun InboxTopPromptBannerSlot(
    showBattery: Boolean,
    batteryTracker: OemBatteryRecoveryTracker,
    developerError: String?,
    onDismissDeveloperError: () -> Unit,
    motionEnabled: Boolean,
) {
    Column(Modifier.fillMaxWidth()) {
        AnimatedVisibility(
            visible = showBattery,
            enter = VipiMotion.bannerEnter(motionEnabled),
            exit = VipiMotion.bannerExit(motionEnabled),
        ) {
            OemBatteryGuidanceBanner(onDismiss = { batteryTracker.dismiss() })
        }
        AnimatedVisibility(
            visible = developerError != null,
            enter = VipiMotion.bannerEnter(motionEnabled),
            exit = VipiMotion.bannerExit(motionEnabled),
        ) {
            developerError?.let { message ->
                DeveloperContactErrorBanner(message = message, onDismiss = onDismissDeveloperError)
            }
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
    modifier: Modifier = Modifier,
) {
    Box(modifier) {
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
}

private fun LazyListScope.inboxArchivedEntryItem(
    visible: Boolean,
    count: Int,
    motionEnabled: Boolean,
    onOpen: () -> Unit,
) {
    if (!visible) return
    item("archived-row") { ArchivedChatsEntryRow(count, onOpen, vipiAnimateItem(motionEnabled)) }
}

internal fun hasMainInboxGuestPeers(
    mainRows: List<InboxEntry>,
    contacts: Map<UUID, ChatProfile>,
): Boolean =
    BulkTriageRules.hasGuestPeers(
        mainRows.filterIsInstance<InboxEntry.Direct>().map { it.thread.peer },
        contacts,
    )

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
