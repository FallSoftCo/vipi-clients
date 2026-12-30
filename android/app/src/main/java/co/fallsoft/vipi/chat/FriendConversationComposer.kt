package co.fallsoft.vipi.chat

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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.auth.effectiveGuestOutboundCount
import co.fallsoft.vipi.auth.shouldShowGuestCapCard
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.FullMessageTranslation
import co.fallsoft.vipi.immersion.PracticeLanguageSwitcher
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.notifications.ReplyNotificationCard
import co.fallsoft.vipi.notifications.ReplyNotificationEducation
import co.fallsoft.vipi.speech.SpeechPlayback
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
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
    val imeVisible: Boolean = false,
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
    // Apply imePadding() outside heightIn(max = footerMaxHeight) so the soft
    // keyboard never subtracts from the composer's height budget.
    Column(
        Modifier.background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(ConversationWindowInsets.horizontalContent())
            .navigationBarsPadding()
            .imePadding()
            .heightIn(max = footerMaxHeight)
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
            VipiComposerLengthNotice(rejectedDraftEdit, messageTooLong)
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
            val showSend =
                chat.isGuest || (!voiceActive && (text.isNotBlank() || photoRepository == null))
            VipiComposerDock(
                config =
                    VipiComposerConfig(
                        conversationKey = peer,
                        text = text,
                        placeholderFallback = stringResource(R.string.message_hint),
                        targetLanguage = target,
                        translation = translation,
                        lensController = lensController,
                        captionLensController = captionLensController,
                        speech = speech,
                        inputFocus = inputFocus,
                        minimumComposerHeight = minimumComposerHeight,
                        composerMaxHeight = composerMaxHeight,
                        compact = compact,
                        enabled = loaded,
                        canSendText = canSendText,
                        voiceActive = voiceActive,
                        voiceEnabled =
                            !showSend &&
                                loaded &&
                                chat.ready &&
                                peer !in chat.peersNeedingRecovery &&
                                !chat.needsReauthentication,
                        showSend = showSend,
                        isGroup = false,
                        armedSelection = armedSelection,
                        peerRoutineHint = peerRoutineHint,
                        peerTimezoneId = peerTimezoneId,
                        plans = plans,
                    ),
                media =
                    VipiComposerMediaConfig(
                        photoRepository = photoRepository,
                        recipientDisplayName = chat.name(peer),
                        mediaEnabled =
                            loaded &&
                                chat.ready &&
                                peer !in chat.peersNeedingRecovery &&
                                !messageTooLong,
                        voiceDrafts = chat.voiceDrafts,
                        voiceKey = peer,
                        leadingGuestSlot =
                            if (chat.isGuest) {
                                {
                                    GuestRestrictedAttachButton(
                                        onClaim = effectiveNav.onRequestGuestClaim
                                    )
                                }
                            } else null,
                    ),
                actions =
                    VipiComposerActions(
                        onCheckMediaReady = { chat.requirePeerMedia(peer) },
                        onSendMedia = sendMedia,
                        onMediaError = { onErrorChange(ChatSession.explanation(context, it)) },
                        onTextChange = { value ->
                            if (!loaded) return@VipiComposerActions
                            if (value != text) onRejectedDraftEditChange(false)
                            if (value != text) chat.composerActivity(peer, value.isNotBlank())
                            onTextChange(value)
                            chat.scheduleSaveCompose(value, peer)
                        },
                        onRejectedTextChange = { onRejectedDraftEditChange(true) },
                        onFocusChange = onComposingChange,
                        onVoiceActiveChange = onVoiceActiveChange,
                        onBeforeSpeak = onBeforeSpeak,
                        onSend = { prepared, selection ->
                            armedSelection = EtiquetteSendSelection.Standard
                            onSendText(prepared, selection)
                        },
                        onOpenTabSplit = onOpenTabSplit,
                    ),
            )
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
            onSignUp = navActions.onRequestGuestClaim,
        )
    }
}
