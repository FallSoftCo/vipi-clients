package co.fallsoft.vipi.groups

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Photo
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ActionComposer
import co.fallsoft.vipi.chat.ActionFooter
import co.fallsoft.vipi.chat.AppliedReactionsBadge
import co.fallsoft.vipi.chat.BubbleFooterColumn
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.CollabKind
import co.fallsoft.vipi.chat.CollabPlanInlineCard
import co.fallsoft.vipi.chat.CollabPlanSheetState
import co.fallsoft.vipi.chat.ConversationReactions
import co.fallsoft.vipi.chat.EtiquetteSendButton
import co.fallsoft.vipi.chat.EtiquetteSendSelection
import co.fallsoft.vipi.chat.LiveComposerLensInput
import co.fallsoft.vipi.chat.MessageActionDraft
import co.fallsoft.vipi.chat.MessageQuote
import co.fallsoft.vipi.chat.PinDecisionTarget
import co.fallsoft.vipi.chat.PlacesLinkAddToTripPill
import co.fallsoft.vipi.chat.QuoteStrip
import co.fallsoft.vipi.chat.RestingReactionPlusBadge
import co.fallsoft.vipi.chat.SnapshotCard
import co.fallsoft.vipi.chat.TabSplitAttachMenuButton
import co.fallsoft.vipi.chat.TabSplitSummaryCard
import co.fallsoft.vipi.chat.animateOrJumpToItem
import co.fallsoft.vipi.chat.bubbleHighlight
import co.fallsoft.vipi.chat.etiquetteMicroStatusLabel
import co.fallsoft.vipi.chat.messageSwipes
import co.fallsoft.vipi.chat.reactionCornerAffordance
import co.fallsoft.vipi.chat.rememberLiveComposerLensController
import co.fallsoft.vipi.chat.resolvedComposeLineHeight
import co.fallsoft.vipi.chat.topOuterReactionBadge
import co.fallsoft.vipi.immersion.AmbientChromeLocale
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.ConversationVoiceUpgradeBanner
import co.fallsoft.vipi.immersion.FullMessageBubble
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.SpeechPreparationHelp
import co.fallsoft.vipi.immersion.registerBubblePlayback
import co.fallsoft.vipi.immersion.shouldShowSpeechPreparationHelp
import co.fallsoft.vipi.media.AttachmentKind
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.media.EncryptedFileAttachmentCard
import co.fallsoft.vipi.notifications.ConversationNotificationPromptCard
import co.fallsoft.vipi.notifications.NotificationPromptCoordinator
import co.fallsoft.vipi.speech.ConversationAutoplay
import co.fallsoft.vipi.speech.SpeechPlayback
import co.fallsoft.vipi.ui.VipiMotion
import co.fallsoft.vipi.ui.rememberVipiMotionEnabled
import co.fallsoft.vipi.ui.vipiTextFieldColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun GroupMessageBodyContent(
    message: GroupMessage,
    name: String,
    status: String,
    translation: ConversationTranslation,
    gestures: FullMessageGestures,
    audio: ConversationAutoplay,
) {
    val topPadding = if (message.features.reply != null) 6.dp else 8.dp
    if (message.hasFileOnlyPlaceholder) {
        return
    }
    if (message.hasMediaOnlyPlaceholder) {
        Row(
            modifier =
                Modifier.padding(start = 12.dp, end = 12.dp, top = topPadding, bottom = 2.dp)
                    .semantics(mergeDescendants = true) {
                        contentDescription = "${message.text}. $name. $status"
                    }
                    .testTag("group-media-placeholder"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector =
                    when {
                        message.hasVoiceOnlyPlaceholder -> Icons.Outlined.GraphicEq
                        message.hasVideoOnlyPlaceholder -> Icons.Outlined.Videocam
                        else -> Icons.Outlined.Photo
                    },
                contentDescription = null,
                tint = LocalContentColor.current.copy(alpha = 0.78f),
                modifier = Modifier.size(18.dp),
            )
            Text(text = message.text, style = MaterialTheme.typography.bodyLarge)
        }
    } else {
        FullMessageBubble(
            message.text,
            message.renderID,
            translation,
            gestures,
            audio,
            "$name. $status",
            horizontalPadding = 12.dp,
            topPadding = topPadding,
            bottomPadding = 2.dp,
        ) {}
    }
}

@Composable
internal fun GroupMessageRow(
    session: GroupsSession,
    groupID: UUID,
    group: GroupSnapshot?,
    message: GroupMessage,
    messages: List<GroupMessage>,
    people: List<ChatProfile>,
    revision: Int,
    ref: ConversationRef.Group,
    translation: ConversationTranslation,
    gestures: FullMessageGestures,
    audio: ConversationAutoplay,
    draftActions: MessageActionDraft,
    inputFocus: FocusRequester,
    list: LazyListState,
    highlight: UUID?,
    onHighlight: (UUID?) -> Unit,
    author: (UUID) -> String,
    onCopyDraft: (String) -> Unit,
    onInfo: () -> Unit,
    onActionError: (Boolean) -> Unit,
    scope: CoroutineScope,
    heldCount: Int = 0,
    rowModifier: Modifier = Modifier,
    spotlight: Boolean = false,
    showReactionCornerHint: Boolean = false,
    quoteJumpIndex: (UUID) -> Int = { targetId ->
        val index = messages.indexOfFirst { it.id == targetId }
        if (index >= 0) heldCount + index else -1
    },
    onReportMessage: ((GroupMessage) -> Unit)? = null,
    onReportPerson: ((UUID, String) -> Unit)? = null,
    onBlockSender: ((UUID, String) -> Unit)? = null,
    saved: Boolean = false,
    onToggleSave: ((GroupMessage) -> Unit)? = null,
    onRemindMe: ((GroupMessage) -> Unit)? = null,
    onJumpToQuote: ((UUID) -> Unit)? = null,
    chat: ChatSession? = null,
    plans: CollabPlanSheetState? = null,
) {
    val context = LocalContext.current
    val motionEnabled = rememberVipiMotionEnabled()
    val density = LocalDensity.current
    val knownMemberName =
        group?.members?.firstOrNull { it.id == message.sender }?.name
            ?: people.firstOrNull { it.id == message.sender }?.displayName
    var savedSenderName by
        remember(session, groupID, message.sender) { mutableStateOf<String?>(null) }
    LaunchedEffect(session, groupID, message.sender, knownMemberName, revision) {
        if (message.sender != session.account && knownMemberName == null) {
            savedSenderName =
                withContext(Dispatchers.IO) { session.savedSenderName(groupID, message.sender) }
        }
    }
    val name =
        if (message.sender == session.account) stringResource(R.string.message_self)
        else knownMemberName ?: savedSenderName ?: stringResource(R.string.group_member_fallback)
    val status = groupDelivery(message)
    var menu by remember(message.id) { mutableStateOf(false) }
    val outgoing = message.sender == session.account
    val canModerate =
        !outgoing && message.delivery == GroupDelivery.RECEIVED && message.text.isNotBlank()
    var reactions by
        remember(session.store.vault, ref, message.id, message.sender) {
            mutableStateOf<Map<UUID, String>>(emptyMap())
        }
    LaunchedEffect(session.store.vault, ref, revision, message.id, message.sender) {
        reactions =
            withContext(Dispatchers.IO) {
                ConversationReactions(session.store.vault).visible(ref, message.id, message.sender)
            }
    }
    LaunchedEffect(list.isScrollInProgress) {
        if (list.isScrollInProgress) {
            gestures.actions.cornerArmingId = null
            gestures.actions.overlay = null
            menu = false
        }
    }
    val quote = {
        draftActions.quote(
            MessageQuote(message.id, message.sender, "text", ChatFeatures.snippet(message.text))
        )
        runCatching { inputFocus.requestFocus() }
        Unit
    }
    val gesturesModifier =
        if (message.delivery == GroupDelivery.WITHHELD) Modifier
        else
            Modifier.messageSwipes(gestures, message.id.toString(), outgoing = outgoing, quote) {
                menu = true
            }
    val bubbleShape = RoundedCornerShape(18.dp)
    val spotlightScale by
        animateFloatAsState(
            targetValue = if (spotlight) 1.02f else 1f,
            animationSpec = VipiMotion.snappySpec(motionEnabled),
            label = "group-bubble-spotlight-scale",
        )
    val spotlightElevation by
        animateDpAsState(
            targetValue = if (spotlight) 10.dp else 0.dp,
            animationSpec = VipiMotion.snappyDp(motionEnabled),
            label = "group-bubble-spotlight-elevation",
        )
    Box(rowModifier.fillMaxWidth().then(gesturesModifier).padding(top = 12.dp)) {
        Column(
            Modifier.fillMaxWidth()
                .graphicsLayer {
                    if (spotlightScale != 1f || spotlightElevation > 0.dp) {
                        scaleX = spotlightScale
                        scaleY = spotlightScale
                        shadowElevation = with(density) { spotlightElevation.toPx() }
                        shape = bubbleShape
                        clip = false
                    }
                }
                .registerBubblePlayback(gestures, message.renderID)
                .background(
                    if (outgoing) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainer,
                    bubbleShape,
                )
                .bubbleHighlight(highlight == message.id, bubbleShape)
                .then(
                    if (message.delivery == GroupDelivery.WITHHELD) Modifier
                    else
                        Modifier.reactionCornerAffordance(
                            outgoing = outgoing,
                            showRestingCue = false,
                            arming = gestures.actions.cornerArmingId == message.id.toString(),
                            cornerRadius = 18.dp,
                            restingTint = MaterialTheme.colorScheme.onSurfaceVariant,
                            armingGlowColor = MaterialTheme.colorScheme.primary,
                        )
                ),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                Modifier.fillMaxWidth()
                    .padding(
                        start = 12.dp,
                        end = if (canModerate) 4.dp else 12.dp,
                        top = if (canModerate) 2.dp else 10.dp,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    name,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                val openGrammarForMessage = registerGroupGrammar(gestures, message, translation)
                if (
                    canModerate &&
                        onReportMessage != null &&
                        onReportPerson != null &&
                        onBlockSender != null
                ) {
                    GroupMessageOptionsMenu(
                        messageID = message.id,
                        senderName = name,
                        onReportMessage = { onReportMessage(message) },
                        onReportPerson = { onReportPerson(message.sender, name) },
                        onBlock = { onBlockSender(message.sender, name) },
                        saved = saved,
                        onToggleSave = onToggleSave?.let { toggle -> { toggle(message) } },
                        onRemindMe = onRemindMe?.let { remind -> { remind(message) } },
                        onPinDecision =
                            if (plans != null && message.text.isNotBlank()) {
                                {
                                    plans.pinDecisionTarget =
                                        PinDecisionTarget(message.id.toString(), message.text)
                                }
                            } else null,
                        onOpenGrammar = openGrammarForMessage,
                    )
                }
            }
            if (message.delivery == GroupDelivery.WITHHELD) {
                GroupWithheldBubbleNotice(
                    withheldReason = message.withheldReason,
                    senderName = name,
                    onCopyDraft = onCopyDraft,
                    onInfo = onInfo,
                )
            } else {
                BubbleFooterColumn(
                    quote =
                        message.features.reply?.let { q ->
                            {
                                val original = messages.find {
                                    it.id == q.message &&
                                        it.sender == q.sender &&
                                        it.delivery != GroupDelivery.WITHHELD
                                }
                                val translated = original?.let {
                                    translation.state(it.renderID, it.text)?.value
                                }
                                val display =
                                    co.fallsoft.vipi.chat.formatQuotedReplySnippet(
                                        translated,
                                        original?.text,
                                        q.excerpt,
                                    )
                                val quoteJump: (() -> Unit)? = original?.let { row ->
                                    {
                                        if (onJumpToQuote != null) {
                                            onJumpToQuote(row.id)
                                        } else {
                                            onHighlight(row.id)
                                            scope.launch {
                                                val targetIndex = quoteJumpIndex(row.id)
                                                if (targetIndex >= 0) {
                                                    list.animateOrJumpToItem(
                                                        targetIndex,
                                                        motionEnabled = motionEnabled,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                QuoteStrip(
                                    author(q.sender),
                                    display,
                                    onBounds = {
                                        gestures.registerQuote(message.renderID, it, quoteJump)
                                    },
                                    jump = quoteJump,
                                    dominantLanguage = translated?.inputLanguage,
                                )
                            }
                        },
                    body = {
                        message.features.preview?.let {
                            SnapshotCard(
                                value = it,
                                translation = translation,
                                showingMeaning = gestures.meaning,
                            )
                        }
                        if (plans != null) {
                            PlacesLinkAddToTripPill(
                                vault = session.store.vault,
                                ref = ref,
                                revision = revision,
                                text = message.text,
                                preview = message.features.preview,
                                onAddPlace = { plans.quickAddPlaceDraft = it },
                            )
                        }
                        val collab = message.features.collabObj
                        if (chat != null && collab != null && collab.kind == CollabKind.TAB_SPLIT) {
                            TabSplitSummaryCard(
                                chat = chat,
                                ref = ref,
                                wireObj = collab,
                                author = author,
                                scope = scope,
                                groupsSession = session,
                                group = group,
                            )
                        } else if (collab != null && collab.kind != CollabKind.TAB_SPLIT) {
                            CollabPlanInlineCard(
                                vault = session.store.vault,
                                ref = ref,
                                revision = revision,
                                wireObj = collab,
                                onOpenPlan = { plans?.openExisting(it) },
                            )
                        }
                        GroupFileAttachmentCards(
                            chat = chat,
                            session = session,
                            groupID = groupID,
                            message = message,
                            onActionError = onActionError,
                        )
                        GroupMessageBodyContent(
                            message = message,
                            name = name,
                            status = status,
                            translation = translation,
                            gestures = gestures,
                            audio = audio,
                        )
                    },
                    footer = {
                        Box(
                            Modifier.padding(start = 12.dp, end = 10.dp, top = 1.dp, bottom = 6.dp)
                        ) {
                            ActionFooter(
                                id = message.id.toString(),
                                outgoing = outgoing,
                                open = menu,
                                openChange = { menu = it },
                                actions = gestures.actions,
                                reactions = reactions,
                                me = session.account,
                                author = author,
                                copyText = message.text,
                                report =
                                    if (canModerate && onReportMessage != null) {
                                        { onReportMessage(message) }
                                    } else null,
                                saved = saved,
                                onToggleSave = onToggleSave?.let { toggle -> { toggle(message) } },
                                onRemindMe = onRemindMe?.let { remind -> { remind(message) } },
                                onPinDecision =
                                    if (plans != null && message.text.isNotBlank()) {
                                        {
                                            plans.pinDecisionTarget =
                                                PinDecisionTarget(
                                                    message.id.toString(),
                                                    message.text,
                                                )
                                        }
                                    } else null,
                                reply = quote,
                                react = { emoji ->
                                    scope.launch {
                                        try {
                                            session.react(
                                                requireNotNull(group),
                                                message.id,
                                                message.sender,
                                                emoji,
                                            )
                                            onActionError(false)
                                        } catch (cancel: CancellationException) {
                                            throw cancel
                                        } catch (_: Exception) {
                                            onActionError(true)
                                        }
                                    }
                                },
                            ) {
                                GroupMessageStatusBadge(saved, context, message, outgoing, status)
                            }
                        }
                    },
                )
            }
            if (outgoing && message.delivery in setOf(GroupDelivery.QUEUED, GroupDelivery.FAILED))
                TextButton(onClick = { scope.launch { session.retry(message) } }) {
                    Text(stringResource(R.string.group_retry_sending_everyone))
                }
            if (
                message.delivery in
                    setOf(GroupDelivery.MEMBERSHIP_CHANGED, GroupDelivery.IDENTITY_CHANGED)
            ) {
                Text(
                    stringResource(R.string.group_unsent_copy_detail),
                    style = MaterialTheme.typography.bodyLarge,
                )
                TextButton(onClick = { onCopyDraft(message.text) }) {
                    Text(stringResource(R.string.group_copy_to_draft))
                }
            }
        }
        if (message.delivery != GroupDelivery.WITHHELD) {
            GroupOuterReactionBadge(
                outgoing = outgoing,
                reactions = reactions,
                author = author,
                showRestingCue =
                    showReactionCornerHint &&
                        gestures.actions.cornerArmingId != message.id.toString(),
                onOpenBar = { menu = true },
                modifier =
                    Modifier.align(if (outgoing) Alignment.TopStart else Alignment.TopEnd)
                        .topOuterReactionBadge(outgoing),
            )
        }
    }
}

@Composable
private fun GroupOuterReactionBadge(
    outgoing: Boolean,
    reactions: Map<UUID, String>,
    author: (UUID) -> String,
    showRestingCue: Boolean,
    onOpenBar: () -> Unit,
    modifier: Modifier,
) {
    Box(modifier) {
        if (reactions.isNotEmpty()) {
            AppliedReactionsBadge(reactions = reactions, author = author, onOpenBar = onOpenBar)
        } else {
            RestingReactionPlusBadge(
                visible = showRestingCue,
                restingTint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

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
    speech: SpeechPlayback,
    target: String,
    downloadsEnabled: Boolean = true,
    voiceHelp: Boolean,
    warmups: Map<String, String>,
    actionError: Boolean,
    author: (UUID) -> String,
    scope: CoroutineScope,
    notificationPrompts: NotificationPromptCoordinator? = null,
    notificationPreviews: Boolean = true,
    onNotificationPermission: () -> Unit = {},
    onBeforeSpeak: () -> Unit = {},
    onOpenTabSplit: (() -> Unit)? = null,
    plans: CollabPlanSheetState? = null,
) {
    val context = LocalContext.current
    val motionEnabled = rememberVipiMotionEnabled()
    val view = LocalView.current
    val lensController =
        rememberLiveComposerLensController(conversationKey = groupID, translation = translation)
    var vaultState by remember(session, groupID) { mutableStateOf(GroupComposerVaultSnapshot()) }
    var enqueueInFlight by remember(session, groupID) { mutableStateOf(false) }
    val latestText by rememberUpdatedState(text)
    LaunchedEffect(session, groupID, session.revision, group) {
        vaultState = loadGroupComposerVaultSnapshot(session, groupID)
    }
    Column {
        ConversationVoiceUpgradeBanner(target, speech, compact = false, downloadsEnabled)
        if (
            shouldShowSpeechPreparationHelp(
                context = context,
                target = target,
                showVoiceHelp = voiceHelp,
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
        if (actionError)
            Text(
                stringResource(R.string.message_react_unavailable),
                color = MaterialTheme.colorScheme.error,
            )
        val isUnbootstrapped = vaultState.loaded && vaultState.isUnbootstrapped
        if (isUnbootstrapped && group != null) {
            GroupUnbootstrappedComposerBanner(
                group = group,
                account = session.account,
                syncing = vaultState.bootstrapSyncPending,
            )
        }
        val composerReady = vaultState.loaded && !isUnbootstrapped
        if (composerReady && session.isActive(groupID)) {
            GroupReplyDraftBar(
                messages = messages,
                translation = translation,
                draftActions = draftActions,
                text = text,
                autoLinksEnabled = vaultState.autoLinksEnabled,
                author = author,
            )
        }
        val isMember = session.isActive(groupID) && group?.role(session.account) != null
        if (composerReady && isMember) {
            val groupDensity = LocalDensity.current
            val largeText = groupDensity.fontScale >= 1.5f
            if (notificationPrompts != null && !(largeText && composerFocused)) {
                ConversationNotificationPromptCard(
                    coordinator = notificationPrompts,
                    showSenderAndMessage = notificationPreviews,
                    onPermissionChanged = onNotificationPermission,
                )
            }
            val groupComposerPadding = OutlinedTextFieldDefaults.contentPadding()
            val minimumGroupComposerHeight =
                maxOf(
                    OutlinedTextFieldDefaults.MinHeight,
                    with(groupDensity) {
                        resolvedComposeLineHeight(MaterialTheme.typography.bodyLarge)
                    } +
                        groupComposerPadding.calculateTopPadding() +
                        groupComposerPadding.calculateBottomPadding(),
                )
            Row(
                Modifier.fillMaxWidth()
                    .animateContentSize(VipiMotion.snappyIntSize(motionEnabled))
                    .padding(12.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (onOpenTabSplit != null) {
                    TabSplitAttachMenuButton(
                        enabled = true,
                        onSplitTab = onOpenTabSplit,
                        onPlanTrip = plans?.let { p -> { p.showCreateTrip = true } },
                        onSharedChecklist = plans?.let { p -> { p.showCreateChecklist = true } },
                        onFindATime = plans?.let { p -> { p.showCreateAvailability = true } },
                    )
                }
                LiveComposerLensInput(
                    text = text,
                    onTextChange = onTextChange,
                    controller = lensController,
                    speech = speech,
                    speechTarget = target,
                    modifier =
                        Modifier.weight(1f)
                            .heightIn(min = minimumGroupComposerHeight)
                            .focusRequester(inputFocus)
                            .onFocusChanged { onFocusChange(it.isFocused) }
                            .testTag("message-input"),
                    conversationKey = groupID,
                    onBeforeSpeak = onBeforeSpeak,
                    placeholder = {
                        val fallbackHint = stringResource(R.string.group_field_message)
                        val composerHint =
                            remember(target, translation.mode, fallbackHint) {
                                AmbientChromeLocale.resolveComposerPlaceholder(
                                    targetLanguage = target,
                                    isDeepMode = translation.mode == ImmersionMode.FULL_MESSAGES,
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
                EtiquetteSendButton(
                    enabled = !enqueueInFlight && text.isNotBlank(),
                    armedSelection = EtiquetteSendSelection.Standard,
                    rotationZ = 0f,
                    isGroup = true,
                    onSend = { selection ->
                        if (enqueueInFlight) return@EtiquetteSendButton
                        val draft = text
                        val targetGroup = group ?: return@EtiquetteSendButton
                        val prepared = lensController.consumePreparedForSend(draft)
                        enqueueInFlight = true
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
                                                    prepared.practiceLanguage ==
                                                        translation.target &&
                                                    prepared.meaningLanguage ==
                                                        translation.source &&
                                                    prepared.mode == translation.mode
                                            ) {
                                                translation.seedPreparedTranslation(
                                                    message.renderID,
                                                    draft,
                                                    prepared,
                                                )
                                            }
                                        },
                                    )
                                } finally {
                                    enqueueInFlight = false
                                }
                            if (queued != null) {
                                if (latestText == draft) {
                                    onClearText()
                                    draftActions.clear()
                                }
                                notificationPrompts?.offerAfterSend(
                                    targetGroup.title,
                                    isGroup = true,
                                )
                            }
                        }
                    },
                )
            }
        } else if (!isMember)
            Text(
                stringResource(R.string.group_no_longer_in_group_composer),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(18.dp),
            )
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
            modifier = Modifier.padding(horizontal = 12.dp),
        ) {
            Text(stringResource(R.string.group_ask_sender_resend))
        }
    } else {
        Text(
            stringResource(R.string.group_withheld_admin_confirm_detail),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        TextButton(onClick = onInfo, modifier = Modifier.padding(horizontal = 12.dp)) {
            Text(stringResource(R.string.group_review_approval_action))
        }
    }
}

@Composable
private fun GroupMessageStatusBadge(
    saved: Boolean,
    context: android.content.Context,
    message: GroupMessage,
    outgoing: Boolean,
    status: String,
) {
    if (saved) {
        Icon(
            Icons.Outlined.Bookmark,
            contentDescription = null,
            modifier = Modifier.size(13.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
    }
    Text(
        formatGroupStatusWithEtiquette(context, message, outgoing, status),
        style = MaterialTheme.typography.bodySmall,
    )
}

private fun formatGroupStatusWithEtiquette(
    context: android.content.Context,
    message: GroupMessage,
    outgoing: Boolean,
    status: String,
): String {
    val caption =
        etiquetteMicroStatusLabel(
            etiquette = message.features.etiquette,
            outgoing = outgoing,
            locale = context.resources.configuration.locales[0],
            is24Hour = android.text.format.DateFormat.is24HourFormat(context),
            resources = context.resources,
        )
    return if (caption != null) "$caption · $status" else status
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

@Composable
private fun registerGroupGrammar(
    gestures: FullMessageGestures,
    message: GroupMessage,
    translation: ConversationTranslation,
): (() -> Unit)? =
    gestures.actions.RegisterGrammarTarget(
        message.id.toString(),
        message.delivery != GroupDelivery.WITHHELD,
        message.text,
        translation,
        message.renderID,
    )

@Composable
private fun GroupFileAttachmentCards(
    chat: ChatSession?,
    session: GroupsSession,
    groupID: UUID,
    message: GroupMessage,
    onActionError: (Boolean) -> Unit,
) {
    val fileAttachments = message.attachments.filter { it.kind == AttachmentKind.FILE }
    if (fileAttachments.isEmpty()) return
    val appCtx = LocalContext.current.applicationContext
    val groupAttachmentRepo =
        remember(appCtx, session.account) { AttachmentRepository(appCtx, session.account) }
    val fileOpenEnabled =
        chat != null &&
            chat.ready &&
            !chat.needsReauthentication &&
            message.sender !in chat.blockedPeers &&
            session.isActive(groupID)
    for (fileAttachment in fileAttachments) {
        EncryptedFileAttachmentCard(
            attachment = fileAttachment,
            enabled = fileOpenEnabled,
            onOpenFailed = { onActionError(true) },
        ) {
            requireNotNull(chat)
                .openGroupMedia(
                    groupId = groupID,
                    senderId = message.sender,
                    attachment = fileAttachment,
                    repository = groupAttachmentRepo,
                )
        }
    }
}
