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
import co.fallsoft.vipi.chat.MessageJournal
import co.fallsoft.vipi.core.suspendRunCatching
import co.fallsoft.vipi.crypto.PeerIdentityChanged
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.transport.ServerClock
import co.fallsoft.vipi.transport.ServiceFailure
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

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

    internal var closed = false
    private val arrivals = mutableMapOf<Any, (GroupMessage) -> Unit>()
    private val operationMutex = Mutex()
    private val syncStateLock = Any()
    private var syncRunning = false
    private var syncPending = false
    private var syncDone: CompletableDeferred<Boolean>? = null
    private var refreshRunning = false
    private var refreshPending = false
    private var refreshDone: CompletableDeferred<Boolean>? = null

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

    fun markRead(id: UUID, visible: Set<UUID>) {
        if (closed || visible.isEmpty()) return
        if (store.markMessagesRead(id, visible, account)) {
            if (unread(id) == 0) onGroupRead(id)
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

    fun mute(id: UUID, value: Boolean) {
        store.preferences(id) { it.copy(muted = value) }
        revision++
    }

    fun draft(id: UUID): String = if (closed) "" else store.draft(id)

    fun draft(id: UUID, text: String) {
        if (closed) return
        store.saveDraft(id, text)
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
                if (!shouldRepeat) return succeeded && !closed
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
        val previousActiveIds = groups.map { it.id }.toSet()
        val previousDepartedIds = departedGroups.map { it.id }.toSet()
        val listingIds = listing.groups.map { it.id }.toSet()
        val newlyDepartedIds = previousActiveIds - listingIds
        val rejoinedIds = listingIds.intersect(previousDepartedIds)
        if (newlyDepartedIds.isNotEmpty() || rejoinedIds.isNotEmpty()) {
            store.vault.transaction {
                for (gid in newlyDepartedIds + rejoinedIds) {
                    clearActiveAuthorizationInTransaction(gid)
                }
            }
            for (gid in newlyDepartedIds + rejoinedIds) {
                v2.bootstrapRecovery.clearGroup(gid)
            }
        }
        val resolvedGroups =
            listing.groups.map { raw ->
                val previous = group(raw.id)
                val selfJoinedEpoch = raw.members.firstOrNull { it.id == account }?.joinedEpoch
                if (selfJoinedEpoch != null) {
                    val cleared =
                        store.vault.transaction {
                            val storedEpoch = membership.storedEpochInTransaction(raw.id)
                            if (storedEpoch != null && selfJoinedEpoch > storedEpoch) {
                                clearActiveAuthorizationInTransaction(raw.id)
                                true
                            } else {
                                false
                            }
                        }
                    if (cleared) {
                        v2.bootstrapRecovery.clearGroup(raw.id)
                    }
                }
                v2.detectDepartureAndMarkRotation(previous, raw)
                val resolved = GroupTitleCrypto.resolve(raw, store.vault)
                val titled =
                    if (resolved.title.isEmpty()) {
                        val cachedTitle = previous?.title?.takeIf { it.isNotEmpty() }
                        resolved.copy(title = cachedTitle ?: "Encrypted group")
                    } else resolved
                if (!titled.isV2 && serverProtocolVersion >= GroupProtocolNegotiation.PROTOCOL_V2) {
                    suspendRunCatching { v2.maybeUpgradeToV2(titled, serverProtocolVersion) }
                        .getOrNull() ?: titled
                } else titled
            }
        val resolvedInvitations =
            listing.invitations.map { inv ->
                val enc = inv.encryptedTitle
                if (enc != null) {
                    try {
                        val clear =
                            crypto.messagingCore.decryptOpaqueSealed(
                                enc,
                                inv.invitedBy,
                                inv.id.toString(),
                                nowMs,
                                certNow = certNowMs,
                                stampedAtMs = inv.createdAtMs,
                            )
                        val pkg = GroupInviteTitlePackage.parse(clear)
                        if (pkg.groupId == inv.group) {
                            GroupTitleCrypto.saveKey(
                                pkg.titleKey,
                                maxOf(pkg.epoch, inv.epoch),
                                inv.group,
                                store.vault,
                            )
                            val latest =
                                inv.groupEncryptedTitle?.let {
                                    GroupTitleCrypto.decrypt(it, pkg.titleKey)
                                }
                            inv.copy(title = latest ?: pkg.title)
                        } else inv
                    } catch (_: Exception) {
                        if (inv.title.isEmpty()) inv.copy(title = "Group invitation") else inv
                    }
                } else if (inv.title.isEmpty()) {
                    inv.copy(title = "Group invitation")
                } else inv
            }
        resolvedGroups.forEach(store::save)
        val savedById = store.snapshots().associateBy { it.id }
        val mergedActive = resolvedGroups.map { savedById[it.id] ?: it }
        store.saveActiveIDs(mergedActive.map { it.id }.toSet())
        departedGroups =
            store.snapshots().filter { cached -> mergedActive.none { it.id == cached.id } }
        groups = mergedActive
        invitations = resolvedInvitations
        loaded = true
        revision++
        return true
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
                    title = group(raw.id)?.title?.takeIf { it.isNotEmpty() } ?: "Encrypted group"
                )
            } else resolved
        store.save(value)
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
                    "An earlier change hasn’t been confirmed. Retry that exact change before making another."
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

    internal fun reloadSavedGroups() {
        val values = store.snapshots()
        val active = store.activeIDs()
        groups = values.filter { active?.contains(it.id) != false }
        departedGroups = values.filter { active?.contains(it.id) == false }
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

    suspend fun leave(group: GroupSnapshot): Boolean = leaveGroupMutation(group)

    suspend fun recoverLeave(group: GroupSnapshot): Boolean =
        perform {
            val approved = membership.current(group.id)
            require(
                approved == null || hasMembershipConflict(group.id) || !approved.matches(group)
            ) {
                "Use standard leave while authenticated group membership is present."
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

    suspend fun send(
        group: GroupSnapshot,
        text: String,
        features: ChatFeatures = ChatFeatures.EMPTY,
        silent: Boolean = false,
        attachments: List<AttachmentManifest> = emptyList(),
        mentionUserIds: List<UUID> = emptyList(),
        onCommitted: (GroupMessage) -> Unit = {},
    ): Boolean {
        val hasAttachments = attachments.isNotEmpty() && group.isV2
        if ((!hasAttachments && text.isBlank()) || text.toByteArray(Charsets.UTF_8).size > 32768) {
            notice = "Write a message up to 32 KB before sending."
            return false
        }
        val effectiveGroup =
            if (group.isV2 && (group.isCompactSummary || group.members.isEmpty())) {
                suspendRunCatching { v2.ensureFullRoster(group).also(::put) }.getOrDefault(group)
            } else group
        val approved = membership.current(effectiveGroup.id)
        if (
            !isActive(effectiveGroup.id) ||
                hasMembershipConflict(effectiveGroup.id) ||
                approved == null ||
                !approved.matches(effectiveGroup)
        ) {
            notice =
                "The people in this group haven’t been confirmed securely. Ask an existing admin to approve the change before sending."
            return false
        }
        require(features.reaction == null)
        val effectiveSilent = silent || features.isNonTimelineEvent
        val message =
            GroupMessage(
                UUID.randomUUID(),
                effectiveGroup.id,
                effectiveGroup.epoch,
                approved.revision,
                account,
                text,
                ServerClock.shared.effectiveServerNowMs(),
                GroupDelivery.QUEUED,
                features = features,
                silent = effectiveSilent,
                attachments =
                    if (effectiveGroup.isV2) {
                        attachments.take(GroupsV2Policy.MAX_ATTACHMENTS_PER_MESSAGE)
                    } else emptyList(),
            )
        store.vault.transaction {
            store.saveMessageInTransaction(message)
            if (!features.isNonTimelineEvent) {
                store.vault.remove("action-compose", ConversationRef.Group(group.id).storageKey)
            }
        }
        if (!features.isNonTimelineEvent) {
            draft(group.id, "")
            onCommitted(message)
            committed(message)
        }
        revision++
        retry(message, mentionUserIds)
        return true
    }

    suspend fun retry(
        message: GroupMessage,
        mentionUserIds: List<UUID> = emptyList(),
        silent: Boolean = false,
    ) {
        perform(silent = silent) {
            val activeGroup = group(message.group)
            require(isActive(message.group) && activeGroup?.role(account) != null) {
                "You’re no longer in this group. Your saved messages remain on this device."
            }
            val now = ServerClock.shared.effectiveServerNowMs()
            if (now >= Math.addExact(message.createdAt, MessageJournal.TTL)) {
                store.saveMessage(message.copy(delivery = GroupDelivery.EXPIRED))
                revision++
                return@perform false
            }
            if (activeGroup.isV2) {
                try {
                    v2.sendBroadcastMessage(
                        group = activeGroup,
                        message = message,
                        blockedPeers = blockedPeersProvider(),
                        mentionUserIds = mentionUserIds,
                        uploadAttachment = uploadAttachment,
                        nowMs = now,
                    )
                } catch (failure: ServiceFailure) {
                    if (failure.code == "group_epoch_changed") {
                        suspendRunCatching { v2.syncRosterDelta(activeGroup).also(::put) }
                    }
                    if (failure.code == "group_request_conflict" || failure.status == 409) {
                        suspendRunCatching {
                            v2.syncGroupBroadcasts(activeGroup, blockedPeersProvider())
                        }
                        if (
                            store.message(message.group, message.id)?.delivery ==
                                GroupDelivery.ACCEPTED
                        ) {
                            revision++
                            return@perform true
                        }
                    }
                    val state = mapSendFailure(failure, message.delivery)
                    if (state != message.delivery) {
                        store.saveMessage(message.copy(delivery = state))
                        revision++
                    }
                    throw failure
                }
                revision++
                return@perform true
            }
            val saved = crypto.pending(message.group, message.id)
            val fanout =
                if (saved != null) saved
                else {
                    val current = api.detail(message.group)
                    put(current)
                    if (current.epoch != message.epoch) {
                        store.saveMessage(message.copy(delivery = GroupDelivery.MEMBERSHIP_CHANGED))
                        revision++
                        error("The group changed. Review Group info, then send this message again.")
                    }
                    current.members
                        .filter { it.id != account }
                        .forEach { member ->
                            if (needsIdentityReview(member.id)) {
                                store.saveMessage(
                                    message.copy(delivery = GroupDelivery.IDENTITY_CHANGED)
                                )
                                revision++
                                throw PeerIdentityChanged(member.id)
                            }
                            preparePeer(member.id)
                        }
                    crypto.prepare(message, current, now)
                }
            try {
                crypto.accepted(api.send(fanout), fanout)
            } catch (failure: ServiceFailure) {
                val state = mapSendFailure(failure, message.delivery)
                if (state != message.delivery) {
                    store.saveMessage(message.copy(delivery = state))
                    revision++
                }
                throw failure
            }
            revision++
            true
        }
    }

    private fun mapSendFailure(failure: ServiceFailure, fallback: GroupDelivery): GroupDelivery =
        when {
            failure.code in
                setOf(
                    "group_epoch_changed",
                    "group_recipients_changed",
                    "group_unavailable",
                    "group_member_unavailable",
                ) -> GroupDelivery.MEMBERSHIP_CHANGED
            failure.code in setOf("recipient_identity_changed", "peer_identity_review_required") ->
                GroupDelivery.IDENTITY_CHANGED
            failure.code in
                setOf(
                    "chat_features_unavailable",
                    "media_unavailable",
                    "media_not_ready",
                    "group_request_conflict",
                ) || failure.status == 409 -> GroupDelivery.FAILED
            else -> fallback
        }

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
                    !it.features.isNonTimelineEvent && it.delivery != GroupDelivery.WITHHELD
                }
                ?.text

    fun pendingReceipts() = crypto.receipts()

    fun receiptAccepted(id: UUID) = crypto.receiptAccepted(id)

    suspend fun synchronize(): Boolean {
        if (closed) return false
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
                if (!shouldRepeat) return succeeded && !closed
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
                retryHeld = { retryHeld(it, silent = true) },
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
                retryQueued = {
                    val queued =
                        groups
                            .flatMap { group -> store.queuedMessages(group.id, limit = 50) }
                            .sortedBy { it.createdAt }
                            .take(50)
                    queued.forEach { if (!closed) retry(it, silent = true) }
                },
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
            for (g in groups) {
                if (closed || !g.isV2) continue
                if (membership.current(g.id) == null) {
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
            put(v2.setPushLevel(group, level))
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
        fun explanation(error: Exception, context: Context? = null): String {
            fun text(resId: Int, fallback: String): String = context?.getString(resId) ?: fallback
            if (error is PeerIdentityChanged) {
                return text(
                    R.string.group_error_identity_changed,
                    "Someone’s encryption identity changed. Review their encryption details before sending.",
                )
            }
            if (error is ServiceFailure) {
                return when {
                    error.status == 429 && error.code == "group_limit_reached" ->
                        text(
                            R.string.group_error_limit_reached,
                            "You’ve reached the limit on active groups. Leave an unused group and try again.",
                        )
                    error.status == 429 && error.code == "report_limit_reached" ->
                        text(
                            R.string.group_error_report_limit,
                            "You’ve submitted too many reports recently. Please wait a little while before trying again.",
                        )
                    error.status == 429 ->
                        text(
                            R.string.group_error_rate_limited,
                            "Too many requests right now. Please wait a moment and try again.",
                        )
                    error.code == "group_epoch_changed" ||
                        error.code == "group_recipients_changed" ->
                        text(
                            R.string.group_error_changed_refresh,
                            "The group changed. Refresh to review the people, then try again.",
                        )
                    error.code == "group_full" ->
                        text(R.string.group_error_full, "This group is already full.")
                    error.code == "groups_not_available" ->
                        text(
                            R.string.group_error_not_available,
                            "Groups aren’t available on this service yet.",
                        )
                    error.code == "recipient_identity_changed" ||
                        error.code == "peer_identity_review_required" ->
                        text(
                            R.string.group_error_identity_changed,
                            "Someone’s encryption identity changed. Review their encryption details before sending.",
                        )
                    error.code == "group_member_device_unavailable" ->
                        text(
                            R.string.group_error_member_device_unavailable,
                            "Someone needs to reconnect their device before this message can be sent to everyone.",
                        )
                    else ->
                        text(
                            R.string.group_error_offline_saved,
                            "Couldn’t connect. Your messages and draft are saved on this device. Try again when you’re online.",
                        )
                }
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
    retryHeld: (UUID) -> Unit,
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
