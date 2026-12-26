package co.fallsoft.vipi.groups

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ActionComposer
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.CollabPlanSheetState
import co.fallsoft.vipi.chat.EtiquetteSendSelection
import co.fallsoft.vipi.chat.MessageActionDraft
import co.fallsoft.vipi.chat.VipiComposerActions
import co.fallsoft.vipi.chat.VipiComposerConfig
import co.fallsoft.vipi.chat.VipiComposerDock
import co.fallsoft.vipi.chat.VipiComposerLengthNotice
import co.fallsoft.vipi.chat.VipiComposerMediaConfig
import co.fallsoft.vipi.chat.VipiSpeechStatusNotice
import co.fallsoft.vipi.chat.rememberLiveComposerLensController
import co.fallsoft.vipi.chat.resolvedComposeLineHeight
import co.fallsoft.vipi.crypto.Utf8ByteBounds
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.ConversationVoiceUpgradeBanner
import co.fallsoft.vipi.immersion.FullMessageTranslation
import co.fallsoft.vipi.immersion.SpeechPreparationHelp
import co.fallsoft.vipi.immersion.shouldShowSpeechPreparationHelp
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.media.VoiceDrafts
import co.fallsoft.vipi.media.mediaLabel
import co.fallsoft.vipi.notifications.ConversationNotificationPromptCard
import co.fallsoft.vipi.notifications.NotificationPromptCoordinator
import co.fallsoft.vipi.speech.SpeechPlayback
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal data class GroupComposerMediaHost(
    val chat: ChatSession,
    val photoRepository: AttachmentRepository? = null,
    val voiceDrafts: VoiceDrafts? = null,
)

private data class GroupComposerNoticeState(
    val target: String,
    val speech: SpeechPlayback,
    val downloadsEnabled: Boolean,
    val voiceHelp: Boolean,
    val warmups: Map<String, String>,
    val rejectedDraftEdit: Boolean,
    val messageTooLong: Boolean,
    val actionError: Boolean,
    val mediaError: String?,
    val vaultState: GroupComposerVaultSnapshot,
    val group: GroupSnapshot?,
    val account: UUID,
)

internal data class GroupComposerChromeState(
    val speech: SpeechPlayback,
    val target: String,
    val downloadsEnabled: Boolean = true,
    val voiceHelp: Boolean,
    val warmups: Map<String, String>,
    val actionError: Boolean,
    val notificationPrompts: NotificationPromptCoordinator? = null,
    val notificationPreviews: Boolean = true,
    val onNotificationPermission: () -> Unit = {},
    val onBeforeSpeak: () -> Unit = {},
    val onOpenTabSplit: (() -> Unit)? = null,
    val plans: CollabPlanSheetState? = null,
)

@Composable
private fun GroupReplyDraftBar(
    messages: List<GroupMessage>,
    translation: ConversationTranslation,
    draftActions: MessageActionDraft,
    text: String,
    autoLinksEnabled: Boolean,
    author: (UUID) -> String,
) {
    val q = draftActions.features.reply
    val original = q?.let { quote ->
        messages.find {
            it.id == quote.message &&
                it.sender == quote.sender &&
                it.delivery != GroupDelivery.WITHHELD
        }
    }
    val shown = original?.let {
        translation.state(it.renderID, it.text)?.value?.practiceText ?: it.text
    }
    ActionComposer(draftActions, text, autoLinksEnabled, author, shown)
}

@Composable
internal fun GroupConversationComposer(
    mediaHost: GroupComposerMediaHost,
    session: GroupsSession,
    groupID: UUID,
    group: GroupSnapshot?,
    messages: List<GroupMessage>,
    translation: ConversationTranslation,
    draftActions: MessageActionDraft,
    text: String,
    onTextChange: (String) -> Unit,
    onClearText: () -> Unit,
    inputFocus: FocusRequester,
    composerFocused: Boolean,
    onFocusChange: (Boolean) -> Unit,
    chrome: GroupComposerChromeState,
    author: (UUID) -> String,
    scope: CoroutineScope,
) {
    val context = LocalContext.current
    val lens = rememberLiveComposerLensController(groupID, translation)
    val captionLens =
        rememberLiveComposerLensController(Pair(groupID, "media-caption"), translation)
    var vaultState by remember(session, groupID) { mutableStateOf(GroupComposerVaultSnapshot()) }
    var enqueueInFlight by remember(session, groupID) { mutableStateOf(false) }
    var voiceActive by remember(session, groupID) { mutableStateOf(false) }
    var rejectedDraftEdit by remember(groupID) { mutableStateOf(false) }
    var mediaError by remember(groupID) { mutableStateOf<String?>(null) }
    val messageTooLong = remember(text) { Utf8ByteBounds.exceeds(text, 32768) }
    val latestText by rememberUpdatedState(text)
    LaunchedEffect(session, groupID, session.revision, group) {
        vaultState = loadGroupComposerVaultSnapshot(session, groupID)
    }
    DisposableEffect(session, groupID) {
        val listener: (Exception) -> Unit = {
            mediaError = context.getString(R.string.chat_draft_save_failed)
        }
        session.registerDraftErrorListener(groupID, listener)
        onDispose { session.unregisterDraftErrorListener(groupID, listener) }
    }
    val groupCanMedia =
        group?.isV2 == true &&
            mediaHost.chat.ready &&
            !mediaHost.chat.needsReauthentication &&
            session.isActive(groupID)
    val onSendText: (FullMessageTranslation?, EtiquetteSendSelection) -> Unit =
        { prepared, selection ->
            if (!enqueueInFlight && group != null) {
                enqueueInFlight = true
                mediaError = null
                dispatchGroupTextSend(
                    session,
                    group,
                    text,
                    translation,
                    draftActions,
                    prepared,
                    selection,
                    chrome.notificationPrompts,
                    scope,
                    onDone = { enqueueInFlight = false },
                    onCleared = { sent ->
                        if (latestText == sent) {
                            onClearText()
                            draftActions.clear()
                            rejectedDraftEdit = false
                        }
                    },
                )
            }
        }
    val sendMedia: suspend (AttachmentManifest, String?, () -> Unit) -> Unit =
        { manifest, editedCaption, closePreview ->
            dispatchGroupMediaSend(
                GroupMediaSendRequest(
                    context,
                    session,
                    group,
                    groupID,
                    mediaHost.voiceDrafts,
                    manifest,
                    editedCaption,
                    draftActions,
                    chrome.notificationPrompts,
                ),
                closePreview,
                onCleared = {
                    if (editedCaption != null && latestText == text) {
                        onClearText()
                        draftActions.clear()
                    }
                },
            ) {
                mediaError = context.getString(R.string.group_delivery_failed)
            }
        }
    val composerReady = vaultState.loaded && !vaultState.isUnbootstrapped
    val isMember = session.isActive(groupID) && group?.role(session.account) != null
    Column(
        Modifier.background(MaterialTheme.colorScheme.background)
            .navigationBarsPadding()
            .imePadding()
    ) {
        GroupComposerNotices(
            GroupComposerNoticeState(
                target = chrome.target,
                speech = chrome.speech,
                downloadsEnabled = chrome.downloadsEnabled,
                voiceHelp = chrome.voiceHelp,
                warmups = chrome.warmups,
                rejectedDraftEdit = rejectedDraftEdit,
                messageTooLong = messageTooLong,
                actionError = chrome.actionError,
                mediaError = mediaError,
                vaultState = vaultState,
                group = group,
                account = session.account,
            )
        )
        if (composerReady && session.isActive(groupID) && !voiceActive) {
            GroupReplyDraftBar(
                messages,
                translation,
                draftActions,
                text,
                vaultState.autoLinksEnabled,
                author,
            )
        }
        GroupComposerBodySlot(
            body =
                GroupComposerBodyState(
                    composerReady,
                    isMember,
                    groupID,
                    group,
                    text,
                    groupCanMedia,
                    enqueueInFlight,
                    messageTooLong,
                    voiceActive,
                    composerFocused,
                    translation,
                    lens,
                    captionLens,
                    inputFocus,
                ),
            mediaHost = mediaHost,
            chrome = chrome,
            sendMedia = sendMedia,
            onSendText = onSendText,
            onTextChange = { next ->
                if (next != text) rejectedDraftEdit = false
                onTextChange(next)
            },
            onRejectedTextChange = { rejectedDraftEdit = true },
            onMediaError = { mediaError = ChatSession.explanation(context, it) },
            onFocusChange = onFocusChange,
            onVoiceActiveChange = { voiceActive = it },
        )
    }
}

private data class GroupComposerBodyState(
    val composerReady: Boolean,
    val isMember: Boolean,
    val groupID: UUID,
    val group: GroupSnapshot?,
    val text: String,
    val groupCanMedia: Boolean,
    val enqueueInFlight: Boolean,
    val messageTooLong: Boolean,
    val voiceActive: Boolean,
    val composerFocused: Boolean,
    val translation: ConversationTranslation,
    val lens: co.fallsoft.vipi.chat.LiveComposerLensController,
    val captionLens: co.fallsoft.vipi.chat.LiveComposerLensController,
    val inputFocus: FocusRequester,
)

private data class GroupMediaSendRequest(
    val context: Context,
    val session: GroupsSession,
    val group: GroupSnapshot?,
    val groupID: UUID,
    val voiceDrafts: VoiceDrafts?,
    val manifest: AttachmentManifest,
    val editedCaption: String?,
    val draftActions: MessageActionDraft,
    val notificationPrompts: NotificationPromptCoordinator?,
)

@Composable
private fun GroupComposerBodySlot(
    body: GroupComposerBodyState,
    mediaHost: GroupComposerMediaHost,
    chrome: GroupComposerChromeState,
    sendMedia: suspend (AttachmentManifest, String?, () -> Unit) -> Unit,
    onSendText: (FullMessageTranslation?, EtiquetteSendSelection) -> Unit,
    onTextChange: (String) -> Unit,
    onRejectedTextChange: () -> Unit,
    onMediaError: (Exception) -> Unit,
    onFocusChange: (Boolean) -> Unit,
    onVoiceActiveChange: (Boolean) -> Unit,
) {
    if (body.composerReady && body.isMember) {
        val groupDensity = LocalDensity.current
        if (
            chrome.notificationPrompts != null &&
                !(groupDensity.fontScale >= 1.5f && body.composerFocused)
        ) {
            ConversationNotificationPromptCard(
                coordinator = chrome.notificationPrompts,
                showSenderAndMessage = chrome.notificationPreviews,
                onPermissionChanged = chrome.onNotificationPermission,
            )
        }
        val pad = OutlinedTextFieldDefaults.contentPadding()
        val minHeight =
            maxOf(
                OutlinedTextFieldDefaults.MinHeight,
                with(groupDensity) {
                    resolvedComposeLineHeight(MaterialTheme.typography.bodyLarge)
                } + pad.calculateTopPadding() + pad.calculateBottomPadding(),
            )
        val showSend =
            !body.voiceActive &&
                (body.text.isNotBlank() || !body.groupCanMedia || mediaHost.photoRepository == null)
        VipiComposerDock(
            config =
                VipiComposerConfig(
                    conversationKey = body.groupID,
                    text = body.text,
                    placeholderFallback = stringResource(R.string.group_field_message),
                    targetLanguage = chrome.target,
                    translation = body.translation,
                    lensController = body.lens,
                    captionLensController = body.captionLens,
                    speech = chrome.speech,
                    inputFocus = body.inputFocus,
                    minimumComposerHeight = minHeight,
                    composerMaxHeight = 160.dp,
                    compact = false,
                    enabled = true,
                    canSendText =
                        !body.enqueueInFlight && body.text.isNotBlank() && !body.messageTooLong,
                    voiceActive = body.voiceActive,
                    voiceEnabled = !showSend && body.groupCanMedia && mediaHost.voiceDrafts != null,
                    showSend = showSend,
                    isGroup = true,
                    plans = chrome.plans,
                ),
            media =
                VipiComposerMediaConfig(
                    photoRepository = if (body.groupCanMedia) mediaHost.photoRepository else null,
                    recipientDisplayName = body.group?.title.orEmpty(),
                    mediaEnabled = body.groupCanMedia && !body.messageTooLong,
                    voiceDrafts = if (body.groupCanMedia) mediaHost.voiceDrafts else null,
                    voiceKey = body.groupID,
                ),
            actions =
                VipiComposerActions(
                    onCheckMediaReady = { mediaHost.chat.requireGroupMedia(body.groupID) },
                    onSendMedia = sendMedia,
                    onMediaError = onMediaError,
                    onTextChange = onTextChange,
                    onRejectedTextChange = onRejectedTextChange,
                    onFocusChange = onFocusChange,
                    onVoiceActiveChange = onVoiceActiveChange,
                    onBeforeSpeak = chrome.onBeforeSpeak,
                    onSend = onSendText,
                    onOpenTabSplit = chrome.onOpenTabSplit,
                ),
        )
    } else if (!body.isMember) {
        Text(
            stringResource(R.string.group_no_longer_in_group_composer),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(18.dp),
        )
    }
}

private fun dispatchGroupTextSend(
    session: GroupsSession,
    targetGroup: GroupSnapshot,
    draft: String,
    translation: ConversationTranslation,
    draftActions: MessageActionDraft,
    prepared: FullMessageTranslation?,
    selection: EtiquetteSendSelection,
    notificationPrompts: NotificationPromptCoordinator?,
    scope: CoroutineScope,
    onDone: () -> Unit,
    onCleared: (String) -> Unit,
) {
    val sendFeatures = selection.applyToFeatures(draftActions.forSend(draft))
    scope.launch {
        val queued =
            try {
                session.enqueueOutgoing(
                    targetGroup,
                    draft,
                    sendFeatures,
                    silent = selection.isSilent,
                    onCommitted = { message ->
                        if (
                            prepared != null &&
                                prepared.original == draft &&
                                prepared.practiceLanguage == translation.target &&
                                prepared.meaningLanguage == translation.source &&
                                prepared.mode == translation.mode
                        ) {
                            translation.seedPreparedTranslation(message.renderID, draft, prepared)
                        }
                    },
                )
            } finally {
                onDone()
            }
        if (queued != null) {
            onCleared(draft)
            notificationPrompts?.offerAfterSend(targetGroup.title, isGroup = true)
        }
    }
}

private suspend fun dispatchGroupMediaSend(
    req: GroupMediaSendRequest,
    closePreview: () -> Unit,
    onCleared: () -> Unit,
    onFailed: () -> Unit,
) {
    val targetGroup = req.group ?: throw CancellationException("Group unavailable")
    val bodyText =
        req.editedCaption?.takeIf { it.isNotBlank() }
            ?: req.context.getString(req.manifest.kind.mediaLabel())
    val queued =
        req.session.enqueueOutgoing(
            targetGroup,
            bodyText,
            req.draftActions.forSend(bodyText),
            attachments = listOf(req.manifest),
        )
    if (queued != null) {
        if (req.manifest.kind == AttachmentKind.VOICE) {
            req.voiceDrafts?.consumeRecordOnly(req.groupID, req.manifest)
        }
        closePreview()
        onCleared()
        req.notificationPrompts?.offerAfterSend(targetGroup.title, isGroup = true)
    } else {
        onFailed()
    }
}

@Composable
private fun GroupComposerNotices(state: GroupComposerNoticeState) {
    val context = LocalContext.current
    ConversationVoiceUpgradeBanner(
        state.target,
        state.speech,
        compact = false,
        state.downloadsEnabled,
    )
    if (
        shouldShowSpeechPreparationHelp(
            context = context,
            target = state.target,
            showVoiceHelp = state.voiceHelp,
            speechState = state.speech.state,
            downloadsEnabled = state.downloadsEnabled,
        )
    ) {
        SpeechPreparationHelp(
            state.speech.state,
            state.speech.error,
            target = state.target,
            downloadsEnabled = state.downloadsEnabled,
            modifier = Modifier.padding(horizontal = 18.dp),
        ) {
            state.speech.prepare(state.warmups)
        }
    }
    VipiSpeechStatusNotice(state.speech, state.voiceHelp, emptyList(), compact = false)
    VipiComposerLengthNotice(state.rejectedDraftEdit, state.messageTooLong)
    if (state.actionError) {
        Text(
            stringResource(R.string.message_react_unavailable),
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp),
        )
    }
    state.mediaError?.let { msg ->
        Text(
            msg,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp),
        )
    }
    if (state.vaultState.loaded && state.vaultState.isUnbootstrapped && state.group != null) {
        GroupUnbootstrappedComposerBanner(
            group = state.group,
            account = state.account,
            syncing = state.vaultState.bootstrapSyncPending,
        )
    }
}

@Composable
internal fun groupDelivery(message: GroupMessage): String =
    when (message.delivery) {
        GroupDelivery.QUEUED -> stringResource(R.string.group_delivery_queued)
        GroupDelivery.ACCEPTED -> stringResource(R.string.group_delivery_accepted)
        GroupDelivery.FAILED -> stringResource(R.string.group_delivery_failed)
        GroupDelivery.EXPIRED -> stringResource(R.string.group_delivery_expired)
        GroupDelivery.MEMBERSHIP_CHANGED ->
            stringResource(R.string.group_delivery_membership_changed)
        GroupDelivery.IDENTITY_CHANGED -> stringResource(R.string.group_delivery_identity_changed)
        GroupDelivery.WITHHELD -> stringResource(R.string.group_delivery_withheld)
        GroupDelivery.RECEIVED ->
            DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
                .withZone(ZoneId.systemDefault())
                .format(Instant.ofEpochMilli(message.createdAt))
    }

@Composable
private fun GroupUnbootstrappedComposerBanner(
    group: GroupSnapshot,
    account: UUID,
    syncing: Boolean,
) {
    val soleOwner =
        group.role(account) == GroupRole.OWNER &&
            group.members.none { it.id != account && it.role != GroupRole.MEMBER }
    Column(
        Modifier.fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag("group-unbootstrapped-composer-banner"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            stringResource(
                if (syncing) R.string.group_unbootstrapped_syncing_title
                else R.string.group_unbootstrapped_banner_title
            ),
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            stringResource(
                if (soleOwner) R.string.group_unbootstrapped_sole_owner_detail
                else R.string.group_unbootstrapped_banner_detail
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
