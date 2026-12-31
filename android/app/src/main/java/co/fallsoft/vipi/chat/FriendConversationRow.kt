package co.fallsoft.vipi.chat

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.immersion.GrammarInlineBubbleStyle
import co.fallsoft.vipi.immersion.GrammarZoomInlineSection
import co.fallsoft.vipi.immersion.LocalGrammarInlineBubbleStyle
import co.fallsoft.vipi.immersion.grammarBubbleMorphTransition
import co.fallsoft.vipi.immersion.grammarBubbleSizeSpring
import co.fallsoft.vipi.immersion.registerBubblePlayback
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.media.mediaLabel
import co.fallsoft.vipi.speech.ConversationAutoplay
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal data class FriendRowContext(
    val chat: ChatSession,
    val peer: UUID,
    val conversation: ConversationRef.Direct,
    val photoOwner: UUID?,
    val photoRepository: AttachmentRepository?,
    val translation: ConversationTranslation?,
    val gestures: FullMessageGestures,
    val audio: ConversationAutoplay?,
    val draftActions: MessageActionDraft,
    val inputFocus: FocusRequester,
    val scope: CoroutineScope,
    val author: (UUID) -> String,
)

internal data class FriendRowState(
    val item: ChatItem,
    val blocked: Boolean,
    val isMessageRequest: Boolean = false,
    val highlighted: Boolean,
    val spotlight: Boolean = false,
    val showReactionCornerHint: Boolean = false,
    val isScrollingProvider: () -> Boolean = { false },
    val saved: Boolean = false,
    val autoPlayVoiceTrigger: Int = 0,
    val plans: CollabPlanSheetState? = null,
)

@Immutable
internal data class FriendRowActions(
    val onAcceptRequest: (() -> Unit)? = null,
    val onToggleSave: ((ChatItem) -> Unit)? = null,
    val onRemindMe: ((ChatItem) -> Unit)? = null,
    val onVoiceNoteCompleted: ((UUID) -> Unit)? = null,
    val onVoiceAutoPlayConsumed: ((UUID) -> Unit)? = null,
    val onReportMessage: (ChatItem) -> Unit,
    val onJumpToQuote: (ChatItem) -> Unit,
    val onOpenSecurityNumber: () -> Unit = {},
    val onSplitReceipt: ((ParsedReceipt) -> Unit)? = null,
    val onError: (String) -> Unit,
)

@Composable
internal fun FriendConversationRow(
    rowContext: FriendRowContext,
    state: FriendRowState,
    actions: FriendRowActions,
    rowModifier: Modifier = Modifier,
) {
    val chat = rowContext.chat
    val peer = rowContext.peer
    val conversation = rowContext.conversation
    val photoOwner = rowContext.photoOwner
    val photoRepository = rowContext.photoRepository
    val translation = rowContext.translation
    val gestures = rowContext.gestures
    val audio = rowContext.audio
    val draftActions = rowContext.draftActions
    val inputFocus = rowContext.inputFocus
    val scope = rowContext.scope
    val author = rowContext.author
    val item = state.item
    val blocked = state.blocked
    val isMessageRequest = state.isMessageRequest
    val highlighted = state.highlighted
    val spotlight = state.spotlight
    val showReactionCornerHint = state.showReactionCornerHint
    val isScrollingProvider = state.isScrollingProvider
    val saved = state.saved
    val autoPlayVoiceTrigger = state.autoPlayVoiceTrigger
    val plans = state.plans
    val onAcceptRequest = actions.onAcceptRequest
    val onToggleSave = actions.onToggleSave
    val onRemindMe = actions.onRemindMe
    val onVoiceNoteCompleted = actions.onVoiceNoteCompleted
    val onVoiceAutoPlayConsumed = actions.onVoiceAutoPlayConsumed
    val onReportMessage = actions.onReportMessage
    val onJumpToQuote = actions.onJumpToQuote
    val onOpenSecurityNumber = actions.onOpenSecurityNumber
    val onSplitReceipt = actions.onSplitReceipt
    val onError = actions.onError
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    ConversationTranscriptItem(rowModifier) {
        Column(Modifier.fillMaxWidth()) {
            val sender = if (item.outgoing) requireNotNull(chat.profile).id else peer
            var menu by remember(item.id) { mutableStateOf(false) }
            var voiceElapsedMs by remember(item.id) { mutableLongStateOf(0L) }
            var voiceCaptionText by remember(item.id) { mutableStateOf<String?>(null) }
            var voiceCaptionRenderId by remember(item.id) { mutableStateOf<String?>(null) }
            val bypassImmersionForCallMe = shouldBypassImmersionForCallMe(item.features)
            val effectiveGrammarText =
                if (item.hasMediaOnlyPlaceholder && !voiceCaptionText.isNullOrBlank()) {
                    voiceCaptionText.orEmpty()
                } else item.text
            val effectiveGrammarRenderId =
                if (item.hasMediaOnlyPlaceholder && !voiceCaptionRenderId.isNullOrBlank()) {
                    voiceCaptionRenderId.orEmpty()
                } else item.id.toString()
            gestures.actions.RegisterGrammarTarget(
                item.id.toString(),
                !isMessageRequest && !bypassImmersionForCallMe && effectiveGrammarText.isNotBlank(),
                effectiveGrammarText,
                translation,
                renderId = effectiveGrammarRenderId,
                fallbackLanguage = chat.targetLanguage(conversation),
            )
            val reactions =
                rememberVisibleReactions(
                    chat.streakVault,
                    chat.revision,
                    conversation,
                    item.id,
                    sender,
                )
            val quote = {
                val media = item.attachments.firstOrNull()?.kind
                val excerpt =
                    if (media != null && item.hasMediaOnlyPlaceholder)
                        context.getString(media.mediaLabel())
                    else item.text
                draftActions.quote(
                    MessageQuote(
                        item.id,
                        sender,
                        media?.name?.lowercase() ?: "text",
                        ChatFeatures.snippet(excerpt),
                    )
                )
                runCatching { inputFocus.requestFocus() }
                Unit
            }
            val footer: @Composable () -> Unit = {
                if (isMessageRequest) {
                    ChatMessageMetadata(item, locale)
                } else {
                    ActionFooter(
                        id = item.id.toString(),
                        outgoing = item.outgoing,
                        open = menu,
                        openChange = { menu = it },
                        actions = gestures.actions,
                        reactions = reactions,
                        me = requireNotNull(chat.profile).id,
                        author = author,
                        copyText = item.text,
                        report =
                            if (!item.outgoing && item.state != "imported") {
                                { onReportMessage(item) }
                            } else null,
                        saved = saved,
                        onToggleSave = onToggleSave?.let { toggle -> { toggle(item) } },
                        onRemindMe = onRemindMe?.let { remind -> { remind(item) } },
                        onPinDecision =
                            if (
                                !blocked &&
                                    !isMessageRequest &&
                                    plans != null &&
                                    item.text.isNotBlank()
                            ) {
                                {
                                    plans.pinDecisionTarget =
                                        PinDecisionTarget(item.id.toString(), item.text)
                                }
                            } else null,
                        reply = quote,
                        react = { emoji ->
                            scope.launch {
                                try {
                                    chat.react(peer, item.id, sender, emoji)
                                    chat.synchronize()
                                } catch (cancel: CancellationException) {
                                    throw cancel
                                } catch (_: Exception) {
                                    onError(context.getString(R.string.message_react_unavailable))
                                }
                            }
                        },
                    ) {
                        ChatMessageMetadata(
                            item,
                            locale,
                            saved = saved,
                            hasSideErrorIndicator = true,
                        ) {
                            scope.launch { chat.retryOutgoingMessage(peer, item) }
                        }
                    }
                }
            }
            LaunchedEffect(isScrollingProvider, gestures) {
                snapshotFlow(isScrollingProvider).collect { scrolling ->
                    if (scrolling) {
                        gestures.actions.cornerArmingId = null
                        gestures.actions.overlay = null
                        menu = false
                    }
                }
            }
            val msgId = item.id.toString()
            val motionEnabled = rememberVipiMotionEnabled()
            val grammarEnabled =
                !isMessageRequest && !bypassImmersionForCallMe && effectiveGrammarText.isNotBlank()
            val inlineGrammarOpen =
                grammarEnabled && gestures.actions.inlineGrammarMessageId == msgId
            val grammarA11yLabel = stringResource(R.string.grammar_menu_action)
            val grammarCustomAction: (() -> Unit)? =
                if (grammarEnabled) {
                    {
                        if (inlineGrammarOpen) gestures.actions.promoteToFullGrammar(msgId)
                        else gestures.actions.openInlineGrammar(msgId)
                    }
                } else null
            val showSideError =
                item.outgoing && item.state in setOf("failed", "expired", "cancelled")
            ConversationMessageRow(
                item.outgoing,
                bubbleModifier =
                    Modifier.registerBubblePlayback(gestures, msgId)
                        .then(
                            if (isMessageRequest) Modifier
                            else
                                Modifier.messageSwipes(
                                    gestures,
                                    msgId,
                                    outgoing = item.outgoing,
                                    reply = quote,
                                    grammarLabel = if (grammarEnabled) grammarA11yLabel else null,
                                    grammarAction = grammarCustomAction,
                                ) {
                                    menu = true
                                }
                        )
                        .testTag("message-row-${item.id}"),
                bubblePinchModifier =
                    Modifier.animateContentSize(
                        animationSpec = grammarBubbleSizeSpring(motionEnabled)
                    ),
                flags =
                    MessageRowFlags(
                        highlighted = highlighted,
                        spotlight = spotlight,
                    ),
                cornerOverlayModifier =
                    if (isMessageRequest) Modifier
                    else
                        Modifier.reactionCornerAffordance(
                            outgoing = item.outgoing,
                            showRestingCue = false,
                            arming = gestures.actions.cornerArmingId == msgId,
                        ),
                topOuterBadge =
                    if (!isMessageRequest && reactions.isNotEmpty()) {
                        {
                            AppliedReactionsBadge(
                                reactions = reactions,
                                author = author,
                                onOpenBar = { menu = true },
                                modifier =
                                    Modifier.registerInteractiveCornerBadge(
                                        gestures.actions,
                                        "badge:$msgId",
                                    ),
                            )
                        }
                    } else null,
                topOuterHint =
                    if (!isMessageRequest && reactions.isEmpty()) {
                        {
                            val arming = gestures.actions.cornerArmingId == msgId
                            RestingReactionPlusBadge(
                                visible = showReactionCornerHint,
                                arming = arming,
                                onOpenBar = { menu = true },
                                modifier =
                                    Modifier.registerInteractiveCornerBadge(
                                        gestures.actions,
                                        "hint:$msgId",
                                    ),
                            )
                        }
                    } else null,
                sideErrorIndicator =
                    if (showSideError) {
                        {
                            FailedSendStatusIndicator(
                                state = item.state,
                                identifier = "message-meta-${item.id}",
                                onRetry =
                                    if (item.state == "failed") {
                                        { scope.launch { chat.retryOutgoingMessage(peer, item) } }
                                    } else null,
                            )
                        }
                    } else null,
            ) {
                BubbleFooterColumn(
                    quote =
                        item.features.reply?.let { q ->
                            {
                                val original = rememberDirectQuoteTarget(chat, peer, q)
                                val translated = original?.let {
                                    translation?.state(it.id.toString(), it.text)?.value
                                }
                                val display =
                                    formatQuotedReplySnippet(translated, original?.text, q.excerpt)
                                val quoteJump: (() -> Unit)? = original?.let { row ->
                                    { onJumpToQuote(row) }
                                }
                                QuoteStrip(
                                    author(q.sender),
                                    display,
                                    onBounds = {
                                        gestures.registerQuote(item.id.toString(), it, quoteJump)
                                    },
                                    jump = quoteJump,
                                    dominantLanguage = translated?.inputLanguage,
                                )
                            }
                        },
                    body = {
                        FriendMessageBodySlot(
                            rowContext = rowContext,
                            state = state,
                            actions = actions,
                            media =
                                FriendBodyMediaState(
                                    sender = sender,
                                    bypassImmersionForCallMe = bypassImmersionForCallMe,
                                    inlineGrammarOpen = inlineGrammarOpen,
                                    effectiveGrammarText = effectiveGrammarText,
                                    effectiveGrammarRenderId = effectiveGrammarRenderId,
                                    voiceElapsedMs = voiceElapsedMs,
                                    onVoiceElapsedChanged = { voiceElapsedMs = it },
                                    onCaptionResolved = { text, renderId ->
                                        if (text != null) {
                                            voiceCaptionText = text
                                            voiceCaptionRenderId = renderId
                                        } else if (
                                            gestures.actions.inlineGrammarMessageId != msgId
                                        ) {
                                            voiceCaptionText = null
                                            voiceCaptionRenderId = null
                                        }
                                    },
                                ),
                        )
                    },
                    footer = {
                        Box(
                            Modifier.padding(
                                start = 12.dp,
                                end = 10.dp,
                                top = 1.dp,
                                bottom = 6.dp,
                            )
                        ) {
                            footer()
                        }
                    },
                )
            }
            val tooltipHost = LocalDirectGestureTooltipHost.current
            if (tooltipHost != null && tooltipHost.targetMessageId == item.id) {
                AnchoredGestureTooltip(
                    coach = tooltipHost.coach,
                    gestures = tooltipHost.gestures,
                    nativeLanguageCode = tooltipHost.nativeLanguageCode,
                    deepTooltipVisible = tooltipHost.deepTooltipVisible,
                    composing = tooltipHost.composing,
                    voiceActive = tooltipHost.voiceActive,
                    outgoing = item.outgoing,
                )
            }
        }
    }
}

private data class FriendBodyMediaState(
    val sender: UUID,
    val bypassImmersionForCallMe: Boolean,
    val inlineGrammarOpen: Boolean,
    val effectiveGrammarText: String,
    val effectiveGrammarRenderId: String,
    val voiceElapsedMs: Long,
    val onVoiceElapsedChanged: (Long) -> Unit,
    val onCaptionResolved: (String?, String?) -> Unit,
)

@Composable
private fun FriendMessageAccessoryCards(
    rowContext: FriendRowContext,
    state: FriendRowState,
    actions: FriendRowActions,
    bypassImmersionForCallMe: Boolean,
) {
    val chat = rowContext.chat
    val conversation = rowContext.conversation
    val translation = rowContext.translation
    val gestures = rowContext.gestures
    val item = state.item
    val blocked = state.blocked
    val isMessageRequest = state.isMessageRequest
    val plans = state.plans

    item.features.preview?.let {
        SnapshotCard(
            value = it,
            showThumbnail = !isMessageRequest,
            translation = if (isMessageRequest) null else translation,
            showingMeaning = gestures.meaning,
        )
    }
    if (!isMessageRequest && !blocked && plans != null) {
        PlacesLinkAddToTripPill(
            vault = chat.streakVault,
            ref = conversation,
            revision = chat.revision,
            text = item.text,
            preview = item.features.preview,
            onAddPlace = { plans.quickAddPlaceDraft = it },
        )
    }
    if (!isMessageRequest) {
        item.features.callMe?.let { ping -> CallMeInlinePill(ping) }
        item.features.paymentRequest?.let { req ->
            PaymentRequestDmCard(
                chat = chat,
                peer = rowContext.peer,
                request = req,
                outgoing = item.outgoing,
                onOpenSecurityNumber = actions.onOpenSecurityNumber,
                scope = rowContext.scope,
            )
        }
        item.features.collabObj
            ?.takeIf { it.kind == CollabKind.TAB_SPLIT && item.features.paymentRequest == null }
            ?.let { obj ->
                TabSplitSummaryCard(
                    chat = chat,
                    ref = conversation,
                    wireObj = obj,
                    author = rowContext.author,
                    scope = rowContext.scope,
                )
            }
        item.features.collabObj
            ?.takeIf { it.kind != CollabKind.TAB_SPLIT }
            ?.let { obj ->
                CollabPlanInlineCard(
                    vault = chat.streakVault,
                    ref = conversation,
                    revision = chat.revision,
                    wireObj = obj,
                    onOpenPlan = { plans?.openExisting(it) },
                )
            }
    }
    if (bypassImmersionForCallMe) {
        item.features.callMe
            ?.takeIf { it.action == CallMeAction.REQUEST }
            ?.let { ping ->
                val windowLabel = callMeWindowLabel(ping, item.createdAt)
                Text(
                    text =
                        resolveCallMeBubbleText(
                            payload = ping,
                            baseCallMeLabel = stringResource(R.string.callme_inline_request),
                            windowLabel = windowLabel,
                        ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier =
                        Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            .testTag("callme-localized-summary"),
                )
            }
    }
}

@Composable
private fun FriendMessageBodySlot(
    rowContext: FriendRowContext,
    state: FriendRowState,
    actions: FriendRowActions,
    media: FriendBodyMediaState,
) {
    val chat = rowContext.chat
    val peer = rowContext.peer
    val conversation = rowContext.conversation
    val photoOwner = rowContext.photoOwner
    val photoRepository = rowContext.photoRepository
    val translation = rowContext.translation
    val gestures = rowContext.gestures
    val audio = rowContext.audio
    val author = rowContext.author
    val item = state.item
    val blocked = state.blocked
    val isMessageRequest = state.isMessageRequest
    val inlineGrammarOpen = media.inlineGrammarOpen
    val motionEnabled = rememberVipiMotionEnabled()
    val palette = vipiPalette()
    val bubbleBackdrop = if (item.outgoing) palette.outgoing else palette.incoming
    val locale = LocalConfiguration.current.locales[0]
    val msgId = item.id.toString()

    FriendMessageAccessoryCards(rowContext, state, actions, media.bypassImmersionForCallMe)
    val status = deliveryLabel(item.state, item.outgoing)
    val exactTime = MessageTimelineMetadata.exactTime(item.createdAt, locale)
    val accessible = "$exactTime · $status"
    val mediaEnabled =
        chat.ready && !blocked && !chat.needsReauthentication && peer !in chat.peersNeedingRecovery
    val hasAttachments = photoRepository != null && item.attachments.isNotEmpty()
    val renderMediaBody: @Composable () -> Unit = {
        VipiMessageMediaBody(
            data =
                VipiMediaBodyData(
                    messageId = item.id,
                    renderId = msgId,
                    text = item.text,
                    hasMediaOnlyPlaceholder = item.hasMediaOnlyPlaceholder,
                    hasPhotoOnlyPlaceholder = item.hasPhotoOnlyPlaceholder,
                    attachments = item.attachments,
                    senderName = author(media.sender),
                    timestampLabel = exactTime,
                    accessibleContext = accessible,
                    hasReply = item.features.reply != null,
                    mediaEnabled = mediaEnabled,
                    isMessageRequest = isMessageRequest,
                    autoPlayVoiceTrigger = state.autoPlayVoiceTrigger,
                    targetLanguage = translation?.target ?: chat.targetLanguage(conversation),
                    knownLanguage = translation?.source ?: "en",
                    suppressTextBody =
                        media.bypassImmersionForCallMe ||
                            (inlineGrammarOpen && !item.hasMediaOnlyPlaceholder),
                ),
            vault = chat.streakVault,
            cacheOwnerKey = Triple(chat, photoOwner, peer),
            photoRepository = photoRepository,
            translation = translation,
            gestures = gestures,
            audio = audio,
            handlers =
                VipiMediaBodyHandlers(
                    loadThumbnail = { attachment ->
                        chat.loadPhotoThumbnail(peer, attachment, requireNotNull(photoRepository))
                    },
                    openPhoto = { attachment ->
                        chat.viewPhoto(peer, attachment, requireNotNull(photoRepository))
                    },
                    openMedia = { attachment ->
                        chat.openMedia(peer, attachment, requireNotNull(photoRepository))
                    },
                    onAcceptRequest = actions.onAcceptRequest,
                    onVoiceNoteCompleted = actions.onVoiceNoteCompleted,
                    onVoiceAutoPlayConsumed = actions.onVoiceAutoPlayConsumed,
                    onPlaybackPositionChanged = media.onVoiceElapsedChanged,
                    onSplitReceipt = if (!blocked) actions.onSplitReceipt else null,
                    onError = actions.onError,
                ),
            voiceCaptionContent =
                if (
                    photoRepository != null &&
                        !isMessageRequest &&
                        mediaEnabled &&
                        !inlineGrammarOpen
                ) {
                    { voiceAttachment ->
                        VipiVoiceNoteCaptionHost(
                            spec =
                                VoiceCaptionHostSpec(
                                    cacheOwnerKey = Triple(chat, photoOwner, peer),
                                    attachment = voiceAttachment,
                                    vault = chat.streakVault,
                                    outgoing = item.outgoing,
                                    elapsedMs = media.voiceElapsedMs,
                                    practiceLanguage =
                                        translation?.target ?: chat.targetLanguage(conversation),
                                    nativeLanguage = translation?.source ?: "en",
                                    translation = translation,
                                    globalShowingMeaning = gestures.meaning,
                                    isTrusted = { !isMessageRequest && chat.isTrustedLive(peer) },
                                    gestures = gestures,
                                    audio = audio,
                                    accessibilityContext = accessible,
                                ),
                            onCaptionResolved = media.onCaptionResolved,
                        ) {
                            chat.openMedia(peer, voiceAttachment, photoRepository)
                        }
                    }
                } else null,
        )
    }
    val renderInlineGrammar: @Composable (Boolean) -> Unit = { topDivider ->
        FriendInlineGrammarSection(rowContext, state, media, bubbleBackdrop, topDivider)
    }
    if (hasAttachments) {
        renderMediaBody()
        AnimatedContent(
            targetState = inlineGrammarOpen,
            transitionSpec = { grammarBubbleMorphTransition(motionEnabled) },
            contentAlignment = Alignment.TopStart,
            label = "friend-media-grammar-morph",
        ) { showGrammar ->
            if (showGrammar) renderInlineGrammar(true)
        }
    } else {
        AnimatedContent(
            targetState = inlineGrammarOpen,
            transitionSpec = { grammarBubbleMorphTransition(motionEnabled) },
            contentAlignment = Alignment.TopStart,
            label = "friend-bubble-grammar-morph",
        ) { showGrammar ->
            if (showGrammar) renderInlineGrammar(false) else renderMediaBody()
        }
    }
}

@Composable
private fun FriendInlineGrammarSection(
    rowContext: FriendRowContext,
    state: FriendRowState,
    media: FriendBodyMediaState,
    bubbleBackdrop: androidx.compose.ui.graphics.Color,
    topDivider: Boolean,
) {
    val chat = rowContext.chat
    val conversation = rowContext.conversation
    val translation = rowContext.translation
    val gestures = rowContext.gestures
    val audio = rowContext.audio
    val msgId = state.item.id.toString()
    val inlineTarget =
        buildGrammarSheetTarget(
            messageId = msgId,
            text = media.effectiveGrammarText,
            translationState = translation,
            renderId = media.effectiveGrammarRenderId,
            fallbackLanguage = chat.targetLanguage(conversation),
        )
    CompositionLocalProvider(
        LocalGrammarInlineBubbleStyle provides
            GrammarInlineBubbleStyle(backdrop = bubbleBackdrop, showTopDivider = topDivider)
    ) {
        GrammarZoomInlineSection(
            target = inlineTarget,
            onExpandFull = { tokIdx ->
                gestures.actions.promoteToFullGrammar(msgId, tokIdx, explicitTarget = inlineTarget)
            },
            onCollapse = { gestures.actions.collapseInlineGrammar(msgId) },
            conversationSpeech = audio?.speech,
            conversationTarget = translation?.target ?: chat.targetLanguage(conversation),
            onBeforeSpeak = {
                if (audio != null && (audio.enabled || audio.manualMessage != null)) {
                    audio.stopPlayback()
                }
            },
            onInlineBoundsChanged = { bounds ->
                gestures.registerInlineGrammarBounds(msgId, bounds)
            },
        )
    }
}
