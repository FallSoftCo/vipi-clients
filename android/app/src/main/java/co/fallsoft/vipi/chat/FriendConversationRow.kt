package co.fallsoft.vipi.chat

import android.os.ParcelFileDescriptor
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.FullMessageBubble
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.immersion.PhotoTextHeaderToggle
import co.fallsoft.vipi.immersion.PhotoTextViewportOverlay
import co.fallsoft.vipi.immersion.PhotoVisionHeaderToggle
import co.fallsoft.vipi.immersion.PhotoVisionKind
import co.fallsoft.vipi.immersion.PhotoVisionViewportOverlay
import co.fallsoft.vipi.immersion.registerBubblePlayback
import co.fallsoft.vipi.immersion.rememberPhotoTextOverlayController
import co.fallsoft.vipi.immersion.rememberPhotoVisionOverlayState
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.media.ConversationPhoto
import co.fallsoft.vipi.media.InlineVoicePlayer
import co.fallsoft.vipi.media.PrivateMediaPlayback
import co.fallsoft.vipi.media.VoicePlaybackResumeStore
import co.fallsoft.vipi.media.mediaLabel
import co.fallsoft.vipi.speech.ConversationAutoplay
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    val isScrolling: Boolean,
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
    val isScrolling = state.isScrolling
    val saved = state.saved
    val autoPlayVoiceTrigger = state.autoPlayVoiceTrigger
    val plans = state.plans
    val onAcceptRequest = actions.onAcceptRequest
    val onToggleSave = actions.onToggleSave
    val onRemindMe = actions.onRemindMe
    val onVoiceNoteCompleted = actions.onVoiceNoteCompleted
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
            gestures.actions.RegisterGrammarTarget(
                item.id.toString(),
                !isMessageRequest,
                item.text,
                translation,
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
                        ChatMessageMetadata(item, locale, saved = saved) {
                            scope.launch { chat.retryOutgoingMessage(peer, item) }
                        }
                    }
                }
            }
            LaunchedEffect(isScrolling) {
                if (isScrolling) {
                    gestures.actions.cornerArmingId = null
                    gestures.actions.overlay = null
                    menu = false
                }
            }
            ConversationMessageRow(
                item.outgoing,
                bubbleModifier =
                    Modifier.registerBubblePlayback(gestures, item.id.toString())
                        .then(
                            if (isMessageRequest) Modifier
                            else
                                Modifier.messageSwipes(
                                    gestures,
                                    item.id.toString(),
                                    outgoing = item.outgoing,
                                    quote,
                                ) {
                                    menu = true
                                }
                        )
                        .testTag("message-row-${item.id}"),
                highlighted = highlighted,
                spotlight = spotlight,
                cornerOverlayModifier =
                    if (isMessageRequest) Modifier
                    else
                        Modifier.reactionCornerAffordance(
                            outgoing = item.outgoing,
                            showRestingCue = false,
                            arming = gestures.actions.cornerArmingId == item.id.toString(),
                        ),
                topOuterBadge =
                    if (isMessageRequest) null
                    else {
                        {
                            val arming = gestures.actions.cornerArmingId == item.id.toString()
                            if (reactions.isNotEmpty()) {
                                AppliedReactionsBadge(
                                    reactions = reactions,
                                    author = author,
                                    onOpenBar = { menu = true },
                                )
                            } else {
                                RestingReactionPlusBadge(
                                    visible = showReactionCornerHint && !arming
                                )
                            }
                        }
                    },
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
                                    peer = peer,
                                    request = req,
                                    outgoing = item.outgoing,
                                    onOpenSecurityNumber = onOpenSecurityNumber,
                                    scope = scope,
                                )
                            }
                            item.features.collabObj
                                ?.takeIf {
                                    it.kind == CollabKind.TAB_SPLIT &&
                                        item.features.paymentRequest == null
                                }
                                ?.let { obj ->
                                    TabSplitSummaryCard(
                                        chat = chat,
                                        ref = conversation,
                                        wireObj = obj,
                                        author = author,
                                        scope = scope,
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
                        val status = deliveryLabel(item.state, item.outgoing)
                        val accessible =
                            MessageTimelineMetadata.exactTime(item.createdAt, locale) +
                                " · " +
                                status
                        val messageContent: @Composable () -> Unit = {
                            if (
                                !item.hasMediaOnlyPlaceholder &&
                                    translation != null &&
                                    audio != null
                            )
                                FullMessageBubble(
                                    item.text,
                                    item.id.toString(),
                                    translation,
                                    gestures,
                                    audio,
                                    accessibilityContext = accessible,
                                    horizontalPadding = 12.dp,
                                    topPadding = if (item.features.reply != null) 6.dp else 9.dp,
                                    bottomPadding = 2.dp,
                                ) {}
                        }
                        if (photoRepository != null && item.attachments.isNotEmpty()) {
                            Column {
                                for (attachment in item.attachments) {
                                    key(chat, photoOwner, peer, attachment.id, isMessageRequest) {
                                        if (isMessageRequest) {
                                            MessageRequestMediaPlaceholder(
                                                kind = attachment.kind,
                                                onAccept = onAcceptRequest,
                                            )
                                        } else if (
                                            attachment.kind in
                                                setOf(AttachmentKind.VIDEO, AttachmentKind.VOICE)
                                        ) {
                                            if (
                                                chat.ready &&
                                                    !blocked &&
                                                    peer !in chat.peersNeedingRecovery &&
                                                    !chat.needsReauthentication
                                            ) {
                                                if (attachment.kind == AttachmentKind.VOICE) {
                                                    val motionEnabled = rememberVipiMotionEnabled()
                                                    val voiceDurationMs =
                                                        attachment.durationMillis ?: 0L
                                                    val resumeToken =
                                                        remember(attachment.id) {
                                                            VoicePlaybackResumeStore
                                                                .currentDeletionToken()
                                                        }
                                                    val initialResumeMs =
                                                        rememberVoiceResumeMs(
                                                            chat.streakVault,
                                                            attachment.id,
                                                            voiceDurationMs,
                                                        )
                                                    InlineVoicePlayer(
                                                        voiceDurationMs,
                                                        Modifier.padding(
                                                            start = 12.dp,
                                                            end = 12.dp,
                                                            top = 4.dp,
                                                        ),
                                                        motionEnabled = motionEnabled,
                                                        initialPositionMs = initialResumeMs,
                                                        autoPlayTrigger = autoPlayVoiceTrigger,
                                                        attachmentId = attachment.id.toString(),
                                                        senderName = author(sender),
                                                        onSaveResumePosition = { posMs, durMs ->
                                                            chat.streakVault?.let { vault ->
                                                                runCatching {
                                                                    VoicePlaybackResumeStore
                                                                        .savePosition(
                                                                            vault = vault,
                                                                            attachmentId =
                                                                                attachment.id
                                                                                    .toString(),
                                                                            positionMs = posMs,
                                                                            durationMs = durMs,
                                                                            startedAtToken =
                                                                                resumeToken,
                                                                        )
                                                                }
                                                            }
                                                        },
                                                        onCompleted = {
                                                            onVoiceNoteCompleted?.invoke(item.id)
                                                        },
                                                        onPlaybackPositionChanged = {
                                                            voiceElapsedMs = it
                                                        },
                                                    ) {
                                                        val opened =
                                                            chat.openMedia(
                                                                peer,
                                                                attachment,
                                                                photoRepository,
                                                            )
                                                        try {
                                                            ParcelFileDescriptor.open(
                                                                opened,
                                                                ParcelFileDescriptor.MODE_READ_ONLY,
                                                            )
                                                        } finally {
                                                            opened.delete()
                                                        }
                                                    }
                                                } else
                                                    PrivateMediaPlayback(attachment.kind) {
                                                        chat.openMedia(
                                                            peer,
                                                            attachment,
                                                            photoRepository,
                                                        )
                                                    }
                                            }
                                        } else if (attachment.kind == AttachmentKind.PHOTO) {
                                            val motionEnabled = rememberVipiMotionEnabled()
                                            val photoCaption =
                                                if (item.hasPhotoOnlyPlaceholder) null
                                                else
                                                    translation
                                                        ?.state(item.id.toString(), item.text)
                                                        ?.value
                                                        ?.practiceText ?: item.text
                                            val photoTargetLanguage =
                                                translation?.target
                                                    ?: chat.targetLanguage(conversation)
                                            val photoKnownLanguage = translation?.source ?: "en"
                                            val photoImmersionAvailable =
                                                translation != null &&
                                                    photoTargetLanguage.isNotBlank()
                                            val visionState =
                                                rememberPhotoVisionOverlayState(
                                                    attachmentId = attachment.id.toString(),
                                                    vault = chat.streakVault,
                                                    targetLanguage = photoTargetLanguage,
                                                    knownLanguage = photoKnownLanguage,
                                                    translation = translation,
                                                    audio = audio,
                                                )
                                            val textController =
                                                rememberPhotoTextOverlayController(
                                                    attachmentId = attachment.id.toString(),
                                                    targetLanguage = photoTargetLanguage,
                                                    knownLanguage = photoKnownLanguage,
                                                    translation = translation,
                                                    audio = audio,
                                                )
                                            ConversationPhoto(
                                                repository = photoRepository,
                                                attachment = attachment,
                                                enabled =
                                                    chat.ready &&
                                                        !blocked &&
                                                        !chat.needsReauthentication &&
                                                        peer !in chat.peersNeedingRecovery,
                                                senderName = author(sender),
                                                timestampLabel =
                                                    MessageTimelineMetadata.exactTime(
                                                        item.createdAt,
                                                        locale,
                                                    ),
                                                caption = photoCaption,
                                                loadThumbnail = {
                                                    chat.loadPhotoThumbnail(
                                                        peer,
                                                        attachment,
                                                        photoRepository,
                                                    )
                                                },
                                                motionEnabled = motionEnabled,
                                                motionSpecs = vipiMediaMotionSpecs(motionEnabled),
                                                viewerHeaderAction = {
                                                    PhotoVisionHeaderToggle(visionState)
                                                },
                                                viewerSecondaryHeaderAction = {
                                                    if (photoImmersionAvailable) {
                                                        PhotoTextHeaderToggle(textController)
                                                    }
                                                },
                                                viewerOverlay = { loadedBitmap, viewportState ->
                                                    val activeOcrBlocks =
                                                        if (photoImmersionAvailable) {
                                                            textController.activeContentBlocks
                                                        } else {
                                                            emptyList()
                                                        }
                                                    val detectedObjects =
                                                        visionState.metadata
                                                            ?.tags
                                                            .orEmpty()
                                                            .filter {
                                                                it.kind == PhotoVisionKind.OBJECT
                                                            }
                                                    PhotoVisionViewportOverlay(
                                                        state = visionState,
                                                        bitmap = loadedBitmap,
                                                        viewport = viewportState,
                                                        activeOcrBlocks = activeOcrBlocks,
                                                    )
                                                    if (photoImmersionAvailable) {
                                                        PhotoTextViewportOverlay(
                                                            controller = textController,
                                                            bitmap = loadedBitmap,
                                                            viewport = viewportState,
                                                            objectTags = detectedObjects,
                                                        )
                                                    }
                                                    if (!blocked && onSplitReceipt != null) {
                                                        FriendReceiptSplitViewerPill(
                                                            chat = chat,
                                                            conversation = conversation,
                                                            translation = translation,
                                                            bitmap = loadedBitmap,
                                                            viewport = viewportState,
                                                            textController = textController,
                                                            onSplitReceipt = onSplitReceipt,
                                                        )
                                                    }
                                                },
                                            ) {
                                                chat.viewPhoto(peer, attachment, photoRepository)
                                            }
                                        }
                                    }
                                }
                                messageContent()
                            }
                        } else messageContent()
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
            val activeVoiceAttachment =
                if (
                    photoRepository != null &&
                        !isMessageRequest &&
                        chat.ready &&
                        !blocked &&
                        peer !in chat.peersNeedingRecovery &&
                        !chat.needsReauthentication
                ) {
                    item.attachments.firstOrNull { it.kind == AttachmentKind.VOICE }
                } else null
            if (activeVoiceAttachment != null && photoRepository != null) {
                FriendVoiceNoteCaptionHost(
                    chat = chat,
                    photoOwner = photoOwner,
                    peer = peer,
                    conversation = conversation,
                    item = item,
                    attachment = activeVoiceAttachment,
                    photoRepository = photoRepository,
                    isMessageRequest = isMessageRequest,
                    voiceElapsedMs = voiceElapsedMs,
                    translation = translation,
                    gestures = gestures,
                )
            }
        }
    }
}

@Composable
private fun FriendReceiptSplitViewerPill(
    chat: ChatSession,
    conversation: ConversationRef.Direct,
    translation: ConversationTranslation?,
    bitmap: android.graphics.Bitmap,
    viewport: co.fallsoft.vipi.media.PhotoViewportState,
    textController: co.fallsoft.vipi.immersion.PhotoTextOverlayController,
    onSplitReceipt: (ParsedReceipt) -> Unit,
) {
    var ownCurrency by remember(chat.streakVault) { mutableStateOf<String?>(null) }
    LaunchedEffect(chat.streakVault, chat.revision) {
        ownCurrency =
            withContext(Dispatchers.IO) {
                chat.streakVault?.let { v ->
                    PeerPaymentProfileStore.readOwnConfig(v)
                        .takeIf { it.revision > 0L }
                        ?.defaultCurrency
                }
            }
    }
    val convLang = translation?.target ?: chat.targetLanguage(conversation)
    ReceiptSplitViewerPill(
        bitmap = bitmap,
        viewport = viewport,
        textController = textController,
        onSplitReceipt = onSplitReceipt,
        preferredCurrency = ownCurrency,
        conversationLanguage = convLang,
    )
}

@Composable
private fun FriendVoiceNoteCaptionHost(
    chat: ChatSession,
    photoOwner: UUID?,
    peer: UUID,
    conversation: ConversationRef.Direct,
    item: ChatItem,
    attachment: AttachmentManifest,
    photoRepository: AttachmentRepository,
    isMessageRequest: Boolean,
    voiceElapsedMs: Long,
    translation: ConversationTranslation?,
    gestures: FullMessageGestures,
) {
    key(chat, photoOwner, peer, attachment.id, isMessageRequest) {
        val voicePracticeLang = translation?.target ?: chat.targetLanguage(conversation)
        val voiceNativeLang = translation?.source ?: "en"
        val transcriptController =
            rememberVoiceNoteTranscriptController(
                attachmentId = attachment.id.toString(),
                practiceLanguage = voicePracticeLang,
                nativeLanguage = voiceNativeLang,
                durationMs = attachment.durationMillis ?: 0L,
                vault = chat.streakVault,
                isPeerTrusted = { !isMessageRequest && chat.isTrustedLive(peer) },
            )
        VoiceNoteCaptionSection(
            controller = transcriptController,
            outgoing = item.outgoing,
            elapsedMs = voiceElapsedMs,
            practiceLanguage = voicePracticeLang,
            nativeLanguage = voiceNativeLang,
            translation = translation,
            globalShowingMeaning = gestures.meaning,
        ) {
            val opened = chat.openMedia(peer, attachment, photoRepository)
            try {
                ParcelFileDescriptor.open(opened, ParcelFileDescriptor.MODE_READ_ONLY)
            } finally {
                opened.delete()
            }
        }
    }
}
