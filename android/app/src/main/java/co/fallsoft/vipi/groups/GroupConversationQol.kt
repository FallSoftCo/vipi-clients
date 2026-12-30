package co.fallsoft.vipi.groups

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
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
    var autoPlayVoiceMessageId by mutableStateOf<UUID?>(null)
    var autoPlayVoiceTrigger by androidx.compose.runtime.mutableIntStateOf(0)
    val playedWalkieIds = co.fallsoft.vipi.chat.WalkieAutoplayDeduplicator()
    val plans = CollabPlanSheetState()

    fun consumeAutoPlay(messageId: UUID) {
        if (autoPlayVoiceMessageId == messageId) {
            autoPlayVoiceMessageId = null
        }
    }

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

internal data class GroupTopBarLanguageState(
    val source: String,
    val target: String,
    val defaultTarget: String,
    val targetUsesDefault: Boolean,
    val changeMode: (ImmersionMode) -> Unit,
    val onLanguage: (String) -> Unit,
    val onUseDefaultLanguage: () -> Unit,
)

internal data class GroupTopBarActions(
    val onInfo: () -> Unit,
    val onOpenSearch: () -> Unit,
    val onTopBarHeightChanged: (Int) -> Unit = {},
    val onBack: () -> Unit,
)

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
    language: GroupTopBarLanguageState,
    plans: CollabPlanSheetState? = null,
    horizonCollapseTrigger: Int = 0,
    deepImmersionTooltip: co.fallsoft.vipi.chat.DeepImmersionHeaderTooltipState? = null,
    actions: GroupTopBarActions,
) {
    val source = language.source
    val target = language.target
    val defaultTarget = language.defaultTarget
    val targetUsesDefault = language.targetUsesDefault
    val changeMode = language.changeMode
    val onLanguage = language.onLanguage
    val onUseDefaultLanguage = language.onUseDefaultLanguage
    val onInfo = actions.onInfo
    val onOpenSearch = actions.onOpenSearch
    val onTopBarHeightChanged = actions.onTopBarHeightChanged
    val onBack = actions.onBack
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
    Column(Modifier.fillMaxWidth().onSizeChanged { onTopBarHeightChanged(it.height) }) {
        val voiceScope = androidx.compose.runtime.rememberCoroutineScope()
        val broadcastHooks =
            co.fallsoft.vipi.chat.rememberParticipantBroadcastHooks(
                context = context,
                chat = chat,
                selfId = selfMeta.first,
                selfName = selfMeta.second,
                scope = voiceScope,
            )
        co.fallsoft.vipi.broadcasts.ParticipantChatHorizonHeader(
            self =
                co.fallsoft.vipi.broadcasts.ParticipantHorizonSelfInfo(
                    userId = selfMeta.first,
                    displayName = selfMeta.second,
                    placeId = selfMeta.third,
                    activeBuildingId = selfScene.first,
                    mirrorIdentity = selfScene.second,
                ),
            participants = participants,
            broadcastHooks = broadcastHooks,
            collapseTrigger = horizonCollapseTrigger,
            slots =
                co.fallsoft.vipi.broadcasts.ParticipantHorizonHeaderSlots(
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
                            language =
                                co.fallsoft.vipi.chat.HorizonLanguageControlsState(
                                    source = source,
                                    target = target,
                                    defaultTarget = defaultTarget,
                                    usesDefault = targetUsesDefault,
                                    onLanguage = { selected ->
                                        switcher.switchLanguage(
                                            selected,
                                            messages.map { it.text },
                                        ) {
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
                                ),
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
                            deepImmersionTooltip = deepImmersionTooltip,
                        )
                        GroupOptionsMenuButton(
                            onOpenSearch = onOpenSearch,
                            onInfo = onInfo,
                        )
                    },
                ),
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
private fun GroupOptionsMenuButton(
    onOpenSearch: () -> Unit,
    onInfo: () -> Unit,
) {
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
        DropdownMenu(expanded = groupMenuOpen, onDismissRequest = { groupMenuOpen = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.conversation_search_action)) },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                modifier = Modifier.testTag("group-conversation-search"),
                onClick = {
                    groupMenuOpen = false
                    onOpenSearch()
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

internal data class GroupFloatingActionEnv(
    val session: GroupsSession,
    val safetyNotice: String?,
    val actionError: Boolean,
    val composerIssue: GroupComposerIssueSnapshot,
    val source: String,
    val target: String,
    val translation: ConversationTranslation,
    val switcher: PracticeLanguageSwitcher,
    val speech: co.fallsoft.vipi.speech.SpeechPlayback,
    val downloadsEnabled: Boolean,
    val voiceHelp: Boolean,
    val warmups: Map<String, String>,
    val imeVisible: Boolean,
    val scope: kotlinx.coroutines.CoroutineScope,
    val isActiveMember: Boolean = true,
    val notificationPrompts: co.fallsoft.vipi.notifications.NotificationPromptCoordinator? = null,
    val notificationPreviews: Boolean = true,
    val onNotificationPermission: () -> Unit = {},
    val onClearSafetyNotice: () -> Unit,
    val onClearActionError: () -> Unit,
)

@Composable
internal fun rememberGroupFloatingChatAction(
    env: GroupFloatingActionEnv
): co.fallsoft.vipi.chat.FloatingChatAction? {
    val notificationAction =
        co.fallsoft.vipi.chat.rememberNotificationPromptFloatingAction(
            coordinator = env.notificationPrompts,
            showSenderAndMessage = env.notificationPreviews,
            eligible = env.isActiveMember,
            onPermissionChanged = env.onNotificationPermission,
        )
    val context = LocalContext.current
    val translationRetry =
        env.switcher.errorNotice != null ||
            (env.translation.preparationFailed && env.switcher.downloadingNames == null)
    val voiceSettingsNeeded =
        co.fallsoft.vipi.immersion.shouldShowSpeechPreparationHelp(
            context = context,
            target = env.target,
            showVoiceHelp = env.voiceHelp,
            speechState = env.speech.state,
            downloadsEnabled = env.downloadsEnabled,
            imeVisible = env.imeVisible,
        )
    val actionErrorText =
        if (env.actionError) context.getString(R.string.message_react_unavailable) else null
    val distinctNotices =
        listOfNotNull(
                env.session.notice,
                env.safetyNotice,
                env.composerIssue.mediaError,
                actionErrorText,
            )
            .distinct()
    val kind =
        co.fallsoft.vipi.chat.selectPriorityFloatingIssue(
            groupUnbootstrapped = env.composerIssue.unbootstrapped,
            translationRetryNeeded = translationRetry,
            voiceSettingsNeeded = voiceSettingsNeeded,
            hasNoticeError = distinctNotices.isNotEmpty(),
            notificationsPromptActive = notificationAction != null,
        ) ?: return null
    return when (kind) {
        co.fallsoft.vipi.chat.FloatingChatIssueKind.GROUP_RESYNC -> {
            val title =
                context.getString(
                    if (env.composerIssue.bootstrapSyncPending)
                        R.string.group_unbootstrapped_syncing_title
                    else R.string.group_unbootstrapped_banner_title
                )
            val detail =
                context.getString(
                    if (env.composerIssue.soleOwner) R.string.group_unbootstrapped_sole_owner_detail
                    else R.string.group_unbootstrapped_banner_detail
                )
            co.fallsoft.vipi.chat.FloatingChatAction(
                id = "group-resync-${env.composerIssue.bootstrapSyncPending}",
                contentDescription = title,
                dialogTitle = title,
                dialogDetail = detail,
                primaryLabel = context.getString(R.string.groups_refresh_single_action),
                icon = co.fallsoft.vipi.chat.floatingChatActionIcon(kind),
                isProgress = env.composerIssue.bootstrapSyncPending,
                onPrimary = { env.scope.launch { env.session.refresh() } },
            )
        }
        co.fallsoft.vipi.chat.FloatingChatIssueKind.DOWNLOAD_LANGUAGES -> {
            val detail = env.switcher.errorNotice ?: context.getString(R.string.lookup_download)
            co.fallsoft.vipi.chat.FloatingChatAction(
                id = "group-download-languages",
                contentDescription = detail,
                dialogTitle = context.getString(R.string.lookup_download),
                dialogDetail = detail,
                primaryLabel = context.getString(R.string.try_again),
                icon = co.fallsoft.vipi.chat.floatingChatActionIcon(kind),
                isError = env.switcher.errorNotice != null,
                onPrimary = {
                    env.switcher.requestModels(
                        setOf(env.source, env.target) + env.translation.missingInputLanguages
                    )
                },
            )
        }
        co.fallsoft.vipi.chat.FloatingChatIssueKind.VOICE_SETTINGS -> {
            val detail =
                env.speech.error ?: context.getString(R.string.speech_voices_not_ready_short)
            co.fallsoft.vipi.chat.FloatingChatAction(
                id = "group-voice-settings",
                contentDescription = detail,
                dialogTitle = context.getString(R.string.speech_voices_not_ready_short),
                dialogDetail = detail,
                primaryLabel = context.getString(R.string.speech_settings_action),
                secondaryLabel = context.getString(R.string.speech_retry_voices_action),
                icon = co.fallsoft.vipi.chat.floatingChatActionIcon(kind),
                onPrimary = {
                    runCatching {
                        context.startActivity(
                            android.content.Intent("android.settings.TTS_SETTINGS")
                        )
                    }
                },
                onSecondary = { env.speech.prepare(env.warmups) },
            )
        }
        co.fallsoft.vipi.chat.FloatingChatIssueKind.NOTICE_ERROR,
        co.fallsoft.vipi.chat.FloatingChatIssueKind.DEVICE_RECOVERY,
        co.fallsoft.vipi.chat.FloatingChatIssueKind.SECURITY_CHANGED ->
            co.fallsoft.vipi.chat.FloatingChatAction(
                id = "group-notice-${distinctNotices.joinToString("|").hashCode()}",
                contentDescription = distinctNotices.first(),
                dialogTitle = distinctNotices.first(),
                dialogDetail = distinctNotices.joinToString("\n\n"),
                primaryLabel =
                    if (env.session.notice != null)
                        context.getString(R.string.groups_refresh_single_action)
                    else context.getString(android.R.string.ok),
                icon =
                    co.fallsoft.vipi.chat.floatingChatActionIcon(
                        co.fallsoft.vipi.chat.FloatingChatIssueKind.NOTICE_ERROR
                    ),
                isError = true,
                onPrimary = {
                    if (env.session.notice != null) {
                        env.scope.launch { env.session.refresh() }
                    }
                    env.onClearSafetyNotice()
                    env.onClearActionError()
                },
            )
        co.fallsoft.vipi.chat.FloatingChatIssueKind.NOTIFICATIONS -> notificationAction
    }
}

@Composable
internal fun rememberGroupFloatingTimelineClearanceDp(
    action: co.fallsoft.vipi.chat.FloatingChatAction?,
    targetLanguage: String,
    speech: co.fallsoft.vipi.speech.SpeechPlayback,
    downloadsEnabled: Boolean,
    suppressed: Boolean,
    imeVisible: Boolean,
): androidx.compose.ui.unit.Dp {
    val actionVisible =
        co.fallsoft.vipi.chat.shouldShowFloatingChatAction(
            actionPresent = action != null,
            suppressed = suppressed,
            imeVisible = imeVisible,
        )
    val voicePillVisible =
        co.fallsoft.vipi.immersion.rememberFloatingNaturalVoicePillVisible(
            target = targetLanguage,
            speech = speech,
            downloadsEnabled = downloadsEnabled,
            suppressed = suppressed,
            imeVisible = imeVisible,
        )
    return androidx.compose.ui.unit.Dp(
        co.fallsoft.vipi.chat
            .floatingChatRailBottomClearanceDp(
                actionVisible = actionVisible,
                voicePillVisible = voicePillVisible,
            )
            .toFloat()
    )
}

internal data class GroupFloatingRailBundle(
    val env: GroupFloatingActionEnv,
    val action: co.fallsoft.vipi.chat.FloatingChatAction?,
    val timelineBottomPadding: androidx.compose.ui.unit.Dp,
)

@Composable
internal fun rememberGroupFloatingRailBundle(
    env: GroupFloatingActionEnv,
    suppressed: Boolean,
): GroupFloatingRailBundle {
    val action = rememberGroupFloatingChatAction(env)
    val padding =
        rememberGroupFloatingTimelineClearanceDp(
            action = action,
            targetLanguage = env.target,
            speech = env.speech,
            downloadsEnabled = env.downloadsEnabled,
            suppressed = suppressed,
            imeVisible = env.imeVisible,
        )
    return GroupFloatingRailBundle(env = env, action = action, timelineBottomPadding = padding)
}

@Composable
internal fun GroupFloatingActionRailHost(
    env: GroupFloatingActionEnv,
    suppressed: Boolean,
    modifier: Modifier = Modifier,
    action: co.fallsoft.vipi.chat.FloatingChatAction? = null,
    usePrecomputedAction: Boolean = false,
) {
    val resolvedAction = if (usePrecomputedAction) action else rememberGroupFloatingChatAction(env)
    co.fallsoft.vipi.chat.FloatingChatActionRail(
        action = resolvedAction,
        targetLanguage = env.target,
        speech = env.speech,
        downloadsEnabled = env.downloadsEnabled,
        suppressed = suppressed,
        imeVisible = env.imeVisible,
        modifier = modifier,
    )
}
