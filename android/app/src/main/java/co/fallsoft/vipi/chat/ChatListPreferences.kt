package co.fallsoft.vipi.chat

import co.fallsoft.vipi.crypto.VaultStore
import co.fallsoft.vipi.groups.GroupPreferences
import co.fallsoft.vipi.groups.GroupPushLevel
import co.fallsoft.vipi.groups.GroupSnapshot
import co.fallsoft.vipi.groups.GroupsSession
import co.fallsoft.vipi.groups.GroupsV2Policy
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.notifications.DeferredAlertScheduler
import co.fallsoft.vipi.notifications.MessageReminderWorker
import co.fallsoft.vipi.notifications.PushDelivery
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal data class ChatListPrefs(
    val pinnedAtMs: Long? = null,
    val archived: Boolean = false,
    val manualUnread: Boolean = false,
    val muted: Boolean = false,
) {
    val isPinned: Boolean
        get() = pinnedAtMs != null

    val isDefault: Boolean
        get() = pinnedAtMs == null && !archived && !manualUnread && !muted
}

internal enum class InboxFilterMode(val wire: String) {
    ALL("all"),
    UNREAD("unread"),
    GROUPS("groups"),
}

internal enum class PinDecision(val allowed: Boolean, val reason: String) {
    OK(true, "ok"),
    UNARCHIVE_AND_PIN(true, "unarchive_and_pin"),
    PIN_LIMIT_REACHED(false, "pin_limit_reached"),
}

/**
 * Pure chat-list management rules matching `qa/protocol/chat-list-prefs-v1.json`. Shared by DM
 * vault persistence, GV2 group persistence, push suppression, and inbox UI.
 */
internal object ChatListRules {
    const val VERSION = 1
    const val MAX_PINNED = 5
    const val UNPIN_ON_ARCHIVE = true
    const val DM_VAULT_KIND = "conversation-list-prefs"

    fun canPin(
        existingPinned: Int,
        alreadyPinned: Boolean,
        archived: Boolean,
        maxPinned: Int = MAX_PINNED,
    ): PinDecision =
        when {
            alreadyPinned -> PinDecision.OK
            existingPinned >= maxPinned -> PinDecision.PIN_LIMIT_REACHED
            archived -> PinDecision.UNARCHIVE_AND_PIN
            else -> PinDecision.OK
        }

    fun applyPinToggle(
        current: ChatListPrefs,
        existingPinned: Int,
        nowMs: Long,
        maxPinned: Int = MAX_PINNED,
    ): Pair<ChatListPrefs, PinDecision> {
        if (current.isPinned) {
            return current.copy(pinnedAtMs = null) to PinDecision.OK
        }
        val decision =
            canPin(
                existingPinned = existingPinned,
                alreadyPinned = false,
                archived = current.archived,
                maxPinned = maxPinned,
            )
        return when (decision) {
            PinDecision.PIN_LIMIT_REACHED -> current to decision
            PinDecision.UNARCHIVE_AND_PIN ->
                current.copy(archived = false, pinnedAtMs = nowMs) to decision
            PinDecision.OK -> current.copy(pinnedAtMs = nowMs) to decision
        }
    }

    fun applyGroupPinToggle(
        current: GroupPreferences,
        existingPinned: Int,
        nowMs: Long,
        maxPinned: Int = MAX_PINNED,
    ): Pair<GroupPreferences, PinDecision> {
        if (current.isPinned) {
            return current.copy(pinnedAtMs = null) to PinDecision.OK
        }
        val decision =
            canPin(
                existingPinned = existingPinned,
                alreadyPinned = false,
                archived = current.archived,
                maxPinned = maxPinned,
            )
        return when (decision) {
            PinDecision.PIN_LIMIT_REACHED -> current to decision
            PinDecision.UNARCHIVE_AND_PIN ->
                current.copy(archived = false, pinnedAtMs = nowMs) to decision
            PinDecision.OK -> current.copy(pinnedAtMs = nowMs) to decision
        }
    }

    fun applyArchive(current: ChatListPrefs, archived: Boolean): ChatListPrefs =
        if (archived && UNPIN_ON_ARCHIVE) {
            current.copy(archived = true, pinnedAtMs = null)
        } else {
            current.copy(archived = archived)
        }

    fun applyGroupArchive(current: GroupPreferences, archived: Boolean): GroupPreferences =
        if (archived && UNPIN_ON_ARCHIVE) {
            current.copy(archived = true, pinnedAtMs = null)
        } else {
            current.copy(archived = archived)
        }

    fun shouldAutoUnarchive(
        archived: Boolean,
        isIncoming: Boolean,
        isNewMessage: Boolean,
        isSilent: Boolean,
        isMuted: Boolean,
    ): Boolean = archived && isIncoming && isNewMessage && !isSilent && !isMuted

    fun showsUnread(realUnread: Int, manualUnread: Boolean): Boolean =
        realUnread > 0 || manualUnread

    fun badgeContribution(
        realUnread: Int,
        manualUnread: Boolean,
        muted: Boolean,
        archived: Boolean,
    ): Int =
        when {
            muted || archived -> 0
            realUnread > 0 -> realUnread
            manualUnread -> 1
            else -> 0
        }

    fun <T> sortMainAndArchived(
        items: List<T>,
        key: (T) -> String,
        timestampMs: (T) -> Long?,
        pinnedAtMs: (T) -> Long?,
        archived: (T) -> Boolean,
    ): Pair<List<T>, List<T>> {
        val (archivedItems, mainItems) = items.partition(archived)
        val mainSorted = mainItems.sortedWith { a, b ->
            val pinA = pinnedAtMs(a)
            val pinB = pinnedAtMs(b)
            when {
                pinA != null && pinB == null -> -1
                pinA == null && pinB != null -> 1
                pinA != null && pinB != null -> {
                    val byPin = pinB.compareTo(pinA)
                    if (byPin != 0) byPin else key(a).compareTo(key(b))
                }
                else ->
                    compareNullableDescThenKeyAsc(
                        timestampMs(a),
                        key(a),
                        timestampMs(b),
                        key(b),
                    )
            }
        }
        val archivedSorted = archivedItems.sortedWith { a, b ->
            compareNullableDescThenKeyAsc(timestampMs(a), key(a), timestampMs(b), key(b))
        }
        return mainSorted to archivedSorted
    }

    fun <T> filterEntries(
        items: List<T>,
        filter: InboxFilterMode,
        isGroup: (T) -> Boolean,
        realUnread: (T) -> Int,
        manualUnread: (T) -> Boolean,
        archived: (T) -> Boolean,
    ): List<T> = items.filter { item ->
        if (archived(item)) return@filter false
        when (filter) {
            InboxFilterMode.ALL -> true
            InboxFilterMode.UNREAD -> showsUnread(realUnread(item), manualUnread(item))
            InboxFilterMode.GROUPS -> isGroup(item)
        }
    }

    private fun compareNullableDescThenKeyAsc(
        tsA: Long?,
        keyA: String,
        tsB: Long?,
        keyB: String,
    ): Int {
        val byTime =
            if (tsA == null) {
                if (tsB == null) 0 else 1
            } else if (tsB == null) {
                -1
            } else {
                tsB.compareTo(tsA)
            }
        return if (byTime != 0) byTime else keyA.compareTo(keyB)
    }
}

internal object ChatListPrefsStore {
    const val KIND = ChatListRules.DM_VAULT_KIND
    private const val DIRECT_PREFIX = "direct:"

    fun storageKey(peer: UUID): String = ConversationRef.Direct(peer).storageKey

    fun encode(prefs: ChatListPrefs): ByteArray {
        val obj =
            JSONObject()
                .put("version", ChatListRules.VERSION)
                .put("muted", prefs.muted)
                .put("archived", prefs.archived)
                .put("manual_unread", prefs.manualUnread)
        if (prefs.pinnedAtMs != null) {
            obj.put("pinned_at_ms", prefs.pinnedAtMs)
        }
        return obj.toString().toByteArray(Charsets.UTF_8)
    }

    fun decode(bytes: ByteArray): ChatListPrefs {
        val obj = JSONObject(bytes.toString(Charsets.UTF_8))
        val pinnedAtMs =
            if (obj.has("pinned_at_ms") && !obj.isNull("pinned_at_ms")) {
                obj.getLong("pinned_at_ms")
            } else null
        return ChatListPrefs(
            pinnedAtMs = pinnedAtMs,
            archived = obj.optBoolean("archived", false),
            manualUnread = obj.optBoolean("manual_unread", false),
            muted = obj.optBoolean("muted", false),
        )
    }

    fun allDirectInTransaction(vault: VaultStore): Map<UUID, ChatListPrefs> {
        val out = LinkedHashMap<UUID, ChatListPrefs>()
        for (rawKey in vault.ids(KIND)) {
            if (!rawKey.startsWith(DIRECT_PREFIX)) continue
            val peer =
                try {
                    UUID.fromString(rawKey.removePrefix(DIRECT_PREFIX))
                } catch (_: IllegalArgumentException) {
                    continue
                }
            val raw = vault.get(KIND, rawKey) ?: continue
            val prefs =
                try {
                    decode(raw)
                } catch (_: Exception) {
                    continue
                }
            if (!prefs.isDefault) out[peer] = prefs
        }
        return out
    }

    fun getDirectInTransaction(vault: VaultStore, peer: UUID): ChatListPrefs {
        val raw = vault.get(KIND, storageKey(peer)) ?: return ChatListPrefs()
        return try {
            decode(raw)
        } catch (_: Exception) {
            ChatListPrefs()
        }
    }

    fun putDirectInTransaction(vault: VaultStore, peer: UUID, prefs: ChatListPrefs) {
        val key = storageKey(peer)
        if (prefs.isDefault) vault.remove(KIND, key) else vault.put(KIND, key, encode(prefs))
    }

    fun removeDirectInTransaction(vault: VaultStore, peer: UUID) {
        vault.remove(KIND, storageKey(peer))
    }

    fun isMutedInTransaction(vault: VaultStore, peer: UUID): Boolean =
        getDirectInTransaction(vault, peer).muted

    fun clearManualUnreadInTransaction(vault: VaultStore, peer: UUID): Boolean {
        val current = getDirectInTransaction(vault, peer)
        if (!current.manualUnread) return false
        putDirectInTransaction(vault, peer, current.copy(manualUnread = false))
        return true
    }

    fun countCombinedPinnedInTransaction(
        vault: VaultStore,
        acceptedDirectPeers: Set<UUID>,
        groups: GroupsSession?,
        activeGroupIds: Set<UUID>,
    ): Int {
        val dmPinned = acceptedDirectPeers.count { peer ->
            val prefs = getDirectInTransaction(vault, peer)
            prefs.isPinned && !prefs.archived
        }
        val groupStore = groups?.store ?: return dmPinned
        val groupPinned = activeGroupIds.count { gid ->
            val prefs = groupStore.preferencesInTransaction(gid)
            prefs.isPinned && !prefs.archived
        }
        return dmPinned + groupPinned
    }
}

internal data class InboxRowMeta(
    val pinnedAtMs: Long? = null,
    val archived: Boolean = false,
    val manualUnread: Boolean = false,
    val muted: Boolean = false,
    val realUnread: Int = 0,
) {
    val isPinned: Boolean
        get() = pinnedAtMs != null

    val showsUnread: Boolean
        get() = ChatListRules.showsUnread(realUnread, manualUnread)

    val badgeContribution: Int
        get() = ChatListRules.badgeContribution(realUnread, manualUnread, muted, archived)
}

internal fun isGroupEffectivelyMuted(group: GroupSnapshot?, prefs: GroupPreferences): Boolean =
    prefs.muted || group?.pushLevel == GroupPushLevel.MUTED

internal fun defaultUnmutedPushLevelForGroup(group: GroupSnapshot): GroupPushLevel =
    GroupsV2Policy.behaviorFor(group.effectiveMemberCount).defaultPushLevel.takeUnless {
        it == GroupPushLevel.MUTED
    } ?: GroupPushLevel.ALL

internal fun inboxSearchCandidateRows(
    mainRows: List<InboxEntry>,
    archivedRows: List<InboxEntry>,
    searchQuery: String,
): List<InboxEntry> = if (searchQuery.isNotBlank()) mainRows + archivedRows else mainRows

internal fun shouldRenderInboxRowsSection(
    mainRows: List<InboxEntry>,
    archivedRows: List<InboxEntry>,
    searchQuery: String,
): Boolean = mainRows.isNotEmpty() || (searchQuery.isNotBlank() && archivedRows.isNotEmpty())

internal fun resolveInboxRowMeta(
    entry: InboxEntry,
    directPrefs: Map<UUID, ChatListPrefs>,
    groupPrefs: Map<UUID, GroupPreferences>,
): InboxRowMeta =
    when (entry) {
        is InboxEntry.Direct -> {
            val prefs = directPrefs[entry.thread.peer] ?: ChatListPrefs()
            InboxRowMeta(
                pinnedAtMs = prefs.pinnedAtMs,
                archived = prefs.archived,
                manualUnread = prefs.manualUnread,
                muted = prefs.muted,
                realUnread = entry.thread.unread,
            )
        }
        is InboxGroup -> {
            val prefs = groupPrefs[entry.group.id] ?: GroupPreferences()
            InboxRowMeta(
                pinnedAtMs = prefs.pinnedAtMs,
                archived = prefs.archived,
                manualUnread = prefs.manualUnread,
                muted = isGroupEffectivelyMuted(entry.group, prefs),
                realUnread = entry.unread,
            )
        }
    }

internal fun sortAndPartitionInboxRows(
    rows: List<InboxEntry>,
    directPrefs: Map<UUID, ChatListPrefs>,
    groupPrefs: Map<UUID, GroupPreferences>,
): Pair<List<InboxEntry>, List<InboxEntry>> =
    ChatListRules.sortMainAndArchived(
        items = rows,
        key = { it.key },
        timestampMs = { it.time },
        pinnedAtMs = { resolveInboxRowMeta(it, directPrefs, groupPrefs).pinnedAtMs },
        archived = { resolveInboxRowMeta(it, directPrefs, groupPrefs).archived },
    )

internal fun nextArchivedTargetForRow(meta: InboxRowMeta): Boolean = !meta.archived

internal fun pruneAndFilterSelected(
    visibleRows: List<InboxEntry>,
    selectedKeys: Set<String>,
): List<InboxEntry> = visibleRows.filter { it.key in selectedKeys }

internal fun isGroupSoleOwnerBlockedFromLeave(group: GroupSnapshot, account: UUID): Boolean {
    val isOwner = group.role(account) == co.fallsoft.vipi.groups.GroupRole.OWNER
    return isOwner && group.effectiveMemberCount > 1
}

internal data class BulkDeleteResult(val ownerSkippedGroups: Int = 0)

/** Async coordinator bridging DM vault mutations and GV2 group mutations without UI-thread I/O. */
internal object ChatListActions {
    private suspend fun mutateDirectPeers(
        chat: ChatSession,
        peers: Collection<UUID>,
        clearNotificationsFor: (UUID, ChatListPrefs) -> Boolean = { _, _ -> false },
        transform: (UUID, ChatListPrefs) -> ChatListPrefs,
    ) {
        if (peers.isEmpty()) return
        val store = chat.sessionVault ?: return
        val history = chat.sessionHistory
        val blocked = chat.blockedPeers
        val toClear = mutableListOf<UUID>()
        val snapshot =
            chat.vaultWork.run {
                store.transaction {
                    for (peer in peers) {
                        val old = ChatListPrefsStore.getDirectInTransaction(store, peer)
                        val updated = transform(peer, old)
                        if (updated != old) {
                            ChatListPrefsStore.putDirectInTransaction(store, peer, updated)
                            if (clearNotificationsFor(peer, updated)) toClear += peer
                        }
                    }
                }
                chat.readSessionSnapshot(history, store, blocked)
            }
        withContext(Dispatchers.Main.immediate) {
            if (!chat.isSessionClosed && chat.sessionVault === store) {
                for (peer in toClear) PushDelivery.clearPeer(chat.appContext, chat.userID, peer)
                chat.applySessionSnapshot(snapshot)
            }
        }
    }

    suspend fun togglePin(
        chat: ChatSession,
        groups: GroupsSession?,
        entry: InboxEntry,
        acceptedDirectPeers: Set<UUID>,
        activeGroupIds: Set<UUID>,
        nowMs: Long = System.currentTimeMillis(),
    ): PinDecision {
        val store = chat.sessionVault ?: return PinDecision.OK
        val history = chat.sessionHistory
        val blocked = chat.blockedPeers
        return when (entry) {
            is InboxEntry.Direct -> {
                var decision = PinDecision.OK
                val snapshot =
                    chat.vaultWork.run {
                        store.transaction {
                            val current =
                                ChatListPrefsStore.getDirectInTransaction(store, entry.thread.peer)
                            val pinnedCount =
                                ChatListPrefsStore.countCombinedPinnedInTransaction(
                                    store,
                                    acceptedDirectPeers,
                                    groups,
                                    activeGroupIds,
                                )
                            val (next, result) =
                                ChatListRules.applyPinToggle(current, pinnedCount, nowMs)
                            decision = result
                            if (next != current) {
                                ChatListPrefsStore.putDirectInTransaction(
                                    store,
                                    entry.thread.peer,
                                    next,
                                )
                            }
                        }
                        chat.readSessionSnapshot(history, store, blocked)
                    }
                withContext(Dispatchers.Main.immediate) {
                    if (!chat.isSessionClosed && chat.sessionVault === store) {
                        chat.applySessionSnapshot(snapshot)
                    }
                }
                decision
            }
            is InboxGroup -> {
                val activeGroups = groups ?: return PinDecision.OK
                var decision = PinDecision.OK
                var updatedPrefs: GroupPreferences? = null
                withContext(activeGroups.ioDispatcher) {
                    if (!activeGroups.closed) {
                        store.transaction {
                            val current =
                                activeGroups.store.preferencesInTransaction(entry.group.id)
                            val pinnedCount =
                                ChatListPrefsStore.countCombinedPinnedInTransaction(
                                    store,
                                    acceptedDirectPeers,
                                    activeGroups,
                                    activeGroupIds,
                                )
                            val (next, result) =
                                ChatListRules.applyGroupPinToggle(current, pinnedCount, nowMs)
                            decision = result
                            if (next != current) {
                                activeGroups.store.preferencesInTransactionWrite(
                                    entry.group.id,
                                    next,
                                )
                                updatedPrefs = next
                            }
                        }
                    }
                }
                withContext(Dispatchers.Main.immediate) {
                    if (!activeGroups.closed && decision.allowed) {
                        updatedPrefs?.let {
                            activeGroups.applyListPreferenceSnapshot(entry.group.id, it)
                        }
                        activeGroups.bumpRevision()
                    }
                }
                decision
            }
        }
    }

    suspend fun setArchived(
        chat: ChatSession,
        groups: GroupsSession?,
        entries: Collection<InboxEntry>,
        archived: Boolean,
    ) {
        val directPeers = entries.filterIsInstance<InboxEntry.Direct>().map { it.thread.peer }
        val groupIds = entries.filterIsInstance<InboxGroup>().map { it.group.id }
        if (directPeers.isNotEmpty()) {
            mutateDirectPeers(
                chat,
                directPeers,
                clearNotificationsFor = { _, prefs -> prefs.archived },
            ) { _, old ->
                ChatListRules.applyArchive(old, archived)
            }
        }
        if (groups != null && groupIds.isNotEmpty()) {
            groups.updateListPreferencesAsync(groupIds) { old ->
                ChatListRules.applyGroupArchive(old, archived)
            }
            if (archived) {
                withContext(Dispatchers.Main.immediate) {
                    for (gid in groupIds) chat.clearGroupNotification(gid)
                }
            }
        }
    }

    suspend fun setMuted(
        chat: ChatSession,
        groups: GroupsSession?,
        entries: Collection<InboxEntry>,
        muted: Boolean,
    ) {
        val directPeers = entries.filterIsInstance<InboxEntry.Direct>().map { it.thread.peer }
        val groupEntries = entries.filterIsInstance<InboxGroup>().map { it.group }
        if (directPeers.isNotEmpty()) {
            mutateDirectPeers(
                chat,
                directPeers,
                clearNotificationsFor = { _, prefs -> prefs.muted },
            ) { _, old ->
                old.copy(muted = muted)
            }
            chat.sessionVault?.let { store ->
                chat.vaultWork.run {
                    store.transaction {
                        for (peer in directPeers) {
                            EtiquetteHoldStore.setConversationMutedInTransaction(
                                store,
                                peer,
                                isGroup = false,
                                muted = muted,
                            )
                        }
                    }
                }
            }
            if (muted) {
                for (peer in directPeers) {
                    DeferredAlertScheduler.cancelForConversation(
                        chat.appContext,
                        peer,
                        isGroup = false,
                        accountUserId = chat.userID,
                    )
                }
            } else {
                chat.syncDeferredAlertsFromVault()
            }
        }
        if (groups != null && groupEntries.isNotEmpty()) {
            groups.setMuteAndLocalPushLevelAsync(
                entries = groupEntries,
                muted = muted,
                targetLevelFor = ::defaultUnmutedPushLevelForGroup,
            )
            if (muted) {
                withContext(Dispatchers.Main.immediate) {
                    for (group in groupEntries) chat.clearGroupNotification(group.id)
                }
            }
            for (group in groupEntries) {
                if (group.isV2) {
                    val targetLevel =
                        if (muted) GroupPushLevel.MUTED else defaultUnmutedPushLevelForGroup(group)
                    groups.syncPushLevelQuietly(group, targetLevel)
                }
            }
        }
    }

    suspend fun unpin(
        chat: ChatSession,
        groups: GroupsSession?,
        entries: Collection<InboxEntry>,
    ) {
        val directPeers = entries.filterIsInstance<InboxEntry.Direct>().map { it.thread.peer }
        val groupIds = entries.filterIsInstance<InboxGroup>().map { it.group.id }
        if (directPeers.isNotEmpty()) {
            mutateDirectPeers(chat, directPeers) { _, old -> old.copy(pinnedAtMs = null) }
        }
        if (groups != null && groupIds.isNotEmpty()) {
            groups.updateListPreferencesAsync(groupIds) { old -> old.copy(pinnedAtMs = null) }
        }
    }

    suspend fun blockDirectPeers(
        chat: ChatSession,
        entries: Collection<InboxEntry>,
    ): BulkTriageRules.BatchBlockResult {
        val directPeers = entries.filterIsInstance<InboxEntry.Direct>().map { it.thread.peer }
        if (directPeers.isEmpty()) return BulkTriageRules.BatchBlockResult()
        return MessageRequests.blockPeersBatch(chat, directPeers)
    }

    suspend fun setUnread(
        chat: ChatSession,
        groups: GroupsSession?,
        entries: Collection<InboxEntry>,
        markUnread: Boolean,
    ) {
        val directPeers = entries.filterIsInstance<InboxEntry.Direct>().map { it.thread.peer }
        val groupIds = entries.filterIsInstance<InboxGroup>().map { it.group.id }
        if (markUnread) {
            if (directPeers.isNotEmpty()) {
                mutateDirectPeers(chat, directPeers) { _, old -> old.copy(manualUnread = true) }
            }
            if (groups != null && groupIds.isNotEmpty()) {
                groups.updateListPreferencesAsync(groupIds) { old -> old.copy(manualUnread = true) }
            }
        } else {
            if (directPeers.isNotEmpty()) {
                markDirectPeersReadBatch(chat, directPeers)
            }
            if (groups != null && groupIds.isNotEmpty()) {
                groups.markGroupsReadAsync(groupIds)
            }
        }
    }

    private suspend fun markDirectPeersReadBatch(chat: ChatSession, peers: Collection<UUID>) {
        val request =
            withContext(Dispatchers.Main.immediate) {
                if (chat.isSessionClosed) return@withContext null
                val history = chat.sessionHistory ?: return@withContext null
                val store = chat.sessionVault ?: return@withContext null
                val threadMap = chat.threads.associateBy { it.peer }
                val batch =
                    peers.distinct().mapNotNull { peer ->
                        val hasManualUnread = chat.directListPrefs[peer]?.manualUnread == true
                        val thread = threadMap[peer]?.takeIf { it.unread > 0 || hasManualUnread }
                        if (thread == null && !hasManualUnread) null
                        else
                            ConversationHistory.DirectMarkReadRequest(
                                peer = peer,
                                expectedLatestCursor =
                                    if (thread != null && thread.unread > 0) thread.latest?.cursor
                                    else null,
                                expectedUnread = thread?.unread ?: 0,
                            )
                    }
                if (batch.isEmpty()) return@withContext null
                Triple(batch, history, store to chat.blockedPeers)
            } ?: return
        val (batch, history, storeAndBlocked) = request
        val result =
            chat.vaultWork.run {
                val updated = history.markReadBatch(batch)
                if (updated.isNotEmpty()) {
                    updated to
                        chat.readSessionSnapshot(
                            history,
                            storeAndBlocked.first,
                            storeAndBlocked.second,
                        )
                } else null
            } ?: return
        withContext(Dispatchers.Main.immediate) {
            if (!chat.isSessionClosed && chat.sessionVault === storeAndBlocked.first) {
                for (peer in result.first) PushDelivery.clearPeer(
                    chat.appContext,
                    chat.userID,
                    peer,
                )
                chat.applySessionSnapshot(result.second)
            }
        }
    }

    suspend fun deleteOrLeave(
        chat: ChatSession,
        groups: GroupsSession?,
        entries: Collection<InboxEntry>,
    ): BulkDeleteResult {
        val directPeers = entries.filterIsInstance<InboxEntry.Direct>().map { it.thread.peer }
        if (directPeers.isNotEmpty()) {
            MessageRequests.deleteConversationsAsync(chat, directPeers)
            for (peer in directPeers) {
                DeferredAlertScheduler.cancelForConversation(
                    chat.appContext,
                    peer,
                    isGroup = false,
                    accountUserId = chat.userID,
                )
            }
        }
        var skippedOwners = 0
        val activeGroups = groups ?: return BulkDeleteResult(ownerSkippedGroups = 0)
        for (entry in entries.filterIsInstance<InboxGroup>()) {
            if (
                isGroupSoleOwnerBlockedFromLeave(entry.group, activeGroups.account) &&
                    !activeGroups.isUnbootstrapped(entry.group.id)
            ) {
                skippedOwners++
            } else if (activeGroups.leave(entry.group)) {
                MessageReminderWorker.cancelConversation(
                    chat.appContext,
                    ConversationRef.Group(entry.group.id),
                )
                DeferredAlertScheduler.cancelForConversation(
                    chat.appContext,
                    entry.group.id,
                    isGroup = true,
                    accountUserId = chat.userID,
                )
            }
        }
        return BulkDeleteResult(ownerSkippedGroups = skippedOwners)
    }
}
