package co.fallsoft.vipi.chat

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.immersion.SpeechNoticeDedupe
import co.fallsoft.vipi.immersion.shouldShowSpeechPreparationHelp
import co.fallsoft.vipi.notifications.ReplyNotificationEducation
import co.fallsoft.vipi.speech.SpeechPlayback
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal data class DirectTopBarMenuEnv(
    val dialogs: FriendConversationDialogState,
    val requestDialogs: MessageRequestDialogState,
    val qol: DirectConversationQolState,
    val keyboardInsets: WindowInsets,
    val viewDensity: androidx.compose.ui.unit.Density,
    val composing: Boolean,
    val audio: co.fallsoft.vipi.speech.ConversationAutoplay?,
    val focusManager: androidx.compose.ui.focus.FocusManager,
    val isMessageRequest: Boolean,
    val blocked: Boolean,
    val drawerAllowed: Boolean,
)

internal fun buildFriendTopBarMenuActions(
    env: DirectTopBarMenuEnv,
    onOpenLanguageBridge: () -> Unit,
    menuOption: (() -> Unit) -> () -> Unit,
): FriendTopBarMenuActions {
    val dialogs = env.dialogs
    val requestDialogs = env.requestDialogs
    return FriendTopBarMenuActions(
        onOpenOptions = {
            dialogs.copyOriginImeVisible = env.keyboardInsets.getBottom(env.viewDensity) > 0
            dialogs.copyOriginComposerFocused = env.composing
            dialogs.options = true
        },
        onDismissOptions = { dialogs.options = false },
        onCopyOriginal =
            menuOption {
                env.audio?.setAutoplayEnabled(false)
                if (!dialogs.copyOriginImeVisible && dialogs.copyOriginComposerFocused)
                    env.focusManager.clearFocus(force = true)
                dialogs.chooseCopy = true
            },
        onOpenReport = menuOption { dialogs.chooseReport = true },
        onOpenSecurityNumber = menuOption { dialogs.showSecurityNumber = true },
        onOpenBlockConfirm =
            menuOption {
                if (env.isMessageRequest) requestDialogs.confirmBlockRequest = true
                else dialogs.confirmBlock = true
            },
        onOpenDeleteChat =
            menuOption {
                if (env.isMessageRequest) requestDialogs.confirmDeleteRequest = true
                else requestDialogs.confirmDeleteChat = true
            },
        onOpenLanguageBridge = onOpenLanguageBridge,
        onOpenMediaDrawer =
            if (env.drawerAllowed) menuOption { dialogs.showMediaDrawer = true } else null,
        onOpenSearch =
            if (env.drawerAllowed) menuOption { env.qol.showSearchSheet = true } else null,
        onOpenCallMe =
            if (env.drawerAllowed && !env.blocked) menuOption { dialogs.showCallMeSheet = true }
            else null,
        onOpenCustomSound =
            if (env.drawerAllowed && !env.blocked) {
                menuOption { dialogs.showCustomSoundSheet = true }
            } else null,
    )
}

internal data class DirectBottomBarExtras(
    val imeVisible: Boolean,
    val compact: Boolean,
    val plans: CollabPlanSheetState?,
    val voiceCallController: VoiceCallController? = null,
    val inChatCall: ActiveVoiceCallState? = null,
)

@Composable
internal fun DirectChatBottomBar(
    page: Int,
    counts: ChatArtifactCounts,
    showStrip: Boolean,
    onSelectPage: (ChatArtifactPage) -> Unit,
    composerContext: FriendComposerContext,
    composerState: FriendComposerState,
    composerLayout: FriendComposerLayout,
    inputActions: FriendComposerInputActions,
    navActions: FriendComposerNavActions,
    extras: DirectBottomBarExtras,
) {
    val voiceCallController = extras.voiceCallController
    val inChatCall = extras.inChatCall
    co.fallsoft.vipi.immersion.ViewportVoicePracticeDockHost {
        if (page == ChatArtifactPage.CHAT.index) {
            Column {
                if (showStrip) DirectChatModeStrip(page, counts, onSelectPage, extras.compact)
                if (inChatCall != null && voiceCallController != null) {
                    InChatCallControlsDock(
                        call = inChatCall,
                        controller = voiceCallController,
                        compactForIme = extras.imeVisible,
                        applyNavigationBarsPadding = false,
                    )
                }
                FriendConversationComposer(
                    composerContext,
                    composerState,
                    composerLayout.copy(imeVisible = extras.imeVisible),
                    inputActions,
                    navActions,
                    extras.plans,
                )
            }
        } else {
            ChatArtifactFooterOnly(page, counts, extras.imeVisible, onSelectPage)
        }
    }
}

@Composable
internal fun DirectConversationVisibilityAndReadEffects(
    context: android.content.Context,
    chat: ChatSession,
    peer: UUID,
    list: androidx.compose.foundation.lazy.LazyListState,
    messages: List<ChatItem>,
    followingLatest: Boolean,
    foreground: Boolean,
    overlayOpen: Boolean,
    isMessageRequest: Boolean,
    onClearNewBelow: () -> Unit,
) {
    DirectConversationMarkReadEffect(
        context = context,
        chat = chat,
        peer = peer,
        followingLatest = followingLatest,
        foreground = foreground,
        onClearNewBelow = onClearNewBelow,
    )
    DirectConversationVisibleMessagesEffect(
        chat = chat,
        peer = peer,
        list = list,
        messages = messages,
        messageTextInset =
            with(LocalDensity.current) { EmbeddedMessageVerticalPadding.roundToPx() },
        foreground = foreground,
        overlayOpen = overlayOpen,
        isMessageRequest = isMessageRequest,
    )
}

@Composable
internal fun DirectConversationTopBarSlot(
    topBarContext: FriendTopBarContext,
    topBarState: FriendTopBarState,
    menuEnv: DirectTopBarMenuEnv,
    actions: FriendTopBarActions,
    voicePlayback: co.fallsoft.vipi.media.VoiceNotePlaybackController?,
    onOpenLanguageBridge: () -> Unit,
    menuOption: (() -> Unit) -> () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        FriendConversationTopBar(
            topBarContext,
            topBarState,
            buildFriendTopBarMenuActions(menuEnv, onOpenLanguageBridge, menuOption),
            actions,
        )
        voicePlayback?.let { co.fallsoft.vipi.media.VoiceNoteMiniPlayerBar(controller = it) }
    }
}

internal data class DirectTooltipChromeState(
    val nativeLanguageCode: String,
    val targetLanguageCode: String,
    val deepTooltipVisible: Boolean,
    val imeVisible: Boolean,
    val onChatPage: Boolean,
    val voiceActive: Boolean,
)

@Composable
internal fun DirectConversationTimelineWithTooltips(
    coach: GestureDiscoveryCoach,
    data: FriendTimelineData,
    state: FriendTimelineState,
    host: FriendTimelineHost,
    actions: FriendTimelineActions,
    chrome: DirectTooltipChromeState,
    speech: SpeechPlayback? = null,
    downloadsEnabled: Boolean = true,
    suppressVoicePill: Boolean = false,
    floatingAction: FloatingChatAction? = null,
) {
    val deepTooltipVisible = chrome.deepTooltipVisible && !chrome.imeVisible && chrome.onChatPage
    val coachTargetMessageId =
        remember(
            data.messages,
            chrome.nativeLanguageCode,
            chrome.targetLanguageCode,
            state.isMessageRequest,
            state.blocked,
        ) {
            findLatestDirectGestureTooltipMessageId(
                messages = data.messages,
                sourceLanguage = chrome.nativeLanguageCode,
                targetLanguage = chrome.targetLanguageCode,
                isMessageRequest = state.isMessageRequest,
                blocked = state.blocked,
            )
        }
    val tooltipHost =
        remember(
            coach,
            coachTargetMessageId,
            data.gestures,
            chrome.nativeLanguageCode,
            deepTooltipVisible,
            state.composing,
            chrome.voiceActive,
        ) {
            DirectGestureTooltipHost(
                coach = coach,
                targetMessageId = coachTargetMessageId,
                gestures = data.gestures,
                nativeLanguageCode = chrome.nativeLanguageCode,
                deepTooltipVisible = deepTooltipVisible,
                composing = state.composing,
                voiceActive = chrome.voiceActive,
            )
        }
    val railSuppressed = suppressVoicePill || chrome.voiceActive || !chrome.onChatPage
    val railAllowed = !state.blocked && !state.isMessageRequest
    val actionVisible =
        railAllowed &&
            shouldShowFloatingChatAction(
                actionPresent = floatingAction != null,
                suppressed = railSuppressed,
                imeVisible = chrome.imeVisible,
            )
    val voicePillVisible =
        railAllowed &&
            speech != null &&
            co.fallsoft.vipi.immersion.rememberFloatingNaturalVoicePillVisible(
                target = chrome.targetLanguageCode,
                speech = speech,
                downloadsEnabled = downloadsEnabled,
                suppressed = railSuppressed,
                imeVisible = chrome.imeVisible,
            )
    val timelineBottomPadding =
        floatingChatRailBottomClearanceDp(
                actionVisible = actionVisible,
                voicePillVisible = voicePillVisible,
            )
            .dp
    Box(Modifier.fillMaxSize().recordTimelineViewportTop(data.gestures.actions)) {
        CompositionLocalProvider(LocalDirectGestureTooltipHost provides tooltipHost) {
            FriendConversationTimeline(
                data = data,
                state = state,
                host = host,
                actions = actions,
                bottomPadding = timelineBottomPadding,
            )
        }
        LongPressDisambiguationTooltip(
            coach = coach,
            gestures = data.gestures,
            nativeLanguageCode = chrome.nativeLanguageCode,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
        if (railAllowed) {
            FloatingChatActionRail(
                action = floatingAction,
                targetLanguage = chrome.targetLanguageCode,
                speech = speech,
                downloadsEnabled = downloadsEnabled,
                suppressed = railSuppressed,
                imeVisible = chrome.imeVisible,
                modifier =
                    Modifier.align(Alignment.BottomEnd)
                        .padding(end = 14.dp, bottom = FLOATING_CHAT_RAIL_BOTTOM_OFFSET_DP.dp),
            )
        }
    }
}

@Composable
internal fun rememberDirectHighlight(
    conversation: ConversationRef.Direct
): androidx.compose.runtime.MutableState<UUID?> {
    val state = remember(conversation) { mutableStateOf<UUID?>(null) }
    LaunchedEffect(state.value) {
        if (state.value != null) {
            delay(900)
            state.value = null
        }
    }
    return state
}

@Composable
internal fun DirectChatModeStrip(
    currentPage: Int,
    counts: ChatArtifactCounts,
    onSelectPage: (ChatArtifactPage) -> Unit,
    compact: Boolean = false,
) {
    ChatArtifactModeStrip(
        currentPage,
        counts,
        onSelectPage,
        Modifier.windowInsetsPadding(ConversationWindowInsets.horizontalContent()),
        compact = compact,
    )
}

@Composable
internal fun rememberLocalGuestOutgoingCount(messages: List<ChatItem>, isGuest: Boolean): Int =
    remember(messages, isGuest) {
        if (!isGuest) 0
        else
            messages.count {
                !it.features.isNonTimelineEvent &&
                    it.outgoing &&
                    it.state !in setOf("failed", "expired")
            }
    }

internal fun hasStandaloneSpeechError(
    speech: SpeechPlayback,
    showVoiceHelp: Boolean,
    bubbleFailures: Collection<String>,
): Boolean =
    SpeechNoticeDedupe.standaloneComposerError(
        speech.state,
        speech.error,
        showVoiceHelp,
        bubbleFailures,
    ) != null

internal fun syncDirectConversation(
    scope: kotlinx.coroutines.CoroutineScope,
    chat: ChatSession,
    onRefresh: () -> Unit,
    setRefreshing: (Boolean) -> Unit,
) {
    scope.launch {
        setRefreshing(true)
        try {
            chat.synchronize()
            onRefresh()
        } finally {
            setRefreshing(false)
        }
    }
}

internal fun isDirectOverlayOpen(
    dialogs: FriendConversationDialogState,
    requestDialogs: MessageRequestDialogState,
    qol: DirectConversationQolState,
): Boolean =
    dialogs.overlayOpen || requestDialogs.anyOpen || qol.showSearchSheet || qol.remindTarget != null

internal fun hasDirectReplyInvitation(
    canOffer: Boolean,
    notificationEducation: ReplyNotificationEducation?,
): Boolean =
    canOffer && notificationEducation?.let { it.friend != null || it.settingsUnavailable } == true

internal data class RevealCueVisitState(
    val visible: Boolean = false,
    val shownThisVisit: Boolean = false,
) {
    fun seen(nowVisible: Boolean) =
        copy(visible = nowVisible, shownThisVisit = shownThisVisit || nowVisible)

    fun canOfferNotification(gestures: FullMessageGestures): Boolean =
        !visible && !shownThisVisit && !gestures.held && gestures.pressedMessageId == null

    fun deferBanner(compact: Boolean, foreground: Boolean, overlayOpen: Boolean): Boolean =
        visible || compact || !foreground || overlayOpen
}

internal data class DirectFloatingActionEnv(
    val chat: ChatSession,
    val peer: UUID,
    val source: String,
    val target: String,
    val translation: co.fallsoft.vipi.immersion.ConversationTranslation?,
    val switcher: co.fallsoft.vipi.immersion.PracticeLanguageSwitcher,
    val speech: SpeechPlayback?,
    val downloadsEnabled: Boolean,
    val showVoiceHelp: Boolean,
    val errorText: String?,
    val blocked: Boolean,
    val isMessageRequest: Boolean,
    val imeVisible: Boolean,
    val notificationEducation: ReplyNotificationEducation? = null,
    val onNotificationPermission: () -> Unit = {},
    val onBack: () -> Unit,
    val onShowSecurityNumber: () -> Unit,
    val onClearError: () -> Unit,
)

@Composable
internal fun rememberDirectFloatingChatAction(env: DirectFloatingActionEnv): FloatingChatAction? {
    val eligible =
        shouldOfferDirectReplyNotificationPrompt(
            blocked = env.blocked,
            isMessageRequest = env.isMessageRequest,
            isGuest = env.chat.isGuest,
        )
    val notificationAction =
        rememberNotificationPromptFloatingAction(
            coordinator = env.notificationEducation?.coordinator,
            showSenderAndMessage = env.chat.notificationPreviews,
            eligible = eligible,
            onPermissionChanged = env.onNotificationPermission,
        )
    if (env.blocked || env.isMessageRequest) return null
    val context = androidx.compose.ui.platform.LocalContext.current
    val warmups = remember(env.source, env.target) { mapOf(env.source to "1", env.target to "1") }
    val translationRetry =
        env.switcher.errorNotice != null ||
            (env.translation?.preparationFailed == true && env.switcher.downloadingNames == null)
    val voiceSettingsNeeded =
        env.speech != null &&
            shouldShowSpeechPreparationHelp(
                context = context,
                target = env.target,
                showVoiceHelp = env.showVoiceHelp,
                speechState = env.speech.state,
                downloadsEnabled = env.downloadsEnabled,
                imeVisible = env.imeVisible,
            )
    val distinctNotices =
        listOfNotNull(env.chat.notice, env.chat.peerNotice(env.peer), env.errorText).distinct()
    val kind =
        selectPriorityFloatingIssue(
            needsDeviceRecovery = env.chat.needsDeviceRecovery,
            securityChanged = env.peer in env.chat.peersNeedingRecovery,
            translationRetryNeeded = translationRetry,
            voiceSettingsNeeded = voiceSettingsNeeded,
            hasNoticeError = distinctNotices.isNotEmpty(),
            notificationsPromptActive = notificationAction != null,
        ) ?: return null
    return when (kind) {
        FloatingChatIssueKind.DEVICE_RECOVERY ->
            FloatingChatAction(
                id = "dm-device-recovery",
                contentDescription =
                    context.getString(co.fallsoft.vipi.R.string.device_recovery_connect_action),
                dialogTitle =
                    context.getString(co.fallsoft.vipi.R.string.device_recovery_connect_action),
                dialogDetail =
                    context.getString(co.fallsoft.vipi.R.string.device_recovery_connect_action),
                icon = floatingChatActionIcon(kind),
                isError = true,
                onDirectTap = env.onBack,
            )
        FloatingChatIssueKind.SECURITY_CHANGED ->
            FloatingChatAction(
                id = "dm-security-changed",
                contentDescription =
                    context.getString(co.fallsoft.vipi.R.string.security_review_changed_action),
                dialogTitle =
                    context.getString(co.fallsoft.vipi.R.string.security_review_changed_action),
                dialogDetail =
                    context.getString(co.fallsoft.vipi.R.string.security_review_changed_action),
                icon = floatingChatActionIcon(kind),
                isError = true,
                onDirectTap = env.onShowSecurityNumber,
            )
        FloatingChatIssueKind.DOWNLOAD_LANGUAGES -> {
            val detail =
                env.switcher.errorNotice
                    ?: context.getString(co.fallsoft.vipi.R.string.lookup_download)
            FloatingChatAction(
                id = "dm-download-languages",
                contentDescription = detail,
                dialogTitle = context.getString(co.fallsoft.vipi.R.string.lookup_download),
                dialogDetail = detail,
                primaryLabel = context.getString(co.fallsoft.vipi.R.string.try_again),
                icon = floatingChatActionIcon(kind),
                isError = env.switcher.errorNotice != null,
                onPrimary = {
                    env.switcher.requestModels(
                        setOf(env.source, env.target) +
                            env.translation?.missingInputLanguages.orEmpty()
                    )
                },
            )
        }
        FloatingChatIssueKind.VOICE_SETTINGS -> {
            val activeSpeech = env.speech ?: return null
            val detail =
                activeSpeech.error
                    ?: context.getString(co.fallsoft.vipi.R.string.speech_voices_not_ready_short)
            FloatingChatAction(
                id = "dm-voice-settings",
                contentDescription = detail,
                dialogTitle =
                    context.getString(co.fallsoft.vipi.R.string.speech_voices_not_ready_short),
                dialogDetail = detail,
                primaryLabel = context.getString(co.fallsoft.vipi.R.string.speech_settings_action),
                secondaryLabel =
                    context.getString(co.fallsoft.vipi.R.string.speech_retry_voices_action),
                icon = floatingChatActionIcon(kind),
                onPrimary = {
                    runCatching {
                        context.startActivity(
                            android.content.Intent("android.settings.TTS_SETTINGS")
                        )
                    }
                },
                onSecondary = { activeSpeech.prepare(warmups) },
            )
        }
        FloatingChatIssueKind.NOTICE_ERROR,
        FloatingChatIssueKind.GROUP_RESYNC ->
            FloatingChatAction(
                id = "dm-notice-${distinctNotices.joinToString("|").hashCode()}",
                contentDescription = distinctNotices.first(),
                dialogTitle = distinctNotices.first(),
                dialogDetail = distinctNotices.joinToString("\n\n"),
                primaryLabel = context.getString(android.R.string.ok),
                icon = floatingChatActionIcon(FloatingChatIssueKind.NOTICE_ERROR),
                isError = true,
                onPrimary = env.onClearError,
            )
        FloatingChatIssueKind.NOTIFICATIONS -> notificationAction
    }
}
