package co.fallsoft.vipi.groups

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.CollabPlanSheetState
import co.fallsoft.vipi.chat.CollabPlansOverlaysHost
import co.fallsoft.vipi.chat.ConversationSearch
import co.fallsoft.vipi.chat.ConversationSearchSheet
import co.fallsoft.vipi.chat.HorizonCompactThreadControls
import co.fallsoft.vipi.chat.JumpBackAnchor
import co.fallsoft.vipi.chat.JumpBackAnchorPolicy
import co.fallsoft.vipi.chat.JumpBackSource
import co.fallsoft.vipi.chat.MessageReminderTarget
import co.fallsoft.vipi.chat.RemindMePresetDialog
import co.fallsoft.vipi.chat.TabSplitParticipant
import co.fallsoft.vipi.chat.TabSplitSheet
import co.fallsoft.vipi.chat.UnreadDigest
import co.fallsoft.vipi.chat.UpcomingDecisionStrip
import co.fallsoft.vipi.chat.animateOrJumpToItem
import co.fallsoft.vipi.chat.buildGroupUnreadDigest
import co.fallsoft.vipi.chat.buildTimelineEntries
import co.fallsoft.vipi.chat.currentReadingAnchorMessageId
import co.fallsoft.vipi.chat.formatGroupHeaderSubtitle
import co.fallsoft.vipi.chat.groupMemberLanguageContexts
import co.fallsoft.vipi.chat.scheduleMessageReminderWithFeedback
import co.fallsoft.vipi.chat.timelineItemIndexForId
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.ConversationTranslation
import co.fallsoft.vipi.immersion.ImmersionMode
import co.fallsoft.vipi.immersion.PracticeLanguageSwitcher
import co.fallsoft.vipi.speech.ConversationAutoplay
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Ephemeral QoL state holder for [GroupConversationScreen] keeping screen LOC compact. */
internal class GroupConversationQolState {
    var jumpBackAnchor by mutableStateOf<JumpBackAnchor?>(null)
    var initialCaptured by mutableStateOf(false)
    var unreadDigest by mutableStateOf<UnreadDigest?>(null)
    var unreadDigestDismissed by mutableStateOf(false)
    var showSearchSheet by mutableStateOf(false)
    var showTabSplitSheet by mutableStateOf(false)
    var remindTarget by mutableStateOf<MessageReminderTarget?>(null)
    val plans = CollabPlanSheetState()

    fun captureUnreadIfNeeded(
        messages: List<GroupMessage>,
        prefs: GroupPreferences,
        selfAccountId: UUID,
    ) {
        if (initialCaptured) return
        initialCaptured = true
        unreadDigest =
            buildGroupUnreadDigest(
                messages,
                prefs.read,
                selfAccountId,
                prefs.readWatermarkMs,
                prefs.explicitUnread,
            )
    }

    val activeDigest: UnreadDigest?
        get() = if (unreadDigestDismissed) null else unreadDigest
}

internal fun jumpToGroupMessageWithAnchor(
    qol: GroupConversationQolState,
    targetId: UUID,
    source: JumpBackSource,
    messages: List<GroupMessage>,
    heldCount: Int,
    list: LazyListState,
    followingLatest: Boolean,
    onFollowingLatestChange: (Boolean) -> Unit,
    onHighlight: (UUID?) -> Unit,
    motionEnabled: Boolean,
    scope: CoroutineScope,
) {
    val anchorId = currentReadingAnchorMessageId(list, messages.map { it.id }, followingLatest)
    qol.jumpBackAnchor =
        JumpBackAnchorPolicy.recordJump(
            current = qol.jumpBackAnchor,
            returnMessageID = anchorId?.toString(),
            targetMessageID = targetId.toString(),
            source = source,
            nowMs = System.currentTimeMillis(),
        )
    val entries =
        buildTimelineEntries(
            messages,
            { it.createdAt },
            { it.id },
            unreadDigest = qol.activeDigest,
        )
    val leading = (if (messages.isEmpty()) 1 else 0) + heldCount
    val index = timelineItemIndexForId(entries, targetId, leadingItemCount = leading)
    if (index >= 0) {
        onFollowingLatestChange(false)
        onHighlight(targetId)
        scope.launch { list.animateOrJumpToItem(index, motionEnabled = motionEnabled) }
    }
}

internal fun jumpBackInGroupConversation(
    qol: GroupConversationQolState,
    messages: List<GroupMessage>,
    heldCount: Int,
    list: LazyListState,
    onJumpToLatest: () -> Unit,
    onHighlight: (UUID?) -> Unit,
    motionEnabled: Boolean,
    scope: CoroutineScope,
) {
    val anchor = qol.jumpBackAnchor ?: return
    qol.jumpBackAnchor = null
    val targetUuid = runCatching { UUID.fromString(anchor.returnMessageID) }.getOrNull()
    if (targetUuid == null || messages.lastOrNull()?.id == targetUuid) {
        onJumpToLatest()
        scope.launch {
            list.animateOrJumpToItem(
                (list.layoutInfo.totalItemsCount - 1).coerceAtLeast(0),
                motionEnabled = motionEnabled,
            )
        }
        return
    }
    val entries =
        buildTimelineEntries(
            messages,
            { it.createdAt },
            { it.id },
            unreadDigest = qol.activeDigest,
        )
    val leading = (if (messages.isEmpty()) 1 else 0) + heldCount
    val index = timelineItemIndexForId(entries, targetUuid, leadingItemCount = leading)
    if (index >= 0) {
        onHighlight(targetUuid)
        scope.launch { list.animateOrJumpToItem(index, motionEnabled = motionEnabled) }
    } else {
        onJumpToLatest()
    }
}

@Composable
internal fun GroupConversationTopBar(
    chat: ChatSession,
    session: GroupsSession,
    groupID: UUID,
    group: GroupSnapshot?,
    revision: Int,
    messages: List<GroupMessage>,
    translation: ConversationTranslation,
    audio: ConversationAutoplay,
    switcher: PracticeLanguageSwitcher,
    source: String,
    target: String,
    defaultTarget: String,
    targetUsesDefault: Boolean,
    changeMode: (ImmersionMode) -> Unit,
    onLanguage: (String) -> Unit,
    onUseDefaultLanguage: () -> Unit,
    onInfo: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenGesturesGuide: () -> Unit,
    plans: CollabPlanSheetState? = null,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var groupMemberContexts by
        remember(chat, groupID) {
            mutableStateOf<Map<UUID, co.fallsoft.vipi.chat.LearningContextPayload>>(emptyMap())
        }
    LaunchedEffect(
        chat,
        groupID,
        revision,
        chat.revision,
        group,
        chat.blockedPeers,
        chat.peersNeedingRecovery,
    ) {
        groupMemberContexts =
            withContext(Dispatchers.IO) {
                chat.groupMemberLanguageContexts(groupID, group, includeSelf = true)
            }
    }
    val groupLanguageCount =
        remember(groupMemberContexts) {
            groupMemberContexts.values.mapNotNull { it.practice }.distinct().size
        }
    val groupMemberCount = group?.effectiveMemberCount ?: 0
    val groupHeaderSubtitle =
        remember(context, groupMemberCount, groupLanguageCount) {
            formatGroupHeaderSubtitle(
                context,
                memberCount = groupMemberCount,
                sharedLanguageCount = groupLanguageCount,
            )
        }
    val horizonIdentitySubtitle =
        remember(context, groupMemberCount, groupHeaderSubtitle) {
            if (groupMemberCount > 0) {
                context.resources.getQuantityString(
                    R.plurals.group_header_people,
                    groupMemberCount,
                    groupMemberCount,
                )
            } else {
                groupHeaderSubtitle?.compact
            }
        }
    val (selfMeta, selfScene, participants) =
        rememberGroupHorizonProps(
            chat = chat,
            group = group,
            selfAccount = session.account,
            isActiveMember = session.isActive(groupID) && group?.role(session.account) != null,
        )
    Column(Modifier.fillMaxWidth()) {
        val bStore = co.fallsoft.vipi.broadcasts.BroadcastsLocalStore.activeInstanceOrNull()
        co.fallsoft.vipi.broadcasts.ParticipantChatHorizonHeader(
            selfUserId = selfMeta.first,
            selfDisplayName = selfMeta.second,
            selfPlaceId = selfMeta.third,
            selfActiveBuildingId = selfScene.first,
            selfMirrorIdentity = selfScene.second,
            participants = participants,
            broadcastHooks =
                co.fallsoft.vipi.broadcasts.ParticipantBroadcastHooks(
                    store = bStore,
                    onSyncIncoming = {
                        bStore?.let {
                            co.fallsoft.vipi.chat.CircleBroadcastPublisher.syncIncoming(
                                chat,
                                it,
                                force = true,
                            )
                        }
                    },
                    onPublish = { content ->
                        bStore?.let {
                            co.fallsoft.vipi.chat.CircleBroadcastPublisher.publish(
                                chat = chat,
                                store = it,
                                selfId = selfMeta.first,
                                selfName = selfMeta.second,
                                content = content,
                            )
                        }
                    },
                ),
            backControl = { co.fallsoft.vipi.chat.HorizonBackPillButton(onBack) },
            identityControl = {
                co.fallsoft.vipi.chat.HorizonIdentityPillContent(
                    name = group?.title ?: "Group",
                    peerId = groupID,
                    subtitle = horizonIdentitySubtitle,
                    onClick = onInfo,
                    clickLabel = stringResource(R.string.group_field_info),
                )
            },
            trailingControls = {
                HorizonCompactThreadControls(
                    languageSource = source,
                    languageTarget = target,
                    languageDefaultTarget = defaultTarget,
                    languageUsesDefault = targetUsesDefault,
                    onLanguage = { selected ->
                        switcher.switchLanguage(selected, messages.map { it.text }) {
                            onLanguage(selected)
                        }
                    },
                    onUseDefaultLanguage = {
                        switcher.switchLanguage(
                            defaultTarget,
                            messages.map { it.text },
                            onUseDefaultLanguage,
                        )
                    },
                    mode = translation.mode,
                    onMode = {
                        audio.stopPlayback()
                        changeMode(
                            if (translation.mode == ImmersionMode.FULL_MESSAGES)
                                ImmersionMode.NEW_WORD
                            else ImmersionMode.FULL_MESSAGES
                        )
                    },
                    autoplay = audio.enabled,
                    audioAvailable = true,
                    onAutoplay = {
                        if (GroupsV2LargeRoomGuard.allowsContinuousTtsAutoplay(group)) {
                            audio.setAutoplayEnabled(!audio.enabled)
                        } else {
                            audio.setAutoplayEnabled(false)
                        }
                    },
                )
                var groupMenuOpen by remember { mutableStateOf(false) }
                Box {
                    IconButton(
                        onClick = { groupMenuOpen = true },
                        modifier = Modifier.size(32.dp).testTag("group-conversation-options"),
                    ) {
                        Icon(
                            Icons.Outlined.MoreVert,
                            stringResource(R.string.chat_options_content_desc),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    DropdownMenu(
                        expanded = groupMenuOpen,
                        onDismissRequest = { groupMenuOpen = false },
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(stringResource(R.string.conversation_search_action))
                            },
                            leadingIcon = { Icon(Icons.Outlined.Search, null) },
                            modifier = Modifier.testTag("group-conversation-search"),
                            onClick = {
                                groupMenuOpen = false
                                onOpenSearch()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.group_message_gestures)) },
                            leadingIcon = { Icon(Icons.Outlined.TouchApp, null) },
                            modifier = Modifier.testTag("group-conversation-gestures"),
                            onClick = {
                                groupMenuOpen = false
                                onOpenGesturesGuide()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.group_field_info)) },
                            leadingIcon = { Icon(Icons.Outlined.Groups, null) },
                            onClick = {
                                groupMenuOpen = false
                                onInfo()
                            },
                        )
                    }
                }
            },
        )
        UpcomingDecisionStrip(
            vault = session.store.vault,
            ref = remember(groupID) { ConversationRef.Group(groupID) },
            revision = revision,
            dismissedIds = plans?.dismissedDecisionIds.orEmpty(),
            enabled = plans != null && session.isActive(groupID),
            onOpenDecision = { plans?.openDecisionId = it },
            onDismissDecision = { plans?.dismissDecisionBanner(it) },
        )
    }
}

@Composable
internal fun GroupConversationQolOverlays(
    chat: ChatSession,
    session: GroupsSession,
    ref: ConversationRef.Group,
    group: GroupSnapshot? = null,
    messages: List<GroupMessage>,
    translation: ConversationTranslation,
    qol: GroupConversationQolState,
    author: (UUID) -> String,
    scope: CoroutineScope? = null,
    onError: (String) -> Unit = {},
    onSelectSearchHit: (UUID) -> Unit,
) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val activeScope = scope ?: androidx.compose.runtime.rememberCoroutineScope()
    if (qol.showTabSplitSheet && group != null) {
        val tabSplitCap = GroupsV2LargeRoomGuard.maxTabSplitParticipants(group)
        val orderedMembers =
            group.members.sortedByDescending { it.id == session.account }.take(tabSplitCap)
        val participants = orderedMembers.map { m ->
            TabSplitParticipant(
                id = m.id,
                name = if (m.id == session.account) author(m.id) else m.name,
                isSelf = m.id == session.account,
            )
        }
        TabSplitSheet(
            chat = chat,
            participants = participants,
            group = group,
            groupsSession = session,
            scope = activeScope,
            onCompleted = { session.revision++ },
            onError = onError,
            onDismiss = { qol.showTabSplitSheet = false },
        )
    }
    if (qol.showSearchSheet) {
        ConversationSearchSheet(
            author = author,
            search = { query ->
                ConversationSearch.searchGroupMessages(
                    vault = session.store.vault,
                    query = query,
                    messages = messages,
                    liveTranslation = { id, text -> translation.state(id, text)?.value },
                )
            },
            onSelectHit = onSelectSearchHit,
            onDismiss = { qol.showSearchSheet = false },
        )
    }
    qol.remindTarget?.let { target ->
        RemindMePresetDialog(
            onSelectPreset = { preset ->
                qol.remindTarget = null
                scheduleMessageReminderWithFeedback(
                    context = context,
                    accountUserId = chat.userID,
                    vault = session.store.vault,
                    ref = ref,
                    target = target,
                    preset = preset,
                    locale = locale,
                    onChanged = { session.revision++ },
                )
            },
            onDismiss = { qol.remindTarget = null },
        )
    }
    CollabPlansOverlaysHost(
        chat = chat,
        vault = session.store.vault,
        ref = ref,
        plans = qol.plans,
        author = author,
        translation = translation,
        scope = activeScope,
        groupsSession = session,
        group = group,
        onJumpToMessage = onSelectSearchHit,
        onMutated = { session.revision++ },
        onError = onError,
    )
}

@Composable
internal fun GroupConversationStatusBanners(
    session: GroupsSession,
    safetyNotice: String?,
    source: String,
    target: String,
    translation: ConversationTranslation,
    switcher: PracticeLanguageSwitcher,
) {
    GroupNotice(session)
    safetyNotice?.let { notice ->
        Text(
            notice,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
        )
    }
    switcher.downloadingNames?.let { names ->
        Row(
            Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
            Text(
                stringResource(R.string.downloading_named_languages, names),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    switcher.errorNotice?.let { notice ->
        TextButton(
            onClick = {
                switcher.requestModels(setOf(source, target) + translation.missingInputLanguages)
            }
        ) {
            Text(notice, color = MaterialTheme.colorScheme.error)
        }
    }
    if (
        translation.preparationFailed &&
            switcher.downloadingNames == null &&
            switcher.errorNotice == null
    ) {
        TextButton(
            onClick = {
                switcher.requestModels(setOf(source, target) + translation.missingInputLanguages)
            }
        ) {
            Text(stringResource(R.string.lookup_download))
        }
    }
}
