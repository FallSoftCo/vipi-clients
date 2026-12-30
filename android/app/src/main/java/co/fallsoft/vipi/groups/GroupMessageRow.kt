package co.fallsoft.vipi.groups

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ActionFooter
import co.fallsoft.vipi.chat.AnchoredGestureTooltip
import co.fallsoft.vipi.chat.AppliedReactionsBadge
import co.fallsoft.vipi.chat.BubbleFooterColumn
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.ChatMessageMetadata
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.CollabKind
import co.fallsoft.vipi.chat.CollabPlanInlineCard
import co.fallsoft.vipi.chat.CollabPlanSheetState
import co.fallsoft.vipi.chat.ConversationMessageRow
import co.fallsoft.vipi.chat.ConversationReactions
import co.fallsoft.vipi.chat.ConversationTranscriptItem
import co.fallsoft.vipi.chat.FailedSendStatusIndicator
import co.fallsoft.vipi.chat.GestureDiscoveryCoach
import co.fallsoft.vipi.chat.GroupBurstFlags
import co.fallsoft.vipi.chat.MessageActionDraft
import co.fallsoft.vipi.chat.MessageQuote
import co.fallsoft.vipi.chat.MessageTimelineMetadata
import co.fallsoft.vipi.chat.ParsedReceipt
import co.fallsoft.vipi.chat.PinDecisionTarget
import co.fallsoft.vipi.chat.PlacesLinkAddToTripPill
import co.fallsoft.vipi.chat.QuoteStrip
import co.fallsoft.vipi.chat.RestingReactionPlusBadge
import co.fallsoft.vipi.chat.SnapshotCard
import co.fallsoft.vipi.chat.TabSplitSummaryCard
import co.fallsoft.vipi.chat.VipiGroupIncomingOuterFrame
import co.fallsoft.vipi.chat.VipiMediaBodyData
import co.fallsoft.vipi.chat.VipiMediaBodyHandlers
import co.fallsoft.vipi.chat.VipiMessageMediaBody
import co.fallsoft.vipi.chat.VipiVoiceNoteCaptionHost
import co.fallsoft.vipi.chat.animateOrJumpToItem
import co.fallsoft.vipi.chat.buildGrammarSheetTarget
import co.fallsoft.vipi.chat.formatQuotedReplySnippet
import co.fallsoft.vipi.chat.messageSwipes
import co.fallsoft.vipi.chat.reactionCornerAffordance
import co.fallsoft.vipi.chat.registerInteractiveCornerBadge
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
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Maps group delivery states to the shared compact `ChatMessageMetadata` icon vocabulary. */
internal fun groupDeliveryToMetadataState(delivery: GroupDelivery): String =
    when (delivery) {
        GroupDelivery.QUEUED -> "queued"
        GroupDelivery.ACCEPTED -> "accepted"
        GroupDelivery.FAILED -> "failed"
        GroupDelivery.EXPIRED -> "expired"
        GroupDelivery.MEMBERSHIP_CHANGED -> "failed"
        GroupDelivery.IDENTITY_CHANGED -> "failed"
        GroupDelivery.WITHHELD -> "queued"
        GroupDelivery.RECEIVED -> "delivered"
    }

internal data class GroupMessageMediaHost(
    val photoRepository: AttachmentRepository? = null,
    val autoPlayVoiceTrigger: Int = 0,
    val onVoiceNoteCompleted: ((UUID) -> Unit)? = null,
    val onVoiceAutoPlayConsumed: ((UUID) -> Unit)? = null,
    val onSplitReceipt: ((ParsedReceipt) -> Unit)? = null,
)

internal data class GroupMessageRowContext(
    val session: GroupsSession,
    val groupID: UUID,
    val group: GroupSnapshot?,
    val messages: List<GroupMessage>,
    val people: List<ChatProfile>,
    val revision: Int,
    val ref: ConversationRef.Group,
    val translation: ConversationTranslation,
    val gestures: FullMessageGestures,
    val audio: ConversationAutoplay,
    val draftActions: MessageActionDraft,
    val inputFocus: FocusRequester,
    val list: LazyListState,
    val scope: CoroutineScope,
    val author: (UUID) -> String,
    val chat: ChatSession? = null,
    val plans: CollabPlanSheetState? = null,
    val mediaHost: GroupMessageMediaHost = GroupMessageMediaHost(),
)

internal data class GroupMessageRowState(
    val message: GroupMessage,
    val highlight: UUID?,
    val heldCount: Int = 0,
    val spotlight: Boolean = false,
    val showReactionCornerHint: Boolean = false,
    val saved: Boolean = false,
    val burst: GroupBurstFlags = GroupBurstFlags(showSenderName = true, showSenderAvatar = true),
    val gestureCoach: GestureDiscoveryCoach? = null,
    val deepTooltipVisible: Boolean = false,
    val composing: Boolean = false,
    val voiceActive: Boolean = false,
)

internal data class GroupMessageRowActions(
    val onHighlight: (UUID?) -> Unit,
    val onCopyDraft: (String) -> Unit,
    val onInfo: () -> Unit,
    val onActionError: (Boolean) -> Unit,
    val quoteJumpIndex: (UUID) -> Int,
    val onReportMessage: ((GroupMessage) -> Unit)? = null,
    val onReportPerson: ((UUID, String) -> Unit)? = null,
    val onBlockSender: ((UUID, String) -> Unit)? = null,
    val onToggleSave: ((GroupMessage) -> Unit)? = null,
    val onRemindMe: ((GroupMessage) -> Unit)? = null,
    val onJumpToQuote: ((UUID) -> Unit)? = null,
)

private data class GroupMessageMetaInfo(
    val name: String,
    val exactTime: String,
    val status: String,
    val metaState: String,
    val locale: Locale,
    val outgoing: Boolean,
    val canModerate: Boolean,
    val mediaEnabled: Boolean,
    val reactions: Map<UUID, String>,
)

@Composable
internal fun GroupMessageRow(
    ctx: GroupMessageRowContext,
    state: GroupMessageRowState,
    actions: GroupMessageRowActions,
    rowModifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val motionEnabled = rememberVipiMotionEnabled()
    val message = state.message
    val knownMemberName =
        ctx.group?.members?.firstOrNull { it.id == message.sender }?.name
            ?: ctx.people.firstOrNull { it.id == message.sender }?.displayName
    var savedSenderName by
        remember(ctx.session, ctx.groupID, message.sender) { mutableStateOf<String?>(null) }
    LaunchedEffect(ctx.session, ctx.groupID, message.sender, knownMemberName, ctx.revision) {
        if (message.sender != ctx.session.account && knownMemberName == null) {
            savedSenderName =
                withContext(Dispatchers.IO) {
                    ctx.session.savedSenderName(ctx.groupID, message.sender)
                }
        }
    }
    val name =
        if (message.sender == ctx.session.account) stringResource(R.string.message_self)
        else knownMemberName ?: savedSenderName ?: stringResource(R.string.group_member_fallback)
    val outgoing = message.sender == ctx.session.account
    val mediaEnabled =
        ctx.chat != null &&
            ctx.chat.ready &&
            !ctx.chat.needsReauthentication &&
            message.sender !in ctx.chat.blockedPeers &&
            ctx.session.isActive(ctx.groupID)
    var menu by remember(message.id) { mutableStateOf(false) }
    var voiceElapsedMs by remember(message.id) { mutableLongStateOf(0L) }
    var voiceCaptionText by remember(message.id) { mutableStateOf<String?>(null) }
    var voiceCaptionRenderId by remember(message.id) { mutableStateOf<String?>(null) }
    val effectiveGrammarText =
        if (message.hasMediaOnlyPlaceholder && !voiceCaptionText.isNullOrBlank()) {
            voiceCaptionText.orEmpty()
        } else message.text
    val effectiveGrammarRenderId =
        if (message.hasMediaOnlyPlaceholder && !voiceCaptionRenderId.isNullOrBlank()) {
            voiceCaptionRenderId.orEmpty()
        } else message.renderID
    var reactions by
        remember(ctx.session.store.vault, ctx.ref, message.id, message.sender) {
            mutableStateOf<Map<UUID, String>>(emptyMap())
        }
    LaunchedEffect(ctx.session.store.vault, ctx.ref, ctx.revision, message.id, message.sender) {
        reactions =
            withContext(Dispatchers.IO) {
                ConversationReactions(ctx.session.store.vault)
                    .visible(ctx.ref, message.id, message.sender)
            }
    }
    LaunchedEffect(ctx.list.isScrollInProgress) {
        if (ctx.list.isScrollInProgress) {
            ctx.gestures.actions.cornerArmingId = null
            ctx.gestures.actions.overlay = null
            menu = false
        }
    }
    val meta =
        GroupMessageMetaInfo(
            name = name,
            exactTime = MessageTimelineMetadata.exactTime(message.createdAt, locale),
            status = groupDelivery(message),
            metaState = groupDeliveryToMetadataState(message.delivery),
            locale = locale,
            outgoing = outgoing,
            canModerate =
                !outgoing &&
                    message.delivery == GroupDelivery.RECEIVED &&
                    message.text.isNotBlank(),
            mediaEnabled = mediaEnabled,
            reactions = reactions,
        )
    val quote = {
        val media = message.attachments.firstOrNull()?.kind
        val excerpt =
            if (media != null && message.hasMediaOnlyPlaceholder)
                context.getString(media.mediaLabel())
            else message.text
        ctx.draftActions.quote(
            MessageQuote(
                message.id,
                message.sender,
                media?.name?.lowercase() ?: "text",
                ChatFeatures.snippet(excerpt),
            )
        )
        runCatching { ctx.inputFocus.requestFocus() }
        Unit
    }
    registerGroupGrammar(
        ctx.gestures,
        message,
        ctx.translation,
        effectiveGrammarText,
        effectiveGrammarRenderId,
    )
    registerGroupModerationMenu(
        ctx = ctx,
        message = message,
        meta = meta,
        actions = actions,
        onDismissMenu = { menu = false },
    )
    val bubbleContent: @Composable () -> Unit = {
        GroupMessageBubbleSlot(
            ctx = ctx,
            state = state,
            actions = actions,
            meta = meta,
            menu = menu,
            onMenuChange = { menu = it },
            quote = quote,
            media =
                GroupBubbleSlotMediaState(
                    voiceElapsedMs = voiceElapsedMs,
                    grammarText = effectiveGrammarText,
                    grammarRenderId = effectiveGrammarRenderId,
                    onVoiceElapsedChanged = { voiceElapsedMs = it },
                    onVoiceCaptionResolved = { text, renderId ->
                        if (text != null) {
                            voiceCaptionText = text
                            voiceCaptionRenderId = renderId
                        } else if (
                            ctx.gestures.actions.inlineGrammarMessageId != message.id.toString()
                        ) {
                            voiceCaptionText = null
                            voiceCaptionRenderId = null
                        }
                    },
                ),
        )
    }
    ConversationTranscriptItem(rowModifier) {
        Column(Modifier.fillMaxWidth()) {
            if (outgoing) {
                bubbleContent()
            } else {
                VipiGroupIncomingOuterFrame(
                    senderId = message.sender,
                    senderName = name,
                    burst = state.burst,
                    bubble = bubbleContent,
                )
            }
            state.gestureCoach?.let { coach ->
                AnchoredGestureTooltip(
                    coach = coach,
                    gestures = ctx.gestures,
                    nativeLanguageCode = ctx.translation.source,
                    deepTooltipVisible = state.deepTooltipVisible,
                    composing = state.composing,
                    voiceActive = state.voiceActive,
                    outgoing = outgoing,
                )
            }
        }
    }
}

private data class GroupBubbleSlotMediaState(
    val voiceElapsedMs: Long,
    val grammarText: String,
    val grammarRenderId: String,
    val onVoiceElapsedChanged: (Long) -> Unit,
    val onVoiceCaptionResolved: (String?, String?) -> Unit,
)

@Composable
private fun GroupMessageBubbleSlot(
    ctx: GroupMessageRowContext,
    state: GroupMessageRowState,
    actions: GroupMessageRowActions,
    meta: GroupMessageMetaInfo,
    menu: Boolean,
    onMenuChange: (Boolean) -> Unit,
    quote: () -> Unit,
    media: GroupBubbleSlotMediaState,
) {
    val voiceElapsedMs = media.voiceElapsedMs
    val grammarText = media.grammarText
    val grammarRenderId = media.grammarRenderId
    val onVoiceElapsedChanged = media.onVoiceElapsedChanged
    val onVoiceCaptionResolved = media.onVoiceCaptionResolved
    val motionEnabled = rememberVipiMotionEnabled()
    val message = state.message
    val msgId = message.id.toString()
    val withheld = message.delivery == GroupDelivery.WITHHELD
    val grammarEnabled = !withheld && grammarText.isNotBlank()
    val inlineGrammarOpen = grammarEnabled && ctx.gestures.actions.inlineGrammarMessageId == msgId
    val grammarA11yLabel = stringResource(R.string.grammar_menu_action)
    val grammarCustomAction: (() -> Unit)? =
        if (grammarEnabled) {
            {
                if (inlineGrammarOpen) ctx.gestures.actions.promoteToFullGrammar(msgId)
                else ctx.gestures.actions.openInlineGrammar(msgId)
            }
        } else null
    val topPadding =
        if (!meta.outgoing && state.burst.showSenderName) {
            if (state.showReactionCornerHint) 8.dp else 2.dp
        } else 10.dp
    var showUnsentRecoveryDialog by remember(message.id) { mutableStateOf(false) }
    val isMembershipOrIdentityBlocked =
        meta.outgoing &&
            message.delivery in
                setOf(GroupDelivery.MEMBERSHIP_CHANGED, GroupDelivery.IDENTITY_CHANGED)
    val showSideError = meta.outgoing && meta.metaState in setOf("failed", "expired", "cancelled")
    if (showUnsentRecoveryDialog) {
        AlertDialog(
            onDismissRequest = { showUnsentRecoveryDialog = false },
            title = { Text(stringResource(R.string.group_delivery_failed)) },
            text = { Text(stringResource(R.string.group_unsent_copy_detail)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showUnsentRecoveryDialog = false
                        actions.onCopyDraft(message.text)
                    }
                ) {
                    Text(stringResource(R.string.group_copy_to_draft))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showUnsentRecoveryDialog = false
                        actions.onInfo()
                    }
                ) {
                    Text(stringResource(R.string.group_field_info))
                }
            },
        )
    }
    ConversationMessageRow(
        outgoing = meta.outgoing,
        bubbleModifier =
            Modifier.registerBubblePlayback(ctx.gestures, message.renderID)
                .then(
                    if (withheld) Modifier
                    else
                        Modifier.messageSwipes(
                            ctx.gestures,
                            msgId,
                            outgoing = meta.outgoing,
                            reply = quote,
                            grammarLabel = if (grammarEnabled) grammarA11yLabel else null,
                            grammarAction = grammarCustomAction,
                        ) {
                            onMenuChange(true)
                        }
                )
                .testTag("message-row-${message.id}"),
        bubblePinchModifier =
            Modifier.animateContentSize(animationSpec = grammarBubbleSizeSpring(motionEnabled)),
        flags =
            co.fallsoft.vipi.chat.MessageRowFlags(
                highlighted = state.highlight == message.id,
                spotlight = state.spotlight,
            ),
        cornerOverlayModifier =
            if (withheld) Modifier
            else
                Modifier.reactionCornerAffordance(
                    outgoing = meta.outgoing,
                    showRestingCue = false,
                    arming = ctx.gestures.actions.cornerArmingId == msgId,
                ),
        topPadding = topPadding,
        topOuterBadge =
            if (!withheld && meta.reactions.isNotEmpty()) {
                {
                    AppliedReactionsBadge(
                        reactions = meta.reactions,
                        author = ctx.author,
                        onOpenBar = { onMenuChange(true) },
                        modifier =
                            Modifier.registerInteractiveCornerBadge(
                                ctx.gestures.actions,
                                "badge:$msgId",
                            ),
                    )
                }
            } else null,
        topOuterHint =
            if (!withheld && meta.reactions.isEmpty()) {
                {
                    RestingReactionPlusBadge(
                        visible = state.showReactionCornerHint,
                        arming = ctx.gestures.actions.cornerArmingId == msgId,
                        onOpenBar = { onMenuChange(true) },
                        modifier =
                            Modifier.registerInteractiveCornerBadge(
                                ctx.gestures.actions,
                                "hint:$msgId",
                            ),
                    )
                }
            } else null,
        sideErrorIndicator =
            if (showSideError) {
                {
                    FailedSendStatusIndicator(
                        state = meta.metaState,
                        identifier = "message-meta-${message.id}",
                        onRetry =
                            when {
                                isMembershipOrIdentityBlocked -> {
                                    { showUnsentRecoveryDialog = true }
                                }
                                message.delivery == GroupDelivery.FAILED -> {
                                    { ctx.scope.launch { ctx.session.retry(message) } }
                                }
                                else -> null
                            },
                    )
                }
            } else null,
    ) {
        if (withheld) {
            Column(
                Modifier.padding(top = 8.dp, bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                GroupWithheldBubbleNotice(
                    withheldReason = message.withheldReason,
                    senderName = meta.name,
                    onCopyDraft = actions.onCopyDraft,
                    onInfo = actions.onInfo,
                )
            }
        } else {
            BubbleFooterColumn(
                quote =
                    message.features.reply?.let { q ->
                        { GroupMessageQuoteSlot(ctx, state, actions, q, motionEnabled) }
                    },
                body = {
                    GroupMessageBodySlot(
                        ctx,
                        message,
                        meta,
                        actions,
                        voiceElapsedMs,
                        grammarText,
                        grammarRenderId,
                        onVoiceElapsedChanged,
                        onVoiceCaptionResolved,
                        inlineGrammarOpen,
                    )
                },
                footer = {
                    GroupMessageFooterSlot(
                        ctx = ctx,
                        state = state,
                        actions = actions,
                        meta = meta,
                        menu = menu,
                        onMenuChange = onMenuChange,
                        quote = quote,
                    )
                },
            )
        }
    }
}

@Composable
private fun GroupMessageQuoteSlot(
    ctx: GroupMessageRowContext,
    state: GroupMessageRowState,
    actions: GroupMessageRowActions,
    reply: MessageQuote,
    motionEnabled: Boolean,
) {
    val original =
        ctx.messages.find {
            it.id == reply.message &&
                it.sender == reply.sender &&
                it.delivery != GroupDelivery.WITHHELD
        }
    val translated = original?.let { ctx.translation.state(it.renderID, it.text)?.value }
    val display = formatQuotedReplySnippet(translated, original?.text, reply.excerpt)
    val quoteJump: (() -> Unit)? = original?.let { row ->
        {
            val jump = actions.onJumpToQuote
            if (jump != null) {
                jump(row.id)
            } else {
                actions.onHighlight(row.id)
                ctx.scope.launch {
                    val targetIndex = actions.quoteJumpIndex(row.id)
                    if (targetIndex >= 0) {
                        ctx.list.animateOrJumpToItem(targetIndex, motionEnabled = motionEnabled)
                    }
                }
            }
        }
    }
    QuoteStrip(
        ctx.author(reply.sender),
        display,
        onBounds = { ctx.gestures.registerQuote(state.message.renderID, it, quoteJump) },
        jump = quoteJump,
        dominantLanguage = translated?.inputLanguage,
    )
}

@Composable
private fun GroupMessageBodySlot(
    ctx: GroupMessageRowContext,
    message: GroupMessage,
    meta: GroupMessageMetaInfo,
    actions: GroupMessageRowActions,
    voiceElapsedMs: Long,
    grammarText: String,
    grammarRenderId: String,
    onVoiceElapsedChanged: (Long) -> Unit,
    onVoiceCaptionResolved: (String?, String?) -> Unit,
    inlineGrammarOpen: Boolean,
) {
    val motionEnabled = rememberVipiMotionEnabled()
    val palette = vipiPalette()
    val bubbleBackdrop = if (meta.outgoing) palette.outgoing else palette.incoming
    message.features.preview?.let {
        SnapshotCard(
            value = it,
            translation = ctx.translation,
            showingMeaning = ctx.gestures.meaning,
        )
    }
    ctx.plans?.let { plans ->
        PlacesLinkAddToTripPill(
            vault = ctx.session.store.vault,
            ref = ctx.ref,
            revision = ctx.revision,
            text = message.text,
            preview = message.features.preview,
            onAddPlace = { plans.quickAddPlaceDraft = it },
        )
    }
    val collab = message.features.collabObj
    if (ctx.chat != null && collab != null && collab.kind == CollabKind.TAB_SPLIT) {
        TabSplitSummaryCard(
            chat = ctx.chat,
            ref = ctx.ref,
            wireObj = collab,
            author = ctx.author,
            scope = ctx.scope,
            groupsSession = ctx.session,
            group = ctx.group,
        )
    } else if (collab != null && collab.kind != CollabKind.TAB_SPLIT) {
        CollabPlanInlineCard(
            vault = ctx.session.store.vault,
            ref = ctx.ref,
            revision = ctx.revision,
            wireObj = collab,
            onOpenPlan = { ctx.plans?.openExisting(it) },
        )
    }
    val resolvedRepo = ctx.mediaHost.photoRepository
    val hasAttachments = resolvedRepo != null && message.attachments.isNotEmpty()
    val msgId = message.id.toString()
    val renderMediaBody: @Composable () -> Unit = {
        VipiMessageMediaBody(
            data =
                VipiMediaBodyData(
                    messageId = message.id,
                    renderId = message.renderID,
                    text = message.text,
                    hasMediaOnlyPlaceholder = message.hasMediaOnlyPlaceholder,
                    hasPhotoOnlyPlaceholder = message.hasPhotoOnlyPlaceholder,
                    attachments = message.attachments,
                    senderName = meta.name,
                    timestampLabel = meta.exactTime,
                    accessibleContext = "${meta.name}. ${meta.exactTime} · ${meta.status}",
                    hasReply = message.features.reply != null,
                    mediaEnabled = meta.mediaEnabled,
                    autoPlayVoiceTrigger = ctx.mediaHost.autoPlayVoiceTrigger,
                    targetLanguage = ctx.translation.target,
                    knownLanguage = ctx.translation.source,
                    suppressTextBody = inlineGrammarOpen && !message.hasMediaOnlyPlaceholder,
                ),
            vault = ctx.session.store.vault,
            cacheOwnerKey = Triple(ctx.session, ctx.groupID, message.sender),
            photoRepository = resolvedRepo,
            translation = ctx.translation,
            gestures = ctx.gestures,
            audio = ctx.audio,
            handlers =
                VipiMediaBodyHandlers(
                    loadThumbnail = { attachment ->
                        requireNotNull(ctx.chat)
                            .loadGroupPhotoThumbnail(
                                ctx.groupID,
                                message.sender,
                                attachment,
                                requireNotNull(resolvedRepo),
                            )
                    },
                    openPhoto = { attachment ->
                        requireNotNull(ctx.chat)
                            .viewGroupPhoto(
                                ctx.groupID,
                                message.sender,
                                attachment,
                                requireNotNull(resolvedRepo),
                            )
                    },
                    openMedia = { attachment ->
                        requireNotNull(ctx.chat)
                            .openGroupMedia(
                                ctx.groupID,
                                message.sender,
                                attachment,
                                requireNotNull(resolvedRepo),
                            )
                    },
                    onVoiceNoteCompleted = ctx.mediaHost.onVoiceNoteCompleted,
                    onVoiceAutoPlayConsumed = ctx.mediaHost.onVoiceAutoPlayConsumed,
                    onPlaybackPositionChanged = onVoiceElapsedChanged,
                    onSplitReceipt = ctx.mediaHost.onSplitReceipt,
                    onError = { actions.onActionError(true) },
                ),
            voiceCaptionContent =
                if (
                    resolvedRepo != null &&
                        meta.mediaEnabled &&
                        ctx.chat != null &&
                        !inlineGrammarOpen
                ) {
                    { voiceAttachment ->
                        VipiVoiceNoteCaptionHost(
                            spec =
                                co.fallsoft.vipi.chat.VoiceCaptionHostSpec(
                                    cacheOwnerKey =
                                        Triple(ctx.session, ctx.groupID, message.sender),
                                    attachment = voiceAttachment,
                                    vault = ctx.session.store.vault,
                                    outgoing = meta.outgoing,
                                    elapsedMs = voiceElapsedMs,
                                    practiceLanguage = ctx.translation.target,
                                    nativeLanguage = ctx.translation.source,
                                    translation = ctx.translation,
                                    globalShowingMeaning = ctx.gestures.meaning,
                                    isTrusted = { ctx.session.isActive(ctx.groupID) },
                                    gestures = ctx.gestures,
                                    audio = ctx.audio,
                                    accessibilityContext =
                                        "${meta.name}. ${meta.exactTime} · ${meta.status}",
                                ),
                            onCaptionResolved = onVoiceCaptionResolved,
                        ) {
                            ctx.chat.openGroupMedia(
                                ctx.groupID,
                                message.sender,
                                voiceAttachment,
                                resolvedRepo,
                            )
                        }
                    }
                } else null,
        )
    }
    val renderInlineGrammar: @Composable (Boolean) -> Unit = { topDivider ->
        val inlineTarget =
            buildGrammarSheetTarget(
                messageId = msgId,
                text = grammarText,
                translationState = ctx.translation,
                renderId = grammarRenderId,
                fallbackLanguage = ctx.translation.target,
            )
        CompositionLocalProvider(
            LocalGrammarInlineBubbleStyle provides
                GrammarInlineBubbleStyle(backdrop = bubbleBackdrop, showTopDivider = topDivider)
        ) {
            GrammarZoomInlineSection(
                target = inlineTarget,
                onExpandFull = { tokIdx ->
                    ctx.gestures.actions.promoteToFullGrammar(
                        msgId,
                        tokIdx,
                        explicitTarget = inlineTarget,
                    )
                },
                onCollapse = { ctx.gestures.actions.collapseInlineGrammar(msgId) },
                conversationSpeech = ctx.audio.speech,
                conversationTarget = ctx.translation.target,
                onBeforeSpeak = {
                    if (ctx.audio.enabled || ctx.audio.manualMessage != null) {
                        ctx.audio.stopPlayback()
                    }
                },
                onInlineBoundsChanged = { bounds ->
                    ctx.gestures.registerInlineGrammarBounds(msgId, bounds)
                },
            )
        }
    }
    if (hasAttachments) {
        renderMediaBody()
        AnimatedContent(
            targetState = inlineGrammarOpen,
            transitionSpec = { grammarBubbleMorphTransition(motionEnabled) },
            contentAlignment = Alignment.TopStart,
            label = "group-media-grammar-morph",
        ) { showGrammar ->
            if (showGrammar) renderInlineGrammar(true)
        }
    } else {
        AnimatedContent(
            targetState = inlineGrammarOpen,
            transitionSpec = { grammarBubbleMorphTransition(motionEnabled) },
            contentAlignment = Alignment.TopStart,
            label = "group-bubble-grammar-morph",
        ) { showGrammar ->
            if (showGrammar) renderInlineGrammar(false) else renderMediaBody()
        }
    }
}

@Composable
private fun GroupMessageFooterSlot(
    ctx: GroupMessageRowContext,
    state: GroupMessageRowState,
    actions: GroupMessageRowActions,
    meta: GroupMessageMetaInfo,
    menu: Boolean,
    onMenuChange: (Boolean) -> Unit,
    quote: () -> Unit,
) {
    val message = state.message
    Box(Modifier.padding(start = 12.dp, end = 10.dp, top = 1.dp, bottom = 6.dp)) {
        ActionFooter(
            id = message.id.toString(),
            outgoing = meta.outgoing,
            open = menu,
            openChange = onMenuChange,
            actions = ctx.gestures.actions,
            reactions = meta.reactions,
            me = ctx.session.account,
            author = ctx.author,
            copyText = message.text,
            report =
                if (meta.canModerate && actions.onReportMessage != null) {
                    { actions.onReportMessage.invoke(message) }
                } else null,
            saved = state.saved,
            onToggleSave = actions.onToggleSave?.let { t -> { t(message) } },
            onRemindMe = actions.onRemindMe?.let { r -> { r(message) } },
            onPinDecision =
                if (ctx.plans != null && message.text.isNotBlank()) {
                    {
                        ctx.plans.pinDecisionTarget =
                            PinDecisionTarget(message.id.toString(), message.text)
                    }
                } else null,
            reply = quote,
            react = { emoji ->
                ctx.scope.launch {
                    try {
                        ctx.session.react(
                            requireNotNull(ctx.group),
                            message.id,
                            message.sender,
                            emoji,
                        )
                        actions.onActionError(false)
                    } catch (cancel: CancellationException) {
                        throw cancel
                    } catch (_: Exception) {
                        actions.onActionError(true)
                    }
                }
            },
        ) {
            ChatMessageMetadata(
                state = meta.metaState,
                createdAt = message.createdAt,
                outgoing = meta.outgoing,
                locale = meta.locale,
                identifier = "message-meta-${message.id}",
                silent = message.silent,
                saved = state.saved,
                hasSideErrorIndicator = true,
                onRetry =
                    if (
                        meta.outgoing &&
                            message.delivery in setOf(GroupDelivery.QUEUED, GroupDelivery.FAILED)
                    ) {
                        { ctx.scope.launch { ctx.session.retry(message) } }
                    } else null,
                etiquette = message.features.etiquette,
            )
        }
    }
}

@Composable
private fun GroupWithheldBubbleNotice(
    withheldReason: String?,
    senderName: String,
    onCopyDraft: (String) -> Unit,
    onInfo: () -> Unit,
) {
    if (withheldReason == "changed") {
        val resendDraft = stringResource(R.string.group_withheld_ask_resend_draft, senderName)
        Text(
            stringResource(R.string.group_withheld_changed_detail, senderName),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        TextButton(
            onClick = { onCopyDraft(resendDraft) },
            modifier = Modifier.padding(horizontal = 4.dp),
        ) {
            Text(stringResource(R.string.group_ask_sender_resend))
        }
    } else {
        Text(
            stringResource(R.string.group_withheld_admin_confirm_detail),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        TextButton(onClick = onInfo, modifier = Modifier.padding(horizontal = 4.dp)) {
            Text(stringResource(R.string.group_review_approval_action))
        }
    }
}

@Composable
private fun registerGroupModerationMenu(
    ctx: GroupMessageRowContext,
    message: GroupMessage,
    meta: GroupMessageMetaInfo,
    actions: GroupMessageRowActions,
    onDismissMenu: () -> Unit,
) {
    val reportMessage = actions.onReportMessage
    val reportPerson = actions.onReportPerson
    val blockSender = actions.onBlockSender
    val showModerationMenu =
        meta.canModerate && reportMessage != null && reportPerson != null && blockSender != null
    DisposableEffect(ctx.gestures.actions, message.id, showModerationMenu, meta.name) {
        val key = message.id.toString()
        if (showModerationMenu) {
            ctx.gestures.actions.registerModerationMenu(key) {
                GroupMessageOptionsMenu(
                    messageID = message.id,
                    senderName = meta.name,
                    onReportMessage = {
                        onDismissMenu()
                        ctx.gestures.actions.overlay = null
                        reportMessage(message)
                    },
                    onReportPerson = {
                        onDismissMenu()
                        ctx.gestures.actions.overlay = null
                        reportPerson(message.sender, meta.name)
                    },
                    onBlock = {
                        onDismissMenu()
                        ctx.gestures.actions.overlay = null
                        blockSender(message.sender, meta.name)
                    },
                )
            }
        } else {
            ctx.gestures.actions.registerModerationMenu(key, null)
        }
        onDispose { ctx.gestures.actions.registerModerationMenu(key, null) }
    }
}

@Composable
private fun registerGroupGrammar(
    gestures: FullMessageGestures,
    message: GroupMessage,
    translation: ConversationTranslation,
    grammarText: String,
    grammarRenderId: String,
): (() -> Unit)? =
    gestures.actions.RegisterGrammarTarget(
        message.id.toString(),
        message.delivery != GroupDelivery.WITHHELD && grammarText.isNotBlank(),
        grammarText,
        translation,
        grammarRenderId,
        fallbackLanguage = translation.target,
    )
