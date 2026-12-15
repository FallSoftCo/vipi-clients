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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Lock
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import co.fallsoft.vipi.R
import co.fallsoft.vipi.immersion.ChatGesturesFloatingBanner
import co.fallsoft.vipi.immersion.ChatGesturesGuideStore
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.PracticeLanguageSwitcher
import co.fallsoft.vipi.immersion.fullMessageGestures
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.speech.ConversationAutoplay
import co.fallsoft.vipi.ui.ConversationWaterScene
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
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun computeFriendConversationMetrics(
    maxHeight: Dp,
    topBarHeightPx: Int,
    hasMessages: Boolean,
    hasReplyInvitation: Boolean,
    hasStatus: Boolean,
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
    val compact =
        maxHeight - bottomInsets - normalTopBarHeight - preferredHistoryHeight <
            minimumComposerHeight + statusLineHeight + 16.dp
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
    val composerMaxHeight =
        maxOf(
            minimumComposerHeight,
            footerContentHeight - statusLineHeight - composerOuterPadding,
        )
    return FriendConversationLayoutMetrics(
        messageLineHeight = messageLineHeight,
        minimumComposerHeight = minimumComposerHeight,
        compact = compact,
        compactBarHeight = compactBarHeight,
        footerMaxHeight = footerMaxHeight,
        composerMaxHeight = composerMaxHeight,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FriendConversationTopBar(
    chat: ChatSession,
    peer: UUID,
    messages: List<ChatItem>,
    source: String,
    target: String,
    targetUsesDefault: Boolean,
    blocked: Boolean,
    blockBusy: Boolean,
    options: Boolean,
    isMessageRequest: Boolean = false,
    compact: Boolean,
    compactBarHeight: Dp,
    translation: ConversationTranslation?,
    switcher: PracticeLanguageSwitcher,
    audio: ConversationAutoplay?,
    onConversationLanguage: ((String) -> Unit)?,
    onUseDefaultConversationLanguage: (() -> Unit)?,
    onImmersionMode: ((ImmersionMode) -> Unit)?,
    onTopBarHeightChanged: (Int) -> Unit,
    onOpenOptions: () -> Unit,
    onDismissOptions: () -> Unit,
    onCopyOriginal: () -> Unit,
    onOpenGesturesGuide: () -> Unit,
    onOpenReport: () -> Unit,
    onOpenSecurityNumber: () -> Unit,
    onOpenBlockConfirm: () -> Unit,
    onOpenDeleteChat: () -> Unit = {},
    onOpenLanguageBridge: (() -> Unit)? = null,
    onOpenMediaDrawer: (() -> Unit)? = null,
    onOpenSearch: (() -> Unit)? = null,
    onOpenCallMe: (() -> Unit)? = null,
    plans: CollabPlanSheetState? = null,
    scope: CoroutineScope = androidx.compose.runtime.rememberCoroutineScope(),
    onError: (String) -> Unit = {},
    onBack: () -> Unit,
) {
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
    Column(Modifier.fillMaxWidth().onSizeChanged { onTopBarHeightChanged(it.height) }) {
        ConversationHeader(
            chat.name(peer),
            peer,
            audio?.enabled == true,
            audio != null,
            subtitle = if (isMessageRequest) requestHandle else learningSubtitle?.full,
            compactSubtitle = if (isMessageRequest) null else learningSubtitle?.compact,
            onIdentityClick = if (!isMessageRequest && !blocked) onOpenLanguageBridge else null,
            identityClickLabel =
                if (!isMessageRequest && !blocked && onOpenLanguageBridge != null)
                    stringResource(R.string.language_bridge_open_desc)
                else null,
            streak = streakCounts(chat.streakVault, false, listOf(peer), chat.revision)[peer] ?: 0,
            onAutoplay = {
                val enable = audio?.enabled != true
                audio?.setAutoplayEnabled(enable)
                if (enable && audio?.enabled == true)
                    Toast.makeText(context, R.string.autoplay_on_notice, Toast.LENGTH_SHORT).show()
            },
            mode = mode,
            onMode =
                onImmersionMode?.let { change ->
                    {
                        audio?.stopPlayback()
                        change(
                            if (mode == ImmersionMode.FULL_MESSAGES) ImmersionMode.NEW_WORD
                            else ImmersionMode.FULL_MESSAGES
                        )
                    }
                },
            minHeight =
                if (compact) compactBarHeight else TopAppBarDefaults.TopAppBarExpandedHeight,
            languageSource = source,
            languageTarget = target,
            languageDefaultTarget = chat.defaultTargetLanguage(),
            languageUsesDefault = targetUsesDefault,
            onLanguage =
                onConversationLanguage?.let { select ->
                    { selected ->
                        switcher.switchLanguage(selected, messages.map { it.text }) {
                            select(selected)
                        }
                    }
                },
            onUseDefaultLanguage =
                onUseDefaultConversationLanguage?.let { reset ->
                    {
                        switcher.switchLanguage(
                            chat.defaultTargetLanguage(),
                            messages.map { it.text },
                            reset,
                        )
                    }
                },
            modifier =
                Modifier.fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .windowInsetsPadding(TopAppBarDefaults.windowInsets)
                    .padding(horizontal = 4.dp),
            callButton =
                if (!isMessageRequest && !blocked) {
                    { DirectCallHeaderButton(chat, peer, onOpenCallMe, onError) }
                } else null,
            back = {
                IconButton(onBack, Modifier.size(48.dp)) {
                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.nav_back))
                }
            },
        ) {
            Box {
                IconButton(
                    onClick = onOpenOptions,
                    enabled = !blockBusy,
                    modifier = Modifier.size(48.dp).testTag("conversation-options"),
                ) {
                    if (blockBusy)
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    else
                        Icon(
                            Icons.Outlined.MoreVert,
                            stringResource(R.string.chat_options_content_desc),
                        )
                }
                DropdownMenu(options, onDismissRequest = onDismissOptions) {
                    if (!isMessageRequest && !blocked && onOpenCallMe != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.callme_menu_action)) },
                            modifier = Modifier.testTag("conversation-call-me"),
                            onClick = onOpenCallMe,
                        )
                    }
                    if (!isMessageRequest && onOpenMediaDrawer != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.drawer_title_direct)) },
                            modifier = Modifier.testTag("conversation-media-drawer"),
                            onClick = onOpenMediaDrawer,
                        )
                    }
                    if (!isMessageRequest && onOpenSearch != null) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.conversation_search_action)) },
                            modifier = Modifier.testTag("conversation-search"),
                            onClick = onOpenSearch,
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.full_translation_copy_original)) },
                        enabled = messages.isNotEmpty(),
                        modifier = Modifier.testTag("conversation-copy"),
                        onClick = onCopyOriginal,
                    )
                    DropdownMenuItem(
                        text = { Text("Message gestures") },
                        modifier = Modifier.testTag("conversation-gestures-guide"),
                        onClick = onOpenGesturesGuide,
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.report_message)) },
                        enabled = messages.any { !it.outgoing && it.state != "imported" },
                        modifier = Modifier.testTag("conversation-report"),
                        onClick = onOpenReport,
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.security_verify_title)) },
                        onClick = onOpenSecurityNumber,
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                if (blocked) stringResource(R.string.chat_unblock_action)
                                else stringResource(R.string.chat_block_action)
                            )
                        },
                        onClick = onOpenBlockConfirm,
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
                        onClick = onOpenDeleteChat,
                    )
                }
            }
        }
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

@Composable
internal fun BoxScope.FriendConversationTimeline(
    chat: ChatSession,
    peer: UUID,
    conversation: ConversationRef.Direct,
    messages: List<ChatItem>,
    earlierAvailable: Boolean,
    peerTyping: Boolean,
    followingLatest: Boolean,
    newMessagesBelow: Int,
    photoOwner: UUID?,
    photoRepository: AttachmentRepository?,
    blocked: Boolean,
    isMessageRequest: Boolean = false,
    onAcceptRequest: (() -> Unit)? = null,
    highlight: UUID?,
    animateBackground: Boolean,
    waterClock: WaterClock,
    list: LazyListState,
    translation: ConversationTranslation?,
    gestures: FullMessageGestures,
    audio: ConversationAutoplay?,
    draftActions: MessageActionDraft,
    inputFocus: FocusRequester,
    scope: CoroutineScope,
    gesturesGuideDismissed: Boolean,
    composing: Boolean,
    deferGesturesBanner: Boolean,
    author: (UUID) -> String,
    onFollowingLatestChange: (Boolean) -> Unit,
    onJumpToLatest: () -> Unit,
    onLoadEarlier: () -> Unit,
    onReportMessage: (ChatItem) -> Unit,
    onJumpToQuote: (ChatItem) -> Unit,
    onError: (String) -> Unit,
    onOpenGesturesGuide: () -> Unit,
    onDismissGesturesGuide: () -> Unit,
    qol: DirectConversationQolState = remember(peer) { DirectConversationQolState() },
    qolActions: DirectQolActions? = null,
    savedMessageIds: Set<UUID> = emptySet(),
    onOpenSecurityNumber: () -> Unit = {},
    onSplitReceipt: ((ParsedReceipt) -> Unit)? = null,
    plans: CollabPlanSheetState? = null,
) {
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
    ConversationWaterScene(
        translation?.mode ?: ImmersionMode.NEW_WORD,
        animateBackground,
        Modifier.matchParentSize().then(backgroundBlurModifier),
        waterClock,
        plainBackground = prefersIncreasedContrast(),
    )
    Column(Modifier.fillMaxSize()) {
        ChatGesturesFloatingBanner(
            dismissed = gesturesGuideDismissed,
            composing = composing,
            deferred = deferGesturesBanner,
            onOpenGuide = onOpenGesturesGuide,
            onDismiss = {
                ChatGesturesGuideStore.dismiss(chat.streakVault)
                onDismissGesturesGuide()
            },
            modifier = Modifier.align(Alignment.CenterHorizontally).then(rowBlurModifier),
        )
        LazyColumn(
            state = list,
            modifier =
                Modifier.weight(1f)
                    .fillMaxWidth()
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
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "history-header") {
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
                        if (messages.isEmpty())
                            Column(
                                Modifier.fillMaxWidth()
                                    .background(
                                        MaterialTheme.colorScheme.background,
                                        RoundedCornerShape(20.dp),
                                    )
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(Icons.Outlined.Lock, null)
                                Text(
                                    stringResource(R.string.chat_empty_title),
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Text(
                                    stringResource(R.string.chat_empty_encrypted_prompt),
                                    fontSize = 14.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    "Tap a message to hear it · Hold to reveal · Double-tap script · Swipe to reply · Hold top corner to react",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                    }
                }
            }
            items(timelineEntries, key = { it.stableKey }) { entry ->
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
                            chat = chat,
                            peer = peer,
                            conversation = conversation,
                            item = item,
                            photoOwner = photoOwner,
                            photoRepository = photoRepository,
                            blocked = blocked,
                            isMessageRequest = isMessageRequest,
                            onAcceptRequest = onAcceptRequest,
                            highlighted = highlight == item.id,
                            spotlight = isSelected,
                            showReactionCornerHint = item.id == latestReactionHintId,
                            rowModifier =
                                itemAnimModifier.then(
                                    if (isSelected) Modifier.zIndex(1f) else rowBlurModifier
                                ),
                            isScrolling = list.isScrollInProgress,
                            translation = translation,
                            gestures = gestures,
                            audio = audio,
                            draftActions = draftActions,
                            inputFocus = inputFocus,
                            scope = scope,
                            author = author,
                            saved = item.id in savedMessageIds,
                            onToggleSave = qolActions?.toggleSave,
                            onRemindMe = qolActions?.remind,
                            autoPlayVoiceTrigger =
                                if (qol.autoPlayVoiceMessageId == item.id) qol.autoPlayVoiceTrigger
                                else 0,
                            onVoiceNoteCompleted = { qolActions?.onVoiceCompleted?.invoke(it) },
                            onReportMessage = onReportMessage,
                            onJumpToQuote = onJumpToQuote,
                            onOpenSecurityNumber = onOpenSecurityNumber,
                            onSplitReceipt = onSplitReceipt,
                            plans = plans,
                            onError = onError,
                        )
                    }
                }
            }
            if (typingVisibleState.currentState || typingVisibleState.targetState)
                item(key = "peer-typing") {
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
            item(key = "history-bottom") { Spacer(Modifier.height(1.dp)) }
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
