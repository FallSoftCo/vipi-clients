package co.fallsoft.vipi.groups

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.ConversationReactions
import co.fallsoft.vipi.chat.MessageJournal
import co.fallsoft.vipi.crypto.PeerIdentityChanged
import co.fallsoft.vipi.immersion.ConversationRef
import co.fallsoft.vipi.transport.ServiceFailure
import java.util.UUID
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

/**
 * Main-thread group session coordinator owning active/departed snapshots, incoming/outgoing message
 * fanout, and inbox synchronization. Caller serializes lifecycle with [ChatSession] and closes
 * before the shared account [MessageVault] closes. Roster mutations live in
 * [GroupsMutationCoordinator.kt]; uncertain-mutation recovery lives in
 * [GroupsRecoveryCoordinator.kt].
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
) {
    var remoteAvailable by mutableStateOf(false)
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
    var recoveryReview by mutableStateOf<GroupRecoveryReview?>(null)
        internal set

    internal var closed = false
    private val arrivals = mutableMapOf<Any, (GroupMessage) -> Unit>()

    fun observe(owner: Any, callback: (GroupMessage) -> Unit) {
        arrivals[owner] = callback
    }

    fun removeObserver(owner: Any) {
        arrivals.remove(owner)
    }

    fun group(id: UUID) = (groups + departedGroups).firstOrNull { it.id == id }

    fun isActive(id: UUID) = groups.any { it.id == id }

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
            revision++
        }
    }

    fun mute(id: UUID, value: Boolean) {
        store.preferences(id) { it.copy(muted = value) }
        revision++
    }

    fun draft(id: UUID): String = if (closed) "" else store.draft(id)

    fun draft(id: UUID, text: String) {
        if (closed) return
        store.saveDraft(id, text)
    }

    suspend fun refresh() {
        perform {
            val listing = api.list()
            if (closed) return@perform false
            val nowMs = System.currentTimeMillis()
            val resolvedGroups =
                listing.groups.map { raw ->
                    val resolved = GroupTitleCrypto.resolve(raw, store.vault)
                    if (resolved.title.isEmpty()) {
                        val cachedTitle = group(raw.id)?.title?.takeIf { it.isNotEmpty() }
                        resolved.copy(title = cachedTitle ?: "Encrypted group")
                    } else resolved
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
            store.saveActiveIDs(resolvedGroups.map { it.id }.toSet())
            departedGroups =
                store.snapshots().filter { cached -> resolvedGroups.none { it.id == cached.id } }
            groups = resolvedGroups
            invitations = resolvedInvitations
            loaded = true
            revision++
            true
        }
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

    internal suspend fun <T> perform(action: suspend () -> T): T? {
        if (closed || busy) return null
        busy = true
        notice = null
        return try {
            action().takeUnless { closed }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            notice = explanation(error)
            null
        } finally {
            busy = false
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
            require(membership.current(group.id) == null) {
                "Use standard leave while authenticated group membership is present."
            }
            val opScope = "recover-leave/${group.id}"
            val requestId = operation(opScope, mapOf("epoch" to group.epoch.toString()))
            api.recoverLeave(group, requestId)
            val active = groups.map { it.id }.toSet() - group.id
            store.vault.transaction {
                store.saveActiveIDsInTransaction(active)
                GroupsStore.purgeGroupDerivedIndexesInTransaction(store.vault, group.id)
                store.vault.remove("group-operation", opScope)
            }
            onGroupLeft(group.id)
            reloadSavedGroups()
            true
        } ?: false

    suspend fun sendResyncToMember(groupId: UUID, targetUserId: UUID): Boolean =
        perform {
            require(targetUserId != account) { "Choose another group member to resync." }
            val roster = api.detail(groupId)
            put(roster)
            val previous =
                requireNotNull(membership.current(groupId)) {
                    "Authenticated group membership is missing."
                }
            require(previous.matches(roster) && previous.contains(targetUserId)) {
                "Authenticated group membership does not match this group."
            }
            val targetMember =
                requireNotNull(roster.members.firstOrNull { it.id == targetUserId }) {
                    "This person is not in the group."
                }
            require(targetMember.device != null) {
                "This person needs to reconnect their device before resyncing."
            }
            val titleKey = GroupTitleCrypto.loadRecord(groupId, store.vault)?.key
            val change =
                GroupRosterTransition(
                    actor = account,
                    action = GroupControlAction.RESYNC,
                    target = targetUserId,
                    fromRevision = previous.revision,
                    toRevision = previous.revision,
                    serverEpoch = roster.epoch,
                    previousMembers = previous.members,
                    members = previous.members,
                    titleKey = titleKey,
                )
            change.validated(groupId, previous, account)
            roster.members
                .filter { it.id != account && it.device != null }
                .forEach { member ->
                    if (needsIdentityReview(member.id)) throw PeerIdentityChanged(member.id)
                    preparePeer(member.id)
                }
            val fanout =
                controls.prepare(UUID.randomUUID(), roster, change, System.currentTimeMillis())
            try {
                val accepted = api.sendControl(fanout)
                store.vault.transaction {
                    controls.acceptedInTransaction(accepted, fanout)
                    controls.reconciledInTransaction(fanout)
                }
            } catch (error: Exception) {
                runCatching { controls.reconciled(fanout) }
                throw error
            }
            revision++
            true
        } ?: false

    suspend fun react(group: GroupSnapshot, target: UUID, sender: UUID, emoji: String?): UUID {
        val roster = api.detail(group.id)
        require(
            roster.epoch == group.epoch &&
                isActive(group.id) &&
                roster.role(account) != null &&
                roster.members
                    .filter { it.id != account }
                    .all { it.device != null && it.chatFeaturesVersion >= 1 }
        )
        val targetMessage = store.message(group.id, target)
        require(
            targetMessage != null &&
                !targetMessage.features.isNonTimelineEvent &&
                targetMessage.sender == sender &&
                targetMessage.delivery in setOf(GroupDelivery.ACCEPTED, GroupDelivery.RECEIVED)
        )
        val approved = requireNotNull(membership.current(group.id))
        require(approved.matches(roster))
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
                        approved.revision,
                        account,
                        ChatFeatures.EVENT_BODY,
                        System.currentTimeMillis(),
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
        onCommitted: (GroupMessage) -> Unit = {},
    ): Boolean {
        if (text.isBlank() || text.toByteArray(Charsets.UTF_8).size > 32768) {
            notice = "Write a message up to 32 KB before sending."
            return false
        }
        val approved = membership.current(group.id)
        if (!isActive(group.id) || approved == null || !approved.matches(group)) {
            notice =
                "The people in this group haven’t been confirmed securely. Ask an existing admin to approve the change before sending."
            return false
        }
        require(features.reaction == null)
        val effectiveSilent = silent || features.isNonTimelineEvent
        val message =
            GroupMessage(
                UUID.randomUUID(),
                group.id,
                group.epoch,
                approved.revision,
                account,
                text,
                System.currentTimeMillis(),
                GroupDelivery.QUEUED,
                features = features,
                silent = effectiveSilent,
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
        retry(message)
        return true
    }

    suspend fun retry(message: GroupMessage) {
        perform {
            require(isActive(message.group) && group(message.group)?.role(account) != null) {
                "You’re no longer in this group. Your saved messages remain on this device."
            }
            val now = System.currentTimeMillis()
            if (now >= Math.addExact(message.createdAt, MessageJournal.TTL)) {
                store.saveMessage(message.copy(delivery = GroupDelivery.EXPIRED))
                revision++
                return@perform false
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
                val state =
                    when (failure.code) {
                        "group_epoch_changed",
                        "group_recipients_changed",
                        "group_unavailable",
                        "group_member_unavailable" -> GroupDelivery.MEMBERSHIP_CHANGED
                        "recipient_identity_changed",
                        "peer_identity_review_required" -> GroupDelivery.IDENTITY_CHANGED
                        "chat_features_unavailable" -> GroupDelivery.FAILED
                        else -> message.delivery
                    }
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

    suspend fun synchronize() {
        refresh()
        if (closed) return
        groups.forEach { retryHeld(it.id) }
        val queued =
            groups
                .flatMap { group -> store.queuedMessages(group.id, limit = 50) }
                .sortedBy { it.createdAt }
                .take(50)
        queued.forEach { if (!closed) retry(it) }
    }

    fun heldMessages(group: UUID): List<GroupIncoming> {
        val observed = revision
        return if (closed) emptyList() else crypto.heldEnvelopes().filter { it.group == group }
    }

    fun heldControls(group: UUID): List<GroupIncoming> {
        val observed = revision
        return if (closed) emptyList() else controls.heldEnvelopes().filter { it.group == group }
    }

    fun retryHeld(group: UUID) {
        try {
            crypto.heldEnvelopes().filter { it.group == group }.forEach { receive(it) }
            controls.heldEnvelopes().filter { it.group == group }.forEach { receiveControl(it) }
            revision++
        } catch (error: Exception) {
            notice = explanation(error)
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

    suspend fun approveJoin(group: GroupSnapshot, person: UUID) = approveGroupJoin(group, person)

    fun receiveControl(item: GroupIncoming) {
        check(!closed)
        controls.receive(item, System.currentTimeMillis())
        crypto
            .releaseAuthorized(item.group)
            .filter { !it.features.isNonTimelineEvent }
            .forEach(committed)
        revision++
    }

    fun receive(item: GroupIncoming): GroupMessage? {
        check(!closed)
        val duplicate = store.message(item.group, item.message) != null
        return crypto.receive(item, System.currentTimeMillis()).also { message ->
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
                    "A group message is held securely. Review the sender’s encryption identity before opening it."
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
        recoveryReview = null
        arrivals.clear()
        groups = emptyList()
        departedGroups = emptyList()
        invitations = emptyList()
        notice = null
    }

    companion object {
        fun explanation(error: Exception): String {
            if (error is PeerIdentityChanged)
                return "Someone’s encryption identity changed. Review their encryption details before sending."
            if (error is ServiceFailure)
                return when (error.code) {
                    "group_epoch_changed",
                    "group_recipients_changed" ->
                        "The group changed. Refresh to review the people, then send your message again."
                    "group_full" -> "This group already has 16 people, including its creator."
                    "groups_not_available" -> "Groups aren’t available on this service yet."
                    "recipient_identity_changed",
                    "peer_identity_review_required" ->
                        "Someone’s encryption identity changed. Review their encryption details before sending."
                    "group_member_device_unavailable" ->
                        "Someone needs to reconnect their device before this message can be sent to everyone."
                    else ->
                        "Couldn’t connect. Your messages and draft are saved on this device. Try again when you’re online."
                }
            return if (error is IllegalArgumentException || error is IllegalStateException)
                error.message ?: "This group couldn’t be updated. Refresh and try again."
            else
                "Couldn’t connect. Your messages and draft are saved on this device. Try again when you’re online."
        }
    }
}
