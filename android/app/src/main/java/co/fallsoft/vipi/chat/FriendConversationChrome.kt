package co.fallsoft.vipi.chat

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.scrollToIndex
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import co.fallsoft.vipi.R
import co.fallsoft.vipi.immersion.ChatGesturesFloatingBanner
import co.fallsoft.vipi.immersion.ChatGesturesGuideStore
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.PracticeLanguageSwitcher
import co.fallsoft.vipi.immersion.fullMessageGestures
import co.fallsoft.vipi.immersion.hasConversationVoiceUpgradeBanner
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.speech.ConversationAutoplay
import co.fallsoft.vipi.speech.SpeechPlayback
import co.fallsoft.vipi.speech.SpeechState
import co.fallsoft.vipi.ui.ConversationWaterScene
import co.fallsoft.vipi.ui.WaterClock
import co.fallsoft.vipi.ui.prefersIncreasedContrast
import java.lang.ref.WeakReference
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

internal data class FriendConversationLayoutMetrics(
    val messageLineHeight: Dp,
    val minimumComposerHeight: Dp,
    val compact: Boolean,
    val compactBarHeight: Dp,
    val footerMaxHeight: Dp,
    val composerMaxHeight: Dp,
)

@Composable
internal fun hasDirectConversationStatus(
    chat: ChatSession,
    peer: UUID,
    target: String,
    speech: SpeechPlayback,
    translation: ConversationTranslation?,
    switcher: PracticeLanguageSwitcher,
    hasReplyInvitation: Boolean,
    rejectedDraftEdit: Boolean,
    messageTooLong: Boolean,
    showVoiceHelp: Boolean,
    downloadsEnabled: Boolean,
    error: String?,
): Boolean {
    val context = LocalContext.current
    return hasReplyInvitation ||
        rejectedDraftEdit ||
        messageTooLong ||
        showVoiceHelp ||
        hasConversationVoiceUpgradeBanner(context, target, speech, downloadsEnabled) ||
        speech.state == SpeechState.UNAVAILABLE ||
        (speech.state != SpeechState.UNAVAILABLE && speech.error != null) ||
        error != null ||
        chat.notice != null ||
        translation?.preparationFailed == true ||
        switcher.downloadingNames != null ||
        switcher.errorNotice != null ||
        chat.needsDeviceRecovery ||
        peer in chat.peersNeedingRecovery
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun computeFriendConversationMetrics(
    maxHeight: Dp,
    topBarHeightPx: Int,
    hasMessages: Boolean,
    hasReplyInvitation: Boolean,
    hasStatus: Boolean,
): FriendConversationLayoutMetrics {
    val viewDensity = LocalDensity.current
    val bottomInsets =
        with(viewDensity) {
            maxOf(WindowInsets.ime.getBottom(this), WindowInsets.navigationBars.getBottom(this))
                .toDp()
        }
    val composerPadding = OutlinedTextFieldDefaults.contentPadding()
    val minimumComposerHeight =
        maxOf(
            OutlinedTextFieldDefaults.MinHeight,
            with(viewDensity) { resolvedComposeLineHeight(MaterialTheme.typography.bodyLarge) } +
                composerPadding.calculateTopPadding() +
                composerPadding.calculateBottomPadding(),
        )
    val normalTopBarHeight =
        TopAppBarDefaults.TopAppBarExpandedHeight +
            with(viewDensity) { TopAppBarDefaults.windowInsets.getTop(this).toDp() }
    val availableHeight =
        (maxHeight - with(viewDensity) { topBarHeightPx.toDp() } - bottomInsets).coerceAtLeast(0.dp)
    // Native StableImmersionText has its own font/slot metrics. This scaled
    // reading-space preference is qualified by actual native ink, not assumed
    // to equal a Compose paragraph's measured line height.
    val messageLineHeight = with(viewDensity) { 28.sp.toDp() }
    val preferredHistoryHeight =
        if (hasMessages)
            minOf(
                availableHeight * .5f,
                messageLineHeight * 3 + EmbeddedMessageVerticalPadding * 2,
            )
        else 0.dp
    val statusLineHeight =
        if (hasReplyInvitation) 128.dp
        else if (hasStatus)
            maxOf(
                48.dp,
                with(viewDensity) {
                    resolvedComposeLineHeight(
                        MaterialTheme.typography.bodyLarge.copy(fontSize = 14.sp)
                    )
                },
            )
        else 0.dp
    val compact =
        maxHeight - bottomInsets - normalTopBarHeight - preferredHistoryHeight <
            minimumComposerHeight + statusLineHeight + 16.dp
    val compactBarHeight =
        maxOf(
            48.dp,
            with(viewDensity) { resolvedComposeLineHeight(MaterialTheme.typography.titleLarge) },
        )
    val composerOuterPadding = if (compact) 0.dp else 16.dp
    val candidateHistoryHeight =
        minOf(
            preferredHistoryHeight,
            (availableHeight - minimumComposerHeight - statusLineHeight - composerOuterPadding)
                .coerceAtLeast(0.dp),
        )
    val historyReserve =
        if (candidateHistoryHeight >= messageLineHeight + EmbeddedMessageVerticalPadding * 2)
            candidateHistoryHeight
        else 0.dp
    val footerContentHeight = (availableHeight - historyReserve).coerceAtLeast(0.dp)
    val footerMaxHeight =
        (maxHeight - with(viewDensity) { topBarHeightPx.toDp() } - historyReserve).coerceAtLeast(
            0.dp
        )
    val composerMaxHeight =
        maxOf(
            minimumComposerHeight,
            footerContentHeight - statusLineHeight - composerOuterPadding,
        )
    return FriendConversationLayoutMetrics(
        messageLineHeight = messageLineHeight,
        minimumComposerHeight = minimumComposerHeight,
        compact = compact,
        compactBarHeight = compactBarHeight,
        footerMaxHeight = footerMaxHeight,
        composerMaxHeight = composerMaxHeight,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FriendConversationTopBar(
    chat: ChatSession,
    peer: UUID,
    messages: List<ChatItem>,
    source: String,
    target: String,
    targetUsesDefault: Boolean,
    blocked: Boolean,
    blockBusy: Boolean,
    options: Boolean,
    compact: Boolean,
    compactBarHeight: Dp,
    translation: ConversationTranslation?,
    switcher: PracticeLanguageSwitcher,
    audio: ConversationAutoplay?,
    onConversationLanguage: ((String) -> Unit)?,
    onUseDefaultConversationLanguage: (() -> Unit)?,
    onImmersionMode: ((ImmersionMode) -> Unit)?,
    onTopBarHeightChanged: (Int) -> Unit,
    onOpenOptions: () -> Unit,
    onDismissOptions: () -> Unit,
    onCopyOriginal: () -> Unit,
    onOpenGesturesGuide: () -> Unit,
    onOpenReport: () -> Unit,
    onOpenSecurityNumber: () -> Unit,
    onOpenBlockConfirm: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val mode = translation?.mode ?: ImmersionMode.NEW_WORD
    ConversationHeader(
        chat.name(peer),
        peer,
        audio?.enabled == true,
        audio != null,
        streak = streakCounts(chat.streakVault, false, listOf(peer), chat.revision)[peer] ?: 0,
        onAutoplay = {
            val enable = audio?.enabled != true
            audio?.setAutoplayEnabled(enable)
            if (enable && audio?.enabled == true)
                Toast.makeText(context, R.string.autoplay_on_notice, Toast.LENGTH_SHORT).show()
        },
        mode = mode,
        onMode =
            onImmersionMode?.let { change ->
                {
                    audio?.stopPlayback()
                    change(
                        if (mode == ImmersionMode.FULL_MESSAGES) ImmersionMode.NEW_WORD
                        else ImmersionMode.FULL_MESSAGES
                    )
                }
            },
        minHeight = if (compact) compactBarHeight else TopAppBarDefaults.TopAppBarExpandedHeight,
        languageSource = source,
        languageTarget = target,
        languageDefaultTarget = chat.defaultTargetLanguage(),
        languageUsesDefault = targetUsesDefault,
        onLanguage =
            onConversationLanguage?.let { select ->
                { selected ->
                    switcher.switchLanguage(selected, messages.map { it.text }) { select(selected) }
                }
            },
        onUseDefaultLanguage =
            onUseDefaultConversationLanguage?.let { reset ->
                {
                    switcher.switchLanguage(
                        chat.defaultTargetLanguage(),
                        messages.map { it.text },
                        reset,
                    )
                }
            },
        modifier =
            Modifier.fillMaxWidth()
                .onSizeChanged { onTopBarHeightChanged(it.height) }
                .background(MaterialTheme.colorScheme.background)
                .windowInsetsPadding(TopAppBarDefaults.windowInsets)
                .padding(horizontal = 4.dp),
        back = {
            IconButton(onBack, Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.nav_back))
            }
        },
    ) {
        Box {
            IconButton(
                onClick = onOpenOptions,
                enabled = !blockBusy,
                modifier = Modifier.size(48.dp).testTag("conversation-options"),
            ) {
                if (blockBusy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else
                    Icon(
                        Icons.Outlined.MoreVert,
                        stringResource(R.string.chat_options_content_desc),
                    )
            }
            DropdownMenu(options, onDismissRequest = onDismissOptions) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.full_translation_copy_original)) },
                    enabled = messages.isNotEmpty(),
                    modifier = Modifier.testTag("conversation-copy"),
                    onClick = onCopyOriginal,
                )
                DropdownMenuItem(
                    text = { Text("Message gestures") },
                    modifier = Modifier.testTag("conversation-gestures-guide"),
                    onClick = onOpenGesturesGuide,
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.report_message)) },
                    enabled = messages.any { !it.outgoing && it.state != "imported" },
                    modifier = Modifier.testTag("conversation-report"),
                    onClick = onOpenReport,
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.security_verify_title)) },
                    onClick = onOpenSecurityNumber,
                )
                DropdownMenuItem(
                    text = {
                        Text(
                            if (blocked) stringResource(R.string.chat_unblock_action)
                            else stringResource(R.string.chat_block_action)
                        )
                    },
                    onClick = onOpenBlockConfirm,
                )
            }
        }
    }
}

@Composable
internal fun BoxScope.FriendConversationTimeline(
    chat: ChatSession,
    peer: UUID,
    conversation: ConversationRef.Direct,
    messages: List<ChatItem>,
    earlierAvailable: Boolean,
    peerTyping: Boolean,
    followingLatest: Boolean,
    newMessagesBelow: Int,
    photoOwner: UUID?,
    photoRepository: AttachmentRepository?,
    blocked: Boolean,
    highlight: UUID?,
    animateBackground: Boolean,
    waterClock: WaterClock,
    list: LazyListState,
    translation: ConversationTranslation?,
    gestures: FullMessageGestures,
    audio: ConversationAutoplay?,
    draftActions: MessageActionDraft,
    inputFocus: FocusRequester,
    scope: CoroutineScope,
    gesturesGuideDismissed: Boolean,
    composing: Boolean,
    deferGesturesBanner: Boolean,
    author: (UUID) -> String,
    onFollowingLatestChange: (Boolean) -> Unit,
    onJumpToLatest: () -> Unit,
    onLoadEarlier: () -> Unit,
    onReportMessage: (ChatItem) -> Unit,
    onJumpToQuote: (ChatItem) -> Unit,
    onError: (String) -> Unit,
    onOpenGesturesGuide: () -> Unit,
    onDismissGesturesGuide: () -> Unit,
) {
    ConversationWaterScene(
        translation?.mode ?: ImmersionMode.NEW_WORD,
        animateBackground,
        Modifier.matchParentSize(),
        waterClock,
        plainBackground = prefersIncreasedContrast(),
    )
    LazyColumn(
        state = list,
        modifier =
            Modifier.fillMaxSize()
                .fullMessageGestures(gestures)
                .testTag("conversation-timeline")
                .semantics {
                    scrollToIndex { index ->
                        if (index !in 0 until list.layoutInfo.totalItemsCount) false
                        else {
                            // Accessibility jumps can complete within one frame,
                            // before a scroll-in-progress observer sees the choice.
                            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                onFollowingLatestChange(
                                    index == list.layoutInfo.totalItemsCount - 1
                                )
                                list.scrollToItem(index)
                            }
                            true
                        }
                    }
                },
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 44.dp, bottom = 18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "history-header") {
            ConversationTranscriptItem {
                Column {
                    if (earlierAvailable)
                        TextButton(
                            onClick = onLoadEarlier,
                            colors =
                                ButtonDefaults.textButtonColors(
                                    containerColor = MaterialTheme.colorScheme.background
                                ),
                        ) {
                            Text(stringResource(R.string.chat_earlier_messages))
                        }
                    if (messages.isEmpty())
                        Column(
                            Modifier.fillMaxWidth()
                                .background(
                                    MaterialTheme.colorScheme.background,
                                    RoundedCornerShape(20.dp),
                                )
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(Icons.Outlined.Lock, null)
                            Text(
                                stringResource(R.string.chat_empty_title),
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                stringResource(R.string.chat_empty_encrypted_prompt),
                                fontSize = 14.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                "Tap a message to hear it · Hold to reveal · Double-tap script · Swipe to reply · Hold top corner to react",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                }
            }
        }
        itemsIndexed(messages, key = { _, item -> item.id }) { index, item ->
            FriendConversationRow(
                chat = chat,
                peer = peer,
                conversation = conversation,
                item = item,
                previousItem = if (index > 0) messages[index - 1] else null,
                photoOwner = photoOwner,
                photoRepository = photoRepository,
                blocked = blocked,
                highlighted = highlight == item.id,
                isScrolling = list.isScrollInProgress,
                translation = translation,
                gestures = gestures,
                audio = audio,
                draftActions = draftActions,
                inputFocus = inputFocus,
                scope = scope,
                author = author,
                onReportMessage = onReportMessage,
                onJumpToQuote = onJumpToQuote,
                onError = onError,
            )
        }
        if (peerTyping)
            item(key = "peer-typing") {
                ConversationTranscriptItem {
                    ChatBubbleFrame(false) {
                        Text(
                            stringResource(R.string.chat_typing, chat.name(peer)),
                            modifier =
                                Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                                    .testTag("conversation-typing")
                                    .semantics { liveRegion = LiveRegionMode.Polite },
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        item(key = "history-bottom") { Spacer(Modifier.height(1.dp)) }
    }
    if (!followingLatest && messages.isNotEmpty()) {
        FilledTonalButton(
            onClick = onJumpToLatest,
            modifier =
                Modifier.align(Alignment.BottomEnd)
                    .padding(12.dp)
                    .heightIn(min = 48.dp)
                    .testTag("conversation-latest"),
            contentPadding = PaddingValues(horizontal = 14.dp),
        ) {
            Icon(
                Icons.Outlined.ArrowDownward,
                stringResource(R.string.chat_jump_to_latest),
                modifier = Modifier.size(20.dp),
            )
            if (newMessagesBelow > 0) {
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.chat_new_messages))
            }
        }
    }
    ChatGesturesFloatingBanner(
        dismissed = gesturesGuideDismissed,
        composing = composing,
        deferred = deferGesturesBanner,
        onOpenGuide = onOpenGesturesGuide,
        onDismiss = {
            ChatGesturesGuideStore.dismiss(chat.streakVault)
            onDismissGesturesGuide()
        },
        modifier = Modifier.align(Alignment.TopCenter),
    )
}

@Composable
internal fun DirectAutoDownloadMissingModelsEffect(
    source: String,
    target: String,
    translation: ConversationTranslation?,
    switcher: PracticeLanguageSwitcher,
) {
    var autoRequestedModels by remember(source, target) { mutableStateOf(emptySet<String>()) }
    val missingInputs = translation?.missingInputLanguages.orEmpty()
    LaunchedEffect(missingInputs, translation?.preparationFailed, source, target) {
        val needed = buildSet {
            addAll(missingInputs)
            if (translation?.preparationFailed == true) {
                add(source)
                add(target)
            }
        }
        val fresh = needed - autoRequestedModels
        if (fresh.isNotEmpty()) {
            autoRequestedModels = autoRequestedModels + fresh
            switcher.requestModels(needed + setOf(source, target))
        }
    }
}

@Composable
internal fun DirectConversationLifecycleEffect(
    lifecycle: LifecycleOwner,
    chat: ChatSession,
    peer: UUID,
    translation: ConversationTranslation?,
    speech: SpeechPlayback,
    warmups: Map<String, String>,
    audio: ConversationAutoplay?,
    gestures: FullMessageGestures,
    onForegroundChange: (Boolean) -> Unit,
) {
    DisposableEffect(audio, chat, peer) {
        val owner = WeakReference(chat)
        if (audio != null)
            chat.observeNewMessages(audio, peer) { id, _ ->
                audio.offerStored(id) { owner.get()?.messageOriginal(id) }
            }
        onDispose {
            if (audio != null) {
                chat.removeNewMessageObserver(audio)
                audio.close()
            }
        }
    }
    DisposableEffect(lifecycle, speech, audio) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                onForegroundChange(false)
                chat.composerActivity(peer, false)
                chat.visibleMessages(peer, emptyList(), emptyList())
                gestures.held = false
                audio?.background()
                speech.stop()
            }
            if (event == Lifecycle.Event.ON_RESUME) {
                onForegroundChange(true)
                translation?.refreshAvailability()
                speech.prepare(warmups)
            }
        }
        lifecycle.lifecycle.addObserver(observer)
        onDispose {
            lifecycle.lifecycle.removeObserver(observer)
            chat.composerActivity(peer, false)
            chat.visibleMessages(peer, emptyList(), emptyList())
        }
    }
    DisposableEffect(speech) { onDispose { speech.close() } }
}

@Composable
internal fun DirectVisibleMessageReporter(
    chat: ChatSession,
    peer: UUID,
    list: LazyListState,
    messages: () -> List<ChatItem>,
    foreground: Boolean,
    overlayOpen: Boolean,
    messageTextInset: Int,
) {
    LaunchedEffect(chat, peer, foreground, overlayOpen) {
        try {
            snapshotFlow {
                val layout = list.layoutInfo
                if (!foreground || overlayOpen) emptyList<ChatItem>()
                else {
                    val visibleKeys =
                        layout.visibleItemsInfo
                            .filter { row ->
                                val overlap =
                                    minOf(row.offset + row.size, layout.viewportEndOffset) -
                                        maxOf(row.offset, layout.viewportStartOffset)
                                overlap >= minOf(row.size, messageTextInset * 2 + 24)
                            }
                            .map { it.key }
                            .toSet()
                    messages().filter { it.id in visibleKeys && it.state != "imported" }
                }
            }
                .collect { visible ->
                    chat.visibleMessages(
                        peer,
                        visible.filter { !it.outgoing }.take(64).map { it.id },
                        visible
                            .filter {
                                it.outgoing && it.state in setOf("accepted", "delivered", "read")
                            }
                            .take(64)
                            .map { it.id },
                    )
                }
        } finally {
            chat.visibleMessages(peer, emptyList(), emptyList())
        }
    }
}
