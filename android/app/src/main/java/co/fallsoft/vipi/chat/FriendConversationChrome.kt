package co.fallsoft.vipi.chat

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.scrollToIndex
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import co.fallsoft.vipi.R
import co.fallsoft.vipi.broadcasts.ParticipantChatHorizonPolicy
import co.fallsoft.vipi.broadcasts.topEdgeVerticalFade
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.PracticeLanguageSwitcher
import co.fallsoft.vipi.immersion.fullMessageGestures
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.speech.ConversationAutoplay
import co.fallsoft.vipi.ui.ConversationWallpaperBackdrop
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.WaterClock
import co.fallsoft.vipi.ui.prefersIncreasedContrast
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

internal data class FriendConversationLayoutMetrics(
    val messageLineHeight: Dp,
    val minimumComposerHeight: Dp,
    val compact: Boolean,
    val compactBarHeight: Dp,
    val footerMaxHeight: Dp,
    val composerMaxHeight: Dp,
    val landscapeCompact: Boolean = false,
)

internal fun shouldUseCompactDmChrome(
    maxWidthDp: Float,
    maxHeightDp: Float,
    bottomInsetsDp: Float,
    normalTopBarHeightDp: Float,
    preferredHistoryHeightDp: Float,
    minimumComposerHeightDp: Float,
    statusLineHeightDp: Float,
): Boolean =
    (maxWidthDp > maxHeightDp && maxHeightDp <= 480f) ||
        maxHeightDp - bottomInsetsDp - normalTopBarHeightDp - preferredHistoryHeightDp <
            minimumComposerHeightDp + statusLineHeightDp + 16f

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun computeFriendConversationMetrics(
    maxHeight: Dp,
    topBarHeightPx: Int,
    hasMessages: Boolean,
    hasReplyInvitation: Boolean,
    hasStatus: Boolean,
    maxWidth: Dp = 400.dp,
): FriendConversationLayoutMetrics {
    val viewDensity = LocalDensity.current
    val bottomInsets =
        with(viewDensity) {
            maxOf(WindowInsets.ime.getBottom(this), WindowInsets.navigationBars.getBottom(this))
                .toDp()
        }
    val composerPadding = OutlinedTextFieldDefaults.contentPadding()
    val minimumComposerHeight =
        maxOf(
            OutlinedTextFieldDefaults.MinHeight,
            with(viewDensity) { resolvedComposeLineHeight(MaterialTheme.typography.bodyLarge) } +
                composerPadding.calculateTopPadding() +
                composerPadding.calculateBottomPadding(),
        )
    val normalTopBarHeight =
        TopAppBarDefaults.TopAppBarExpandedHeight +
            with(viewDensity) { TopAppBarDefaults.windowInsets.getTop(this).toDp() }
    val availableHeight =
        (maxHeight - with(viewDensity) { topBarHeightPx.toDp() } - bottomInsets).coerceAtLeast(0.dp)
    // Native StableImmersionText has its own font/slot metrics. This scaled
    // reading-space preference is qualified by actual native ink, not assumed
    // to equal a Compose paragraph's measured line height.
    val messageLineHeight = with(viewDensity) { 28.sp.toDp() }
    val preferredHistoryHeight =
        if (hasMessages)
            minOf(
                availableHeight * .5f,
                messageLineHeight * 3 + EmbeddedMessageVerticalPadding * 2,
            )
        else 0.dp
    val statusLineHeight =
        if (hasReplyInvitation) 128.dp
        else if (hasStatus)
            maxOf(
                48.dp,
                with(viewDensity) {
                    resolvedComposeLineHeight(
                        MaterialTheme.typography.bodyLarge.copy(fontSize = 14.sp)
                    )
                },
            )
        else 0.dp
    val landscapeCompact = maxWidth > maxHeight && maxHeight <= 480.dp
    val compact =
        shouldUseCompactDmChrome(
            maxWidthDp = maxWidth.value,
            maxHeightDp = maxHeight.value,
            bottomInsetsDp = bottomInsets.value,
            normalTopBarHeightDp = normalTopBarHeight.value,
            preferredHistoryHeightDp = preferredHistoryHeight.value,
            minimumComposerHeightDp = minimumComposerHeight.value,
            statusLineHeightDp = statusLineHeight.value,
        )
    val compactBarHeight =
        maxOf(
            48.dp,
            with(viewDensity) { resolvedComposeLineHeight(MaterialTheme.typography.titleLarge) },
        )
    val composerOuterPadding = if (compact) 0.dp else 16.dp
    val candidateHistoryHeight =
        minOf(
            preferredHistoryHeight,
            (availableHeight - minimumComposerHeight - statusLineHeight - composerOuterPadding)
                .coerceAtLeast(0.dp),
        )
    val historyReserve =
        if (candidateHistoryHeight >= messageLineHeight + EmbeddedMessageVerticalPadding * 2)
            candidateHistoryHeight
        else 0.dp
    val footerContentHeight = (availableHeight - historyReserve).coerceAtLeast(0.dp)
    val footerMaxHeight =
        (maxHeight - with(viewDensity) { topBarHeightPx.toDp() } - historyReserve).coerceAtLeast(
            0.dp
        )
    val composerCap =
        if (landscapeCompact) minOf(footerContentHeight * 0.45f, 120.dp)
        else footerContentHeight - statusLineHeight - composerOuterPadding
    val composerMaxHeight =
        maxOf(
            minimumComposerHeight,
            minOf(footerContentHeight - statusLineHeight - composerOuterPadding, composerCap),
        )
    return FriendConversationLayoutMetrics(
        messageLineHeight = messageLineHeight,
        minimumComposerHeight = minimumComposerHeight,
        compact = compact,
        compactBarHeight = compactBarHeight,
        footerMaxHeight = footerMaxHeight,
        composerMaxHeight = composerMaxHeight,
        landscapeCompact = landscapeCompact,
    )
}

internal data class FriendTopBarContext(
    val chat: ChatSession,
    val peer: UUID,
    val messages: List<ChatItem>,
    val source: String,
    val target: String,
    val targetUsesDefault: Boolean,
    val translation: ConversationTranslation?,
    val switcher: PracticeLanguageSwitcher,
    val audio: ConversationAutoplay?,
    val plans: CollabPlanSheetState? = null,
    val scope: CoroutineScope,
)

@androidx.compose.runtime.Immutable
internal data class FriendTopBarState(
    val blocked: Boolean,
    val blockBusy: Boolean,
    val options: Boolean,
    val isMessageRequest: Boolean = false,
    val compact: Boolean,
    val compactBarHeight: Dp,
    val horizonCollapseTrigger: Int = 0,
    val inChatCall: InChatCallHorizonState? = null,
    val deepImmersionTooltip: DeepImmersionHeaderTooltipState? = null,
)

@androidx.compose.runtime.Immutable
internal data class FriendTopBarMenuActions(
    val onOpenOptions: () -> Unit,
    val onDismissOptions: () -> Unit,
    val onCopyOriginal: () -> Unit,
    val onOpenReport: () -> Unit,
    val onOpenSecurityNumber: () -> Unit,
    val onOpenBlockConfirm: () -> Unit,
    val onOpenDeleteChat: () -> Unit = {},
    val onOpenLanguageBridge: (() -> Unit)? = null,
    val onOpenMediaDrawer: (() -> Unit)? = null,
    val onOpenSearch: (() -> Unit)? = null,
    val onOpenCallMe: (() -> Unit)? = null,
    val onOpenCustomSound: (() -> Unit)? = null,
)

@androidx.compose.runtime.Immutable
internal data class FriendTopBarActions(
    val onConversationLanguage: ((String) -> Unit)?,
    val onUseDefaultConversationLanguage: (() -> Unit)?,
    val onImmersionMode: ((ImmersionMode) -> Unit)?,
    val onTopBarHeightChanged: (Int) -> Unit,
    val onError: (String) -> Unit = {},
    val onBack: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FriendConversationTopBar(
    topBarContext: FriendTopBarContext,
    state: FriendTopBarState,
    menuActions: FriendTopBarMenuActions,
    actions: FriendTopBarActions,
) {
    val (
        chat,
        peer,
        messages,
        source,
        target,
        targetUsesDefault,
        translation,
        switcher,
        audio,
        plans,
        scope) =
        topBarContext
    val (
        blocked,
        blockBusy,
        options,
        isMessageRequest,
        compact,
        compactBarHeight,
        horizonCollapseTrigger,
        inChatCall,
        deepImmersionTooltip) =
        state
    val (
        onOpenOptions,
        onDismissOptions,
        onCopyOriginal,
        onOpenReport,
        onOpenSecurityNumber,
        onOpenBlockConfirm,
        onOpenDeleteChat,
        onOpenLanguageBridge,
        onOpenMediaDrawer,
        onOpenSearch,
        onOpenCallMe,
    ) = menuActions
    val (
        onConversationLanguage,
        onUseDefaultConversationLanguage,
        onImmersionMode,
        onTopBarHeightChanged,
        onError,
        onBack,
    ) = actions
    val context = LocalContext.current
    val mode = translation?.mode ?: ImmersionMode.NEW_WORD
    val requestHandle =
        if (isMessageRequest)
            chat.contacts[peer]?.username?.takeIf { it.isNotBlank() }?.let { "@$it" }
        else null
    val peerLearningContext =
        remember(chat.revision, peer, isMessageRequest, blocked) {
            if (isMessageRequest || blocked) null else chat.peerLearningContext(peer)
        }
    val learningSubtitle =
        remember(context, source, target, peerLearningContext, isMessageRequest, blocked) {
            if (isMessageRequest || blocked) null
            else formatDirectHeaderSubtitle(context, source, target, peerLearningContext)
        }
    val (selfMeta, selfScene, participants) =
        rememberDirectHorizonProps(chat, peer, isMessageRequest, blocked)
    Column(Modifier.fillMaxWidth().onSizeChanged { onTopBarHeightChanged(it.height) }) {
        val voiceScope = androidx.compose.runtime.rememberCoroutineScope()
        val broadcastHooks =
            rememberParticipantBroadcastHooks(
                context = context,
                chat = chat,
                selfId = selfMeta.first,
                selfName = selfMeta.second,
                scope = voiceScope,
            )
        co.fallsoft.vipi.broadcasts.ParticipantChatHorizonHeader(
            self =
                co.fallsoft.vipi.broadcasts.ParticipantHorizonSelfInfo(
                    userId = selfMeta.first,
                    displayName = selfMeta.second,
                    placeId = selfScene.first?.let { selfMeta.third } ?: selfMeta.third,
                    activeBuildingId = selfScene.first,
                    mirrorIdentity = selfScene.second,
                ),
            participants = participants,
            broadcastHooks = broadcastHooks,
            minContentHeightPt =
                if (inChatCall != null) {
                    ParticipantChatHorizonPolicy.CALL_RESTING_CONTENT_HEIGHT_PT
                } else {
                    ParticipantChatHorizonPolicy.HEADER_CONTENT_HEIGHT_PT
                },
            collapseTrigger = horizonCollapseTrigger,
            slots =
                co.fallsoft.vipi.broadcasts.ParticipantHorizonHeaderSlots(
                    overlayContent =
                        inChatCall?.let { activeCall ->
                            {
                                InChatCallHorizonOverlay(
                                    callState = activeCall,
                                    modifier =
                                        Modifier.align(Alignment.BottomCenter)
                                            .padding(bottom = 18.dp, start = 12.dp, end = 12.dp),
                                )
                            }
                        },
                    backControl = { HorizonBackPillButton(onBack) },
                    identityControl = {
                        HorizonIdentityPillContent(
                            name = chat.name(peer),
                            peerId = peer,
                            subtitle = if (isMessageRequest) requestHandle else null,
                            onClick = onOpenLanguageBridge,
                            clickLabel =
                                if (onOpenLanguageBridge != null)
                                    stringResource(R.string.contact_profile_open_desc)
                                else null,
                        )
                    },
                    trailingControls = {
                        FriendHorizonTrailingControls(
                            FriendHorizonTrailingState(
                                source = source,
                                target = target,
                                chat = chat,
                                targetUsesDefault = targetUsesDefault,
                                switcher = switcher,
                                messages = messages,
                                onConversationLanguage = onConversationLanguage,
                                onUseDefaultConversationLanguage = onUseDefaultConversationLanguage,
                                mode = mode,
                                audio = audio,
                                onImmersionMode = onImmersionMode,
                                deepImmersionTooltip = deepImmersionTooltip,
                            )
                        )
                        if (!isMessageRequest && !blocked) {
                            HorizonCompactActionIconSlot {
                                DirectCallHeaderButton(
                                    chat,
                                    peer,
                                    onOpenCallMe,
                                    onError,
                                    compact = true,
                                )
                            }
                        }
                        Box {
                            IconButton(
                                onClick = onOpenOptions,
                                enabled = !blockBusy,
                                modifier = Modifier.size(32.dp).testTag("conversation-options"),
                            ) {
                                if (blockBusy)
                                    CircularProgressIndicator(
                                        Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                    )
                                else
                                    Icon(
                                        Icons.Outlined.MoreVert,
                                        stringResource(R.string.chat_options_content_desc),
                                        modifier = Modifier.size(18.dp),
                                    )
                            }
                            FriendConversationOptionsMenu(
                                chat = chat,
                                peer = peer,
                                messages = messages,
                                blocked = blocked,
                                isMessageRequest = isMessageRequest,
                                options = options,
                                menuActions = menuActions,
                            )
                        }
                    },
                ),
        )
        CallMeBanner(chat, peer, blocked, isMessageRequest, scope, onError)
        UpcomingDecisionStrip(
            vault = chat.streakVault,
            ref = remember(peer) { ConversationRef.Direct(peer) },
            revision = chat.revision,
            dismissedIds = plans?.dismissedDecisionIds.orEmpty(),
            enabled = !blocked && !isMessageRequest && plans != null,
            onOpenDecision = { plans?.openDecisionId = it },
            onDismissDecision = { plans?.dismissDecisionBanner(it) },
        )
    }
}

private data class FriendHorizonTrailingState(
    val source: String,
    val target: String,
    val chat: ChatSession,
    val targetUsesDefault: Boolean,
    val switcher: PracticeLanguageSwitcher,
    val messages: List<ChatItem>,
    val onConversationLanguage: ((String) -> Unit)?,
    val onUseDefaultConversationLanguage: (() -> Unit)?,
    val mode: ImmersionMode,
    val audio: ConversationAutoplay?,
    val onImmersionMode: ((ImmersionMode) -> Unit)?,
    val deepImmersionTooltip: DeepImmersionHeaderTooltipState?,
)

@Composable
private fun RowScope.FriendHorizonTrailingControls(state: FriendHorizonTrailingState) {
    val context = LocalContext.current
    HorizonCompactThreadControls(
        language =
            HorizonLanguageControlsState(
                source = state.source,
                target = state.target,
                defaultTarget = state.chat.defaultTargetLanguage(),
                usesDefault = state.targetUsesDefault,
                onLanguage =
                    state.onConversationLanguage?.let { select ->
                        { selected ->
                            state.switcher.switchLanguage(
                                selected,
                                state.messages.map { it.text },
                            ) {
                                select(selected)
                            }
                        }
                    },
                onUseDefaultLanguage =
                    state.onUseDefaultConversationLanguage?.let { reset ->
                        {
                            state.switcher.switchLanguage(
                                state.chat.defaultTargetLanguage(),
                                state.messages.map { it.text },
                                reset,
                            )
                        }
                    },
            ),
        mode = state.mode,
        onMode =
            state.onImmersionMode?.let { change ->
                {
                    state.audio?.stopPlayback()
                    change(
                        if (state.mode == ImmersionMode.FULL_MESSAGES) ImmersionMode.NEW_WORD
                        else ImmersionMode.FULL_MESSAGES
                    )
                }
            },
        autoplay = state.audio?.enabled == true,
        audioAvailable = state.audio != null,
        onAutoplay = {
            val enable = state.audio?.enabled != true
            state.audio?.setAutoplayEnabled(enable)
            if (enable && state.audio?.enabled == true)
                Toast.makeText(context, R.string.autoplay_on_notice, Toast.LENGTH_SHORT).show()
        },
        deepImmersionTooltip = state.deepImmersionTooltip,
    )
}

@Composable
private fun FriendConversationOptionsMenu(
    chat: ChatSession,
    peer: UUID,
    messages: List<ChatItem>,
    blocked: Boolean,
    isMessageRequest: Boolean,
    options: Boolean,
    menuActions: FriendTopBarMenuActions,
) {
    DropdownMenu(options, onDismissRequest = menuActions.onDismissOptions) {
        if (!isMessageRequest && !blocked && menuActions.onOpenCallMe != null) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.callme_menu_action)) },
                modifier = Modifier.testTag("conversation-call-me"),
                onClick = menuActions.onOpenCallMe,
            )
        }
        if (!isMessageRequest && !blocked && menuActions.onOpenCustomSound != null) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.custom_sound_menu_action)) },
                modifier = Modifier.testTag("conversation-custom-sound"),
                onClick = menuActions.onOpenCustomSound,
            )
        }
        if (!isMessageRequest && menuActions.onOpenMediaDrawer != null) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.drawer_title_direct)) },
                modifier = Modifier.testTag("conversation-media-drawer"),
                onClick = menuActions.onOpenMediaDrawer,
            )
        }
        if (!isMessageRequest && menuActions.onOpenSearch != null) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.conversation_search_action)) },
                modifier = Modifier.testTag("conversation-search"),
                onClick = menuActions.onOpenSearch,
            )
        }
        DropdownMenuItem(
            text = { Text(stringResource(R.string.full_translation_copy_original)) },
            enabled = messages.isNotEmpty(),
            modifier = Modifier.testTag("conversation-copy"),
            onClick = menuActions.onCopyOriginal,
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.report_message)) },
            enabled = messages.any { !it.outgoing && it.state != "imported" },
            modifier = Modifier.testTag("conversation-report"),
            onClick = menuActions.onOpenReport,
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.security_verify_title)) },
            onClick = menuActions.onOpenSecurityNumber,
        )
        DropdownMenuItem(
            text = {
                Text(
                    if (blocked) stringResource(R.string.chat_unblock_action)
                    else stringResource(R.string.chat_block_action)
                )
            },
            onClick = menuActions.onOpenBlockConfirm,
        )
        DropdownMenuItem(
            text = {
                Text(
                    stringResource(R.string.delete_chat_action),
                    color = MaterialTheme.colorScheme.error,
                )
            },
            enabled = messages.isNotEmpty() || chat.threads.any { it.peer == peer },
            modifier = Modifier.testTag("conversation-delete-chat"),
            onClick = menuActions.onOpenDeleteChat,
        )
    }
}

internal data class FriendTimelineData(
    val chat: ChatSession,
    val peer: UUID,
    val conversation: ConversationRef.Direct,
    val messages: List<ChatItem>,
    val earlierAvailable: Boolean,
    val photoOwner: UUID?,
    val photoRepository: AttachmentRepository?,
    val translation: ConversationTranslation?,
    val gestures: FullMessageGestures,
    val audio: ConversationAutoplay?,
    val draftActions: MessageActionDraft,
    val author: (UUID) -> String,
)

internal data class FriendTimelineState(
    val peerTyping: Boolean,
    val followingLatest: Boolean,
    val newMessagesBelow: Int,
    val blocked: Boolean,
    val isMessageRequest: Boolean = false,
    val highlight: UUID?,
    val animateBackground: Boolean,
    val composing: Boolean,
    val deferGesturesBanner: Boolean,
    val savedMessageIds: Set<UUID> = emptySet(),
)

internal data class FriendTimelineHost(
    val waterClock: WaterClock,
    val list: LazyListState,
    val inputFocus: FocusRequester,
    val scope: CoroutineScope,
    val qol: DirectConversationQolState,
    val qolActions: DirectQolActions? = null,
    val plans: CollabPlanSheetState? = null,
)

@androidx.compose.runtime.Immutable
internal data class FriendTimelineActions(
    val onAcceptRequest: (() -> Unit)? = null,
    val onFollowingLatestChange: (Boolean) -> Unit,
    val onJumpToLatest: () -> Unit,
    val onLoadEarlier: () -> Unit,
    val onReportMessage: (ChatItem) -> Unit,
    val onJumpToQuote: (ChatItem) -> Unit,
    val onError: (String) -> Unit,
    val onOpenSecurityNumber: () -> Unit = {},
    val onSplitReceipt: ((ParsedReceipt) -> Unit)? = null,
)

@Composable
internal fun BoxScope.FriendConversationTimeline(
    data: FriendTimelineData,
    state: FriendTimelineState,
    host: FriendTimelineHost,
    actions: FriendTimelineActions,
    bottomPadding: androidx.compose.ui.unit.Dp = BASE_TIMELINE_BOTTOM_PADDING_DP.dp,
) {
    val (
        chat,
        peer,
        conversation,
        messages,
        earlierAvailable,
        photoOwner,
        photoRepository,
        translation,
        gestures,
        audio,
        draftActions,
        author,
    ) = data
    val (
        peerTyping,
        followingLatest,
        newMessagesBelow,
        blocked,
        isMessageRequest,
        highlight,
        animateBackground,
        composing,
        deferGesturesBanner,
        savedMessageIds,
    ) = state
    val (waterClock, list, inputFocus, scope, qol, qolActions, plans) = host
    val (
        onAcceptRequest,
        onFollowingLatestChange,
        onJumpToLatest,
        onLoadEarlier,
        onReportMessage,
        onJumpToQuote,
        onError,
        onOpenSecurityNumber,
        onSplitReceipt,
    ) = actions
    val motionEnabled = rememberVipiMotionEnabled()
    val blur = rememberOverlayBlurModifiers(gestures.actions.overlay != null, motionEnabled)
    val backgroundBlurModifier = blur.backgroundModifier
    val rowBlurModifier = blur.rowModifier
    val activeDigest = qol.activeDigest
    val timelineEntries =
        remember(messages, activeDigest) {
            buildTimelineEntries(messages, { it.createdAt }, { it.id }, unreadDigest = activeDigest)
        }
    val latestReactionHintId =
        remember(
            messages,
            chat.revision,
            isMessageRequest,
            blocked,
            gestures.actions.reactionCornerOpens,
        ) {
            if (gestures.actions.reactionCornerOpens >= ReactionCornerHintStore.RETIREMENT_OPENS) {
                null
            } else {
                val vault = chat.streakVault
                latestReactionCornerHintMessageId(
                    messages = messages,
                    isMessageRequest = isMessageRequest,
                    blocked = blocked,
                    needsRecovery = peer in chat.peersNeedingRecovery,
                ) { item ->
                    val sender = if (item.outgoing) chat.profile?.id ?: peer else peer
                    vault != null &&
                        ConversationReactions(vault)
                            .visible(conversation, item.id, sender)
                            .isNotEmpty()
                }
            }
        }
    val typingVisibleState = remember { MutableTransitionState(false) }
    typingVisibleState.targetState = peerTyping
    ConversationWallpaperBackdrop(
        deep = (translation?.mode ?: ImmersionMode.NEW_WORD) == ImmersionMode.FULL_MESSAGES,
        animateBackground,
        Modifier.matchParentSize()
            .then(backgroundBlurModifier)
            .topEdgeVerticalFade(ParticipantChatHorizonPolicy.TIMELINE_OVERLAP_DP.dp),
        waterClock,
        plainBackground = prefersIncreasedContrast(),
    )
    val isScrollingProvider = remember(list) { { list.isScrollInProgress } }
    Column(
        Modifier.fillMaxSize().windowInsetsPadding(ConversationWindowInsets.horizontalContent())
    ) {
        LazyColumn(
            state = list,
            modifier =
                Modifier.weight(1f)
                    .fillMaxWidth()
                    .topEdgeVerticalFade(ParticipantChatHorizonPolicy.TIMELINE_TOP_FADE_DP.dp)
                    .fullMessageGestures(gestures)
                    .testTag("conversation-timeline")
                    .semantics {
                        scrollToIndex { index ->
                            if (index !in 0 until list.layoutInfo.totalItemsCount) false
                            else {
                                // Accessibility jumps can complete within one frame,
                                // before a scroll-in-progress observer sees the choice.
                                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                    onFollowingLatestChange(
                                        index == list.layoutInfo.totalItemsCount - 1
                                    )
                                    list.scrollToItem(index)
                                }
                                true
                            }
                        }
                    },
            contentPadding =
                PaddingValues(
                    start = 18.dp,
                    end = 18.dp,
                    top = ParticipantChatHorizonPolicy.TIMELINE_OVERLAP_DP.dp + 12.dp,
                    bottom = bottomPadding,
                ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "history-header", contentType = "history-header") {
                ConversationTranscriptItem(rowBlurModifier) {
                    Column {
                        if (isMessageRequest) {
                            MessageRequestInfoBanner(
                                peer = peer,
                                name = chat.name(peer),
                                username = chat.contacts[peer]?.username,
                                sharedGroups = chat.sharedGroupTitles(peer),
                            )
                        }
                        if (earlierAvailable)
                            TextButton(
                                onClick = onLoadEarlier,
                                colors =
                                    ButtonDefaults.textButtonColors(
                                        containerColor = MaterialTheme.colorScheme.background
                                    ),
                            ) {
                                Text(stringResource(R.string.chat_earlier_messages))
                            }
                        if (messages.isEmpty()) FriendEmptyTimelineCard()
                    }
                }
            }
            items(
                timelineEntries,
                key = { it.stableKey },
                contentType = { it.contentType },
            ) { entry ->
                val itemAnimModifier =
                    Modifier.animateItem(
                        fadeInSpec = VipiMotion.fadeSpec(motionEnabled),
                        placementSpec = VipiMotion.smoothIntOffset(motionEnabled),
                        fadeOutSpec = VipiMotion.fadeSpec(motionEnabled),
                    )
                when (entry) {
                    is TimelineDayEntry.DayDivider ->
                        TimelineDayDivider(
                            day = entry.day,
                            timestampMs = entry.timestampMs,
                            modifier = itemAnimModifier.then(rowBlurModifier),
                            targetLanguage = translation?.target,
                            showingMeaning = gestures.meaning,
                        )
                    is TimelineDayEntry.UnreadDigestEntry ->
                        UnreadDigestCard(
                            digest = entry.digest,
                            onJumpToMessage = { qolActions?.jumpFromDigest?.invoke(it) },
                            onDismiss = { qol.unreadDigestDismissed = true },
                            modifier = itemAnimModifier.then(rowBlurModifier),
                            motionEnabled = motionEnabled,
                        )
                    is TimelineDayEntry.Message -> {
                        val item = entry.item
                        val isSelected = gestures.actions.overlay?.id == item.id.toString()
                        FriendConversationRow(
                            FriendRowContext(
                                chat,
                                peer,
                                conversation,
                                photoOwner,
                                photoRepository,
                                translation,
                                gestures,
                                audio,
                                draftActions,
                                inputFocus,
                                scope,
                                author,
                            ),
                            FriendRowState(
                                item,
                                blocked,
                                isMessageRequest,
                                highlight == item.id,
                                isSelected,
                                item.id == latestReactionHintId,
                                isScrollingProvider,
                                item.id in savedMessageIds,
                                if (qol.autoPlayVoiceMessageId == item.id) qol.autoPlayVoiceTrigger
                                else 0,
                                plans,
                            ),
                            FriendRowActions(
                                onAcceptRequest,
                                qolActions?.toggleSave,
                                qolActions?.remind,
                                { qolActions?.onVoiceCompleted?.invoke(it) },
                                { qol.consumeAutoPlay(it) },
                                onReportMessage,
                                onJumpToQuote,
                                onOpenSecurityNumber,
                                onSplitReceipt,
                                onError,
                            ),
                            itemAnimModifier.then(
                                if (isSelected) Modifier.zIndex(1f) else rowBlurModifier
                            ),
                        )
                    }
                }
            }
            if (typingVisibleState.currentState || typingVisibleState.targetState)
                item(key = "peer-typing", contentType = "peer-typing") {
                    AnimatedVisibility(
                        visibleState = typingVisibleState,
                        enter =
                            expandVertically(
                                animationSpec = VipiMotion.smoothIntSize(motionEnabled),
                                expandFrom = Alignment.Bottom,
                            ) + fadeIn(VipiMotion.fadeSpec(motionEnabled)),
                        exit =
                            shrinkVertically(
                                animationSpec = VipiMotion.exitFastIntSize(motionEnabled),
                                shrinkTowards = Alignment.Bottom,
                            ) + fadeOut(VipiMotion.fadeSpec(motionEnabled)),
                        modifier =
                            Modifier.animateItem(
                                    fadeInSpec = VipiMotion.fadeSpec(motionEnabled),
                                    placementSpec = VipiMotion.smoothIntOffset(motionEnabled),
                                    fadeOutSpec = VipiMotion.fadeSpec(motionEnabled),
                                )
                                .then(rowBlurModifier),
                    ) {
                        TypingIndicatorBubble(
                            peerName = chat.name(peer),
                            motionEnabled = motionEnabled,
                        )
                    }
                }
            item(key = "history-bottom", contentType = "history-bottom") {
                Spacer(Modifier.height(1.dp))
            }
        }
    }
    TimelineFloatingControlsBar(
        jumpBackAnchor = qol.jumpBackAnchor,
        onJumpBack = { qolActions?.jumpBack?.invoke() },
        onDismissJumpBack = { qol.jumpBackAnchor = null },
        showJumpToLatest = !followingLatest && messages.isNotEmpty(),
        newMessagesBelow = newMessagesBelow,
        onJumpToLatest = onJumpToLatest,
        modifier = rowBlurModifier,
        motionEnabled = motionEnabled,
    )
}

@Composable
private fun FriendEmptyTimelineCard() {
    VipiEmptyTimelineCard(
        title = stringResource(R.string.chat_empty_title),
        detail = stringResource(R.string.chat_empty_encrypted_prompt),
    )
}
