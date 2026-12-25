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
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.auth.effectiveGuestOutboundCount
import co.fallsoft.vipi.auth.shouldShowGuestCapCard
import co.fallsoft.vipi.crypto.Utf8ByteBounds
import co.fallsoft.vipi.immersion.AmbientChromeLocale
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.ConversationVoiceUpgradeBanner
import co.fallsoft.vipi.immersion.FullMessageTranslation
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.PracticeLanguageSwitcher
import co.fallsoft.vipi.immersion.SpeechNoticeDedupe
import co.fallsoft.vipi.immersion.SpeechPreparationHelp
import co.fallsoft.vipi.immersion.shouldShowSpeechPreparationHelp
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.media.MediaComposer
import co.fallsoft.vipi.media.VoiceComposer
import co.fallsoft.vipi.notifications.ReplyNotificationCard
import co.fallsoft.vipi.notifications.ReplyNotificationEducation
import co.fallsoft.vipi.speech.SpeechPlayback
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.VipiPalettes
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiTextFieldColors
import java.util.UUID

internal data class FriendComposerContext(
    val chat: ChatSession,
    val peer: UUID,
    val photoOwner: UUID?,
    val photoRepository: AttachmentRepository?,
    val source: String,
    val target: String,
    val translation: ConversationTranslation?,
    val switcher: PracticeLanguageSwitcher,
    val speech: SpeechPlayback,
    val warmups: Map<String, String>,
    val draftActions: MessageActionDraft,
    val author: (UUID) -> String,
)

internal data class FriendComposerState(
    val text: String,
    val loaded: Boolean,
    val blocked: Boolean,
    val blockBusy: Boolean,
    val isMessageRequest: Boolean = false,
    val requestDialogs: MessageRequestDialogState? = null,
    val voiceActive: Boolean,
    val rejectedDraftEdit: Boolean,
    val messageTooLong: Boolean,
    val showVoiceHelp: Boolean,
    val downloadsEnabled: Boolean = true,
    val error: String?,
    val bubbleFailures: Collection<String> = emptyList(),
    val localGuestOutgoingCount: Int = 0,
    val showAddDeveloperPrompt: Boolean = false,
    val addDeveloperBusy: Boolean = false,
    val addDeveloperError: String? = null,
)

internal data class FriendComposerLayout(
    val compact: Boolean,
    val footerMaxHeight: Dp,
    val minimumComposerHeight: Dp,
    val composerMaxHeight: Dp,
    val composerStatusScroll: ScrollState,
    val inputFocus: FocusRequester,
)

@Immutable
internal data class FriendComposerInputActions(
    val onTextChange: (String) -> Unit,
    val onVoiceActiveChange: (Boolean) -> Unit,
    val onRejectedDraftEditChange: (Boolean) -> Unit,
    val onErrorChange: (String?) -> Unit,
    val onComposingChange: (Boolean) -> Unit,
    val sendMedia: suspend (AttachmentManifest, String?, () -> Unit) -> Unit,
    val onSendText: (FullMessageTranslation?, EtiquetteSendSelection) -> Unit,
)

internal val DEFAULT_GUEST_NOOP: () -> Unit = {}

private fun mergeComposerGuestHooks(
    state: FriendComposerState,
    navActions: FriendComposerNavActions,
    guestHooks: FriendConversationGuestHooks,
): Pair<FriendComposerState, FriendComposerNavActions> {
    val mergedState =
        state.copy(
            showAddDeveloperPrompt =
                state.showAddDeveloperPrompt || guestHooks.showAddDeveloperPrompt,
            addDeveloperBusy = state.addDeveloperBusy || guestHooks.addDeveloperBusy,
            addDeveloperError = state.addDeveloperError ?: guestHooks.addDeveloperError,
        )
    val mergedNav =
        navActions.copy(
            onRequestGuestClaim =
                if (navActions.onRequestGuestClaim !== DEFAULT_GUEST_NOOP)
                    navActions.onRequestGuestClaim
                else guestHooks.onRequestGuestClaim,
            onGuestStartFresh =
                if (navActions.onGuestStartFresh !== DEFAULT_GUEST_NOOP)
                    navActions.onGuestStartFresh
                else guestHooks.onGuestStartFresh,
            onGuestExpiredSignIn =
                if (navActions.onGuestExpiredSignIn !== DEFAULT_GUEST_NOOP)
                    navActions.onGuestExpiredSignIn
                else guestHooks.onGuestExpiredSignIn,
            onAddDeveloper =
                if (navActions.onAddDeveloper !== DEFAULT_GUEST_NOOP) navActions.onAddDeveloper
                else guestHooks.onAddDeveloper,
            onSkipAddDeveloper =
                if (navActions.onSkipAddDeveloper !== DEFAULT_GUEST_NOOP)
                    navActions.onSkipAddDeveloper
                else guestHooks.onSkipAddDeveloper,
        )
    return mergedState to mergedNav
}

@Immutable
internal data class FriendComposerNavActions(
    val onNotificationPermission: () -> Unit,
    val onAcceptRequest: () -> Unit = {},
    val onConfirmBlock: () -> Unit,
    val onShowSecurityNumber: () -> Unit,
    val onBack: () -> Unit,
    val onBeforeSpeak: () -> Unit = {},
    val onOpenTabSplit: (() -> Unit)? = null,
    val onRequestGuestClaim: () -> Unit = DEFAULT_GUEST_NOOP,
    val onGuestStartFresh: () -> Unit = DEFAULT_GUEST_NOOP,
    val onGuestExpiredSignIn: () -> Unit = DEFAULT_GUEST_NOOP,
    val onAddDeveloper: () -> Unit = DEFAULT_GUEST_NOOP,
    val onSkipAddDeveloper: () -> Unit = DEFAULT_GUEST_NOOP,
)

@Composable
internal fun FriendConversationComposer(
    composerContext: FriendComposerContext,
    state: FriendComposerState,
    layout: FriendComposerLayout,
    inputActions: FriendComposerInputActions,
    navActions: FriendComposerNavActions,
    notificationEducation: ReplyNotificationEducation?,
    plans: CollabPlanSheetState? = null,
) {
    val chat = composerContext.chat
    val peer = composerContext.peer
    val photoOwner = composerContext.photoOwner
    val photoRepository = composerContext.photoRepository
    val source = composerContext.source
    val target = composerContext.target
    val translation = composerContext.translation
    val switcher = composerContext.switcher
    val speech = composerContext.speech
    val warmups = composerContext.warmups
    val draftActions = composerContext.draftActions
    val author = composerContext.author
    val text = state.text
    val loaded = state.loaded
    val blocked = state.blocked
    val blockBusy = state.blockBusy
    val isMessageRequest = state.isMessageRequest
    val requestDialogs = state.requestDialogs
    val voiceActive = state.voiceActive
    val rejectedDraftEdit = state.rejectedDraftEdit
    val messageTooLong = state.messageTooLong
    val showVoiceHelp = state.showVoiceHelp
    val downloadsEnabled = state.downloadsEnabled
    val error = state.error
    val compact = layout.compact
    val footerMaxHeight = layout.footerMaxHeight
    val minimumComposerHeight = layout.minimumComposerHeight
    val composerMaxHeight = layout.composerMaxHeight
    val composerStatusScroll = layout.composerStatusScroll
    val inputFocus = layout.inputFocus
    val onTextChange = inputActions.onTextChange
    val onVoiceActiveChange = inputActions.onVoiceActiveChange
    val onRejectedDraftEditChange = inputActions.onRejectedDraftEditChange
    val onErrorChange = inputActions.onErrorChange
    val onComposingChange = inputActions.onComposingChange
    val sendMedia = inputActions.sendMedia
    val onSendText = inputActions.onSendText
    val onNotificationPermission = navActions.onNotificationPermission
    val onAcceptRequest = navActions.onAcceptRequest
    val onConfirmBlock = navActions.onConfirmBlock
    val onShowSecurityNumber = navActions.onShowSecurityNumber
    val onBack = navActions.onBack
    val onBeforeSpeak = navActions.onBeforeSpeak
    val (effectiveState, effectiveNav) =
        mergeComposerGuestHooks(state, navActions, LocalFriendConversationGuestHooks.current)
    val onOpenTabSplit = effectiveNav.onOpenTabSplit
    val showGuestCap =
        shouldShowGuestCapCard(
            isGuest = chat.isGuest,
            serverCount = chat.guestOutboundCount,
            localNonFailedOutgoingCount = state.localGuestOutgoingCount,
            cap = chat.guestOutboundCap,
            serverCapReached = chat.guestCapReached,
        )
    val guestMeterCount =
        effectiveGuestOutboundCount(
            serverCount = chat.guestOutboundCount,
            localNonFailedOutgoingCount = state.localGuestOutgoingCount,
            cap = chat.guestOutboundCap,
        )
    val context = LocalContext.current
    val motionEnabled = rememberVipiMotionEnabled()
    var armedSelection by
        remember(peer) { mutableStateOf<EtiquetteSendSelection>(EtiquetteSendSelection.Standard) }
    val peerName = chat.name(peer)
    val peerRoutineHint =
        remember(chat.revision, peer, blocked, isMessageRequest, chat.isGuest) {
            if (!blocked && !isMessageRequest && !chat.isGuest) chat.peerRoutineHint(peer) else null
        }
    val peerTimezoneId =
        remember(chat.revision, peer, blocked, isMessageRequest, chat.isGuest) {
            if (!blocked && !isMessageRequest && !chat.isGuest) chat.peerTimezoneHint(peer)?.tz
            else null
        }
    val peerWhisper =
        rememberPeerWhisperPill(
            chat = chat,
            peer = peer,
            peerName = peerName,
            enabled = !blocked && !isMessageRequest && !chat.isGuest,
        )
    val canSendText =
        loaded &&
            chat.ready &&
            peer !in chat.peersNeedingRecovery &&
            text.isNotBlank() &&
            !messageTooLong
    val lensController =
        rememberLiveComposerLensController(conversationKey = peer, translation = translation)
    val captionLensController =
        rememberLiveComposerLensController(
            conversationKey = Pair(peer, "media-caption"),
            translation = translation,
        )
    val autoLinksEnabled = rememberAutoLinksEnabled(chat.streakVault, chat.revision)
    DisposableEffect(chat, peer) {
        val listener: (Exception) -> Unit = {
            onErrorChange(context.getString(R.string.chat_draft_save_failed))
        }
        chat.registerDraftErrorListener(peer, listener)
        onDispose { chat.unregisterDraftErrorListener(peer, listener) }
    }
    // Scaffold measures bars independently. Keep the complete footer
    // below the measured toolbar, even with a multiline draft and IME.
    Column(
        Modifier.heightIn(max = footerMaxHeight)
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(ConversationWindowInsets.horizontalContent())
            .navigationBarsPadding()
            .imePadding()
    ) {
        Column(
            Modifier.fillMaxWidth().weight(1f, fill = false).verticalScroll(composerStatusScroll)
        ) {
            if (!blocked && !isMessageRequest && !voiceActive) {
                val original = rememberDirectQuoteTarget(chat, peer, draftActions.features.reply)
                val shown = original?.let {
                    translation?.state(it.id.toString(), it.text)?.value?.practiceText ?: it.text
                }
                ActionComposer(draftActions, text, autoLinksEnabled, author, shown)
            }
            if (
                shouldOfferDirectReplyNotificationPrompt(
                    blocked,
                    isMessageRequest,
                    chat.isGuest,
                ) && notificationEducation != null
            )
                ReplyNotificationCard(
                    notificationEducation,
                    chat.notificationPreviews,
                    onNotificationPermission,
                )
            if (rejectedDraftEdit || messageTooLong)
                Text(
                    stringResource(
                        if (rejectedDraftEdit) R.string.draft_edit_too_large
                        else R.string.bot_message_too_long
                    ),
                    color = MaterialTheme.colorScheme.error,
                    fontSize = 14.sp,
                    modifier =
                        Modifier.padding(horizontal = 18.dp).testTag("message-length-notice"),
                )
            switcher.downloadingNames?.let { names ->
                Row(
                    Modifier.padding(horizontal = 18.dp, vertical = if (compact) 2.dp else 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                    Text(
                        stringResource(R.string.downloading_named_languages, names),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            switcher.errorNotice?.let { notice ->
                TextButton(
                    onClick = {
                        switcher.requestModels(
                            setOf(source, target) + translation?.missingInputLanguages.orEmpty()
                        )
                    }
                ) {
                    Text(notice, color = MaterialTheme.colorScheme.error)
                }
            }
            if (
                translation?.preparationFailed == true &&
                    switcher.downloadingNames == null &&
                    switcher.errorNotice == null
            )
                TextButton(
                    onClick = {
                        switcher.requestModels(
                            setOf(source, target) + translation.missingInputLanguages
                        )
                    }
                ) {
                    Text(stringResource(R.string.lookup_download))
                }
            ConversationVoiceUpgradeBanner(target, speech, compact, downloadsEnabled)
            FriendSpeechPreparationBanner(target, downloadsEnabled, speech, showVoiceHelp, warmups)
            FriendSpeechStatusNotice(speech, showVoiceHelp, state.bubbleFailures, compact)
            // A failed security check must not hide the current connection or
            // persistence explanation. Keep distinct actionable errors clearly
            // visible in error color without transient background noise.
            listOfNotNull(chat.notice, chat.peerNotice(peer), error).distinct().forEach {
                Text(
                    it,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.error,
                    modifier =
                        Modifier.padding(
                            horizontal = 18.dp,
                            vertical = if (compact) 0.dp else 8.dp,
                        ),
                )
            }
            if (chat.needsDeviceRecovery)
                TextButton(onClick = onBack, modifier = Modifier.padding(horizontal = 8.dp)) {
                    Text(stringResource(R.string.device_recovery_connect_action))
                }
            if (peer in chat.peersNeedingRecovery)
                TextButton(
                    onClick = onShowSecurityNumber,
                    modifier = Modifier.padding(horizontal = 8.dp),
                ) {
                    Text(stringResource(R.string.security_review_changed_action))
                }
        }
        FriendComposerGuestHeader(
            chat = chat,
            state = effectiveState,
            guestMeterCount = guestMeterCount,
            navActions = effectiveNav,
        )
        if (chat.guestExpired || showGuestCap) {
            return@Column
        }
        if (blocked)
            Row(
                Modifier.fillMaxWidth().padding(16.dp).testTag("conversation-blocked"),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.chat_blocked_banner), fontSize = 14.sp)
                TextButton(onClick = onConfirmBlock, enabled = !blockBusy) {
                    Text(stringResource(R.string.chat_unblock_action))
                }
            }
        else if (isMessageRequest)
            MessageRequestDecisionBar(
                name = chat.name(peer),
                busy = blockBusy || requestDialogs?.busy == true,
                onAccept = onAcceptRequest,
                onDelete = { requestDialogs?.confirmDeleteRequest = true },
                onBlock = { requestDialogs?.confirmBlockRequest = true },
            )
        else {
            if (!voiceActive && !chat.isGuest) {
                PeerQuietHoursWhisperPill(
                    whisper = peerWhisper,
                    peerName = peerName,
                    hasDraftText = text.isNotBlank(),
                    canSendNow = canSendText,
                    armedSelection = armedSelection,
                    onHoldUntil = { holdUntilMs ->
                        val selection =
                            EtiquetteSendSelection.Deferred(
                                co.fallsoft.vipi.etiquette.EtiquettePayload(
                                    mode = co.fallsoft.vipi.etiquette.EtiquetteMode.DEFER,
                                    bucket = co.fallsoft.vipi.etiquette.EtiquetteBucket.NEXT_OPEN,
                                    deliverAlertAtMs = holdUntilMs,
                                    targetTz = peerRoutineHint?.tz ?: peerTimezoneId,
                                )
                            )
                        if (text.isNotBlank() && canSendText) {
                            val prepared = lensController.consumePreparedForSend(text)
                            armedSelection = EtiquetteSendSelection.Standard
                            onSendText(prepared, selection)
                        } else {
                            armedSelection = selection
                        }
                    },
                    onSendQuietlyNow = {
                        if (text.isNotBlank() && canSendText) {
                            val prepared = lensController.consumePreparedForSend(text)
                            armedSelection = EtiquetteSendSelection.Standard
                            onSendText(prepared, EtiquetteSendSelection.SilentNow)
                        } else {
                            armedSelection = EtiquetteSendSelection.SilentNow
                        }
                    },
                    onClearArmed = { armedSelection = EtiquetteSendSelection.Standard },
                    motionEnabled = motionEnabled,
                )
            }
            Row(
                Modifier.fillMaxWidth()
                    .animateContentSize(VipiMotion.snappyIntSize(motionEnabled))
                    .padding(horizontal = 12.dp, vertical = if (compact) 0.dp else 8.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!voiceActive) {
                    FriendComposerLeadingAttachments(
                        composerContext = composerContext,
                        state = effectiveState,
                        captionLensController = captionLensController,
                        inputActions = inputActions,
                        navActions = effectiveNav,
                        plans = plans,
                    )
                    LiveComposerLensInput(
                        text = text,
                        onTextChange = { value ->
                            if (!loaded) return@LiveComposerLensInput
                            if (value != text) onRejectedDraftEditChange(false)
                            if (value != text) chat.composerActivity(peer, value.isNotBlank())
                            onTextChange(value)
                            chat.scheduleSaveCompose(value, peer)
                        },
                        controller = lensController,
                        speech = speech,
                        speechTarget = target,
                        modifier =
                            Modifier.weight(1f)
                                .focusRequester(inputFocus)
                                .heightIn(min = minimumComposerHeight, max = composerMaxHeight)
                                .onFocusChanged { onComposingChange(it.isFocused) }
                                .testTag("message-input"),
                        conversationKey = peer,
                        canAcceptText = { candidate ->
                            !Utf8ByteBounds.exceeds(candidate, ConversationHistory.MAX_DRAFT_BYTES)
                        },
                        onRejectedTextChange = { onRejectedDraftEditChange(true) },
                        onBeforeSpeak = onBeforeSpeak,
                        enabled = loaded,
                        placeholder = {
                            val fallbackHint = stringResource(R.string.message_hint)
                            val composerHint =
                                remember(target, translation?.mode, fallbackHint) {
                                    AmbientChromeLocale.resolveComposerPlaceholder(
                                        targetLanguage = target,
                                        isDeepMode =
                                            translation?.mode == ImmersionMode.FULL_MESSAGES,
                                        fallback = fallbackHint,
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
                val showSend =
                    chat.isGuest || (!voiceActive && (text.isNotBlank() || photoRepository == null))
                AnimatedContent(
                    targetState = showSend,
                    modifier = if (voiceActive) Modifier.fillMaxWidth() else Modifier,
                    transitionSpec = {
                        if (!motionEnabled) {
                                fadeIn(VipiMotion.ReducedFade) togetherWith
                                    fadeOut(VipiMotion.ReducedFade)
                            } else {
                                (scaleIn(VipiMotion.bouncyMicroSpec(true), initialScale = 0.72f) +
                                        fadeIn(VipiMotion.InkCrossfade))
                                    .togetherWith(
                                        scaleOut(
                                            VipiMotion.exitFastSpec(true),
                                            targetScale = 0.72f,
                                        ) + fadeOut(VipiMotion.InkCrossfade)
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
                            enabled = canSendText,
                            armedSelection = armedSelection,
                            rotationZ = if (motionEnabled) morphRotation else 0f,
                            isGroup = false,
                            peerRoutineHint = peerRoutineHint,
                            peerTimezoneId = peerTimezoneId,
                            onSend = { selection ->
                                val prepared = lensController.consumePreparedForSend(text)
                                armedSelection = EtiquetteSendSelection.Standard
                                onSendText(prepared, selection)
                            },
                        )
                    } else if (photoRepository != null) {
                        key(chat, photoOwner, peer) {
                            androidx.compose.foundation.layout.Box(
                                Modifier.graphicsLayer {
                                    rotationZ =
                                        if (motionEnabled && !voiceActive) morphRotation else 0f
                                }
                            ) {
                                VoiceComposer(
                                    requireNotNull(chat.voiceDrafts),
                                    peer,
                                    !showSend &&
                                        loaded &&
                                        chat.ready &&
                                        peer !in chat.peersNeedingRecovery &&
                                        !chat.needsReauthentication,
                                    checkPeer = { chat.requirePeerMedia(peer) },
                                    send = { manifest, committed ->
                                        sendMedia(manifest, null, committed)
                                    },
                                    onActive = onVoiceActiveChange,
                                    onError = {
                                        onErrorChange(ChatSession.explanation(context, it))
                                    },
                                    motionEnabled = motionEnabled,
                                    motionSpecs = vipiMediaMotionSpecs(motionEnabled),
                                    haptics = remember { vipiVoiceRecorderHaptics() },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FriendComposerGuestHeader(
    chat: ChatSession,
    state: FriendComposerState,
    guestMeterCount: Int,
    navActions: FriendComposerNavActions,
) {
    if (state.showAddDeveloperPrompt) {
        GuestAddDeveloperCard(
            busy = state.addDeveloperBusy,
            errorMessage = state.addDeveloperError,
            onAdd = navActions.onAddDeveloper,
            onSkip = navActions.onSkipAddDeveloper,
        )
    }
    if (chat.guestExpired) {
        GuestExpiredRecoveryCard(
            onStartFresh = navActions.onGuestStartFresh,
            onSignIn = navActions.onGuestExpiredSignIn,
        )
    } else if (
        shouldShowGuestCapCard(
            isGuest = chat.isGuest,
            serverCount = chat.guestOutboundCount,
            localNonFailedOutgoingCount = state.localGuestOutgoingCount,
            cap = chat.guestOutboundCap,
            serverCapReached = chat.guestCapReached,
        )
    ) {
        GuestCapReachedCard(
            cap = chat.guestOutboundCap,
            onSaveAccount = navActions.onRequestGuestClaim,
        )
    } else if (chat.isGuest) {
        GuestMessageMeterStrip(
            count = guestMeterCount,
            cap = chat.guestOutboundCap,
            onSaveAccount = navActions.onRequestGuestClaim,
        )
    }
}

@Composable
private fun FriendComposerLeadingAttachments(
    composerContext: FriendComposerContext,
    state: FriendComposerState,
    captionLensController: LiveComposerLensController,
    inputActions: FriendComposerInputActions,
    navActions: FriendComposerNavActions,
    plans: CollabPlanSheetState?,
) {
    val chat = composerContext.chat
    if (chat.isGuest) {
        GuestRestrictedAttachButton(onClaim = navActions.onRequestGuestClaim)
        return
    }
    val context = LocalContext.current
    val peer = composerContext.peer
    val photoRepository = composerContext.photoRepository
    val onOpenTabSplit = navActions.onOpenTabSplit
    if (onOpenTabSplit != null) {
        TabSplitAttachMenuButton(
            enabled = state.loaded && chat.ready && peer !in chat.peersNeedingRecovery,
            onSplitTab = onOpenTabSplit,
            onPlanTrip = plans?.let { p -> { p.showCreateTrip = true } },
            onSharedChecklist = plans?.let { p -> { p.showCreateChecklist = true } },
            onFindATime = plans?.let { p -> { p.showCreateAvailability = true } },
        )
    }
    if (photoRepository != null) {
        key(chat, composerContext.photoOwner, peer) {
            MediaComposer(
                photoRepository,
                chat.name(peer),
                state.text,
                state.loaded &&
                    chat.ready &&
                    peer !in chat.peersNeedingRecovery &&
                    !state.messageTooLong,
                checkPeer = { chat.requirePeerMedia(peer) },
                send = { manifest, editedCaption, committed ->
                    val preparedCaption =
                        captionLensController.consumePreparedForSend(editedCaption)
                    if (preparedCaption != null) {
                        composerContext.translation?.stagePreparedTranslation(
                            editedCaption,
                            preparedCaption,
                        )
                    }
                    inputActions.sendMedia(manifest, editedCaption, committed)
                },
                onError = { inputActions.onErrorChange(ChatSession.explanation(context, it)) },
                captionInput = { caption, onCaptionChange, captionEnabled, captionModifier ->
                    LiveComposerLensInput(
                        text = caption,
                        onTextChange = onCaptionChange,
                        controller = captionLensController,
                        speech = composerContext.speech,
                        speechTarget = composerContext.target,
                        modifier = captionModifier,
                        conversationKey = Pair(peer, "media-caption"),
                        onBeforeSpeak = navActions.onBeforeSpeak,
                        enabled = captionEnabled,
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
                },
            )
        }
    }
}

@Composable
private fun FriendSpeechPreparationBanner(
    target: String,
    downloadsEnabled: Boolean,
    speech: SpeechPlayback,
    showVoiceHelp: Boolean,
    warmups: Map<String, String>,
) {
    val context = LocalContext.current
    if (
        shouldShowSpeechPreparationHelp(
            context = context,
            target = target,
            showVoiceHelp = showVoiceHelp,
            speechState = speech.state,
            downloadsEnabled = downloadsEnabled,
        )
    )
        SpeechPreparationHelp(
            speech.state,
            speech.error,
            target = target,
            downloadsEnabled = downloadsEnabled,
            modifier = Modifier.padding(horizontal = 18.dp),
        ) {
            speech.prepare(warmups)
        }
}

@Composable
private fun FriendSpeechStatusNotice(
    speech: SpeechPlayback,
    showVoiceHelp: Boolean,
    bubbleFailures: Collection<String>,
    compact: Boolean,
) {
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
