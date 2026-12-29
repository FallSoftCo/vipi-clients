package co.fallsoft.vipi.chat

import android.content.Context
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.res.stringResource
import co.fallsoft.vipi.R
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.PracticeLanguageSwitcher
import co.fallsoft.vipi.immersion.RememberNeuralVoiceHotReload
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.speech.ConversationAutoplay
import co.fallsoft.vipi.speech.SpeechPlayback
import java.util.UUID
import kotlinx.coroutines.CoroutineScope

/** Combined modal/overlay host for 1:1 conversations (reaction bar, drawers, search, dialogs). */
@Composable
internal fun DirectConversationOverlaysHost(
    chat: ChatSession,
    peer: UUID,
    conversation: ConversationRef.Direct,
    messages: List<ChatItem>,
    source: String,
    target: String,
    blocked: Boolean,
    drawerAllowed: Boolean,
    showLanguageBridge: Boolean,
    dialogs: FriendConversationDialogState,
    requestDialogs: MessageRequestDialogState,
    qolActions: DirectQolActions,
    gestures: FullMessageGestures,
    photoRepository: AttachmentRepository?,
    translation: ConversationTranslation?,
    switcher: PracticeLanguageSwitcher,
    onConversationLanguage: ((String) -> Unit)?,
    author: (UUID) -> String,
    onDismissLanguageBridge: () -> Unit,
    onDismissGesturesGuide: () -> Unit,
    onErrorChange: (String?) -> Unit,
    onRefresh: () -> Unit,
    onConversationRemoved: () -> Unit,
    scope: CoroutineScope,
    onSwitchToChat: () -> Unit = {},
) {
    val qol = qolActions.qol
    MessageReactionOverlayHost(gestures)
    DirectConversationDrawerOverlays(
        chat = chat,
        peer = peer,
        conversation = conversation,
        messages = messages,
        source = source,
        target = target,
        blocked = blocked,
        drawerAllowed = drawerAllowed,
        showLanguageBridge = showLanguageBridge,
        showMediaDrawer = dialogs.showMediaDrawer,
        showSearchSheet = qol.showSearchSheet,
        photoRepository = photoRepository,
        translation = translation,
        switcher = switcher,
        onConversationLanguage = onConversationLanguage,
        author = author,
        onDismissLanguageBridge = onDismissLanguageBridge,
        onOpenMediaDrawer = { dialogs.showMediaDrawer = true },
        onDismissMediaDrawer = { dialogs.showMediaDrawer = false },
        onDismissSearchSheet = { qol.showSearchSheet = false },
        onJumpToQuote = { qolActions.jumpTo(it, JumpBackSource.QUOTE_REPLY) },
        onJumpFromDrawer = {
            onSwitchToChat()
            qolActions.jumpTo(it, JumpBackSource.MEDIA_DRAWER)
        },
        onJumpFromSearch = {
            onSwitchToChat()
            qolActions.jumpTo(it, JumpBackSource.SEARCH)
        },
        onOpenPlan = { dialogs.plans.openExisting(it) },
    )
    if (drawerAllowed && !blocked) {
        CollabPlansOverlaysHost(
            chat = chat,
            vault = chat.streakVault,
            ref = conversation,
            plans = dialogs.plans,
            author = author,
            translation = translation,
            scope = scope,
            onJumpToMessage = { msgId ->
                onSwitchToChat()
                chat.sessionHistory?.find(peer, msgId)?.let {
                    qolActions.jumpTo(it, JumpBackSource.MEDIA_DRAWER)
                }
            },
            onMutated = onRefresh,
            onError = { onErrorChange(it) },
        )
    }
    FriendConversationDialogs(
        chat = chat,
        peer = peer,
        messages = messages,
        blocked = blocked,
        dialogs = dialogs,
        onDismissGesturesGuide = onDismissGesturesGuide,
        onErrorChange = onErrorChange,
        onRefresh = onRefresh,
        requestDialogs = requestDialogs,
        onConversationRemoved = onConversationRemoved,
        remindTarget = qol.remindTarget,
        onDismissRemind = { qol.remindTarget = null },
        scope = scope,
    )
    if (dialogs.showCallMeSheet && drawerAllowed && !blocked) {
        CallMeSheet(
            chat = chat,
            peer = peer,
            scope = scope,
            onSent = onRefresh,
            onError = { onErrorChange(it) },
            onDismiss = { dialogs.showCallMeSheet = false },
        )
    }
    if (dialogs.showCustomSoundSheet && drawerAllowed && !blocked) {
        chat.streakVault?.let { vault ->
            CustomSoundPickerSheet(
                chat = chat,
                vault = vault,
                sheetScope = CustomSoundSheetScope.DirectPeer(peer, chat.name(peer)),
                onDismiss = { dialogs.showCustomSoundSheet = false },
            )
        }
    }
    if (dialogs.showTabSplitSheet && drawerAllowed && !blocked) {
        val selfId = chat.profile?.id
        val selfName = stringResource(R.string.message_self)
        if (selfId != null) {
            TabSplitSheet(
                chat = chat,
                participants =
                    listOf(
                        TabSplitParticipant(selfId, selfName, isSelf = true),
                        TabSplitParticipant(peer, chat.name(peer), isSelf = false),
                    ),
                initialReceipt = dialogs.splitReceiptDraft,
                scope = scope,
                onCompleted = onRefresh,
                onError = { onErrorChange(it) },
                onDismiss = {
                    dialogs.showTabSplitSheet = false
                    dialogs.splitReceiptDraft = null
                },
            )
        }
    }
}

/**
 * Hosts the Language Bridge sheet, Smart Media & Link Drawer (including Saved bookmarks), and
 * offline in-chat Search sheet for 1:1 conversations.
 */
@Composable
internal fun DirectConversationDrawerOverlays(
    chat: ChatSession,
    peer: UUID,
    conversation: ConversationRef.Direct,
    messages: List<ChatItem>,
    source: String,
    target: String,
    blocked: Boolean,
    drawerAllowed: Boolean,
    showLanguageBridge: Boolean,
    showMediaDrawer: Boolean,
    showSearchSheet: Boolean = false,
    photoRepository: AttachmentRepository?,
    translation: ConversationTranslation?,
    switcher: PracticeLanguageSwitcher,
    onConversationLanguage: ((String) -> Unit)?,
    author: (UUID) -> String,
    onDismissLanguageBridge: () -> Unit,
    onOpenMediaDrawer: () -> Unit,
    onDismissMediaDrawer: () -> Unit,
    onDismissSearchSheet: () -> Unit = {},
    onJumpToQuote: (ChatItem) -> Unit,
    onJumpFromDrawer: (ChatItem) -> Unit = onJumpToQuote,
    onJumpFromSearch: (ChatItem) -> Unit = onJumpToQuote,
    onOpenPlan: ((CollabWireObject) -> Unit)? = null,
) {
    if (showLanguageBridge && drawerAllowed && !blocked) {
        val peerName = chat.name(peer)
        val peerLearningContext = remember(chat.revision, peer) { chat.peerLearningContext(peer) }
        val peerLocalTime =
            rememberPeerLocalTimeStatus(
                chat = chat,
                peer = peer,
                peerName = peerName,
                enabled = true,
            )
        val globalSharing = remember(chat.revision) { chat.isGlobalLanguageSharingEnabled() }
        val chatSharing =
            remember(chat.revision, conversation) {
                chat.isChatLanguageSharingEnabled(conversation)
            }
        val allowGentleRecasts =
            remember(chat.revision, conversation) {
                readChatGentleRecastsAllowed(chat, conversation)
            }
        val mediaCounts =
            remember(chat.revision, peer) {
                chat.streakVault?.let {
                    runCatching { ChatMediaDrawerStore.readCounts(it, conversation) }.getOrNull()
                }
            }
        LanguageBridgeSheet(
            peerName = peerName,
            youKnown = source,
            youPractice = target,
            youMode = translation?.mode ?: ImmersionMode.NEW_WORD,
            peerContext = peerLearningContext,
            sharing =
                LanguageBridgeSharingControls(
                    globalSharingEnabled = globalSharing,
                    chatSharingEnabled = chatSharing,
                    onToggleChatSharing = { chat.setChatLanguageSharingEnabled(conversation, it) },
                    allowGentleRecasts = allowGentleRecasts,
                    onToggleAllowGentleRecasts = {
                        updateChatGentleRecastsAllowed(chat, conversation, it)
                    },
                ),
            peerLocalTime = peerLocalTime,
            onMatchPeerLanguage = { selected ->
                val apply =
                    onConversationLanguage ?: { chat.setConversationLanguage(conversation, it) }
                switcher.switchLanguage(selected, messages.map { it.text }) { apply(selected) }
            },
            mediaCounts = mediaCounts,
            onOpenMediaDrawer = onOpenMediaDrawer,
            onDismiss = onDismissLanguageBridge,
        )
    }
    if (showMediaDrawer && drawerAllowed) {
        DirectChatMediaDrawer(
            chat = chat,
            peer = peer,
            photoRepository = photoRepository,
            translation = translation,
            author = author,
            onJumpToMessage = { msgId ->
                chat.sessionHistory?.find(peer, msgId)?.let(onJumpFromDrawer)
            },
            onOpenPlan = onOpenPlan,
            onDismiss = onDismissMediaDrawer,
        )
    }
    if (showSearchSheet && drawerAllowed) {
        ConversationSearchSheet(
            author = author,
            search = { query ->
                val allLoaded = buildList {
                    addAll(messages)
                    val history = chat.sessionHistory
                    if (history != null && messages.size < 200) {
                        var cursor = messages.minOfOrNull { it.cursor }
                        val seen = messages.mapTo(HashSet()) { it.id }
                        var pages = 0
                        while (cursor != null && pages < 4) {
                            val older = history.messages(peer, before = cursor, limit = 50)
                            if (older.isEmpty()) break
                            for (item in older) if (seen.add(item.id)) add(item)
                            cursor = older.minOfOrNull { it.cursor }
                            if (older.size < 50) break
                            pages++
                        }
                    }
                }
                    .sortedWith(ChatItem.ascendingComparator)
                ConversationSearch.searchDirectMessages(
                    vault = chat.streakVault,
                    query = query,
                    messages = allLoaded,
                    selfAccountId = chat.profile?.id,
                    peer = peer,
                    liveTranslation = { id, text -> translation?.state(id, text)?.value },
                )
            },
            onSelectHit = { msgId ->
                chat.sessionHistory?.find(peer, msgId)?.let(onJumpFromSearch)
            },
            onDismiss = onDismissSearchSheet,
        )
    }
}

@Composable
internal fun DirectChatMediaDrawer(
    chat: ChatSession,
    peer: UUID,
    photoRepository: AttachmentRepository?,
    translation: ConversationTranslation?,
    author: (UUID) -> String,
    onJumpToMessage: (UUID) -> Unit,
    onOpenPlan: ((CollabWireObject) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val vault = chat.streakVault ?: return
    val ref = remember(peer) { ConversationRef.Direct(peer) }
    val canFetchPhoto =
        chat.ready &&
            peer !in chat.blockedPeers &&
            !chat.needsReauthentication &&
            peer !in chat.peersNeedingRecovery
    ChatMediaDrawerSheet(
        vault = vault,
        ref = ref,
        title = stringResource(R.string.drawer_title_direct),
        isGroup = false,
        blockedSenders = emptySet(),
        photoRepository = photoRepository,
        translation = translation,
        author = author,
        openPhoto =
            photoRepository?.let { repo ->
                { manifest ->
                    repo.localPhotoPreview(manifest)
                        ?: if (canFetchPhoto) chat.viewPhoto(peer, manifest, repo)
                        else error("Photo unavailable")
                }
            },
        onJumpToMessage = { msgId ->
            onDismiss()
            onJumpToMessage(msgId)
        },
        onSavedChanged = { chat.bumpRevision() },
        onOpenPlan = onOpenPlan,
        onDismiss = onDismiss,
    )
}

@Composable
internal fun GroupChatMediaDrawer(
    vault: VaultStore,
    groupID: UUID,
    blockedPeers: Set<UUID>,
    translation: ConversationTranslation?,
    author: (UUID) -> String,
    onJumpToMessage: (UUID) -> Unit,
    onSavedChanged: () -> Unit = {},
    onOpenPlan: ((CollabWireObject) -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val ref = remember(groupID) { ConversationRef.Group(groupID) }
    ChatMediaDrawerSheet(
        vault = vault,
        ref = ref,
        title = stringResource(R.string.drawer_title_group),
        isGroup = true,
        blockedSenders = blockedPeers,
        photoRepository = null,
        translation = translation,
        author = author,
        openPhoto = null,
        onJumpToMessage = { msgId ->
            onDismiss()
            onJumpToMessage(msgId)
        },
        onSavedChanged = onSavedChanged,
        onOpenPlan = onOpenPlan,
        onDismiss = onDismiss,
    )
}

internal data class DirectConversationMediaControllers(
    val gestures: FullMessageGestures,
    val speech: SpeechPlayback,
    val warmups: Map<String, String>,
    val audio: ConversationAutoplay?,
)

@Composable
internal fun rememberDirectConversationMediaControllers(
    context: Context,
    chat: ChatSession,
    peer: UUID,
    source: String,
    target: String,
    downloadsEnabled: Boolean,
    translation: ConversationTranslation?,
    dialogs: FriendConversationDialogState,
    scope: CoroutineScope,
): DirectConversationMediaControllers {
    val gestures =
        rememberGesturesWithCornerHints(
            key1 = chat,
            key2 = peer,
            key3 = Pair(source, target),
            vaultProvider = { chat.streakVault },
            vaultKey = chat.streakVault,
            mode = translation?.mode ?: ImmersionMode.NEW_WORD,
            scope = scope,
            ioDispatcher = chat.ioDispatcher,
        )
    val speech =
        remember(chat, peer, source, target, downloadsEnabled) {
            SpeechPlayback(
                context,
                target,
                scope,
                autoDownloadNeuralVoice = downloadsEnabled,
                allowCellularNeuralVoice = false,
            )
        }
    val warmups = remember(source, target) { mapOf(source to "1", target to "1") }
    RememberNeuralVoiceHotReload(target, speech, warmups)
    val audio =
        remember(translation, speech) {
            translation?.let {
                ConversationAutoplay(it, speech, scope) { dialogs.showVoiceHelp = true }
            }
        }
    return DirectConversationMediaControllers(gestures, speech, warmups, audio)
}

internal class ChatArtifactPagerController(
    val pagerState: PagerState,
    val counts: ChatArtifactCounts,
    private val focusManager: FocusManager,
    private val scope: CoroutineScope,
    private val motionEnabled: Boolean,
) {
    fun select(page: ChatArtifactPage) {
        if (page != ChatArtifactPage.CHAT) focusManager.clearFocus(force = true)
        scrollToChatArtifactPage(scope, pagerState, page, motionEnabled)
    }
}

@Composable
internal fun rememberChatArtifactPagerController(
    vault: VaultStore?,
    ref: ConversationRef,
    revision: Int,
    enabled: Boolean,
    pendingJumpMessageId: UUID?,
    focusManager: FocusManager,
    scope: CoroutineScope,
    motionEnabled: Boolean,
): ChatArtifactPagerController {
    val pagerState =
        rememberPagerState(
            initialPage = ChatArtifactPage.CHAT.index,
            pageCount = { ChatArtifactPage.PAGE_COUNT },
        )
    val counts = rememberChatArtifactCounts(vault, ref, revision, enabled)
    val controller =
        remember(pagerState, counts, focusManager, scope, motionEnabled) {
            ChatArtifactPagerController(pagerState, counts, focusManager, scope, motionEnabled)
        }
    LaunchedEffect(pendingJumpMessageId) {
        if (pendingJumpMessageId != null) controller.select(ChatArtifactPage.CHAT)
    }
    return controller
}
