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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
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
import co.fallsoft.vipi.chat.ChatsInbox
import co.fallsoft.vipi.chat.FriendConversationScreen
import co.fallsoft.vipi.chat.NewChatView
import co.fallsoft.vipi.chat.ProfileSetupScreen
import co.fallsoft.vipi.chat.VoiceCallController
import co.fallsoft.vipi.chat.VoiceCallOverlayHost
import co.fallsoft.vipi.chat.tryRecoverAuthentication
import co.fallsoft.vipi.groups.GroupsNavigator
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.ImmersionTutorialContent
import co.fallsoft.vipi.immersion.LocalLanguageDownloadScope
import co.fallsoft.vipi.immersion.LocalPracticeLanguageSwitcherHost
import co.fallsoft.vipi.media.LocalMediaComposerHost
import co.fallsoft.vipi.speech.WarmTtsPool
import co.fallsoft.vipi.transport.ForegroundInboxEvents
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
    CompositionLocalProvider(
        LocalLanguageDownloadScope provides model.downloadScope,
        LocalPracticeLanguageSwitcherHost provides model.practiceLanguageSwitcherHost,
        LocalMediaComposerHost provides model.mediaComposerHost,
    ) {
        VipiAppContent(model)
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
            model.navigate(Screen.WELCOME)
        }
        return
    }
    val session = model.chat
    LaunchedEffect(
        session,
        session?.ready,
        session?.needsReauthentication,
        model.authentication.userID,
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
        model.invitationAttempt,
    ) {
        model.continueInvitation()
    }
    val joinScope = rememberCoroutineScope()
    model.pendingGroupJoin?.let { pending ->
        val preview = pending.preview
        val isFull = preview.memberCount >= preview.maxMembers
        AlertDialog(
            onDismissRequest = { if (!model.joiningGroupByLink) model.cancelGroupInviteJoin() },
            title = { Text(preview.title) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        stringResource(
                            R.string.group_invite_link_preview_meta,
                            preview.inviter.displayName,
                            preview.inviter.username,
                            preview.memberCount,
                            preview.maxMembers,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        stringResource(
                            if (isFull) R.string.group_invite_link_full
                            else R.string.group_invite_link_join_detail
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            },
            confirmButton = {
                if (isFull) {
                    TextButton(onClick = { model.cancelGroupInviteJoin() }) {
                        Text(stringResource(android.R.string.ok))
                    }
                } else {
                    TextButton(
                        enabled = !model.joiningGroupByLink,
                        onClick = { joinScope.launch { model.confirmGroupInviteJoin() } },
                    ) {
                        Text(stringResource(R.string.group_field_join))
                    }
                }
            },
            dismissButton = {
                if (!isFull) {
                    TextButton(
                        enabled = !model.joiningGroupByLink,
                        onClick = { model.cancelGroupInviteJoin() },
                    ) {
                        Text(stringResource(android.R.string.cancel))
                    }
                }
            },
        )
    }
    model.invitationError?.let { error ->
        val retry = error == R.string.invitation_try_again
        AlertDialog(
            onDismissRequest = { model.dismissInvitationError(discard = retry) },
            title = { Text(stringResource(R.string.nav_invite)) },
            text = { Text(stringResource(error)) },
            confirmButton = {
                TextButton(onClick = { model.dismissInvitationError(discard = false) }) {
                    Text(
                        stringResource(
                            if (retry) R.string.invitation_retry else android.R.string.ok
                        )
                    )
                }
            },
            dismissButton = {
                if (retry)
                    TextButton(onClick = { model.dismissInvitationError(discard = true) }) {
                        Text(stringResource(android.R.string.cancel))
                    }
            },
        )
    }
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
                NotificationManagerCompat.from(model.getApplication()).cancel(1)
                syncScope.launch {
                    val active = model.chat ?: return@launch
                    if (active.needsReauthentication) {
                        active.tryRecoverAuthentication(model.authentication)
                    } else {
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
    val activeVoiceCallSession = voiceCalls.activeCall?.sessionState?.isActiveSession == true
    var activeForegroundEvents by remember { mutableStateOf<ForegroundInboxEvents?>(null) }
    DisposableEffect(
        lifecycle,
        model.chat,
        model.chat?.ready,
        model.chat?.needsReauthentication,
        model.authentication.userID,
    ) {
        val chat = model.chat
        val events =
            chat
                ?.takeIf {
                    it.ready &&
                        !it.needsReauthentication &&
                        it.userID == model.authentication.userID
                }
                ?.let { model.foregroundEvents(syncScope, it) }
        activeForegroundEvents = events
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> events?.start()
                Lifecycle.Event.ON_STOP -> {
                    if (voiceCalls.activeCall?.sessionState?.isActiveSession != true) {
                        events?.stop()
                    }
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        if (
            lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) ||
                voiceCalls.activeCall?.sessionState?.isActiveSession == true
        ) {
            events?.start()
        }
        onDispose {
            lifecycle.removeObserver(observer)
            if (activeForegroundEvents === events) activeForegroundEvents = null
            events?.close()
        }
    }
    LaunchedEffect(activeVoiceCallSession, activeForegroundEvents) {
        if (!activeVoiceCallSession && !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            activeForegroundEvents?.stop()
        }
    }
    LaunchedEffect(model.targetLanguage, model.authentication.userID) {
        if (model.authentication.userID != null) {
            WarmTtsPool.prewarm(model.getApplication(), model.targetLanguage)
        }
    }
    val largeText = LocalDensity.current.fontScale >= 1.5f
    val inboxScroll = key(model.authentication.userID) { rememberLazyListState() }
    val waterClock = rememberWaterClock()
    val motionEnabled = rememberVipiMotionEnabled()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val currentDepth =
        vipiScreenDepth(
            screen = model.screen,
            replayingGuide = model.replayingGuide,
            tutorialFromApp = model.tutorialReturnScreen != Screen.ACCOUNT,
            audioCreditsFromDownloads =
                model.screen == Screen.LICENSES &&
                    model.licensesReturnScreen == Screen.LANGUAGE_DOWNLOAD,
        )
    val destination =
        VipiNavDestination(
            screen = model.screen,
            peer = if (model.screen == Screen.CONVERSATION) model.selectedPeer else null,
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
                model.screen == target.screen &&
                    (target.screen != Screen.CONVERSATION || model.selectedPeer == target.peer)
            when (target.screen) {
                Screen.WELCOME -> MamboOnboarding(model)
                Screen.HOME -> ChatsInbox(model, inboxScroll, waterClock)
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
                    } else LaunchedEffect(Unit) { model.navigate(Screen.HOME) }
                }
                else ->
                    PredictiveBackHost(
                        enabled = slotActive,
                        onBack = { model.back() },
                        motionEnabled = motionEnabled,
                    ) {
                        val activeChat = model.chat
                        val peer = target.peer
                        when {
                            target.screen == Screen.NEW_CHAT -> NewChatView(model)
                            target.screen == Screen.BACKUP && activeChat != null ->
                                HistoryBackupScreen(activeChat) { model.back() }
                            target.screen == Screen.LICENSES ->
                                LegalNoticesScreen(
                                    initialAudioNotices = model.openAudioNoticesOnEntry
                                ) {
                                    model.back()
                                }
                            target.screen == Screen.CONVERSATION &&
                                activeChat != null &&
                                peer != null -> {
                                val ref = ConversationRef.Direct(peer)
                                FriendConversationScreen(
                                    activeChat,
                                    peer,
                                    model.knownLanguage,
                                    animateBackground = model.animateConversationBackground,
                                    waterClock = waterClock,
                                    onConversationLanguage = {
                                        model.selectConversationLanguage(ref, it)
                                    },
                                    onUseDefaultConversationLanguage = {
                                        model.useDefaultConversationLanguage(ref)
                                    },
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
                                            .imePadding(),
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
                                                    )
                                                Screen.ACCOUNT -> AccountView()
                                                Screen.SETTINGS -> SettingsView(model)
                                                Screen.HELP ->
                                                    NativeHelpContent(model::openTutorial)
                                                Screen.NEW_CHAT -> Unit
                                                Screen.LANGUAGE_DOWNLOAD -> DownloadView(model)
                                                Screen.PROFILE -> ProfileSetupScreen(model)
                                                Screen.DELETE_ACCOUNT ->
                                                    DeleteAccountScreen { model.beginDeletion() }
                                                Screen.HOME,
                                                Screen.GROUPS,
                                                Screen.CONVERSATION,
                                                Screen.BACKUP,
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
        VoiceCallOverlayHost(model.chat)
    }
}

@Composable
internal fun TopBar(model: VipiModel, trailing: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (model.screen != Screen.WELCOME) {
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
