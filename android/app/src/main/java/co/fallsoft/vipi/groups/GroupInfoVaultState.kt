package co.fallsoft.vipi.groups

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ChatSession
import co.fallsoft.vipi.chat.LearningContextPayload
import co.fallsoft.vipi.chat.ReactionCornerHintStore
import co.fallsoft.vipi.chat.SavedMessageStore
import co.fallsoft.vipi.chat.autoLinks
import co.fallsoft.vipi.chat.groupMemberLanguageContexts
import co.fallsoft.vipi.chat.isChatLanguageSharingEnabled
import co.fallsoft.vipi.chat.isGlobalLanguageSharingEnabled
import co.fallsoft.vipi.chat.ownEffectiveLearningContext
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.immersion.ChatGesturesGuideStore
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.immersion.FullMessageGestures
import co.fallsoft.vipi.immersion.ImmersionMode
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class GroupTimelineBatch(
    val newestDesc: List<Pair<String, GroupMessage>>,
    val held: List<GroupIncoming>,
    val savedIds: Set<UUID>,
    val preferences: GroupPreferences?,
    val senderNames: Map<UUID, String>,
)

internal suspend fun loadGroupTimelineBatch(
    session: GroupsSession,
    groupID: UUID,
    ref: ConversationRef.Group,
    existingSenderIds: Set<UUID>,
    needPreferences: Boolean,
): GroupTimelineBatch =
    withContext(Dispatchers.IO) {
        val newestDesc = session.pageMessages(groupID, before = null, limit = 50)
        val held = session.heldMessages(groupID)
        val saved = SavedMessageStore.savedMessageIds(session.store.vault, ref)
        val prefs = if (needPreferences) session.preferences(groupID) else null
        val senderIds = buildSet {
            addAll(existingSenderIds)
            newestDesc.forEach { add(it.second.sender) }
        }
        val names =
            senderIds
                .mapNotNull { id -> session.savedSenderName(groupID, id)?.let { id to it } }
                .toMap()
        GroupTimelineBatch(newestDesc, held, saved, prefs, names)
    }

@Composable
internal fun rememberGroupGesturesGuideDismissed(session: GroupsSession): MutableState<Boolean> {
    val state = remember(session) { mutableStateOf(true) }
    LaunchedEffect(session.store.vault) {
        val vault = session.store.vault
        state.value = withContext(Dispatchers.IO) { ChatGesturesGuideStore.isDismissed(vault) }
    }
    return state
}

@Composable
internal fun rememberGroupGesturesWithHints(
    session: GroupsSession,
    groupID: UUID,
    mode: ImmersionMode,
    scope: CoroutineScope,
): FullMessageGestures {
    val gestures =
        remember(session, groupID, mode) {
            FullMessageGestures().also {
                it.mode = mode
                it.actions.onOverlayOpened = {
                    val vault = session.store.vault
                    scope.launch {
                        val updated =
                            withContext(Dispatchers.IO) {
                                ReactionCornerHintStore.recordOpen(vault)
                            }
                        it.actions.reactionCornerOpens = updated
                    }
                }
            }
        }
    LaunchedEffect(gestures, session.store.vault) {
        val vault = session.store.vault
        gestures.actions.reactionCornerOpens =
            withContext(Dispatchers.IO) { ReactionCornerHintStore.openCount(vault) }
    }
    return gestures
}

@Composable
internal fun rememberGroupInfoVaultState(
    chat: ChatSession,
    session: GroupsSession,
    revision: Int,
    chatRevision: Int,
    groupID: UUID,
    group: GroupSnapshot?,
    people: List<ChatProfile>,
): GroupInfoVaultSnapshot {
    var vaultState by remember(session, groupID) { mutableStateOf(GroupInfoVaultSnapshot()) }
    LaunchedEffect(session, chat, revision, chatRevision, groupID, group, people) {
        vaultState = loadGroupInfoVaultSnapshot(chat, session, groupID, group, people)
    }
    return vaultState
}

internal data class GroupComposerVaultSnapshot(
    val loaded: Boolean = false,
    val isUnbootstrapped: Boolean = false,
    val bootstrapSyncPending: Boolean = false,
    val autoLinksEnabled: Boolean = false,
)

internal suspend fun loadGroupComposerVaultSnapshot(
    session: GroupsSession,
    groupID: UUID,
): GroupComposerVaultSnapshot =
    withContext(Dispatchers.IO) {
        suspendRunCatching {
                GroupComposerVaultSnapshot(
                    loaded = true,
                    isUnbootstrapped = session.isUnbootstrapped(groupID),
                    bootstrapSyncPending = session.isBootstrapSyncPending(groupID),
                    autoLinksEnabled = session.store.vault.autoLinks(),
                )
            }
            .getOrDefault(GroupComposerVaultSnapshot(loaded = true))
    }

internal data class GroupInfoVaultSnapshot(
    val loaded: Boolean = false,
    val isUnbootstrapped: Boolean = false,
    val bootstrapSyncPending: Boolean = false,
    val hasMembershipConflict: Boolean = false,
    val approvedMemberIds: Set<UUID> = emptySet(),
    val hasRejectedApproval: Boolean = false,
    val pendingChanges: Int = 0,
    val pendingDescriptions: List<String> = emptyList(),
    val recoveryCancelled: Boolean = false,
    val heldControls: List<GroupIncoming> = emptyList(),
    val pendingApprovals: List<GroupPendingControl> = emptyList(),
    val bootstrappableApprovalIds: Set<UUID> = emptySet(),
    val globalSharing: Boolean = false,
    val groupSharing: Boolean = true,
    val ownGroupContext: LearningContextPayload? = null,
    val memberContexts: Map<UUID, LearningContextPayload> = emptyMap(),
    val muted: Boolean = false,
    val savedSenderNames: Map<UUID, String> = emptyMap(),
)

internal suspend fun loadGroupInfoVaultSnapshot(
    chat: ChatSession,
    session: GroupsSession,
    groupID: UUID,
    group: GroupSnapshot?,
    people: List<ChatProfile>,
): GroupInfoVaultSnapshot =
    withContext(Dispatchers.IO) {
        suspendRunCatching {
                val groupRef = ConversationRef.Group(groupID)
                val approvals = session.pendingApprovals(groupID)
                val bootstrappable =
                    approvals.filter { session.canBootstrap(it) }.mapTo(HashSet()) { it.id }
                val senderNames =
                    group
                        ?.joinRequests
                        ?.mapNotNull { req ->
                            session.savedSenderName(groupID, req.userId)?.let { req.userId to it }
                        }
                        ?.toMap()
                        .orEmpty()
                GroupInfoVaultSnapshot(
                    loaded = true,
                    isUnbootstrapped = session.isUnbootstrapped(groupID),
                    bootstrapSyncPending = session.isBootstrapSyncPending(groupID),
                    hasMembershipConflict = session.hasMembershipConflict(groupID),
                    approvedMemberIds = session.approvedMemberIds(groupID),
                    hasRejectedApproval = session.hasRejectedApproval(groupID),
                    pendingChanges = session.pendingChanges(groupID),
                    pendingDescriptions = session.pendingDescriptions(groupID, people),
                    recoveryCancelled = session.recoveryCancelled(groupID),
                    heldControls = session.heldControls(groupID),
                    pendingApprovals = approvals,
                    bootstrappableApprovalIds = bootstrappable,
                    globalSharing = chat.isGlobalLanguageSharingEnabled(),
                    groupSharing = chat.isChatLanguageSharingEnabled(groupRef),
                    ownGroupContext = chat.ownEffectiveLearningContext(groupRef),
                    memberContexts =
                        chat.groupMemberLanguageContexts(groupID, group, includeSelf = true),
                    muted = session.preferences(groupID).muted,
                    savedSenderNames = senderNames,
                )
            }
            .getOrDefault(GroupInfoVaultSnapshot(loaded = true))
    }
