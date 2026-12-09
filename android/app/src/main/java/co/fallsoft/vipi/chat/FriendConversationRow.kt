package co.fallsoft.vipi.chat

import android.os.ParcelFileDescriptor
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.FullMessageBubble
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.immersion.PhotoVisionHeaderToggle
import co.fallsoft.vipi.immersion.PhotoVisionViewportOverlay
import co.fallsoft.vipi.immersion.registerBubblePlayback
import co.fallsoft.vipi.immersion.rememberPhotoVisionOverlayState
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.media.ConversationPhoto
import co.fallsoft.vipi.media.InlineVoicePlayer
import co.fallsoft.vipi.media.PrivateMediaPlayback
import co.fallsoft.vipi.media.mediaLabel
import co.fallsoft.vipi.speech.ConversationAutoplay
import java.text.DateFormat
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
internal fun FriendConversationRow(
    chat: ChatSession,
    peer: UUID,
    conversation: ConversationRef.Direct,
    item: ChatItem,
    previousItem: ChatItem?,
    photoOwner: UUID?,
    photoRepository: AttachmentRepository?,
    blocked: Boolean,
    isMessageRequest: Boolean = false,
    onAcceptRequest: (() -> Unit)? = null,
    highlighted: Boolean,
    isScrolling: Boolean,
    translation: ConversationTranslation?,
    gestures: FullMessageGestures,
    audio: ConversationAutoplay?,
    draftActions: MessageActionDraft,
    inputFocus: FocusRequester,
    scope: CoroutineScope,
    author: (UUID) -> String,
    onReportMessage: (ChatItem) -> Unit,
    onJumpToQuote: (ChatItem) -> Unit,
    onError: (String) -> Unit,
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    ConversationTranscriptItem {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (
                previousItem == null ||
                    Instant.ofEpochMilli(item.createdAt)
                        .atZone(ZoneId.systemDefault())
                        .toLocalDate() !=
                        Instant.ofEpochMilli(previousItem.createdAt)
                            .atZone(ZoneId.systemDefault())
                            .toLocalDate()
            ) {
                Text(
                    DateFormat.getDateInstance(DateFormat.MEDIUM, locale)
                        .format(Date(item.createdAt)),
                    modifier =
                        Modifier.align(Alignment.CenterHorizontally)
                            .background(
                                MaterialTheme.colorScheme.background,
                                RoundedCornerShape(20.dp),
                            )
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val sender = if (item.outgoing) requireNotNull(chat.profile).id else peer
            var menu by remember(item.id) { mutableStateOf(false) }
            val reactions =
                remember(chat.revision, item.id) {
                    chat.streakVault
                        ?.let {
                            ConversationReactions(it).visible(conversation, item.id, sender)
                        }
                        .orEmpty()
                }
            val quote = {
                val media = item.attachments.firstOrNull()?.kind
                val excerpt =
                    if (media != null && item.hasVoiceOnlyPlaceholder)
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
                        ChatMessageMetadata(item, locale)
                    }
                }
            }
            LaunchedEffect(isScrolling) {
                if (isScrolling) {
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
                topOuterBadge =
                    if (reactions.isEmpty()) null
                    else {
                        {
                            AppliedReactionsBadge(
                                reactions = reactions,
                                author = author,
                                onOpenBar = { menu = true },
                            )
                        }
                    },
            ) {
                BubbleFooterColumn(
                    quote =
                        item.features.reply?.let { q ->
                            {
                                val original =
                                    remember(chat.revision, q) {
                                        chat.quoteTarget(peer, q.message, q.sender)
                                    }
                                val display =
                                    original?.let {
                                        translation
                                            ?.state(it.id.toString(), it.text)
                                            ?.value
                                            ?.practiceText ?: it.text
                                    } ?: q.excerpt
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
                                )
                            }
                        },
                    body = {
                        item.features.preview?.let {
                            SnapshotCard(it, showThumbnail = !isMessageRequest)
                        }
                        val status = deliveryLabel(item.state, item.outgoing)
                        val accessible =
                            MessageTimelineMetadata.exactTime(item.createdAt, locale) +
                                " · " +
                                status
                        val messageContent: @Composable () -> Unit = {
                            if (
                                !item.hasVoiceOnlyPlaceholder &&
                                    !item.hasPhotoOnlyPlaceholder &&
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
                                                if (attachment.kind == AttachmentKind.VOICE)
                                                    InlineVoicePlayer(
                                                        attachment.durationMillis ?: 0L,
                                                        Modifier.padding(
                                                            start = 12.dp,
                                                            end = 12.dp,
                                                            top = 4.dp,
                                                        ),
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
                                                else
                                                    PrivateMediaPlayback(attachment.kind) {
                                                        chat.openMedia(
                                                            peer,
                                                            attachment,
                                                            photoRepository,
                                                        )
                                                    }
                                            }
                                        } else if (attachment.kind == AttachmentKind.PHOTO) {
                                            val photoCaption =
                                                if (item.hasPhotoOnlyPlaceholder) null
                                                else
                                                    translation
                                                        ?.state(item.id.toString(), item.text)
                                                        ?.value
                                                        ?.practiceText ?: item.text
                                            val visionState =
                                                rememberPhotoVisionOverlayState(
                                                    attachmentId = attachment.id.toString(),
                                                    vault = chat.streakVault,
                                                    targetLanguage =
                                                        translation?.target
                                                            ?: chat.targetLanguage(conversation),
                                                    knownLanguage = translation?.source ?: "en",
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
                                                viewerHeaderAction = {
                                                    PhotoVisionHeaderToggle(visionState)
                                                },
                                                viewerOverlay = { loadedBitmap, viewportState ->
                                                    PhotoVisionViewportOverlay(
                                                        state = visionState,
                                                        bitmap = loadedBitmap,
                                                        viewport = viewportState,
                                                    )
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
        }
    }
}
