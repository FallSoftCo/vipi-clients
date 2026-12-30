package co.fallsoft.vipi.chat

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.crypto.Utf8ByteBounds
import co.fallsoft.vipi.etiquette.PeerRoutineHint
import co.fallsoft.vipi.immersion.AmbientChromeLocale
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.FullMessageTranslation
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.LiveComposerLensPolicy
import co.fallsoft.vipi.immersion.SpeechNoticeDedupe
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.media.MediaComposer
import co.fallsoft.vipi.media.VoiceComposer
import co.fallsoft.vipi.media.VoiceDrafts
import co.fallsoft.vipi.speech.SpeechPlayback
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.VipiPalettes
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiTextFieldColors
import java.util.UUID

internal data class VipiComposerConfig(
    val conversationKey: Any,
    val text: String,
    val placeholderFallback: String,
    val targetLanguage: String,
    val translation: ConversationTranslation?,
    val lensController: LiveComposerLensController,
    val captionLensController: LiveComposerLensController,
    val speech: SpeechPlayback,
    val inputFocus: FocusRequester,
    val minimumComposerHeight: Dp,
    val composerMaxHeight: Dp,
    val compact: Boolean,
    val enabled: Boolean,
    val canSendText: Boolean,
    val voiceActive: Boolean,
    val voiceEnabled: Boolean,
    val showSend: Boolean,
    val isGroup: Boolean,
    val armedSelection: EtiquetteSendSelection = EtiquetteSendSelection.Standard,
    val peerRoutineHint: PeerRoutineHint? = null,
    val peerTimezoneId: String? = null,
    val plans: CollabPlanSheetState? = null,
)

internal data class VipiComposerMediaConfig(
    val photoRepository: AttachmentRepository?,
    val recipientDisplayName: String,
    val mediaEnabled: Boolean,
    val voiceDrafts: VoiceDrafts?,
    val voiceKey: UUID,
    val leadingGuestSlot: (@Composable () -> Unit)? = null,
)

@Immutable
internal data class VipiComposerActions(
    val onCheckMediaReady: suspend () -> Unit,
    val onSendMedia: suspend (AttachmentManifest, String?, () -> Unit) -> Unit,
    val onMediaError: (Exception) -> Unit,
    val onTextChange: (String) -> Unit,
    val onRejectedTextChange: () -> Unit,
    val onFocusChange: (Boolean) -> Unit,
    val onVoiceActiveChange: (Boolean) -> Unit,
    val onBeforeSpeak: () -> Unit,
    val onSend: (FullMessageTranslation?, EtiquetteSendSelection) -> Unit,
    val onOpenTabSplit: (() -> Unit)? = null,
)

/**
 * Shared composer input + mic/send morph dock used identically by BOTH 1:1 and Group conversations.
 * Zero forked composer widgets: text lens, `Utf8ByteBounds` guard, `MediaComposer`,
 * `TabSplitAttachMenuButton`, `VoiceComposer`, and `EtiquetteSendButton` all live here.
 */
@Composable
internal fun VipiComposerDock(
    config: VipiComposerConfig,
    media: VipiComposerMediaConfig,
    actions: VipiComposerActions,
) {
    val motionEnabled = rememberVipiMotionEnabled()
    var wasVoiceActive by remember(config.conversationKey) { mutableStateOf(false) }
    val pinnedTeleprompter = config.lensController.pinnedTeleprompter
    val canStartTeleprompter =
        media.voiceDrafts != null &&
            config.enabled &&
            media.mediaEnabled &&
            media.leadingGuestSlot == null
    SideEffect {
        config.lensController.onStartVoiceTeleprompter =
            if (canStartTeleprompter) {
                {
                    if (config.lensController.pinCurrentPreviewForVoiceTeleprompter() != null) {
                        config.speech.stop()
                        media.voiceDrafts?.requestHandsFree(media.voiceKey)
                    }
                }
            } else null
    }
    LaunchedEffect(config.voiceActive) {
        if (wasVoiceActive && !config.voiceActive) {
            config.lensController.dismissVoiceTeleprompter()
        }
        wasVoiceActive = config.voiceActive
    }
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .animateContentSize(VipiMotion.snappyIntSize(motionEnabled))
                .padding(horizontal = 12.dp, vertical = if (config.compact) 0.dp else 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (
            config.voiceActive &&
                pinnedTeleprompter != null &&
                !pinnedTeleprompter.isReverseMeaningCheck &&
                LiveComposerLensPolicy.shouldPinVoiceTeleprompter(
                    lensVisible = true,
                    holdingVoiceCapture = config.voiceActive,
                    direction = LiveComposerLensPolicy.LensDirection.FORWARD_TO_TARGET,
                )
        ) {
            VoiceTeleprompterBanner(
                snapshot = pinnedTeleprompter,
                onDismiss = { config.lensController.dismissVoiceTeleprompter() },
            )
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!config.voiceActive) {
                VipiComposerLeadingRow(config, media, actions)
                LiveComposerLensInput(
                    text = config.text,
                    onTextChange = actions.onTextChange,
                    controller = config.lensController,
                    speech = config.speech,
                    speechTarget = config.targetLanguage,
                    modifier =
                        Modifier.weight(1f)
                            .focusRequester(config.inputFocus)
                            .heightIn(
                                min = config.minimumComposerHeight,
                                max = config.composerMaxHeight,
                            )
                            .onFocusChanged { actions.onFocusChange(it.isFocused) }
                            .testTag("message-input"),
                    conversationKey = config.conversationKey,
                    canAcceptText = { candidate ->
                        !Utf8ByteBounds.exceeds(candidate, ConversationHistory.MAX_DRAFT_BYTES)
                    },
                    onRejectedTextChange = actions.onRejectedTextChange,
                    onBeforeSpeak = actions.onBeforeSpeak,
                    enabled = config.enabled,
                    placeholder = {
                        val composerHint =
                            remember(
                                config.targetLanguage,
                                config.translation?.mode,
                                config.placeholderFallback,
                            ) {
                                AmbientChromeLocale.resolveComposerPlaceholder(
                                    targetLanguage = config.targetLanguage,
                                    isDeepMode =
                                        config.translation?.mode == ImmersionMode.FULL_MESSAGES,
                                    fallback = config.placeholderFallback,
                                )
                            }
                        Text(composerHint)
                    },
                    textStyle =
                        MaterialTheme.typography.bodyLarge.copy(
                            textDirection = TextDirection.Content
                        ),
                    maxLines = 6,
                    shape = RoundedCornerShape(24.dp),
                    colors = vipiTextFieldColors(),
                )
            }
            VipiComposerTrailingMorph(
                config = config,
                media = media,
                actions = actions,
                motionEnabled = motionEnabled,
            )
        }
    }
}

@Composable
private fun VipiComposerLeadingRow(
    config: VipiComposerConfig,
    media: VipiComposerMediaConfig,
    actions: VipiComposerActions,
) {
    val guestSlot = media.leadingGuestSlot
    if (guestSlot != null) {
        guestSlot()
        return
    }
    val openSplit = actions.onOpenTabSplit
    if (openSplit != null) {
        TabSplitAttachMenuButton(
            enabled = config.enabled,
            onSplitTab = openSplit,
            onPlanTrip = config.plans?.let { p -> { p.showCreateTrip = true } },
            onSharedChecklist = config.plans?.let { p -> { p.showCreateChecklist = true } },
            onFindATime = config.plans?.let { p -> { p.showCreateAvailability = true } },
        )
    }
    val repo = media.photoRepository ?: return
    androidx.compose.runtime.key(config.conversationKey, repo) {
        MediaComposer(
            repo,
            media.recipientDisplayName,
            config.text,
            media.mediaEnabled,
            checkPeer = actions.onCheckMediaReady,
            send = { manifest, editedCaption, committed ->
                val preparedCaption =
                    config.captionLensController.consumePreparedForSend(editedCaption)
                if (preparedCaption != null) {
                    config.translation?.stagePreparedTranslation(editedCaption, preparedCaption)
                }
                actions.onSendMedia(manifest, editedCaption, committed)
            },
            onError = actions.onMediaError,
            captionInput = { caption, onCaptionChange, captionEnabled, mod ->
                VipiMediaCaptionInput(
                    caption = caption,
                    onCaptionChange = onCaptionChange,
                    enabled = captionEnabled,
                    modifier = mod,
                    conversationKey = Pair(config.conversationKey, "media-caption"),
                    controller = config.captionLensController,
                    speech = config.speech,
                    speechTarget = config.targetLanguage,
                    onBeforeSpeak = actions.onBeforeSpeak,
                )
            },
        )
    }
}

@Composable
private fun VipiComposerTrailingMorph(
    config: VipiComposerConfig,
    media: VipiComposerMediaConfig,
    actions: VipiComposerActions,
    motionEnabled: Boolean,
) {
    val teleprompterArmed = config.lensController.pinnedTeleprompter != null
    val effectiveShowSend = config.showSend && !teleprompterArmed
    AnimatedContent(
        targetState = effectiveShowSend,
        modifier = if (config.voiceActive) Modifier.fillMaxWidth() else Modifier,
        transitionSpec = {
            if (!motionEnabled) {
                    fadeIn(VipiMotion.ReducedFade) togetherWith fadeOut(VipiMotion.ReducedFade)
                } else {
                    (scaleIn(VipiMotion.bouncyMicroSpec(true), initialScale = 0.72f) +
                            fadeIn(VipiMotion.InkCrossfade))
                        .togetherWith(
                            scaleOut(VipiMotion.exitFastSpec(true), targetScale = 0.72f) +
                                fadeOut(VipiMotion.InkCrossfade)
                        )
                }
                .using(SizeTransform(clip = false))
        },
        label = "composer-mic-send-morph",
    ) { sendVisible ->
        val morphRotation by
            transition.animateFloat(
                transitionSpec = { VipiMotion.bouncyMicroSpec(motionEnabled) },
                label = "mic-send-rotation",
            ) { stage ->
                when (stage) {
                    EnterExitState.PreEnter -> if (sendVisible) -45f else 45f
                    EnterExitState.Visible -> 0f
                    EnterExitState.PostExit -> if (sendVisible) 45f else -45f
                }
            }
        if (sendVisible) {
            EtiquetteSendButton(
                enabled = config.canSendText,
                armedSelection = config.armedSelection,
                rotationZ = if (motionEnabled) morphRotation else 0f,
                isGroup = config.isGroup,
                peerRoutineHint = config.peerRoutineHint,
                peerTimezoneId = config.peerTimezoneId,
                onSend = { selection ->
                    val prepared = config.lensController.consumePreparedForSend(config.text)
                    actions.onSend(prepared, selection)
                },
            )
        } else if (media.voiceDrafts != null) {
            androidx.compose.runtime.key(media.voiceDrafts, media.voiceKey) {
                Box(
                    Modifier.graphicsLayer {
                        rotationZ = if (motionEnabled && !config.voiceActive) morphRotation else 0f
                    }
                ) {
                    val transcriptLanguages =
                        remember(config.targetLanguage, config.translation?.source) {
                            listOfNotNull(
                                    config.targetLanguage,
                                    config.translation?.source,
                                    java.util.Locale.getDefault().language,
                                )
                                .filter { it.isNotBlank() }
                        }
                    VoiceComposer(
                        media.voiceDrafts,
                        media.voiceKey,
                        config.voiceEnabled || (teleprompterArmed && media.mediaEnabled),
                        checkPeer = actions.onCheckMediaReady,
                        send = { manifest, committed ->
                            val teleprompter = config.lensController.pinnedTeleprompter
                            actions.onSendMedia(manifest, null) {
                                if (teleprompter != null) {
                                    config.translation?.recordProducedOutgoing(
                                        sourceId = "voice:${manifest.id}",
                                        text = teleprompter.targetText,
                                    )
                                    config.lensController.dismissVoiceTeleprompter()
                                    actions.onTextChange("")
                                }
                                committed()
                            }
                        },
                        onActive = actions.onVoiceActiveChange,
                        onError = actions.onMediaError,
                        motionEnabled = motionEnabled,
                        motionSpecs = vipiMediaMotionSpecs(motionEnabled),
                        haptics = remember { vipiVoiceRecorderHaptics() },
                        transcriptLanguages = transcriptLanguages,
                    )
                }
            }
        }
    }
}

@Composable
internal fun VipiMediaCaptionInput(
    caption: String,
    onCaptionChange: (String) -> Unit,
    enabled: Boolean,
    modifier: Modifier,
    conversationKey: Any,
    controller: LiveComposerLensController,
    speech: SpeechPlayback,
    speechTarget: String,
    onBeforeSpeak: () -> Unit,
) {
    LiveComposerLensInput(
        text = caption,
        onTextChange = onCaptionChange,
        controller = controller,
        speech = speech,
        speechTarget = speechTarget,
        modifier = modifier,
        conversationKey = conversationKey,
        onBeforeSpeak = onBeforeSpeak,
        enabled = enabled,
        placeholder = {
            Text(
                stringResource(R.string.media_caption_hint),
                color = Color.White.copy(alpha = 0.65f),
            )
        },
        maxLines = 4,
        shape = RoundedCornerShape(24.dp),
        colors =
            OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                cursorColor = Color.White,
                focusedContainerColor = Color(0xFF1F2429).copy(alpha = 0.9f),
                unfocusedContainerColor = Color(0xFF1F2429).copy(alpha = 0.85f),
                focusedBorderColor = Color.White.copy(alpha = 0.35f),
                unfocusedBorderColor = Color.White.copy(alpha = 0.18f),
            ),
        practiceInkColor = VipiPalettes.Dark.practiceInk,
        practiceTintColor = VipiPalettes.Dark.practiceFill,
        highlightFillColor = VipiPalettes.Dark.practiceFill.copy(alpha = 0.72f),
        speakerActiveColor = VipiPalettes.Dark.action,
    )
}

@Composable
internal fun VipiComposerLengthNotice(rejectedDraftEdit: Boolean, messageTooLong: Boolean) {
    if (rejectedDraftEdit || messageTooLong) {
        Text(
            stringResource(
                if (rejectedDraftEdit) R.string.draft_edit_too_large
                else R.string.bot_message_too_long
            ),
            color = MaterialTheme.colorScheme.error,
            fontSize = 14.sp,
            modifier = Modifier.padding(horizontal = 18.dp).testTag("message-length-notice"),
        )
    }
}

@Composable
internal fun VipiSpeechStatusNotice(
    speech: SpeechPlayback,
    showVoiceHelp: Boolean,
    bubbleFailures: Collection<String>,
    compact: Boolean,
    imeVisible: Boolean = false,
) {
    if (imeVisible) return
    SpeechNoticeDedupe.standaloneComposerError(
            speechState = speech.state,
            speechError = speech.error,
            showVoiceHelp = showVoiceHelp,
            bubbleFailures = bubbleFailures,
        )
        ?.let {
            Text(
                it,
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier =
                    Modifier.padding(horizontal = 18.dp, vertical = if (compact) 0.dp else 8.dp),
            )
        }
}
