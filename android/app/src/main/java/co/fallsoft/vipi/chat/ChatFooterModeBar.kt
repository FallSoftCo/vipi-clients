package co.fallsoft.vipi.chat

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.EventNote
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.Luggage
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.FullMessageGestureCue
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.immersion.FullMessageTranslation
import co.fallsoft.vipi.immersion.HoldEducation
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.AttachmentRepository
import co.fallsoft.vipi.ui.vipiPalette
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Horizontal swipe artifact pages for trusted 1:1 and Group chats: `0 = Chat` <-> `1 = Plans` <->
 * `2 = Media`.
 */
internal enum class ChatArtifactPage(val index: Int) {
    CHAT(0),
    PLANS(1),
    MEDIA(2);

    companion object {
        const val PAGE_COUNT = 3

        fun fromIndex(index: Int): ChatArtifactPage =
            entries.firstOrNull { it.index == index } ?: CHAT
    }
}

internal data class ChatArtifactCounts(val plansCount: Int = 0, val mediaCount: Int = 0)

@Composable
internal fun rememberChatArtifactCounts(
    vault: VaultStore?,
    ref: ConversationRef,
    revision: Int,
    enabled: Boolean,
): ChatArtifactCounts {
    var counts by remember(vault, ref) { mutableStateOf(ChatArtifactCounts()) }
    LaunchedEffect(vault, ref, revision, enabled) {
        if (!enabled || vault == null) {
            counts = ChatArtifactCounts()
            return@LaunchedEffect
        }
        counts =
            withContext(Dispatchers.IO) {
                suspendRunCatching {
                        val plans = collectConversationPlansForDrawer(vault, ref).size
                        val media = ChatMediaDrawerStore.readCounts(vault, ref).totalCount
                        ChatArtifactCounts(plansCount = plans, mediaCount = media)
                    }
                    .getOrDefault(ChatArtifactCounts())
            }
    }
    return counts
}

internal fun scrollToChatArtifactPage(
    scope: CoroutineScope,
    pagerState: PagerState,
    page: ChatArtifactPage,
    motionEnabled: Boolean,
) {
    if (pagerState.currentPage == page.index) return
    scope.launch {
        if (motionEnabled) pagerState.animateScrollToPage(page.index)
        else pagerState.scrollToPage(page.index)
    }
}

/**
 * Compact Guava & ink 3-segment mode indicator/tab strip (`Chat` | `Plans` | `Media`) synced to the
 * conversation's [HorizontalPager]. Gives visual spatial orientation and 1-tap TalkBack navigation.
 */
@Composable
internal fun ChatArtifactModeStrip(
    currentPage: Int,
    counts: ChatArtifactCounts,
    onSelectPage: (ChatArtifactPage) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val palette = vipiPalette()
    val segments =
        listOf(
            Triple(
                ChatArtifactPage.CHAT,
                Icons.Outlined.ChatBubbleOutline,
                stringResource(R.string.chat_mode_chat),
            ),
            Triple(
                ChatArtifactPage.PLANS,
                Icons.AutoMirrored.Outlined.EventNote,
                if (counts.plansCount > 0)
                    "${stringResource(R.string.chat_mode_plans)} · ${counts.plansCount}"
                else stringResource(R.string.chat_mode_plans),
            ),
            Triple(
                ChatArtifactPage.MEDIA,
                Icons.Outlined.CollectionsBookmark,
                if (counts.mediaCount > 0)
                    "${stringResource(R.string.chat_mode_media)} · ${counts.mediaCount}"
                else stringResource(R.string.chat_mode_media),
            ),
        )
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = if (compact) 2.dp else 6.dp)
                .testTag("chat-mode-bar"),
        contentAlignment = Alignment.Center,
    ) {
        val segmentWidthDp = (maxWidth.value - 12f) / 3f
        val stacked = shouldStackModeSegment(fontScale, segmentWidthDp)
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = palette.surface,
            border = BorderStroke(1.dp, palette.separator.copy(alpha = 0.75f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                segments.forEach { (page, icon, label) ->
                    val selected = currentPage == page.index
                    val tag =
                        when (page) {
                            ChatArtifactPage.CHAT -> "chat-mode-tab-chat"
                            ChatArtifactPage.PLANS -> "chat-mode-tab-plans"
                            ChatArtifactPage.MEDIA -> "chat-mode-tab-media"
                        }
                    ChatArtifactModeSegment(
                        icon = icon,
                        label = label,
                        selected = selected,
                        stacked = stacked,
                        onClick = { onSelectPage(page) },
                        modifier = Modifier.weight(1f).fillMaxHeight().testTag(tag),
                    )
                }
            }
        }
    }
}

internal fun shouldStackModeSegment(fontScale: Float, segmentWidthDp: Float): Boolean =
    fontScale >= 1.3f || segmentWidthDp < 108f

@Composable
private fun ChatArtifactModeSegment(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    stacked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = vipiPalette()
    val container = if (selected) palette.practiceFill else Color.Transparent
    val content = if (selected) palette.practiceInk else palette.secondary
    val iconTint = if (selected) palette.action else palette.secondary
    Box(
        modifier =
            modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(20.dp))
                .selectable(selected = selected, role = Role.Tab, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = container,
            modifier =
                Modifier.fillMaxWidth()
                    .fillMaxHeight()
                    .padding(vertical = 3.dp)
                    .heightIn(min = 38.dp),
        ) {
            if (stacked) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                ) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = content,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement =
                        Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = content,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/**
 * Anchored bottom footer strip for `Plans` and `Media` pages (hides the text composer while keeping
 * the mode switcher accessible at thumb height).
 */
@Composable
internal fun ChatArtifactFooterOnly(
    currentPage: Int,
    counts: ChatArtifactCounts,
    imeVisible: Boolean,
    onSelectPage: (ChatArtifactPage) -> Unit,
) {
    if (imeVisible) return
    val palette = vipiPalette()
    Surface(color = palette.canvas, tonalElevation = 0.dp) {
        Box(
            Modifier.fillMaxWidth()
                .windowInsetsPadding(ConversationWindowInsets.horizontalContent())
                .navigationBarsPadding()
        ) {
            ChatArtifactModeStrip(
                currentPage = currentPage,
                counts = counts,
                onSelectPage = onSelectPage,
            )
        }
    }
}

/**
 * 3-page `HorizontalPager` hosting `Chat` (0), `Plans` (1), and `Media` (2). Untrusted Message
 * Requests and blocked chats bypass paging and remain locked to `Chat`.
 */
@Composable
internal fun ChatArtifactsHorizontalPager(
    pagerState: PagerState,
    artifactsEnabled: Boolean,
    swipeEnabled: Boolean,
    motionEnabled: Boolean,
    scope: CoroutineScope,
    chatContent: @Composable () -> Unit,
    plansContent: @Composable () -> Unit,
    mediaContent: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(artifactsEnabled) {
        if (!artifactsEnabled && pagerState.currentPage != ChatArtifactPage.CHAT.index) {
            pagerState.scrollToPage(ChatArtifactPage.CHAT.index)
        }
    }
    if (!artifactsEnabled) {
        Box(modifier.fillMaxSize()) { chatContent() }
        return
    }
    BackHandler(enabled = pagerState.currentPage != ChatArtifactPage.CHAT.index) {
        scrollToChatArtifactPage(scope, pagerState, ChatArtifactPage.CHAT, motionEnabled)
    }
    HorizontalPager(
        state = pagerState,
        userScrollEnabled = swipeEnabled,
        beyondViewportPageCount = 0,
        modifier = modifier.fillMaxSize().testTag("chat-artifact-pager"),
    ) { page ->
        when (ChatArtifactPage.fromIndex(page)) {
            ChatArtifactPage.CHAT -> chatContent()
            ChatArtifactPage.PLANS -> plansContent()
            ChatArtifactPage.MEDIA -> mediaContent()
        }
    }
}

/** Inline `Plans` page (`page 1`): quick `+` creation strip + active conversation plans list. */
@Composable
internal fun ChatInlinePlansPane(
    vault: VaultStore?,
    ref: ConversationRef,
    revision: Int,
    canCreate: Boolean,
    plans: CollabPlanSheetState,
    onOpenTabSplit: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val palette = vipiPalette()
    var planObjects by remember(vault, ref) { mutableStateOf<List<CollabWireObject>>(emptyList()) }
    LaunchedEffect(vault, ref, revision) {
        planObjects =
            if (vault == null) emptyList()
            else
                withContext(Dispatchers.IO) {
                    suspendRunCatching { collectConversationPlansForDrawer(vault, ref) }
                        .getOrDefault(emptyList())
                }
    }
    Column(modifier = modifier.fillMaxSize().testTag("chat-inline-plans-pane")) {
        if (canCreate) {
            val chipColors =
                AssistChipDefaults.assistChipColors(
                    containerColor = palette.surface,
                    labelColor = palette.ink,
                    leadingIconContentColor = palette.action,
                )
            val border = BorderStroke(1.dp, palette.separator.copy(alpha = 0.75f))
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier =
                    Modifier.fillMaxWidth()
                        .nestedScroll(ConsumeHorizontalOverscroll)
                        .testTag("plans-quick-create-row"),
            ) {
                item(key = "quick-trip") {
                    AssistChip(
                        onClick = { plans.showCreateTrip = true },
                        label = { Text("+ ${stringResource(R.string.plans_quick_trip)}") },
                        leadingIcon = { Icon(Icons.Outlined.Luggage, null, Modifier.size(16.dp)) },
                        colors = chipColors,
                        border = border,
                        modifier = Modifier.testTag("plans-quick-create-trip"),
                    )
                }
                item(key = "quick-checklist") {
                    AssistChip(
                        onClick = { plans.showCreateChecklist = true },
                        label = { Text("+ ${stringResource(R.string.plans_quick_list)}") },
                        leadingIcon = {
                            Icon(Icons.Outlined.Checklist, null, Modifier.size(16.dp))
                        },
                        colors = chipColors,
                        border = border,
                        modifier = Modifier.testTag("plans-quick-create-checklist"),
                    )
                }
                item(key = "quick-availability") {
                    AssistChip(
                        onClick = { plans.showCreateAvailability = true },
                        label = { Text("+ ${stringResource(R.string.plans_quick_time)}") },
                        leadingIcon = {
                            Icon(Icons.Outlined.EventAvailable, null, Modifier.size(16.dp))
                        },
                        colors = chipColors,
                        border = border,
                        modifier = Modifier.testTag("plans-quick-create-availability"),
                    )
                }
                if (onOpenTabSplit != null) {
                    item(key = "quick-split") {
                        AssistChip(
                            onClick = onOpenTabSplit,
                            label = { Text("+ ${stringResource(R.string.plans_quick_split)}") },
                            leadingIcon = {
                                Icon(
                                    Icons.AutoMirrored.Outlined.ReceiptLong,
                                    null,
                                    Modifier.size(16.dp),
                                )
                            },
                            colors = chipColors,
                            border = border,
                            modifier = Modifier.testTag("plans-quick-create-split"),
                        )
                    }
                }
                item(key = "quick-wayfind") {
                    AssistChip(
                        onClick = { plans.showCreateTrip = true },
                        label = { Text(stringResource(R.string.floor0_plans_wayfind_cta)) },
                        colors = chipColors,
                        border = border,
                        modifier = Modifier.testTag("plans-quick-wayfind"),
                    )
                }
                item(key = "quick-party-play") {
                    AssistChip(
                        onClick = { plans.showCreateAvailability = true },
                        label = { Text(stringResource(R.string.floor0_plans_play_title)) },
                        colors = chipColors,
                        border = border,
                        modifier = Modifier.testTag("plans-quick-party-play"),
                    )
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            DrawerPlansList(
                plans = planObjects,
                searchQuery = "",
                onOpenPlan = { plans.openExisting(it) },
                modifier = Modifier.align(Alignment.Center),
            )
        }
    }
}

/** Inline `Media` page (`page 2`): reuses Smart Media & Link Drawer body inline with zero modal. */
@Composable
internal fun ChatInlineMediaPane(
    vault: VaultStore?,
    ref: ConversationRef,
    isGroup: Boolean,
    revision: Int,
    blockedSenders: Set<UUID>,
    photoRepository: AttachmentRepository?,
    translation: ConversationTranslation?,
    author: (UUID) -> String,
    openPhoto: (suspend (AttachmentManifest) -> Bitmap)?,
    onJumpToMessage: (UUID) -> Unit,
    onSavedChanged: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (vault == null) {
        Box(modifier.fillMaxSize().testTag("chat-inline-media-pane"))
        return
    }
    val palette = vipiPalette()
    Column(
        modifier = modifier.fillMaxSize().padding(top = 8.dp).testTag("chat-inline-media-pane")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.floor0_media_music_queue_title),
                color = palette.secondary,
                style = MaterialTheme.typography.labelMedium,
            )
            Text(
                text = "·",
                color = palette.secondary,
                style = MaterialTheme.typography.labelMedium,
            )
            Text(
                text = stringResource(R.string.floor0_media_youtube_queue_title),
                color = palette.secondary,
                style = MaterialTheme.typography.labelMedium,
            )
        }
        ChatMediaDrawerBody(
            vault = vault,
            ref = ref,
            isGroup = isGroup,
            revision = revision,
            blockedSenders = blockedSenders,
            photoRepository = photoRepository,
            translation = translation,
            author = author,
            openPhoto = openPhoto,
            includePlansChip = false,
            onJumpToMessage = onJumpToMessage,
            onSavedChanged = onSavedChanged,
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )
    }
}

@Composable
internal fun DirectChatInlineMediaPane(
    chat: ChatSession,
    peer: UUID,
    conversation: ConversationRef.Direct,
    photoRepository: AttachmentRepository?,
    translation: ConversationTranslation?,
    author: (UUID) -> String,
    onJumpToMessage: (UUID) -> Unit,
    modifier: Modifier = Modifier,
) {
    val canFetchPhoto =
        chat.ready &&
            peer !in chat.blockedPeers &&
            !chat.needsReauthentication &&
            peer !in chat.peersNeedingRecovery
    ChatInlineMediaPane(
        vault = chat.streakVault,
        ref = conversation,
        isGroup = false,
        revision = chat.revision,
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
        onJumpToMessage = onJumpToMessage,
        onSavedChanged = { chat.bumpRevision() },
        modifier = modifier,
    )
}

/** Pull-to-refresh + compact-IME transcript guard + gesture cue shell for 1:1 `Chat` page. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DirectConversationChatPaneShell(
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    imeVisible: Boolean,
    messageLineHeight: Dp,
    loaded: Boolean,
    hasError: Boolean,
    gestures: FullMessageGestures,
    holdEducation: HoldEducation?,
    composing: Boolean,
    deferGestureCue: Boolean,
    foreground: Boolean,
    onRevealCueVisibilityChanged: (Boolean) -> Unit,
    timeline: @Composable BoxScope.() -> Unit,
) {
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(Modifier.fillMaxSize()) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val showTranscript =
                    !imeVisible ||
                        maxHeight >= messageLineHeight + 36.dp + EmbeddedMessageVerticalPadding * 2
                if (!showTranscript)
                    Box(Modifier.fillMaxSize().testTag("conversation-compact-composing"))
                if (showTranscript && !loaded && !hasError)
                    CircularProgressIndicator(Modifier.align(Alignment.Center))
                if (showTranscript && loaded) timeline()
            }
            Box(Modifier.windowInsetsPadding(ConversationWindowInsets.horizontalContent())) {
                FullMessageGestureCue(
                    gestures,
                    holdEducation,
                    composing,
                    deferGestureCue,
                    foreground = foreground,
                    onVisibilityChanged = onRevealCueVisibilityChanged,
                )
            }
        }
    }
}

internal suspend fun sendDirectConversationText(
    context: android.content.Context,
    chat: ChatSession,
    peer: UUID,
    text: String,
    loaded: Boolean,
    draftActions: MessageActionDraft,
    prepared: FullMessageTranslation?,
    etiquetteSelection: EtiquetteSendSelection,
    onClearText: () -> Unit,
    onCommitted: () -> Unit,
    onError: (String) -> Unit,
    onFinish: suspend () -> Unit,
) {
    if (!loaded) return
    val features = etiquetteSelection.applyToFeatures(draftActions.forSend(text))
    try {
        chat.sendWithFeaturesAsync(
            text,
            peer,
            features,
            preparedTranslation = prepared,
            silent = etiquetteSelection.isSilent,
        )
        draftActions.clear()
        onClearText()
        onCommitted()
        chat.requestSynchronize()
        onFinish()
    } catch (cancel: kotlinx.coroutines.CancellationException) {
        throw cancel
    } catch (failure: Exception) {
        onError(ChatSession.explanation(context, failure))
    }
}

@Composable
internal fun DirectConversationArtifactPager(
    chat: ChatSession,
    peer: UUID,
    conversation: ConversationRef.Direct,
    pagerState: PagerState,
    artifactsEnabled: Boolean,
    swipeEnabled: Boolean,
    motionEnabled: Boolean,
    scope: CoroutineScope,
    dialogs: FriendConversationDialogState,
    photoRepository: AttachmentRepository?,
    translation: ConversationTranslation?,
    author: (UUID) -> String,
    onJumpFromMedia: (UUID) -> Unit,
    modifier: Modifier = Modifier,
    chatContent: @Composable () -> Unit,
) {
    ChatArtifactsHorizontalPager(
        pagerState = pagerState,
        artifactsEnabled = artifactsEnabled,
        swipeEnabled = swipeEnabled,
        motionEnabled = motionEnabled,
        scope = scope,
        modifier = modifier,
        chatContent = chatContent,
        plansContent = {
            ChatInlinePlansPane(
                chat.streakVault,
                conversation,
                chat.revision,
                canCreate = artifactsEnabled,
                plans = dialogs.plans,
                onOpenTabSplit = if (artifactsEnabled) ({ dialogs.openTabSplit() }) else null,
                modifier =
                    Modifier.windowInsetsPadding(ConversationWindowInsets.horizontalContent()),
            )
        },
        mediaContent = {
            DirectChatInlineMediaPane(
                chat,
                peer,
                conversation,
                photoRepository,
                translation,
                author,
                onJumpFromMedia,
                modifier =
                    Modifier.windowInsetsPadding(ConversationWindowInsets.horizontalContent()),
            )
        },
    )
}
