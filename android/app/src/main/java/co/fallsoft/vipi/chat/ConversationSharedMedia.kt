package co.fallsoft.vipi.chat

import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.FullMessageBubble
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.immersion.PhotoTextHeaderToggle
import co.fallsoft.vipi.immersion.PhotoTextOverlayController
import co.fallsoft.vipi.immersion.PhotoTextViewportOverlay
import co.fallsoft.vipi.immersion.PhotoVisionHeaderToggle
import co.fallsoft.vipi.immersion.PhotoVisionKind
import co.fallsoft.vipi.immersion.PhotoVisionViewportOverlay
import co.fallsoft.vipi.immersion.rememberPhotoTextOverlayController
import co.fallsoft.vipi.immersion.rememberPhotoVisionOverlayState
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.media.ConversationPhoto
import co.fallsoft.vipi.media.EncryptedFileAttachmentCard
import co.fallsoft.vipi.media.InlineCircularVideoPlayer
import co.fallsoft.vipi.media.InlineVoicePlayer
import co.fallsoft.vipi.media.PhotoViewportState
import co.fallsoft.vipi.media.VoicePlaybackResumeStore
import co.fallsoft.vipi.media.VoiceWaveformCache
import co.fallsoft.vipi.speech.ConversationAutoplay
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiPalette
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Shared contract for rendering photo, voice, video, file, and text bodies identically in both 1:1
 * and Group conversations.
 */
@Immutable
internal data class VipiMediaBodyData(
    val messageId: UUID,
    val renderId: String,
    val text: String,
    val hasMediaOnlyPlaceholder: Boolean,
    val hasPhotoOnlyPlaceholder: Boolean,
    val attachments: List<AttachmentManifest>,
    val senderName: String,
    val timestampLabel: String,
    val accessibleContext: String,
    val hasReply: Boolean,
    val mediaEnabled: Boolean,
    val isMessageRequest: Boolean = false,
    val autoPlayVoiceTrigger: Int = 0,
    val targetLanguage: String,
    val knownLanguage: String,
    val suppressTextBody: Boolean = false,
)

@Immutable
internal data class VipiMediaBodyHandlers(
    val loadThumbnail: suspend (AttachmentManifest) -> Bitmap?,
    val openPhoto: suspend (AttachmentManifest) -> Bitmap,
    val openMedia: suspend (AttachmentManifest) -> File,
    val onAcceptRequest: (() -> Unit)? = null,
    val onVoiceNoteCompleted: ((UUID) -> Unit)? = null,
    val onVoiceAutoPlayConsumed: ((UUID) -> Unit)? = null,
    val onPlaybackPositionChanged: (Long) -> Unit = {},
    val onSplitReceipt: ((ParsedReceipt) -> Unit)? = null,
    val onError: (String) -> Unit = {},
)

@Composable
internal fun VipiMessageMediaBody(
    data: VipiMediaBodyData,
    vault: VaultStore?,
    cacheOwnerKey: Any?,
    photoRepository: AttachmentRepository?,
    translation: ConversationTranslation?,
    gestures: FullMessageGestures,
    audio: ConversationAutoplay?,
    handlers: VipiMediaBodyHandlers,
    voiceCaptionContent: (@Composable (AttachmentManifest) -> Unit)? = null,
) {
    val messageContent: @Composable () -> Unit = {
        if (
            !data.suppressTextBody &&
                !data.hasMediaOnlyPlaceholder &&
                translation != null &&
                audio != null
        ) {
            FullMessageBubble(
                data.text,
                data.renderId,
                translation,
                gestures,
                audio,
                accessibilityContext = data.accessibleContext,
                horizontalPadding = 12.dp,
                topPadding = if (data.hasReply) 6.dp else 9.dp,
                bottomPadding = 2.dp,
            ) {}
        }
    }
    if (photoRepository != null && data.attachments.isNotEmpty()) {
        Column {
            for (attachment in data.attachments) {
                key(cacheOwnerKey, attachment.id, data.isMessageRequest) {
                    VipiSingleAttachment(
                        data = data,
                        attachment = attachment,
                        vault = vault,
                        photoRepository = photoRepository,
                        translation = translation,
                        audio = audio,
                        handlers = handlers,
                        voiceCaptionContent = voiceCaptionContent,
                    )
                }
            }
            messageContent()
        }
    } else {
        messageContent()
    }
}

@Composable
private fun VipiSingleAttachment(
    data: VipiMediaBodyData,
    attachment: AttachmentManifest,
    vault: VaultStore?,
    photoRepository: AttachmentRepository,
    translation: ConversationTranslation?,
    audio: ConversationAutoplay?,
    handlers: VipiMediaBodyHandlers,
    voiceCaptionContent: (@Composable (AttachmentManifest) -> Unit)? = null,
) {
    when {
        data.isMessageRequest ->
            MessageRequestMediaPlaceholder(
                kind = attachment.kind,
                onAccept = handlers.onAcceptRequest,
            )
        attachment.kind == AttachmentKind.VOICE ->
            if (data.mediaEnabled) {
                Column {
                    VipiVoiceAttachment(data, attachment, vault, handlers)
                    voiceCaptionContent?.invoke(attachment)
                }
            }
        attachment.kind == AttachmentKind.VIDEO ->
            if (data.mediaEnabled) {
                val motionEnabled = rememberVipiMotionEnabled()
                InlineCircularVideoPlayer(
                    durationHintMs = attachment.durationMillis ?: 0L,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                    motionEnabled = motionEnabled,
                    loadThumbnail =
                        attachment.thumbnail?.let { { handlers.loadThumbnail(attachment) } },
                ) {
                    handlers.openMedia(attachment)
                }
            }
        attachment.kind == AttachmentKind.FILE ->
            EncryptedFileAttachmentCard(
                attachment = attachment,
                enabled = data.mediaEnabled,
                onOpenFailed = handlers.onError,
            ) {
                handlers.openMedia(attachment)
            }
        attachment.kind == AttachmentKind.PHOTO ->
            VipiPhotoAttachment(
                data = data,
                attachment = attachment,
                vault = vault,
                photoRepository = photoRepository,
                translation = translation,
                audio = audio,
                handlers = handlers,
            )
    }
}

@Composable
private fun VipiVoiceAttachment(
    data: VipiMediaBodyData,
    attachment: AttachmentManifest,
    vault: VaultStore?,
    handlers: VipiMediaBodyHandlers,
) {
    val motionEnabled = rememberVipiMotionEnabled()
    val voiceDurationMs = attachment.durationMillis ?: 0L
    val attachmentKey = attachment.id.toString()
    val resumeToken = remember(attachment.id) { VoicePlaybackResumeStore.currentDeletionToken() }
    val waveformToken = remember(attachment.id) { VoiceWaveformCache.currentDeletionToken() }
    val initialResumeMs = rememberVoiceResumeMs(vault, attachment.id, voiceDurationMs)
    val waveformScope = rememberCoroutineScope()
    LaunchedEffect(vault, attachmentKey) {
        val activeVault = vault ?: return@LaunchedEffect
        if (VoiceWaveformCache.get(attachmentKey) == null) {
            withContext(Dispatchers.IO) {
                VoiceWaveformCache.readFromVault(activeVault, attachmentKey)
            }
        }
    }
    InlineVoicePlayer(
        voiceDurationMs,
        Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp),
        motionEnabled = motionEnabled,
        initialPositionMs = initialResumeMs,
        autoPlayTrigger = data.autoPlayVoiceTrigger,
        attachmentId = attachmentKey,
        senderName = data.senderName,
        callbacks =
            co.fallsoft.vipi.media.InlineVoicePlayerCallbacks(
                onSaveResumePosition = { posMs, durMs ->
                    vault?.let { activeVault ->
                        runCatching {
                            VoicePlaybackResumeStore.savePosition(
                                vault = activeVault,
                                attachmentId = attachmentKey,
                                positionMs = posMs,
                                durationMs = durMs,
                                startedAtToken = resumeToken,
                            )
                        }
                    }
                },
                onCompleted = { handlers.onVoiceNoteCompleted?.invoke(data.messageId) },
                onAutoPlayConsumed =
                    handlers.onVoiceAutoPlayConsumed?.let { cb -> { cb(data.messageId) } },
                onPlaybackPositionChanged = handlers.onPlaybackPositionChanged,
            ),
    ) {
        val opened = handlers.openMedia(attachment)
        try {
            val pfd = ParcelFileDescriptor.open(opened, ParcelFileDescriptor.MODE_READ_ONLY)
            if (VoiceWaveformCache.get(attachmentKey) == null) {
                // Dup before unlinking temp file so extraction streams real PCM off-main safely.
                val dup = runCatching { pfd.dup() }.getOrNull()
                if (dup != null) {
                    var handedOff = false
                    try {
                        waveformScope.launch(Dispatchers.IO, start = CoroutineStart.ATOMIC) {
                            try {
                                VoiceWaveformCache.extractAndCacheFromDupPfd(
                                    attachmentId = attachmentKey,
                                    dupPfd = dup,
                                    vault = vault,
                                    startedAtToken = waveformToken,
                                )
                            } catch (cancel: kotlinx.coroutines.CancellationException) {
                                throw cancel
                            } catch (err: Throwable) {
                                android.util.Log.w(
                                    "VipiVoice",
                                    "waveform_extract_failed:${err.javaClass.simpleName}",
                                )
                            } finally {
                                co.fallsoft.vipi.core.suspendRunCatching { dup.close() }
                            }
                        }
                        handedOff = true
                    } finally {
                        if (!handedOff) {
                            runCatching { dup.close() }
                        }
                    }
                }
            }
            pfd
        } finally {
            opened.delete()
        }
    }
}

@Composable
private fun VipiPhotoAttachment(
    data: VipiMediaBodyData,
    attachment: AttachmentManifest,
    vault: VaultStore?,
    photoRepository: AttachmentRepository,
    translation: ConversationTranslation?,
    audio: ConversationAutoplay?,
    handlers: VipiMediaBodyHandlers,
) {
    val motionEnabled = rememberVipiMotionEnabled()
    val photoCaption =
        if (data.hasPhotoOnlyPlaceholder) null
        else translation?.state(data.renderId, data.text)?.value?.practiceText ?: data.text
    val photoImmersionAvailable = translation != null && data.targetLanguage.isNotBlank()
    val visionState =
        rememberPhotoVisionOverlayState(
            attachmentId = attachment.id.toString(),
            vault = vault,
            targetLanguage = data.targetLanguage,
            knownLanguage = data.knownLanguage,
            translation = translation,
            audio = audio,
        )
    val textController =
        rememberPhotoTextOverlayController(
            attachmentId = attachment.id.toString(),
            targetLanguage = data.targetLanguage,
            knownLanguage = data.knownLanguage,
            translation = translation,
            audio = audio,
        )
    ConversationPhoto(
        repository = photoRepository,
        attachment = attachment,
        enabled = data.mediaEnabled,
        senderName = data.senderName,
        timestampLabel = data.timestampLabel,
        caption = photoCaption,
        loadThumbnail = { handlers.loadThumbnail(attachment) },
        motionEnabled = motionEnabled,
        motionSpecs = vipiMediaMotionSpecs(motionEnabled),
        viewerHeaderAction = { PhotoVisionHeaderToggle(visionState) },
        viewerSecondaryHeaderAction = {
            if (photoImmersionAvailable) {
                PhotoTextHeaderToggle(textController)
            }
        },
        viewerOverlay = { loadedBitmap, viewportState ->
            val activeOcrBlocks =
                if (photoImmersionAvailable) textController.activeContentBlocks else emptyList()
            val detectedObjects =
                visionState.metadata?.tags.orEmpty().filter { it.kind == PhotoVisionKind.OBJECT }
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
            val splitHandler = handlers.onSplitReceipt
            if (data.mediaEnabled && splitHandler != null) {
                VipiReceiptSplitViewerPill(
                    vault = vault,
                    conversationLanguage = data.targetLanguage,
                    bitmap = loadedBitmap,
                    viewport = viewportState,
                    textController = textController,
                    onSplitReceipt = splitHandler,
                )
            }
        },
    ) {
        handlers.openPhoto(attachment)
    }
}

@Composable
private fun VipiReceiptSplitViewerPill(
    vault: VaultStore?,
    conversationLanguage: String,
    bitmap: Bitmap,
    viewport: PhotoViewportState,
    textController: PhotoTextOverlayController,
    onSplitReceipt: (ParsedReceipt) -> Unit,
) {
    var ownCurrency by remember(vault) { mutableStateOf<String?>(null) }
    LaunchedEffect(vault) {
        ownCurrency =
            withContext(Dispatchers.IO) {
                vault?.let { v ->
                    PeerPaymentProfileStore.readOwnConfig(v)
                        .takeIf { it.revision > 0L }
                        ?.defaultCurrency
                }
            }
    }
    ReceiptSplitViewerPill(
        bitmap = bitmap,
        viewport = viewport,
        textController = textController,
        onSplitReceipt = onSplitReceipt,
        preferredCurrency = ownCurrency,
        conversationLanguage = conversationLanguage,
    )
}

internal data class VoiceCaptionHostSpec(
    val cacheOwnerKey: Any?,
    val attachment: AttachmentManifest,
    val vault: VaultStore?,
    val outgoing: Boolean,
    val elapsedMs: Long,
    val practiceLanguage: String,
    val nativeLanguage: String,
    val translation: ConversationTranslation?,
    val globalShowingMeaning: Boolean,
    val isTrusted: () -> Boolean,
    val gestures: FullMessageGestures? = null,
    val audio: ConversationAutoplay? = null,
    val accessibilityContext: String? = null,
)

@Composable
internal fun VipiVoiceNoteCaptionHost(
    spec: VoiceCaptionHostSpec,
    onCaptionResolved: ((text: String?, renderId: String?) -> Unit)? = null,
    openMedia: suspend () -> File,
) {
    key(spec.cacheOwnerKey, spec.attachment.id) {
        val transcriptController =
            rememberVoiceNoteTranscriptController(
                attachmentId = spec.attachment.id.toString(),
                practiceLanguage = spec.practiceLanguage,
                nativeLanguage = spec.nativeLanguage,
                durationMs = spec.attachment.durationMillis ?: 0L,
                vault = spec.vault,
                isPeerTrusted = spec.isTrusted,
            )
        VoiceNoteCaptionSection(
            controller = transcriptController,
            params =
                VoiceNoteCaptionParams(
                    outgoing = spec.outgoing,
                    elapsedMs = spec.elapsedMs,
                    practiceLanguage = spec.practiceLanguage,
                    nativeLanguage = spec.nativeLanguage,
                    translation = spec.translation,
                    globalShowingMeaning = spec.globalShowingMeaning,
                    instantTranscriptPreview =
                        if (spec.isTrusted()) spec.attachment.transcriptPreview else null,
                    instantTranscriptLang =
                        if (spec.isTrusted()) spec.attachment.transcriptLang else null,
                    gestures = spec.gestures,
                    audio = spec.audio,
                    accessibilityContext = spec.accessibilityContext,
                ),
            onCaptionResolved = onCaptionResolved,
        ) {
            val opened = openMedia()
            try {
                ParcelFileDescriptor.open(opened, ParcelFileDescriptor.MODE_READ_ONLY)
            } finally {
                opened.delete()
            }
        }
    }
}

/** Shared centered lock-shield empty state used by both 1:1 and Group conversations. */
@Composable
internal fun VipiEmptyTimelineCard(
    title: String,
    detail: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background, RoundedCornerShape(20.dp))
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Outlined.Lock, null)
        Text(title, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        Text(
            detail,
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(R.string.chat_gestures_inline_summary),
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** Burst-grouping flags determining outer sender name (top) and avatar (bottom-left) visibility. */
internal data class GroupBurstFlags(
    val showSenderName: Boolean,
    val showSenderAvatar: Boolean,
)

/**
 * Pure burst-grouping helper for incoming group messages (Signal / WhatsApp / iMessage convention):
 * - Name appears OUTSIDE & ABOVE only on the FIRST incoming message of a consecutive sender run.
 * - Avatar appears OUTSIDE bottom-left only on the LAST incoming message of a consecutive sender
 *   run.
 * - Day dividers / digest cards / outgoing messages break runs cleanly.
 */
internal fun computeGroupBurstFlags(
    senderId: UUID,
    isOutgoing: Boolean,
    previousSenderId: UUID?,
    nextSenderId: UUID?,
): GroupBurstFlags {
    if (isOutgoing) return GroupBurstFlags(showSenderName = false, showSenderAvatar = false)
    return GroupBurstFlags(
        showSenderName = previousSenderId != senderId,
        showSenderAvatar = nextSenderId != senderId,
    )
}

internal val GroupGutterAvatarSize = 28.dp
internal val GroupGutterAvatarGap = 8.dp
internal val GroupGutterTotalWidth = GroupGutterAvatarSize + GroupGutterAvatarGap

/**
 * Wraps an incoming group message bubble with Signal / WhatsApp / iMessage outer attribution:
 * - Sender name sits OUTSIDE & ABOVE the bubble (12sp medium, readable per-sender tint), aligned
 *   with the bubble leading edge past the avatar gutter, shown only on the first message in a
 *   burst.
 * - Sender avatar sits OUTSIDE in the left gutter (28dp circle, bottom-aligned with the bubble),
 *   shown only on the last message in a burst; earlier messages reserve an empty spacer of the
 *   exact same width so every incoming bubble's left edge aligns razor-straight.
 * - The bubble interior itself stays 100% pure and identical to 1:1 Chat.
 */
@Composable
internal fun VipiGroupIncomingOuterFrame(
    senderId: UUID,
    senderName: String,
    burst: GroupBurstFlags,
    bubble: @Composable () -> Unit,
) {
    val palette = vipiPalette()
    val slot = ((senderId.mostSignificantBits xor senderId.leastSignificantBits) and 3).toInt()
    val nameTint =
        lerp(palette.secondary, palette.avatars[slot], 0.45f).let {
            lerp(palette.ink, it, 0.55f)
        }
    Column(Modifier.fillMaxWidth()) {
        if (burst.showSenderName) {
            Text(
                text = senderName,
                fontSize = 12.sp,
                lineHeight = 15.sp,
                fontWeight = FontWeight.Medium,
                color = nameTint,
                maxLines = 1,
                modifier =
                    Modifier.padding(start = GroupGutterTotalWidth + 4.dp, bottom = 2.dp)
                        .semantics { heading() },
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
        ) {
            if (burst.showSenderAvatar) {
                ContactAvatar(
                    name = senderName,
                    peer = senderId,
                    diameter = GroupGutterAvatarSize,
                )
            } else {
                Spacer(Modifier.width(GroupGutterAvatarSize))
            }
            Spacer(Modifier.width(GroupGutterAvatarGap))
            Column(Modifier.weight(1f)) { bubble() }
        }
    }
}
