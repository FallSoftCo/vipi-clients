package co.fallsoft.vipi.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import co.fallsoft.vipi.R
import co.fallsoft.vipi.auth.AccountDeletionProgress
import co.fallsoft.vipi.auth.DeleteAccountScreen
import co.fallsoft.vipi.backup.HistoryBackupScreen
import co.fallsoft.vipi.chat.FriendConversationScreen
import co.fallsoft.vipi.chat.NewChatView
import co.fallsoft.vipi.chat.ProfileSetupScreen
import co.fallsoft.vipi.chat.VoiceCallController
import co.fallsoft.vipi.chat.VoiceCallOverlayHost
import co.fallsoft.vipi.chat.tryRecoverAuthentication
import co.fallsoft.vipi.groups.GroupsNavigator
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.immersion.ImmersionCheckoutSheet
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.ImmersionTutorialContent
import co.fallsoft.vipi.immersion.LocalAllowCellularGrammarDownloads
import co.fallsoft.vipi.immersion.LocalImmersionQuotaController
import co.fallsoft.vipi.immersion.LocalLanguageDownloadScope
import co.fallsoft.vipi.immersion.LocalPracticeLanguageSwitcherHost
import co.fallsoft.vipi.immersion.fullMessageGestures
import co.fallsoft.vipi.media.LocalMediaComposerHost
import co.fallsoft.vipi.media.LocalSwipeExclusionRegistry
import co.fallsoft.vipi.media.SwipeExclusionRegistry
import co.fallsoft.vipi.notifications.PushDelivery
import co.fallsoft.vipi.speech.WarmTtsPool
import co.fallsoft.vipi.ui.PredictiveBackHost
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.rememberWaterClock
import co.fallsoft.vipi.ui.vipiScreenTransition
import java.util.UUID
import kotlinx.coroutines.launch

private data class VipiNavDestination(val screen: Screen, val peer: UUID?, val depth: Int) {
    val contentKey: String
        get() =
            if (screen == Screen.CONVERSATION && peer != null) "CONVERSATION:$peer" else screen.name
}

/**
 * Top-level Compose application shell routing between onboarding, inbox, direct/group chats,
 * settings, and account-deletion flows while binding foreground lifecycle synchronization.
 */
@Composable
internal fun VipiApp(model: VipiModel) {
    if (!model.initialStateReady) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        return
    }
    val swipeExclusions = remember { SwipeExclusionRegistry() }
    CompositionLocalProvider(
        LocalLanguageDownloadScope provides model.downloadScope,
        LocalPracticeLanguageSwitcherHost provides model.practiceLanguageSwitcherHost,
        LocalMediaComposerHost provides model.mediaComposerHost,
        LocalSwipeExclusionRegistry provides swipeExclusions,
        LocalAllowCellularGrammarDownloads provides model.allowCellularDownloads,
        LocalImmersionQuotaController provides model.chat?.immersionQuota,
    ) {
        Box(Modifier.fillMaxSize()) {
            VipiAppContent(model)
            ImmersionQuotaAppHost(model)
        }
    }
}

@Composable
private fun ImmersionQuotaAppHost(model: VipiModel) {
    val quota = model.chat?.immersionQuota ?: return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val scope = rememberCoroutineScope()
    DisposableEffect(lifecycle, quota) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                scope.launch { quota.onAppResumed() }
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    if (quota.checkoutSheetVisible && !model.deletion.active) {
        ImmersionCheckoutSheet(controller = quota)
    }
}

@Composable
private fun VipiAppContent(model: VipiModel) {
    LaunchedEffect(
        model.authentication.userID,
        model.authentication.signInRevision,
        model.deletion.active,
    ) {
        if (model.deletion.active) model.deletion.resume() else model.activateChats()
    }
    if (model.deletion.active) {
        AccountDeletionProgress(model.deletion, model.authentication) {
            if (model.authentication.userID == null) model.clearAccountUiState()
            model.navigate(Screen.WELCOME)
        }
        return
    }
    val hasInvite = model.pendingInvitation != null || model.invitationUsername != null
    val guestFallback = if (hasInvite) Screen.WELCOME else Screen.HOME
    LaunchedEffect(model.screen, model.authentication.userID, guestFallback) {
        if (model.authentication.userID == null && model.screen !in guestSafeScreens) {
            model.navigate(guestFallback)
        }
    }
    val displayedScreen =
        resolveGuestSafeScreen(model.screen, model.authentication.userID, hasInvite)
    val session = model.chat
    LaunchedEffect(
        session,
        session?.ready,
        session?.profile?.id,
        session?.needsProfile,
        session?.needsIdentitySetup,
        session?.needsReauthentication,
        session?.needsDeviceRecovery,
        model.notificationPrompts.notificationsAllowed,
        model.authentication.userID,
        model.authentication.isGuest,
        model.deletion.active,
    ) {
        model.ensurePushRegistered()
    }
    LaunchedEffect(
        model.pendingInvitation?.token,
        model.pendingInvitation?.isGroup,
        model.authentication.userID,
        model.screen,
        session,
        session?.ready,
        session?.groups,
        session?.busy,
        session?.needsReauthentication,
        session?.needsDeviceRecovery,
        model.pendingGroupJoin,
        model.invitationError,
        model.invitationDeferred,
        model.invitationAttempt,
    ) {
        model.continueInvitation()
    }
    VipiInvitationDialogs(model)
    VipiGuestDialogs(model)
    ShareRosterSyncEffect(model)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val syncScope = rememberCoroutineScope()
    DisposableEffect(model) {
        val process = ProcessLifecycleOwner.get().lifecycle
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) model.newForegroundSession()
        }
        process.addObserver(observer)
        onDispose { process.removeObserver(observer) }
    }
    DisposableEffect(lifecycle, model.chat) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val wasAllowed = model.notificationPrompts.notificationsAllowed
                val nowAllowed = model.notificationPrompts.refreshAvailability()
                if (!wasAllowed && nowAllowed) model.notificationPermissionChanged()
                model.ensurePushRegistered()
                model.myPhoneAi.refreshAvailability()
                NotificationManagerCompat.from(model.getApplication()).cancel(1)
                PushDelivery.clearFallbackAlert(model.getApplication())
                syncScope.launch {
                    val active = model.chat ?: return@launch
                    if (active.needsReauthentication) {
                        active.tryRecoverAuthentication(model.authentication)
                    } else {
                        launch { active.verifyServerPushRegistration() }
                        launch { active.reconcileTimezoneTravelAsync() }
                        active.synchronize()
                    }
                }
                if (
                    model.pendingInvitation != null &&
                        !model.claimingInvitation &&
                        model.invitationError == null
                ) {
                    model.retryInvitation()
                }
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val voiceCalls =
        remember(model) { VoiceCallController.ensureInitialized(model.getApplication()) }
    VipiForegroundLifecycleBridge(model, lifecycle, syncScope, voiceCalls)
    LaunchedEffect(model.targetLanguage, model.authentication.userID) {
        if (model.authentication.userID != null) {
            WarmTtsPool.prewarm(model.getApplication(), model.targetLanguage)
        }
    }
    val largeText = LocalDensity.current.fontScale >= 1.5f
    val inboxScroll = key(model.authentication.userID) { rememberLazyListState() }
    val inboxTopAnchor =
        key(model.authentication.userID) {
            remember { co.fallsoft.vipi.chat.InboxTopAnchorState() }
        }
    var inboxSearchQuery by rememberSaveable(model.authentication.userID) { mutableStateOf("") }
    val waterClock = rememberWaterClock()
    val motionEnabled = rememberVipiMotionEnabled()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val currentDepth =
        vipiScreenDepth(
            screen = displayedScreen,
            replayingGuide = model.replayingGuide,
            tutorialFromApp = model.tutorialReturnScreen != Screen.ACCOUNT,
            audioCreditsFromDownloads =
                displayedScreen == Screen.LICENSES &&
                    model.licensesReturnScreen == Screen.LANGUAGE_DOWNLOAD,
        )
    val destination =
        VipiNavDestination(
            screen = displayedScreen,
            peer = if (displayedScreen == Screen.CONVERSATION) model.selectedPeer else null,
            depth = currentDepth,
        )
    Box(Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = destination,
            modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
            contentKey = { it.contentKey },
            transitionSpec = {
                vipiScreenTransition(
                    fromDepth = initialState.depth,
                    toDepth = targetState.depth,
                    rtl = rtl,
                    motionEnabled = motionEnabled,
                )
            },
            label = "vipi-root-screen",
        ) { target ->
            val slotActive =
                displayedScreen == target.screen &&
                    (target.screen != Screen.CONVERSATION || model.selectedPeer == target.peer)
            when (target.screen) {
                Screen.WELCOME -> MamboOnboarding(model)
                Screen.HOME ->
                    SpatialShellRoot(
                        model = model,
                        coordinator = model.spatialShell,
                        listState = inboxScroll,
                        topAnchorState = inboxTopAnchor,
                        waterClock = waterClock,
                        searchQuery = inboxSearchQuery,
                        onSearchQueryChange = { inboxSearchQuery = it },
                    )
                Screen.GROUPS -> {
                    val activeChat = model.chat
                    val groups = activeChat?.groups
                    if (
                        groups != null &&
                            activeChat.ready &&
                            !activeChat.needsReauthentication &&
                            activeChat.userID == model.authentication.userID
                    ) {
                        GroupsNavigator(
                            activeChat,
                            groups,
                            activeChat.contacts.values.filter {
                                it.id !in activeChat.blockedPeers &&
                                    it.id !in activeChat.pendingRequestPeers
                            },
                            source = model.knownLanguage,
                            defaultTarget = model.targetLanguage,
                            translationFor = { activeChat.translationFor(it) },
                            targetFor = { activeChat.targetLanguage(it) },
                            usesDefaultFor = { activeChat.usesDefaultLanguage(it) },
                            onLanguage = { ref, code ->
                                model.selectConversationLanguage(ref, code)
                            },
                            onUseDefaultLanguage = { model.useDefaultConversationLanguage(it) },
                            changeMode = model::selectImmersionMode,
                            reviewIdentity = model::openConversation,
                            onBack = model::back,
                            startWithCreate = model.createGroupOnEntry,
                            entryGroup = model.inboxGroup,
                            onVisitConversation = { groupID ->
                                activeChat.activateConversation(ConversationRef.Group(groupID))
                                activeChat.visitedConversation = true
                            },
                            downloadsEnabled = model.translationFactory == null,
                            notificationPrompts = model.notificationPrompts,
                            notificationPreviews = activeChat.notificationPreviews,
                            onNotificationPermission = model::notificationPermissionChanged,
                            initialJumpMessageId = model.pendingJumpMessageId,
                            onConsumeInitialJumpMessage = { model.pendingJumpMessageId = null },
                        )
                    } else {
                        val shouldExitGroups =
                            model.authentication.userID == null ||
                                model.chatError != null ||
                                (activeChat != null &&
                                    activeChat.userID == model.authentication.userID &&
                                    (activeChat.needsProfile ||
                                        activeChat.needsIdentitySetup ||
                                        activeChat.needsReauthentication ||
                                        activeChat.needsDeviceRecovery ||
                                        (activeChat.ready && groups == null)))
                        if (shouldExitGroups) {
                            LaunchedEffect(activeChat, activeChat?.ready, model.chatError) {
                                model.navigate(Screen.HOME)
                            }
                        }
                    }
                }
                else ->
                    PredictiveBackHost(
                        enabled = slotActive && target.screen != Screen.PROFILE,
                        onBack = { model.back() },
                        motionEnabled = motionEnabled,
                    ) {
                        val activeChat = model.chat
                        val peer = target.peer
                        when {
                            target.screen == Screen.NEW_CHAT -> NewChatView(model)
                            target.screen == Screen.BACKUP && activeChat != null ->
                                HistoryBackupScreen(
                                    chat = activeChat,
                                    initialImportFile = model.shareHost.pendingBackupFile,
                                    onConsumeInitialImportFile = {
                                        model.shareHost.consumePendingBackupFile()
                                    },
                                ) {
                                    model.back()
                                }
                            target.screen == Screen.LICENSES ->
                                LegalNoticesScreen(
                                    initialAudioNotices = model.openAudioNoticesOnEntry
                                ) {
                                    model.back()
                                }
                            target.screen == Screen.MY_PHONE ||
                                target.screen == Screen.CONVERSATION ->
                                VipiConversationRoute(
                                    target = target,
                                    model = model,
                                    activeChat = activeChat,
                                    peer = peer,
                                    waterClock = waterClock,
                                    largeText = largeText,
                                )
                            else -> {
                                val onboarding =
                                    target.screen in
                                        setOf(
                                            Screen.WELCOME,
                                            Screen.LANGUAGE,
                                            Screen.TUTORIAL,
                                            Screen.ACCOUNT,
                                        )
                                val scrollState = rememberScrollState()
                                val tutorialGestures =
                                    if (target.screen == Screen.TUTORIAL) {
                                        remember(model.knownLanguage, model.targetLanguage) {
                                            FullMessageGestures()
                                        }
                                    } else null
                                Scaffold(
                                    containerColor = MaterialTheme.colorScheme.background,
                                    bottomBar = {
                                        if (onboarding && !largeText) OnboardingAction(model)
                                    },
                                ) { padding ->
                                    Box(
                                        Modifier.fillMaxSize()
                                            .padding(padding)
                                            .consumeWindowInsets(padding)
                                            .imePadding()
                                            .then(
                                                tutorialGestures?.let {
                                                    Modifier.fullMessageGestures(it)
                                                } ?: Modifier
                                            ),
                                        contentAlignment = Alignment.TopCenter,
                                    ) {
                                        Column(
                                            Modifier.fillMaxHeight()
                                                .widthIn(max = 680.dp)
                                                .fillMaxWidth()
                                                .padding(horizontal = 26.dp)
                                                .verticalScroll(scrollState),
                                            verticalArrangement =
                                                Arrangement.spacedBy(
                                                    if (target.screen == Screen.LANGUAGE) 16.dp
                                                    else 24.dp
                                                ),
                                        ) {
                                            TopBar(model)
                                            when (target.screen) {
                                                Screen.WELCOME -> Unit
                                                Screen.LANGUAGE -> LanguageSelection(model)
                                                Screen.TUTORIAL ->
                                                    ImmersionTutorialContent(
                                                        model.knownLanguage,
                                                        model.targetLanguage,
                                                        model.immersionMode,
                                                        onToggle = {
                                                            model.selectImmersionMode(
                                                                if (
                                                                    model.immersionMode ==
                                                                        ImmersionMode.NEW_WORD
                                                                )
                                                                    ImmersionMode.FULL_MESSAGES
                                                                else ImmersionMode.NEW_WORD
                                                            )
                                                        },
                                                        scrolling = scrollState.isScrollInProgress,
                                                        translatorFactory =
                                                            model.translationFactory,
                                                        gestures = tutorialGestures,
                                                    )
                                                Screen.ACCOUNT -> AccountView()
                                                Screen.SETTINGS -> SettingsView(model)
                                                Screen.HELP ->
                                                    NativeHelpContent(model::openTutorial)
                                                Screen.NEW_CHAT -> Unit
                                                Screen.LANGUAGE_DOWNLOAD -> DownloadView(model)
                                                Screen.PROFILE -> ProfileSetupScreen(model)
                                                Screen.DELETE_ACCOUNT ->
                                                    DeleteAccountDestination(model, activeChat)
                                                Screen.BACKUP ->
                                                    SignedInUnavailableDestination(model)
                                                Screen.CONVERSATION ->
                                                    MissingConversationDestination(model, peer)
                                                Screen.MY_PHONE -> Unit
                                                Screen.HOME,
                                                Screen.GROUPS,
                                                Screen.LICENSES -> Unit
                                            }
                                            if (onboarding && largeText)
                                                OnboardingAction(model, inScroll = true)
                                            Spacer(Modifier.height(20.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
            }
        }
        InAppMessageBannerHost(
            model = model,
            voiceCalls = voiceCalls,
            modifier = Modifier.align(Alignment.TopCenter),
        )
        VoiceCallOverlayHost(model.chat)
        ShareHostOverlayHost(model)
    }
}

@Composable
private fun VipiConversationRoute(
    target: VipiNavDestination,
    model: VipiModel,
    activeChat: co.fallsoft.vipi.chat.ChatSession?,
    peer: UUID?,
    waterClock: co.fallsoft.vipi.ui.WaterClock,
    largeText: Boolean,
) {
    when {
        target.screen == Screen.MY_PHONE ->
            co.fallsoft.vipi.chat.MyPhoneAiConversationScreen(
                store = model.myPhoneAi,
                knownLanguage = model.knownLanguage,
                defaultTargetLanguage = model.targetLanguage,
                initialMode = model.immersionMode,
                translator = model.myPhoneTranslator,
                waterClock = waterClock,
                onBack = { model.back() },
            )
        activeChat != null && peer != null ->
            FriendConversationRoute(model, activeChat, peer, waterClock)
        else -> {
            val scrollState = rememberScrollState()
            Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
                Column(
                    Modifier.fillMaxSize()
                        .padding(padding)
                        .consumeWindowInsets(padding)
                        .padding(horizontal = 26.dp)
                        .verticalScroll(scrollState),
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    TopBar(model)
                    MissingConversationDestination(model, peer)
                    if (largeText) Spacer(Modifier.height(8.dp))
                }
            }
        }
    }
}

@Composable
private fun FriendConversationRoute(
    model: VipiModel,
    activeChat: co.fallsoft.vipi.chat.ChatSession,
    peer: UUID,
    waterClock: co.fallsoft.vipi.ui.WaterClock,
) {
    val ref = ConversationRef.Direct(peer)
    val voiceContext = androidx.compose.ui.platform.LocalContext.current
    val voiceMotion = co.fallsoft.vipi.ui.rememberVipiMotionEnabled()
    val voicePlayback =
        co.fallsoft.vipi.media.rememberVoiceNotePlaybackController(peer, voiceContext, voiceMotion)
    val devAddScope = rememberCoroutineScope()
    var devAddBusy by remember(peer) { mutableStateOf(false) }
    var devAddError by remember(peer) { mutableStateOf<String?>(null) }
    val guestHooks =
        co.fallsoft.vipi.chat.FriendConversationGuestHooks(
            onRequestGuestClaim = { model.showGuestClaimSheet = true },
            onGuestStartFresh = {
                devAddScope.launch { startFreshAfterGuestExpired(model, openSignIn = false) }
            },
            onGuestExpiredSignIn = {
                devAddScope.launch { startFreshAfterGuestExpired(model, openSignIn = true) }
            },
            showAddDeveloperPrompt = model.promptAddDeveloperAfterClaim && !activeChat.isGuest,
            addDeveloperBusy = devAddBusy,
            addDeveloperError = devAddError,
            onAddDeveloper = {
                if (!devAddBusy) {
                    devAddBusy = true
                    devAddError = null
                    devAddScope.launch {
                        try {
                            val person =
                                activeChat.find(co.fallsoft.vipi.chat.DeveloperContactPolicy.HANDLE)
                            if (person.id in activeChat.blockedPeers) {
                                devAddError =
                                    voiceContext.getString(R.string.developer_contact_blocked)
                            } else {
                                model.promptAddDeveloperAfterClaim = false
                                model.openConversation(person.id)
                            }
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (failure: Exception) {
                            devAddError =
                                co.fallsoft.vipi.chat.DeveloperContactPolicy.errorMessage(
                                    voiceContext,
                                    failure,
                                )
                        } finally {
                            devAddBusy = false
                        }
                    }
                }
            },
            onSkipAddDeveloper = { model.promptAddDeveloperAfterClaim = false },
        )
    CompositionLocalProvider(
        co.fallsoft.vipi.media.LocalVoiceNotePlaybackController provides voicePlayback,
        co.fallsoft.vipi.chat.LocalFriendConversationGuestHooks provides guestHooks,
    ) {
        FriendConversationScreen(
            activeChat,
            peer,
            model.knownLanguage,
            animateBackground = model.animateConversationBackground,
            waterClock = waterClock,
            onConversationLanguage = { model.selectConversationLanguage(ref, it) },
            onUseDefaultConversationLanguage = { model.useDefaultConversationLanguage(ref) },
            onImmersionMode = model::selectImmersionMode,
            notificationEducation = model.replyNotificationEducation,
            onNotificationPermission = model::notificationPermissionChanged,
            downloadsEnabled = model.translationFactory == null,
            pendingJumpMessageId = model.pendingJumpMessageId,
            onConsumeJumpMessage = { model.pendingJumpMessageId = null },
        ) {
            model.back()
        }
    }
}

@Composable
private fun DeleteAccountDestination(
    model: VipiModel,
    activeChat: co.fallsoft.vipi.chat.ChatSession?,
) {
    val isGuest = model.authentication.isGuest || activeChat?.isGuest == true
    val canDeleteGuest = isGuest && model.resolveDeletionTarget() != null
    if (activeChat != null || canDeleteGuest) {
        DeleteAccountScreen(isGuest = isGuest) { model.beginDeletion() }
    } else {
        AccountUnavailableFallback(model)
    }
}

@Composable
private fun SignedInUnavailableDestination(model: VipiModel) {
    if (model.authentication.userID != null) AccountUnavailableFallback(model)
}

@Composable
private fun MissingConversationDestination(model: VipiModel, peer: UUID?) {
    if (peer == null) {
        LaunchedEffect(Unit) { model.navigate(Screen.HOME) }
    } else if (model.authentication.userID != null) {
        AccountUnavailableFallback(model)
    }
}

@Composable
private fun AccountUnavailableFallback(model: VipiModel) {
    val scope = rememberCoroutineScope()
    val error = model.chatError
    if (error != null) {
        Text(error, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = { scope.launch { model.activateChats() } }) {
            Text(stringResource(R.string.inbox_try_again))
        }
    } else if (model.authentication.userID != null) {
        Text(
            stringResource(R.string.inbox_connecting),
            style = MaterialTheme.typography.titleMedium,
        )
        CircularProgressIndicator(Modifier.size(24.dp))
    }
    if (model.authentication.userID != null) {
        TextButton(
            onClick = { model.signOutFromOnboarding() },
            enabled = !model.signingOut && !model.authentication.busy,
            modifier = Modifier.testTag("account-unavailable-sign-out"),
        ) {
            Text(stringResource(R.string.auth_sign_out_action))
        }
    }
}

@Composable
internal fun TopBar(model: VipiModel, trailing: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (model.screen !in setOf(Screen.WELCOME, Screen.PROFILE)) {
            IconButton(onClick = { model.back() }) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.nav_back))
            }
        }
        Text(
            stringResource(
                when (model.screen) {
                    Screen.NEW_CHAT -> R.string.nav_new_chat
                    Screen.SETTINGS -> R.string.settings_title
                    Screen.LANGUAGE_DOWNLOAD -> R.string.languages_screen_title
                    Screen.HELP -> R.string.nav_help
                    else -> R.string.app_wordmark
                }
            ),
            fontSize = 27.sp,
            letterSpacing = (-1).sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
        )
        if (trailing == null) Spacer(Modifier.weight(1f))
        else
            BoxWithConstraints(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                if (maxWidth >= 92.dp) trailing()
            }
        if (model.screen in setOf(Screen.LANGUAGE, Screen.ACCOUNT)) {
            val fullStep =
                if (model.screen == Screen.LANGUAGE)
                    stringResource(R.string.onboarding_step_language)
                else stringResource(R.string.onboarding_step_account)
            val shortStep = if (model.screen == Screen.LANGUAGE) "1 / 2" else "2 / 2"
            Text(
                if (LocalDensity.current.fontScale >= 1.5f) shortStep else fullStep,
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.semantics { contentDescription = fullStep },
            )
        }
    }
}
