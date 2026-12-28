package co.fallsoft.vipi.groups

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import co.fallsoft.vipi.R
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ConversationReactions
import co.fallsoft.vipi.chat.EtiquetteHoldStore
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.crypto.DraftPersistenceDebouncer
import co.fallsoft.vipi.crypto.PeerIdentityChanged
import co.fallsoft.vipi.etiquette.GroupEtiquettePreference
import co.fallsoft.vipi.etiquette.GroupEtiquettePreferenceMode
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.notifications.DeferredAlertScheduler
import co.fallsoft.vipi.transport.ServerClock
import co.fallsoft.vipi.transport.ServiceFailure
import co.fallsoft.vipi.transport.VipiErrorContext
import co.fallsoft.vipi.transport.VipiErrorCopy
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal fun shouldReplaceListPreferencesSnapshot(
    currentVersion: Long,
    expectedVersion: Long,
): Boolean = currentVersion == expectedVersion

internal fun shouldClearGroupNotificationAfterMarkRead(
    clearNotification: Boolean,
    remainingUnread: Int,
): Boolean = clearNotification && remainingUnread == 0

/**
 * Main-thread group session coordinator owning active/departed snapshots, incoming/outgoing message
 * fanout, and inbox synchronization. Caller serializes lifecycle with [ChatSession] and closes
 * before the shared account [MessageVault] closes. Roster mutations live in
 * [GroupsMutationCoordinator.kt]; uncertain-mutation recovery lives in
 * [GroupsRecoveryCoordinator.kt]; Groups v2 Sender Keys broadcast/sync lives in
 * [GroupsV2Coordinator.kt].
 */
internal class GroupsSession(
    val account: UUID,
    internal val api: GroupsAPI,
    val store: GroupsStore,
    internal val crypto: GroupsCrypto,
    internal val preparePeer: suspend (UUID) -> Unit,
    internal val needsIdentityReview: (UUID) -> Boolean,
    internal val committed: (GroupMessage) -> Unit = {},
    internal val onGroupLeft: (UUID) -> Unit = {},
    internal val blockedPeersProvider: () -> Set<UUID> = { emptySet() },
    internal val uploadAttachment: (suspend (AttachmentManifest) -> Unit)? = null,
    internal val onGroupRead: (UUID) -> Unit = {},
    internal val appContext: Context? = null,
) {
    internal var onPeerRecoveryNeeded: (UUID) -> Unit = {}
    internal var accountUserId: String? = null
    var remoteAvailable by mutableStateOf(false)
        internal set

    var serverProtocolVersion by mutableIntStateOf(1)
        internal set

    private val cached = store.snapshots()
    private val activeIDs = store.activeIDs()
    var groups by mutableStateOf(cached.filter { activeIDs?.contains(it.id) != false })
        internal set

    var departedGroups by mutableStateOf(cached.filter { activeIDs?.contains(it.id) == false })
        internal set

    var listPreferences by mutableStateOf(store.allPreferences())
        internal set

    var invitations by mutableStateOf(emptyList<GroupInvitation>())
        internal set

    var busy by mutableStateOf(false)
        internal set

    var loaded by mutableStateOf(false)
        internal set

    var revision by mutableIntStateOf(0)
        internal set

    var notice by mutableStateOf<String?>(null)
        internal set

    internal val membership = GroupsMembership(store.vault)
    internal val controls = GroupsControlCrypto(store.vault, crypto.messagingCore)
    internal val recovery = GroupsRecoveryJournal(store.vault)
    internal val v2 =
        GroupsV2Coordinator(
            account = account,
            api = api,
            store = store,
            core = crypto.messagingCore,
            membership = membership,
            onPeerRecoveryNeeded = { peerId -> onPeerRecoveryNeeded(peerId) },
        )
    var recoveryReview by mutableStateOf<GroupRecoveryReview?>(null)
        internal set

    @Volatile internal var closed = false
    internal var ioDispatcher: CoroutineDispatcher = Dispatchers.IO
    internal val sessionScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    internal val outboxDispatcher = GroupOutboxDispatcher(sessionScope)
    private val draftErrorListeners = mutableMapOf<UUID, (Exception) -> Unit>()

    internal fun registerDraftErrorListener(groupId: UUID, listener: (Exception) -> Unit) {
        draftErrorListeners[groupId] = listener
    }

    internal fun unregisterDraftErrorListener(groupId: UUID, listener: (Exception) -> Unit) {
        if (draftErrorListeners[groupId] === listener) draftErrorListeners.remove(groupId)
    }

    private val draftDebouncerSetup = lazy {
        DraftPersistenceDebouncer(
            scope = sessionScope,
            ioDispatcher = ioDispatcher,
            persist = { groupId, text ->
                if (!closed) store.saveDraft(groupId, text)
            },
            clearOnDiscard = { groupId ->
                if (!closed) store.saveDraft(groupId, "")
            },
            onError = { groupId, error ->
                if (!closed) {
                    draftErrorListeners[groupId]?.invoke(error)
                }
            },
        )
    }
    internal val draftDebouncer: DraftPersistenceDebouncer
        get() = draftDebouncerSetup.value

    internal fun isDraftDebouncerInitialized(): Boolean = draftDebouncerSetup.isInitialized()

    private val arrivals = mutableMapOf<Any, (GroupMessage) -> Unit>()
    private val operationMutex = Mutex()
    private val syncStateLock = Any()
    private var syncRunning = false
    private var syncPending = false
    private var syncDone: CompletableDeferred<Boolean>? = null
    @Volatile private var lastCompletedSyncMonoMs: Long = 0L
    private var refreshRunning = false
    private var refreshPending = false
    private var refreshDone: CompletableDeferred<Boolean>? = null
    private val groupChangedCoalescer = GroupChangedCoalescer()

    fun observe(owner: Any, callback: (GroupMessage) -> Unit) {
        arrivals[owner] = callback
    }

    fun removeObserver(owner: Any) {
        arrivals.remove(owner)
    }

    fun group(id: UUID) = (groups + departedGroups).firstOrNull { it.id == id }

    fun isActive(id: UUID) = groups.any { it.id == id }

    fun isUnbootstrapped(id: UUID): Boolean {
        val observed = revision
        return !closed && isActive(id) && membership.current(id) == null
    }

    fun isBootstrapSyncPending(id: UUID): Boolean {
        val observed = revision
        return !closed && v2.bootstrapRecovery.isBootstrapSyncPending(id)
    }

    fun hasMembershipConflict(id: UUID): Boolean {
        val observed = revision
        return store.vault.transaction {
            store.vault.get("group-membership-conflict", id.toString()) != null
        }
    }

    fun messages(id: UUID) = if (closed) emptyList() else store.messages(id)

    fun pageMessages(
        id: UUID,
        before: String? = null,
        limit: Int = 50,
    ): List<Pair<String, GroupMessage>> =
        if (closed) emptyList() else store.pageMessages(id, before, limit)

    fun message(group: UUID, id: UUID): GroupMessage? =
        if (closed) null else store.message(group, id)

    fun preferences(id: UUID) = if (closed) GroupPreferences() else store.preferences(id)

    fun unread(id: UUID) = if (closed) 0 else store.unread(id, account)

    internal fun bumpRevision() {
        revision++
    }

    @Volatile
    internal var listPreferencesVersion: Long = 0L
        private set

    internal fun applyListPreferenceSnapshot(id: UUID, value: GroupPreferences) {
        listPreferencesVersion++
        listPreferences = listPreferences + (id to value)
    }

    internal fun applyListPreferencesSnapshot(values: Map<UUID, GroupPreferences>) {
        if (values.isNotEmpty()) {
            listPreferencesVersion++
            listPreferences = listPreferences + values
        }
    }

    internal fun replaceListPreferencesIfFresh(
        values: Map<UUID, GroupPreferences>,
        expectedVersion: Long,
    ): Boolean {
        if (!shouldReplaceListPreferencesSnapshot(listPreferencesVersion, expectedVersion)) {
            return false
        }
        listPreferences = values
        return true
    }

    fun clearManualUnread(id: UUID) {
        if (closed) return
        val cancelledHolds = EtiquetteHoldStore.cancelConversation(store.vault, id, isGroup = true)
        if (cancelledHolds > 0) {
            appContext?.let {
                DeferredAlertScheduler.cancelForConversation(
                    it,
                    id,
                    isGroup = true,
                    accountUserId = accountUserId,
                )
            }
        }
        if (store.clearManualUnread(id) || cancelledHolds > 0) {
            applyListPreferenceSnapshot(id, store.preferences(id))
            if (shouldClearGroupNotificationAfterMarkRead(true, unread(id))) {
                onGroupRead(id)
            }
            revision++
        }
    }

    fun markRead(id: UUID, visible: Set<UUID>, clearNotification: Boolean = true) {
        if (closed) return
        appContext?.let {
            DeferredAlertScheduler.cancelForConversation(
                it,
                id,
                isGroup = true,
                accountUserId = accountUserId,
            )
        }
        if (visible.isEmpty()) {
            val cancelledHolds =
                EtiquetteHoldStore.cancelConversation(store.vault, id, isGroup = true)
            if (store.clearManualUnread(id) || cancelledHolds > 0) {
                applyListPreferenceSnapshot(id, store.preferences(id))
                if (shouldClearGroupNotificationAfterMarkRead(clearNotification, unread(id))) {
                    onGroupRead(id)
                }
                revision++
            }
            return
        }
        if (store.markMessagesRead(id, visible, account)) {
            applyListPreferenceSnapshot(id, store.preferences(id))
            if (shouldClearGroupNotificationAfterMarkRead(clearNotification, unread(id))) {
                onGroupRead(id)
            }
            revision++
        }
    }

    fun alertCandidates(selfUsername: String?): List<GroupAlertCandidate> {
        if (closed) return emptyList()
        val blocked = blockedPeersProvider()
        return groups.mapNotNull { group ->
            GroupNotificationSupport.latestAlertableUnread(
                store = store,
                group = group,
                account = account,
                selfUsername = selfUsername,
                blockedPeers = blocked,
            )
        }
    }

    fun markNotificationsPosted(deliveries: Map<UUID, String>) {
        if (closed || deliveries.isEmpty()) return
        GroupNotificationSupport.markPosted(store, deliveries)
    }

    fun memberDisplayName(group: GroupSnapshot, userId: UUID): String? =
        group.members.firstOrNull { it.id == userId }?.name?.takeIf { it.isNotBlank() }
            ?: store.cachedName(group.id, userId)?.takeIf { it.isNotBlank() }

    private fun syncGroupDeferredAlert(
        id: UUID,
        muted: Boolean,
        meta: co.fallsoft.vipi.chat.HeldConversationMeta?,
    ) {
        val ctx = appContext ?: return
        if (muted || meta == null || meta.muted || meta.heldCount <= 0) {
            DeferredAlertScheduler.cancelForConversation(
                ctx,
                id,
                isGroup = true,
                accountUserId = accountUserId,
            )
        } else {
            val uid =
                accountUserId
                    ?: runCatching { co.fallsoft.vipi.auth.Authentication(ctx).userID }.getOrNull()
            if (!uid.isNullOrBlank()) {
                DeferredAlertScheduler.scheduleOrUpdate(
                    context = ctx,
                    accountUserId = uid,
                    accountId = account,
                    meta = meta,
                    nowMs = ServerClock.shared.effectiveServerNowMs(),
                )
            }
        }
    }

    fun mute(id: UUID, value: Boolean) {
        store.preferences(id) { it.copy(muted = value) }
        val effectiveMuted = value || group(id)?.pushLevel == GroupPushLevel.MUTED
        val meta =
            store.vault.transaction {
                EtiquetteHoldStore.setConversationMutedInTransaction(
                    store.vault,
                    id,
                    isGroup = true,
                    muted = effectiveMuted,
                )
            }
        syncGroupDeferredAlert(id, effectiveMuted, meta)
        applyListPreferenceSnapshot(id, store.preferences(id))
        revision++
    }

    suspend fun muteAsync(id: UUID, value: Boolean) {
        if (closed) return
        val effectiveMuted = value || group(id)?.pushLevel == GroupPushLevel.MUTED
        val updated =
            withContext(ioDispatcher) {
                if (closed) null
                else {
                    store.preferences(id) { it.copy(muted = value) }
                    val meta =
                        store.vault.transaction {
                            EtiquetteHoldStore.setConversationMutedInTransaction(
                                store.vault,
                                id,
                                isGroup = true,
                                muted = effectiveMuted,
                            )
                        }
                    syncGroupDeferredAlert(id, effectiveMuted, meta)
                    store.preferences(id)
                }
            }
        withContext(Dispatchers.Main.immediate) {
            if (!closed && updated != null) {
                applyListPreferenceSnapshot(id, updated)
                revision++
            }
        }
    }

    suspend fun updateListPreferencesAsync(
        ids: Collection<UUID>,
        change: (GroupPreferences) -> GroupPreferences,
    ) {
        if (closed || ids.isEmpty()) return
        val updated =
            withContext(ioDispatcher) {
                if (closed) emptyMap()
                else
                    store.vault.transaction {
                        val changed = LinkedHashMap<UUID, GroupPreferences>()
                        for (id in ids) {
                            val old = store.preferencesInTransaction(id)
                            val next = change(old)
                            if (next != old) {
                                store.preferencesInTransactionWrite(id, next)
                                changed[id] = next
                            }
                        }
                        changed
                    }
            }
        withContext(Dispatchers.Main.immediate) {
            if (!closed && updated.isNotEmpty()) {
                applyListPreferencesSnapshot(updated)
                revision++
            }
        }
    }

    suspend fun setMuteAndLocalPushLevelAsync(
        entries: Collection<GroupSnapshot>,
        muted: Boolean,
        targetLevelFor: (GroupSnapshot) -> GroupPushLevel,
    ) {
        if (closed || entries.isEmpty()) return
        val result =
            withContext(ioDispatcher) {
                if (closed) null
                else
                    store.vault
                        .transaction {
                            val updatedPrefs = LinkedHashMap<UUID, GroupPreferences>()
                            val updatedGroups = LinkedHashMap<UUID, GroupSnapshot>()
                            val metas =
                                LinkedHashMap<UUID, co.fallsoft.vipi.chat.HeldConversationMeta?>()
                            for (entry in entries) {
                                val old = store.preferencesInTransaction(entry.id)
                                val next = old.copy(muted = muted)
                                if (next != old) store.preferencesInTransactionWrite(entry.id, next)
                                val desiredLevel =
                                    if (muted) GroupPushLevel.MUTED else targetLevelFor(entry)
                                val effectiveMuted = muted || desiredLevel == GroupPushLevel.MUTED
                                metas[entry.id] =
                                    EtiquetteHoldStore.setConversationMutedInTransaction(
                                        store.vault,
                                        entry.id,
                                        isGroup = true,
                                        muted = effectiveMuted,
                                    )
                                updatedPrefs[entry.id] = next
                                if (entry.pushLevel != desiredLevel) {
                                    val updatedGroup = entry.copy(pushLevel = desiredLevel)
                                    store.saveInTransaction(updatedGroup)
                                    updatedGroups[entry.id] = updatedGroup
                                }
                            }
                            Triple(updatedPrefs, updatedGroups, metas)
                        }
                        .also { (_, _, metas) ->
                            for (entry in entries) {
                                val desiredLevel =
                                    if (muted) GroupPushLevel.MUTED else targetLevelFor(entry)
                                syncGroupDeferredAlert(
                                    entry.id,
                                    muted || desiredLevel == GroupPushLevel.MUTED,
                                    metas[entry.id],
                                )
                            }
                        }
            }
        withContext(Dispatchers.Main.immediate) {
            if (!closed && result != null) {
                applyListPreferencesSnapshot(result.first)
                if (result.second.isNotEmpty()) {
                    groups = groups.map { result.second[it.id] ?: it }
                }
                revision++
            }
        }
    }

    suspend fun syncPushLevelQuietly(group: GroupSnapshot, level: GroupPushLevel): Boolean {
        if (closed) return false
        return suspendRunCatching {
            val updated = v2.setPushLevel(group, level)
            val updatedPrefs = withContext(ioDispatcher) { store.preferences(group.id) }
            withContext(Dispatchers.Main.immediate) {
                if (!closed) {
                    put(updated)
                    applyListPreferenceSnapshot(group.id, updatedPrefs)
                }
            }
        }
            .isSuccess
    }

    suspend fun markGroupsReadAsync(ids: Collection<UUID>) {
        if (closed || ids.isEmpty()) return
        val updatedPrefs =
            withContext(ioDispatcher) {
                if (closed) emptyMap() else store.markAllCurrentReadBatch(ids, account)
            }
        withContext(Dispatchers.Main.immediate) {
            if (!closed && updatedPrefs.isNotEmpty()) {
                applyListPreferencesSnapshot(updatedPrefs)
                for (id in updatedPrefs.keys) {
                    appContext?.let {
                        DeferredAlertScheduler.cancelForConversation(
                            it,
                            id,
                            isGroup = true,
                            accountUserId = accountUserId,
                        )
                    }
                    onGroupRead(id)
                }
                revision++
            }
        }
    }

    fun draft(id: UUID): String {
        if (closed) return ""
        val pending =
            if (draftDebouncerSetup.isInitialized()) draftDebouncer.pendingText(id) else null
        return pending ?: store.draft(id)
    }

    fun draft(id: UUID, text: String) {
        if (closed) return
        if (draftDebouncerSetup.isInitialized()) {
            draftDebouncer.writeSynchronously(id) {
                if (!closed) store.saveDraft(id, text)
            }
        } else {
            store.saveDraft(id, text)
        }
    }

    fun scheduleDraft(id: UUID, text: String) {
        if (closed) return
        draftDebouncer.schedule(id, text)
    }

    fun flushDraft(id: UUID) {
        if (closed || !draftDebouncerSetup.isInitialized()) return
        draftDebouncer.flush(id)
    }

    fun discardDraft(id: UUID) {
        if (closed || !draftDebouncerSetup.isInitialized()) return
        draftDebouncer.discard(id)
    }

    internal fun clearActiveAuthorizationInTransaction(groupId: UUID) {
        membership.clearActiveAuthorizationInTransaction(groupId)
        v2.senderKeys.purgeGroupInTransaction(groupId)
    }

    internal fun clearActiveAuthorizationForRejoinIfNeeded(
        snapshot: GroupSnapshot,
        wasActive: Boolean,
        previousEpoch: Int?,
    ) =
        clearActiveAuthorizationForRejoinPostCommit(
            account = account,
            store = store,
            membership = membership,
            senderKeys = v2.senderKeys,
            bootstrapRecovery = v2.bootstrapRecovery,
            snapshot = snapshot,
            wasActive = wasActive,
            previousEpoch = previousEpoch,
        )

    suspend fun refresh(silent: Boolean = false): Boolean {
        if (closed) return false
        val waitFor =
            synchronized(syncStateLock) {
                if (refreshRunning) {
                    refreshPending = true
                    refreshDone
                } else {
                    refreshRunning = true
                    refreshPending = false
                    refreshDone = CompletableDeferred()
                    null
                }
            }
        if (waitFor != null) return waitFor.await()
        var succeeded = false
        try {
            while (!closed) {
                succeeded = false
                succeeded = perform(silent = silent) { performRefreshBody() } == true
                val shouldRepeat =
                    synchronized(syncStateLock) {
                        if (refreshPending && !closed) {
                            refreshPending = false
                            true
                        } else {
                            refreshRunning = false
                            false
                        }
                    }
                if (!shouldRepeat) {
                    return succeeded && !closed
                }
            }
            return false
        } finally {
            val done =
                synchronized(syncStateLock) {
                    refreshRunning = false
                    refreshPending = false
                    val current = refreshDone
                    refreshDone = null
                    current
                }
            done?.complete(succeeded && !closed)
        }
    }

    private suspend fun performRefreshBody(): Boolean {
        val listing = api.list()
        if (closed) return false
        val nowMs = ServerClock.shared.effectiveServerNowMs()
        val certNowMs = ServerClock.shared.sealedCertCheckNowMs()
        val previousGroups = groups
        val previousDeparted = departedGroups
        val previousById = (previousGroups + previousDeparted).associateBy { it.id }
        val result =
            GroupRefreshProcessor.process(
                GroupRefreshRequest(
                    account = account,
                    listing = listing,
                    previousActiveIds = previousGroups.mapTo(HashSet()) { it.id },
                    previousDepartedIds = previousDeparted.mapTo(HashSet()) { it.id },
                    previousById = previousById,
                    serverProtocolVersion = serverProtocolVersion,
                    nowMs = nowMs,
                    certNowMs = certNowMs,
                    store = store,
                    membership = membership,
                    v2 = v2,
                    ioDispatcher = ioDispatcher,
                    clearActiveAuthorizationInTransaction = ::clearActiveAuthorizationInTransaction,
                    decryptSealedTitle = { inv, enc, now, certNow ->
                        crypto.messagingCore.decryptOpaqueSealed(
                            enc,
                            inv.invitedBy,
                            inv.id.toString(),
                            now,
                            certNow = certNow,
                            stampedAtMs = inv.createdAtMs,
                        )
                    },
                    isClosed = { closed },
                )
            ) ?: return false
        withContext(Dispatchers.Main.immediate) {
            if (closed) return@withContext false
            departedGroups = result.departed
            groups = result.active
            invitations = result.invitations
            loaded = true
            revision++
            true
        }
        return !closed
    }

    internal fun putIfActive(raw: GroupSnapshot) {
        if (closed || !isActive(raw.id)) return
        val savedEpoch = store.snapshots().firstOrNull { it.id == raw.id }?.epoch
        if (savedEpoch != null && raw.epoch < savedEpoch) return
        put(raw)
    }

    internal fun put(raw: GroupSnapshot) {
        val resolved = GroupTitleCrypto.resolve(raw, store.vault)
        val value =
            if (resolved.title.isEmpty()) {
                resolved.copy(
                    title =
                        group(raw.id)?.title?.takeIf { it.isNotEmpty() }
                            ?: appContext?.getString(R.string.group_encrypted_default_title)
                            ?: "Encrypted group"
                )
            } else resolved
        store.save(value)
        if (!value.isCompactSummary && value.invitations.any { it.invitedBy == account }) {
            runCatching {
                store.vault.transaction {
                    GroupsV2InviteAuth.recordAuthorizedInvitesFromSnapshotInTransaction(
                        store.vault,
                        value,
                        account,
                    )
                }
            }
        }
        groups = groups.filter { it.id != value.id } + value
        departedGroups = departedGroups.filter { it.id != value.id }
        store.saveActiveIDs(groups.map { it.id }.toSet())
        revision++
    }

    internal fun operation(scope: String, fields: Map<String, String>): UUID =
        store.vault.transaction {
            store.vault.get("group-operation", scope)?.let { bytes ->
                val o = GroupsStore.json(bytes)
                require(
                    o.keys()
                        .asSequence()
                        .filter { it != "request_id" }
                        .associateWith { o.getString(it) } == fields
                ) {
                    appContext?.getString(R.string.group_error_pending_change_unconfirmed)
                        ?: "An earlier change hasn’t been confirmed. Retry that exact change before making another."
                }
                return@transaction o.uuid("request_id")
            }
            UUID.randomUUID().also {
                store.vault.put(
                    "group-operation",
                    scope,
                    GroupsStore.bytes(JSONObject(fields).put("request_id", it)),
                )
            }
        }

    internal fun completed(scope: String) =
        store.vault.transaction { store.vault.remove("group-operation", scope) }

    internal suspend fun <T> perform(silent: Boolean = false, action: suspend () -> T): T? {
        if (closed) return null
        return operationMutex.withLock {
            if (closed) return@withLock null
            busy = true
            if (!silent) notice = null
            try {
                action().takeUnless { closed }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                if (!silent) notice = explanation(error, appContext)
                null
            } finally {
                busy = false
            }
        }
    }

    /**
     * Variant of [perform] that propagates typed [ServiceFailure] errors to callers needing
     * deterministic terminal error handling (e.g., clearing a dangling pending group invite).
     */
    internal suspend fun <T> performThrowingServiceFailure(
        silent: Boolean = false,
        action: suspend () -> T,
    ): T? {
        if (closed) return null
        return operationMutex.withLock {
            if (closed) return@withLock null
            busy = true
            if (!silent) notice = null
            try {
                action().takeUnless { closed }
            } catch (error: CancellationException) {
                throw error
            } catch (error: ServiceFailure) {
                if (!silent) notice = explanation(error, appContext)
                throw error
            } catch (error: Exception) {
                if (!silent) notice = explanation(error, appContext)
                null
            } finally {
                busy = false
            }
        }
    }

    internal fun reloadSavedGroups() {
        val values = store.snapshots()
        val active = store.activeIDs()
        groups = values.filter { active?.contains(it.id) != false }
        departedGroups = values.filter { active?.contains(it.id) == false }
        listPreferencesVersion++
        listPreferences = store.allPreferences()
        revision++
    }

    suspend fun create(title: String, invites: Set<UUID>? = null): GroupSnapshot? =
        createGroupMutation(title, invites)

    suspend fun change(
        group: GroupSnapshot,
        method: String,
        suffix: String = "",
        fields: Map<String, String> = emptyMap(),
        titleKey: ByteArray? = null,
    ): Boolean = executeGroupChange(group, method, suffix, fields, titleKey)

    suspend fun invite(group: GroupSnapshot, user: UUID): Boolean = inviteToGroup(group, user)

    suspend fun rename(group: GroupSnapshot, title: String): Boolean = renameGroup(group, title)

    suspend fun answer(invitation: GroupInvitation, accept: Boolean) =
        answerGroupInvitation(invitation, accept)

    suspend fun leave(group: GroupSnapshot): Boolean =
        leaveGroupMutation(group).also { left ->
            if (left) {
                appContext?.let {
                    DeferredAlertScheduler.cancelForConversation(it, group.id, isGroup = true)
                }
            }
        }

    suspend fun recoverLeave(group: GroupSnapshot): Boolean =
        perform {
            val approved = membership.current(group.id)
            require(
                approved == null || hasMembershipConflict(group.id) || !approved.matches(group)
            ) {
                appContext?.getString(R.string.group_error_use_standard_leave)
                    ?: "Use standard leave while authenticated group membership is present."
            }
            val opScope = "recover-leave/${group.id}"
            val requestId = operation(opScope, mapOf("epoch" to group.epoch.toString()))
            api.recoverLeave(group, requestId)
            val active = groups.map { it.id }.toSet() - group.id
            store.vault.transaction {
                store.saveActiveIDsInTransaction(active)
                GroupsStore.purgeGroupDerivedIndexesInTransaction(store.vault, group.id)
                clearActiveAuthorizationInTransaction(group.id)
                store.vault.remove("group-operation", opScope)
            }
            v2.bootstrapRecovery.clearGroup(group.id)
            appContext?.let {
                DeferredAlertScheduler.cancelForConversation(
                    it,
                    group.id,
                    isGroup = true,
                    accountUserId = accountUserId,
                )
            }
            onGroupLeft(group.id)
            reloadSavedGroups()
            true
        } ?: false

    suspend fun sendResyncToMember(groupId: UUID, targetUserId: UUID): Boolean =
        resyncGroupMember(groupId, targetUserId)

    suspend fun react(group: GroupSnapshot, target: UUID, sender: UUID, emoji: String?): UUID {
        val roster = if (group.isV2) v2.syncRosterDelta(group).also(::put) else api.detail(group.id)
        require(
            roster.epoch == group.epoch &&
                isActive(group.id) &&
                roster.role(account) != null &&
                (roster.isV2 ||
                    roster.members
                        .filter { it.id != account }
                        .all { it.device != null && it.chatFeaturesVersion >= 1 })
        )
        val targetMessage = store.message(group.id, target)
        require(
            targetMessage != null &&
                !targetMessage.features.isNonTimelineEvent &&
                targetMessage.sender == sender &&
                targetMessage.delivery in setOf(GroupDelivery.ACCEPTED, GroupDelivery.RECEIVED)
        )
        val approved = membership.current(group.id)
        require(!hasMembershipConflict(group.id) && approved != null && approved.matches(roster))
        val rev = approved.revision
        val event =
            store.vault.transaction {
                val change =
                    ConversationReactions(store.vault)
                        .next(
                            ConversationRef.Group(group.id),
                            target,
                            sender,
                            api.originalDeviceID,
                            emoji,
                        )
                GroupMessage(
                        UUID.randomUUID(),
                        group.id,
                        group.epoch,
                        rev,
                        account,
                        ChatFeatures.EVENT_BODY,
                        ServerClock.shared.effectiveServerNowMs(),
                        GroupDelivery.QUEUED,
                        features = ChatFeatures(reaction = change),
                        actionDevice = api.originalDeviceID,
                    )
                    .also(store::saveMessageInTransaction)
            }
        revision++
        retry(event)
        return event.id
    }

    /**
     * Optimistic local enqueue for UI Send and TabSplit: returns immediately after durable local
     * `QUEUED` persistence on [ioDispatcher] without waiting for `ensureFullRoster`, SKDM fanout,
     * `retryQueued()`, or global `GroupsSession.busy`. Delivery drains FIFO via [outboxDispatcher].
     */
    suspend fun enqueueOutgoing(
        group: GroupSnapshot,
        text: String,
        features: ChatFeatures = ChatFeatures.EMPTY,
        silent: Boolean = false,
        attachments: List<AttachmentManifest> = emptyList(),
        mentionUserIds: List<UUID> = emptyList(),
        onCommitted: (GroupMessage) -> Unit = {},
    ): GroupMessage? =
        GroupOutgoingPipeline.enqueueOutgoing(
            session = this,
            group = group,
            text = text,
            features = features,
            silent = silent,
            attachments = attachments,
            mentionUserIds = mentionUserIds,
            onCommitted = onCommitted,
        )

    suspend fun send(
        group: GroupSnapshot,
        text: String,
        features: ChatFeatures = ChatFeatures.EMPTY,
        silent: Boolean = false,
        attachments: List<AttachmentManifest> = emptyList(),
        mentionUserIds: List<UUID> = emptyList(),
        onCommitted: (GroupMessage) -> Unit = {},
    ): Boolean =
        GroupOutgoingPipeline.send(
            session = this,
            group = group,
            text = text,
            features = features,
            silent = silent,
            attachments = attachments,
            mentionUserIds = mentionUserIds,
            onCommitted = onCommitted,
        )

    suspend fun retry(
        message: GroupMessage,
        mentionUserIds: List<UUID> = emptyList(),
        silent: Boolean = false,
    ) = GroupOutgoingPipeline.retry(this, message, mentionUserIds, silent)

    fun savedSenderName(group: UUID, person: UUID): String? =
        if (closed) null else store.cachedName(group, person)

    fun cachedMemberName(person: UUID): String? =
        if (closed) null
        else
            (groups + departedGroups)
                .asSequence()
                .flatMap { it.members.asSequence() }
                .firstOrNull { it.id == person }
                ?.name

    fun cachedMemberUsername(person: UUID): String? =
        if (closed) null
        else
            (groups + departedGroups)
                .asSequence()
                .flatMap { it.members.asSequence() }
                .firstOrNull { it.id == person }
                ?.username

    fun messageOriginal(group: UUID, id: UUID): String? =
        if (closed) null
        else
            store
                .message(group, id)
                ?.takeIf {
                    !it.features.isNonTimelineEvent &&
                        it.delivery != GroupDelivery.WITHHELD &&
                        !it.hasMediaOnlyPlaceholder
                }
                ?.text

    fun pendingReceipts() = crypto.receipts()

    fun receiptAccepted(id: UUID) = crypto.receiptAccepted(id)

    internal fun shouldSkipCoalescedSync(
        force: Boolean,
        nowMonoMs: Long,
        minIntervalMs: Long = MIN_SILENT_SYNC_INTERVAL_MS,
    ): Boolean {
        if (force || !loaded || hasQueuedMessages()) return false
        val last = lastCompletedSyncMonoMs
        return last > 0L && nowMonoMs >= last && (nowMonoMs - last) < minIntervalMs
    }

    suspend fun synchronize(
        force: Boolean = false,
        nowMonoMs: Long = System.nanoTime() / 1_000_000L,
    ): Boolean {
        if (closed) return false
        if (shouldSkipCoalescedSync(force, nowMonoMs)) return true
        val waitFor =
            synchronized(syncStateLock) {
                if (syncRunning) {
                    syncPending = true
                    syncDone
                } else {
                    syncRunning = true
                    syncPending = false
                    syncDone = CompletableDeferred()
                    null
                }
            }
        if (waitFor != null) return waitFor.await()
        var succeeded = false
        try {
            while (!closed) {
                succeeded = false
                succeeded = runSynchronizePass()
                val shouldRepeat =
                    synchronized(syncStateLock) {
                        if (syncPending && !closed) {
                            syncPending = false
                            true
                        } else {
                            syncRunning = false
                            false
                        }
                    }
                if (!shouldRepeat) {
                    if (succeeded && !closed) {
                        lastCompletedSyncMonoMs = System.nanoTime() / 1_000_000L
                    }
                    return succeeded && !closed
                }
            }
            return false
        } finally {
            val done =
                synchronized(syncStateLock) {
                    syncRunning = false
                    syncPending = false
                    val current = syncDone
                    syncDone = null
                    current
                }
            done?.complete(succeeded && !closed)
        }
    }

    private suspend fun runSynchronizePass(): Boolean {
        val completed =
            executeGroupsSynchronizePass(
                refresh = { refresh(silent = true) },
                groups = { groups },
                isClosed = { closed },
                retryHeld = { retryHeldAsync(it, silent = true) },
                flushControls = { g ->
                    flushPendingV2Controls(store, v2, g, blockedPeersProvider())
                },
                syncV2Broadcasts = { g ->
                    val synced =
                        v2.syncGroupBroadcasts(g, blockedPeersProvider()) { msg ->
                            committed(msg)
                            arrivals.values.toList().forEach { it(msg) }
                        }
                    if (synced.isNotEmpty()) revision++
                },
                retryQueued = { retryQueuedMessages() },
            )
        if (!closed) {
            val blocked = blockedPeersProvider()
            val nowMs = ServerClock.shared.effectiveServerNowMs()
            suspendRunCatching {
                v2.bootstrapRecovery.retryAllPendingBootstraps(
                    groupsById = groups.associateBy { it.id },
                    nowMs = nowMs,
                    onGroupUpdated = ::putIfActive,
                    onCommitted = { msg ->
                        committed(msg)
                        arrivals.values.toList().forEach { it(msg) }
                    },
                )
            }
            val currentGroups = groups
            val unbootstrappedIds =
                withContext(ioDispatcher) {
                    currentGroups
                        .filter { it.isV2 && membership.current(it.id) == null }
                        .mapTo(HashSet()) { it.id }
                }
            for (g in currentGroups) {
                if (closed || !g.isV2) continue
                if (g.id in unbootstrappedIds) {
                    if (v2.bootstrapRecovery.requestBootstrapIfNeeded(g, blocked)) revision++
                } else {
                    v2.bootstrapRecovery.rerequestQuarantinedSenders(g, blocked)
                }
            }
            pollPendingSkdmRequests()
        }
        return completed
    }

    suspend fun onGroupOpened(groupId: UUID) {
        if (closed) return
        appContext?.let {
            DeferredAlertScheduler.cancelForConversation(it, groupId, isGroup = true)
        }
        withContext(ioDispatcher) {
            if (!closed) EtiquetteHoldStore.cancelConversation(store.vault, groupId, isGroup = true)
        }
        refresh(silent = true)
        val g = group(groupId) ?: return
        if (!g.isV2) return
        val blocked = blockedPeersProvider()
        if (membership.current(g.id) == null) {
            if (v2.bootstrapRecovery.requestBootstrapIfNeeded(g, blocked)) revision++
        } else {
            v2.bootstrapRecovery.rerequestQuarantinedSenders(g, blocked)
        }
    }

    internal fun hasQueuedMessages(): Boolean =
        !closed &&
            store.vault.transaction {
                store.vault.pageIDs(GroupsStore.GROUP_QUEUED_KIND, "", null, 1).isNotEmpty()
            }

    internal suspend fun retryQueuedMessages() {
        if (closed) return
        val snapshotGroups = groups
        val queued =
            withContext(ioDispatcher) {
                snapshotGroups
                    .flatMap { group -> store.queuedMessages(group.id, limit = 50) }
                    .sortedBy { it.createdAt }
                    .take(50)
            }
        queued.forEach { if (!closed) retry(it, silent = true) }
    }

    suspend fun onReconnected() {
        if (closed) return
        val blocked = blockedPeersProvider()
        for (g in groups) {
            if (closed || !g.isV2) continue
            if (membership.current(g.id) == null) {
                if (v2.bootstrapRecovery.requestBootstrapIfNeeded(g, blocked)) revision++
            } else {
                v2.bootstrapRecovery.rerequestQuarantinedSenders(g, blocked)
            }
        }
        pollPendingSkdmRequests()
        retryQueuedMessages()
    }

    suspend fun pollPendingSkdmRequests() {
        if (closed) return
        suspendRunCatching {
            v2.pollAndRespondPendingSkdmRequests(
                groups.associateBy { it.id },
                blockedPeersProvider(),
            )
        }
    }

    suspend fun ensureFullRoster(groupId: UUID): GroupSnapshot? =
        group(groupId)?.let { current ->
            perform(silent = true) { v2.ensureFullRoster(current).also(::put) }
        }

    suspend fun setPushLevel(group: GroupSnapshot, level: GroupPushLevel): Boolean =
        perform {
            val updated = v2.setPushLevel(group, level)
            val updatedPrefs = withContext(ioDispatcher) { store.preferences(group.id) }
            put(updated)
            applyListPreferenceSnapshot(group.id, updatedPrefs)
            true
        } ?: false

    suspend fun setGroupEtiquette(
        group: GroupSnapshot,
        etiquette: GroupEtiquettePreference,
    ): Boolean =
        perform {
            val updated = v2.setGroupEtiquette(group, etiquette).also(::put)
            if (updated.etiquetteMode == GroupEtiquettePreferenceMode.SILENT) {
                withContext(ioDispatcher) {
                    EtiquetteHoldStore.cancelConversation(store.vault, group.id, isGroup = true)
                }
                appContext?.let { DeferredAlertScheduler.cancelForConversation(it, group.id, true) }
            }
            true
        } ?: false

    suspend fun approveJoinRequests(group: GroupSnapshot, joinRequestIds: List<UUID>): Boolean =
        perform {
            put(v2.approveJoinRequests(group, joinRequestIds, blockedPeersProvider()))
            true
        } ?: false

    suspend fun declineJoinRequest(group: GroupSnapshot, joinRequestId: UUID): Boolean =
        perform {
            put(v2.declineJoinRequest(group, joinRequestId))
            true
        } ?: false

    suspend fun receiveSkdm(item: GroupIncoming) {
        check(!closed)
        v2.receiveSkdmEnvelopeAndRefresh(
            item = item,
            group = group(item.group),
            onGroupUpdated = ::putIfActive,
            onCommitted = { msg ->
                committed(msg)
                arrivals.values.toList().forEach { it(msg) }
            },
        )
        revision++
    }

    suspend fun handleGroupChangedEvent(groupId: UUID, seq: Long, epoch: Int) {
        if (closed) return
        groupChangedCoalescer.dispatch(
            groupId = groupId,
            seq = seq,
            epoch = epoch,
            isClosed = { closed },
            runPass = ::runSingleGroupChangedPass,
        )
    }

    private suspend fun runSingleGroupChangedPass(groupId: UUID, seq: Long, epoch: Int) {
        val current = group(groupId) ?: return
        val synced =
            if (epoch > current.epoch)
                suspendRunCatching { v2.syncRosterDelta(current).also(::put) }.getOrDefault(current)
            else current
        if (synced.isV2 && seq > v2.senderKeys.broadcastCursor(groupId)) {
            val received = suspendRunCatching {
                v2.syncGroupBroadcasts(synced, blockedPeersProvider()) { msg ->
                    committed(msg)
                    arrivals.values.toList().forEach { it(msg) }
                }
            }
                .getOrDefault(emptyList())
            if (received.isNotEmpty()) revision++
        }
    }

    suspend fun handleSkdmRequestedEvent(groupId: UUID, requesterId: UUID) {
        if (!closed)
            group(groupId)?.let {
                suspendRunCatching {
                    v2.handleSkdmRequested(it, requesterId, blockedPeersProvider())
                }
            }
    }

    fun heldMessages(group: UUID): List<GroupIncoming> {
        val observed = revision
        return if (closed) emptyList() else crypto.heldEnvelopes().filter { it.group == group }
    }

    fun heldControls(group: UUID): List<GroupIncoming> {
        val observed = revision
        return if (closed) emptyList() else controls.heldEnvelopes().filter { it.group == group }
    }

    fun retryHeld(group: UUID, silent: Boolean = true) {
        try {
            crypto.heldEnvelopes().filter { it.group == group }.forEach { receive(it) }
            controls.heldEnvelopes().filter { it.group == group }.forEach { receiveControl(it) }
            revision++
        } catch (error: Exception) {
            if (!silent) notice = explanation(error, appContext)
        }
    }

    suspend fun retryHeldAsync(group: UUID, silent: Boolean = true) {
        if (closed) return
        val outcome =
            withContext(ioDispatcher) {
                if (closed) return@withContext null
                val receivedMessages = mutableListOf<GroupMessage>()
                val releasedControls = mutableListOf<GroupMessage>()
                var missingMessage = false
                var failure: Exception? = null
                try {
                    val now = ServerClock.shared.effectiveServerNowMs()
                    crypto
                        .heldEnvelopes()
                        .filter { it.group == group }
                        .forEach { item ->
                            val duplicate = store.message(item.group, item.message) != null
                            val message = crypto.receive(item, now)
                            if (message == null) {
                                missingMessage = true
                            } else if (
                                !message.features.isNonTimelineEvent &&
                                    !duplicate &&
                                    message.delivery == GroupDelivery.RECEIVED
                            ) {
                                receivedMessages += message
                            }
                        }
                    controls
                        .heldEnvelopes()
                        .filter { it.group == group }
                        .forEach { item ->
                            controls.receive(item, now)
                            crypto
                                .releaseAuthorized(item.group)
                                .filter { !it.features.isNonTimelineEvent }
                                .forEach { releasedControls += it }
                        }
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: Exception) {
                    failure = error
                }
                Triple(receivedMessages to releasedControls, missingMessage, failure)
            } ?: return
        withContext(Dispatchers.Main.immediate) {
            if (closed) return@withContext
            val (released, missingMessage, failure) = outcome
            released.first.forEach { message ->
                committed(message)
                arrivals.values.toList().forEach { it(message) }
            }
            released.second.forEach(committed)
            if (missingMessage) {
                notice =
                    appContext?.getString(R.string.group_error_held_identity)
                        ?: "A group message is held securely. Review the sender’s encryption identity before opening it."
            }
            if (failure != null && !silent) {
                notice = explanation(failure, appContext)
            }
            if (failure == null || released.first.isNotEmpty() || released.second.isNotEmpty()) {
                revision++
            }
        }
    }

    fun hasRejectedApproval(group: UUID): Boolean {
        val observed = revision
        return store.vault.transaction {
            store.vault.get("group-last-rejection", group.toString()) != null
        }
    }

    fun dismissRejectedApproval(group: UUID) {
        store.vault.transaction { store.vault.remove("group-last-rejection", group.toString()) }
        revision++
    }

    suspend fun dismissRejectedApprovalAsync(group: UUID) {
        if (closed) return
        withContext(ioDispatcher) {
            if (!closed) {
                store.vault.transaction {
                    store.vault.remove("group-last-rejection", group.toString())
                }
            }
        }
        withContext(Dispatchers.Main.immediate) { if (!closed) revision++ }
    }

    fun pendingCreateTitle(): String? = pendingCreateOperationTitle()

    fun pendingDescriptions(group: UUID, people: List<ChatProfile>): List<String> =
        describePendingGroupChanges(group, people)

    fun pendingChanges(group: UUID): Int = countPendingGroupChanges(group)

    suspend fun resumePending(group: UUID) = resumePendingGroupChanges(group)

    fun pendingApprovals(group: UUID) = controls.pending().filter { it.group == group }

    fun canBootstrap(control: GroupPendingControl) =
        membership.current(control.group) == null &&
            control.transition.target == account &&
            (control.transition.action == GroupControlAction.ADD ||
                (control.transition.action == GroupControlAction.RESYNC &&
                    control.transition.members.any { it.id == account }))

    fun confirmBootstrap(control: GroupPendingControl) = confirmBootstrapControl(control)

    fun approved(group: UUID, person: UUID) = membership.current(group)?.contains(person) == true

    fun approvedMemberIds(group: UUID): Set<UUID> =
        membership.current(group)?.members?.mapTo(HashSet()) { it.id } ?: emptySet()

    suspend fun approveJoin(group: GroupSnapshot, person: UUID) = approveGroupJoin(group, person)

    fun receiveControl(item: GroupIncoming) {
        check(!closed)
        controls.receive(item, ServerClock.shared.effectiveServerNowMs())
        crypto
            .releaseAuthorized(item.group)
            .filter { !it.features.isNonTimelineEvent }
            .forEach(committed)
        revision++
    }

    fun receive(item: GroupIncoming): GroupMessage? {
        check(!closed)
        val duplicate = store.message(item.group, item.message) != null
        return crypto.receive(item, ServerClock.shared.effectiveServerNowMs()).also { message ->
            revision++
            if (
                message != null &&
                    !message.features.isNonTimelineEvent &&
                    !duplicate &&
                    message.delivery == GroupDelivery.RECEIVED
            ) {
                committed(message)
                arrivals.values.toList().forEach { it(message) }
            }
            if (message == null)
                notice =
                    appContext?.getString(R.string.group_error_held_identity)
                        ?: "A group message is held securely. Review the sender’s encryption identity before opening it."
        }
    }

    fun recoveryAvailable(group: UUID): Boolean {
        val observed = revision
        return !closed && recovery.entries(group).isNotEmpty()
    }

    fun recoveryCancelled(group: UUID): Boolean {
        val observed = revision
        return !closed && recovery.entries(group).any { it.cancelled }
    }

    fun dismissRecoveryReview() {
        recoveryReview = null
    }

    suspend fun checkSavedChange(group: UUID) = checkSavedGroupChange(group)

    suspend fun confirmCancelledChange() = confirmCancelledGroupChange()

    fun close() {
        closed = true
        if (draftDebouncerSetup.isInitialized()) draftDebouncer.close()
        outboxDispatcher.close()
        sessionScope.cancel()
        val pendingDone =
            synchronized(syncStateLock) {
                val r = refreshDone
                val s = syncDone
                refreshDone = null
                syncDone = null
                refreshRunning = false
                refreshPending = false
                syncRunning = false
                syncPending = false
                r to s
            }
        groupChangedCoalescer.clear()
        pendingDone.first?.complete(false)
        pendingDone.second?.complete(false)
        recoveryReview = null
        v2.bootstrapRecovery.clearAll()
        arrivals.clear()
        groups = emptyList()
        departedGroups = emptyList()
        invitations = emptyList()
        notice = null
    }

    companion object {
        internal const val MIN_SILENT_SYNC_INTERVAL_MS = 30_000L

        fun explanation(error: Exception, context: Context? = null): String {
            fun text(resId: Int, fallback: String): String = context?.getString(resId) ?: fallback
            if (error is PeerIdentityChanged) {
                return text(
                    R.string.group_error_identity_changed,
                    "Someone’s encryption identity changed. Review their encryption details before sending.",
                )
            }
            if (error is ServiceFailure) {
                VipiErrorCopy.message(context, error, VipiErrorContext.GROUP)?.let {
                    return it
                }
                return text(
                    R.string.group_error_offline_saved,
                    "Couldn’t connect. Your messages and draft are saved on this device. Try again when you’re online.",
                )
            }
            return if (error is IllegalArgumentException || error is IllegalStateException) {
                text(
                    R.string.group_error_update_failed,
                    "This group couldn’t be updated. Refresh and try again.",
                )
            } else {
                text(
                    R.string.group_error_offline_saved,
                    "Couldn’t connect. Your messages and draft are saved on this device. Try again when you’re online.",
                )
            }
        }
    }
}

internal suspend fun executeGroupsSynchronizePass(
    refresh: suspend () -> Boolean,
    groups: () -> List<GroupSnapshot>,
    isClosed: () -> Boolean,
    retryHeld: suspend (UUID) -> Unit,
    flushControls: suspend (GroupSnapshot) -> Unit,
    syncV2Broadcasts: suspend (GroupSnapshot) -> Unit,
    retryQueued: suspend () -> Unit,
): Boolean {
    var completed = refresh()
    if (isClosed()) return false
    groups().forEach { g ->
        retryHeld(g.id)
        if (g.isV2 && !isClosed()) {
            val controlResult = suspendRunCatching { flushControls(g) }
            if (controlResult.isFailure) completed = false
            val syncResult = suspendRunCatching { syncV2Broadcasts(g) }
            if (syncResult.isFailure) completed = false
        }
    }
    retryQueued()
    return completed && !isClosed()
}
