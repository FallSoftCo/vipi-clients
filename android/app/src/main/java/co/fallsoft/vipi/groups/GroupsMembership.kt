package co.fallsoft.vipi.groups

import co.fallsoft.vipi.crypto.VaultStore
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/*
 * GroupsMembership — locally verified group roster state machine and transition validator.
 *
 * Ownership: Represents approved group rosters, revision history, and member role transitions
 * authorized by pinned pairwise Signal identities.
 * Threading/persistence: Pure value types and deterministic validation; persisted via GroupsStore.
 * Security/failure invariants: A relay roster is treated strictly as an untrusted proposal;
 * server epochs alone never authorize members or escalate roles without cryptographic provenance.
 */
internal data class GroupApprovedPerson(val id: UUID, val role: GroupRole) {
    fun json() = JSONObject().put("user_id", id).put("role", role.wire)

    companion object {
        fun parse(o: JSONObject): GroupApprovedPerson {
            require(o.keys().asSequence().toSet() == setOf("user_id", "role"))
            return GroupApprovedPerson(o.uuid("user_id"), GroupRole.parse(o.getString("role")))
        }
    }
}

internal data class GroupApprovedRoster(
    val group: UUID,
    val revision: Int,
    val members: List<GroupApprovedPerson>,
) {
    fun contains(user: UUID) = members.any { it.id == user }

    fun matches(snapshot: GroupSnapshot) =
        snapshot.id == group &&
            members.toSet() == snapshot.members.map { GroupApprovedPerson(it.id, it.role) }.toSet()

    fun validate(allowEmpty: Boolean = false) {
        require(
            revision > 0 &&
                members.size <= GroupsV2Policy.MAX_GROUP_MEMBERS_HARD_CAP &&
                members.map { it.id }.distinct().size == members.size
        )
        require(
            members.count { it.role == GroupRole.OWNER } ==
                if (allowEmpty && members.isEmpty()) 0 else 1
        )
    }

    fun toV2Roster(
        epoch: Int,
        maxMembers: Int = GroupsV2Policy.MAX_GROUP_MEMBERS_DEFAULT,
    ): GroupsV2Roster =
        GroupsV2Roster(
            groupId = group.toString().lowercase(),
            epoch = epoch,
            revision = revision,
            members =
                members.map {
                    GroupsV2Member(
                        userId = it.id.toString().lowercase(),
                        role =
                            when (it.role) {
                                GroupRole.OWNER -> GroupsV2Role.OWNER
                                GroupRole.ADMIN -> GroupsV2Role.ADMIN
                                GroupRole.MEMBER -> GroupsV2Role.MEMBER
                            },
                    )
                },
            maxMembers = maxMembers,
        )

    fun json() =
        JSONObject()
            .put("group_id", group)
            .put("revision", revision)
            .put("members", JSONArray(members.map { it.json() }))

    companion object {
        fun parse(o: JSONObject) =
            GroupApprovedRoster(
                o.uuid("group_id"),
                o.strictInt("revision"),
                o.getJSONArray("members").objects().map(GroupApprovedPerson::parse),
            )
    }
}

internal enum class GroupControlAction(val wire: String) {
    ADD("add"),
    REMOVE("remove"),
    ROLE("role"),
    TRANSFER("transfer"),
    LEAVE("leave"),
    RENAME("rename"),
    RESYNC("resync"),
}

internal data class GroupRosterTransition(
    val actor: UUID,
    val action: GroupControlAction,
    val target: UUID,
    val fromRevision: Int,
    val toRevision: Int,
    val serverEpoch: Int,
    val previousMembers: List<GroupApprovedPerson>,
    val members: List<GroupApprovedPerson>,
    val newRole: GroupRole? = null,
    val titleKey: ByteArray? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is GroupRosterTransition) return false
        return actor == other.actor &&
            action == other.action &&
            target == other.target &&
            fromRevision == other.fromRevision &&
            toRevision == other.toRevision &&
            serverEpoch == other.serverEpoch &&
            previousMembers == other.previousMembers &&
            members == other.members &&
            newRole == other.newRole &&
            ((titleKey == null && other.titleKey == null) ||
                (titleKey != null &&
                    other.titleKey != null &&
                    titleKey.contentEquals(other.titleKey)))
    }

    override fun hashCode(): Int {
        var result = actor.hashCode()
        result = 31 * result + action.hashCode()
        result = 31 * result + target.hashCode()
        result = 31 * result + fromRevision
        result = 31 * result + toRevision
        result = 31 * result + serverEpoch
        result = 31 * result + previousMembers.hashCode()
        result = 31 * result + members.hashCode()
        result = 31 * result + (newRole?.hashCode() ?: 0)
        result = 31 * result + (titleKey?.contentHashCode() ?: 0)
        return result
    }

    fun validated(
        group: UUID,
        previous: GroupApprovedRoster,
        authenticatedSender: UUID,
    ): GroupApprovedRoster {
        previous.validate()
        require(
            actor == authenticatedSender &&
                previous.group == group &&
                fromRevision == previous.revision &&
                fromRevision < Int.MAX_VALUE &&
                (if (action == GroupControlAction.RESYNC) toRevision == fromRevision
                else toRevision == fromRevision + 1) &&
                serverEpoch > 0
        )
        require(action == GroupControlAction.ROLE || newRole == null)
        require(
            previousMembers.toSet() == previous.members.toSet() &&
                previousMembers.size == previous.members.size
        )
        val next = GroupApprovedRoster(group, toRevision, members)
        next.validate(action == GroupControlAction.LEAVE)
        val before = previous.members.associate { it.id to it.role }
        val after = members.associate { it.id to it.role }
        val role = requireNotNull(before[actor])
        val expected = before.toMutableMap()
        when (action) {
            GroupControlAction.ADD -> {
                require(
                    role in setOf(GroupRole.OWNER, GroupRole.ADMIN) &&
                        target !in before &&
                        after[target] == GroupRole.MEMBER
                )
                expected[target] = GroupRole.MEMBER
            }
            GroupControlAction.REMOVE -> {
                val old = requireNotNull(before[target])
                require(
                    target != actor &&
                        old != GroupRole.OWNER &&
                        (role == GroupRole.OWNER ||
                            (role == GroupRole.ADMIN && old == GroupRole.MEMBER))
                )
                expected.remove(target)
            }
            GroupControlAction.ROLE -> {
                val old = requireNotNull(before[target])
                val new = requireNotNull(after[target])
                require(
                    role == GroupRole.OWNER &&
                        target != actor &&
                        old != GroupRole.OWNER &&
                        new == newRole &&
                        new in setOf(GroupRole.MEMBER, GroupRole.ADMIN) &&
                        old != new
                )
                expected[target] = new
            }
            GroupControlAction.TRANSFER -> {
                require(role == GroupRole.OWNER && target != actor && target in before)
                expected[actor] = GroupRole.ADMIN
                expected[target] = GroupRole.OWNER
            }
            GroupControlAction.LEAVE -> {
                require(target == actor && (role != GroupRole.OWNER || before.size == 1))
                expected.remove(actor)
            }
            GroupControlAction.RENAME -> {
                require(role in setOf(GroupRole.OWNER, GroupRole.ADMIN) && target == actor)
            }
            GroupControlAction.RESYNC -> {
                require(target in before)
            }
        }
        require(expected == after) { "Authenticated group change modified extra people or roles" }
        return next
    }

    fun json() =
        JSONObject()
            .put("actor_id", actor)
            .put("action", action.wire)
            .put("target_id", target)
            .put("from_revision", fromRevision)
            .put("to_revision", toRevision)
            .put("server_epoch", serverEpoch)
            .put("previous_members", JSONArray(previousMembers.map { it.json() }))
            .put("members", JSONArray(members.map { it.json() }))
            .apply {
                newRole?.let { put("role", it.wire) }
                titleKey?.let {
                    put("title_key", java.util.Base64.getEncoder().encodeToString(it))
                }
            }

    companion object {
        fun parse(o: JSONObject): GroupRosterTransition {
            val required =
                setOf(
                    "actor_id",
                    "action",
                    "target_id",
                    "from_revision",
                    "to_revision",
                    "server_epoch",
                    "previous_members",
                    "members",
                ) +
                    (if (o.getString("action") == "role") setOf("role") else emptySet()) +
                    (if (o.has("title_key")) setOf("title_key") else emptySet())
            val base =
                setOf(
                    "version",
                    "kind",
                    "id",
                    "sender",
                    "recipient",
                    "sender_device_id",
                    "createdAt",
                    "group_id",
                    "group_epoch",
                    "group_message_id",
                )
            val keys = o.keys().asSequence().toSet()
            require(keys == required || keys == required + base)
            val rawAction = o.getString("action")
            val parsedAction =
                if (rawAction == "reapprove") GroupControlAction.RESYNC
                else GroupControlAction.entries.single { it.wire == rawAction }
            return GroupRosterTransition(
                o.uuid("actor_id"),
                parsedAction,
                o.uuid("target_id"),
                o.strictInt("from_revision"),
                o.strictInt("to_revision"),
                o.strictInt("server_epoch"),
                o.getJSONArray("previous_members").objects().map(GroupApprovedPerson::parse),
                o.getJSONArray("members").objects().map(GroupApprovedPerson::parse),
                if (o.has("role")) GroupRole.parse(o.getString("role")) else null,
                if (o.has("title_key"))
                    java.util.Base64.getDecoder().decode(o.getString("title_key"))
                else null,
            )
        }
    }
}

internal class GroupsMembership(private val vault: VaultStore) {
    fun current(group: UUID) = vault.transaction { currentInTransaction(group) }

    fun currentInTransaction(group: UUID) =
        vault.get("group-approved", group.toString())?.let {
            GroupApprovedRoster.parse(GroupsStore.json(it))
        }

    fun historyInTransaction(group: UUID, revision: Int) =
        vault.get("group-approved-history", "$group/$revision")?.let {
            GroupApprovedRoster.parse(GroupsStore.json(it))
        }

    private fun putInTransaction(roster: GroupApprovedRoster) {
        roster.validate(true)
        val key = "${roster.group}/${roster.revision}"
        vault.get("group-approved-history", key)?.let {
            require(GroupApprovedRoster.parse(GroupsStore.json(it)) == roster) {
                "Conflicting authenticated group history"
            }
        }
        val bytes = GroupsStore.bytes(roster.json())
        vault.put("group-approved-history", key, bytes)
        vault.put("group-approved", roster.group.toString(), bytes)
    }

    fun createdLocally(snapshot: GroupSnapshot, expectedID: UUID) {
        require(
            snapshot.id == expectedID &&
                snapshot.members.size == 1 &&
                snapshot.members.single().id == vault.account &&
                snapshot.members.single().role == GroupRole.OWNER
        )
        vault.transaction {
            if (currentInTransaction(snapshot.id) == null) {
                putInTransaction(
                    GroupApprovedRoster(
                        snapshot.id,
                        1,
                        listOf(GroupApprovedPerson(vault.account, GroupRole.OWNER)),
                    )
                )
                if (snapshot.epoch >= 1) {
                    vault.put(
                        KIND_APPROVED_EPOCH,
                        snapshot.id.toString(),
                        snapshot.epoch.toString().toByteArray(Charsets.UTF_8),
                    )
                }
            }
        }
    }

    fun applyInTransaction(change: GroupRosterTransition, group: UUID, authenticatedSender: UUID) {
        val current =
            requireNotNull(currentInTransaction(group)) {
                "Authenticated group history is missing. Review the inviter’s encryption details."
            }
        val previous =
            requireNotNull(historyInTransaction(group, change.fromRevision)) {
                "An earlier authenticated group approval is missing."
            }
        val next = change.validated(group, previous, authenticatedSender)
        historyInTransaction(group, next.revision)?.let {
            require(it.members.toSet() == next.members.toSet()) {
                "Conflicting authenticated group approvals"
            }
            change.titleKey?.let { key ->
                GroupTitleCrypto.saveKeyInTransaction(
                    key,
                    change.serverEpoch,
                    group,
                    vault,
                )
            }
            return
        }
        require(current.revision == change.fromRevision)
        putInTransaction(next)
        change.titleKey?.let {
            GroupTitleCrypto.saveKeyInTransaction(
                it,
                change.serverEpoch,
                group,
                vault,
            )
        }
    }

    /**
     * UI consent must bind to the full decrypted control and the pinned inviter identity. A server
     * invitation or snapshot can never call this alone.
     */
    fun bootstrapInTransaction(
        change: GroupRosterTransition,
        group: UUID,
        authenticatedSender: UUID,
        confirmedInviter: UUID,
    ) {
        require(
            currentInTransaction(group) == null &&
                authenticatedSender == confirmedInviter &&
                change.target == vault.account
        )
        when (change.action) {
            GroupControlAction.ADD -> {
                val previous =
                    GroupApprovedRoster(group, change.fromRevision, change.previousMembers)
                val next = change.validated(group, previous, authenticatedSender)
                putInTransaction(previous)
                putInTransaction(next)
            }
            GroupControlAction.RESYNC -> {
                val roster = GroupApprovedRoster(group, change.fromRevision, change.members)
                roster.validate(false)
                require(roster.contains(vault.account) && roster.contains(authenticatedSender))
                val validated = change.validated(group, roster, authenticatedSender)
                putInTransaction(validated)
            }
            else -> throw IllegalArgumentException("Unsupported group bootstrap action")
        }
        change.titleKey?.let {
            GroupTitleCrypto.saveKeyInTransaction(
                it,
                change.serverEpoch,
                group,
                vault,
            )
        }
    }

    /**
     * Applies a Groups v2 hash-chained [CompactGroupControl] using `:core`'s
     * [GroupsV2ControlValidator] and persists the updated approved roster & optional rotated title
     * key atomically inside the caller's vault transaction.
     */
    fun applyCompactControlInTransaction(
        control: CompactGroupControl,
        group: UUID,
        currentEpoch: Int,
        authenticatedSender: UUID,
        maxMembers: Int = GroupsV2Policy.MAX_GROUP_MEMBERS_DEFAULT,
        envelopeEpoch: Int? = null,
    ): GroupApprovedRoster {
        val current =
            requireNotNull(currentInTransaction(group)) {
                "Authenticated group membership is missing."
            }
        val storedEpoch =
            vault
                .get(KIND_APPROVED_EPOCH, group.toString())
                ?.toString(Charsets.UTF_8)
                ?.toIntOrNull()
        val effectiveEpoch =
            if (control.action == CompactGroupControlAction.RESYNC) currentEpoch
            else storedEpoch ?: currentEpoch
        val currentV2 = current.toV2Roster(epoch = effectiveEpoch, maxMembers = maxMembers)
        val nextV2 =
            GroupsV2ControlValidator.applyCompactControl(
                currentRoster = currentV2,
                control = control,
                authenticatedSender = authenticatedSender.toString().lowercase(),
                envelopeEpoch = envelopeEpoch,
            )
        val nextApproved =
            GroupApprovedRoster(
                group = group,
                revision = nextV2.revision,
                members =
                    nextV2.members.map { m ->
                        GroupApprovedPerson(
                            id = UUID.fromString(m.canonicalUserId),
                            role =
                                when (m.role) {
                                    GroupsV2Role.OWNER -> GroupRole.OWNER
                                    GroupsV2Role.ADMIN -> GroupRole.ADMIN
                                    GroupsV2Role.MEMBER -> GroupRole.MEMBER
                                },
                        )
                    },
            )
        putInTransaction(nextApproved)
        val persistedEpoch = maxOf(storedEpoch ?: 0, control.epoch)
        vault.put(
            KIND_APPROVED_EPOCH,
            group.toString(),
            persistedEpoch.toString().toByteArray(Charsets.UTF_8),
        )
        control.titleKeyB64?.let { b64 ->
            val key = java.util.Base64.getDecoder().decode(b64)
            GroupTitleCrypto.saveKeyInTransaction(
                key,
                control.epoch,
                group,
                vault,
            )
        }
        return nextApproved
    }

    fun storedEpochInTransaction(group: UUID): Int? =
        vault.get(KIND_APPROVED_EPOCH, group.toString())?.toString(Charsets.UTF_8)?.toIntOrNull()

    /**
     * Clears active membership authorization state when departing or re-joining a group so a
     * kick/leave → re-invite cycle can cleanly re-bootstrap without deleting local message history.
     */
    fun clearActiveAuthorizationInTransaction(group: UUID) {
        val gid = group.toString()
        vault.remove("group-approved", gid)
        vault.remove(KIND_APPROVED_EPOCH, gid)
        vault.remove("group-membership-conflict", gid)
        vault.remove("group-last-rejection", gid)
        val prefix = "$gid/"
        vault
            .ids("group-approved-history")
            .filter { it.startsWith(prefix) }
            .forEach {
                vault.remove("group-approved-history", it)
            }
    }

    fun canBootstrapInTransaction(
        group: UUID,
        serverGroup: GroupSnapshot?,
        packetEpoch: Int? = null,
    ): Boolean {
        val existing = currentInTransaction(group) ?: return true
        if (!existing.contains(vault.account)) return true
        val storedEpoch = storedEpochInTransaction(group) ?: return false
        val selfJoinedEpoch =
            serverGroup?.members?.firstOrNull { it.id == vault.account }?.joinedEpoch
                ?: return false
        return selfJoinedEpoch > storedEpoch &&
            (packetEpoch == null || packetEpoch >= selfJoinedEpoch)
    }

    /**
     * Bootstraps a newly joining, re-invited, or reinstalled member's locally verified roster from
     * an admin-delivered [BootstrapRosterPacket] already verified via [GroupsV2RosterHash].
     *
     * Security invariants:
     * - Unconditionally rejected if `group-approved` already exists for an active membership at the
     *   same or newer epoch (ongoing updates MUST use authorized hash-chained [CompactGroupControl]
     *   transitions). Re-bootstrap is permitted only after departure
     *   (`!existing.contains(account)`) or verified re-join (`joined_epoch > storedEpoch`).
     * - Strictly requires a full verified [serverGroup] matching `packet.toRoster()` AND an `owner`
     *   or `admin` [authenticatedSender], with `packet.epoch >= 1 && packet.epoch ==
     *   serverGroup.epoch`.
     * - Stores any rotated `title_key` at `serverGroup.epoch` (ignoring older epochs via
     *   [GroupTitleCrypto.saveKeyInTransaction]).
     */
    internal fun validateBootstrapPacketInTransaction(
        packet: BootstrapRosterPacket,
        authenticatedSender: UUID,
        serverGroup: GroupSnapshot,
    ): GroupApprovedRoster {
        val group = UUID.fromString(packet.groupId)
        require(canBootstrapInTransaction(group, serverGroup, packet.epoch)) {
            "Bootstrap roster rejected: group is already bootstrapped; ongoing updates require CompactGroupControl"
        }
        require(
            !serverGroup.isCompactSummary &&
                serverGroup.members.isNotEmpty() &&
                serverGroup.id == group
        ) {
            "Bootstrap roster requires a full verified server group snapshot"
        }
        require(packet.epoch >= 1 && packet.epoch == serverGroup.epoch) {
            "Bootstrap roster epoch ${packet.epoch} does not match server epoch ${serverGroup.epoch}"
        }
        val serverSenderRole = serverGroup.role(authenticatedSender)
        require(serverSenderRole == GroupRole.OWNER || serverSenderRole == GroupRole.ADMIN) {
            "Bootstrap roster rejected: sender is not an owner or admin"
        }
        val v2Roster = packet.toRoster()
        require(v2Roster.matches(serverGroup)) {
            "Bootstrap roster does not match verified server roster"
        }
        val packetSenderRole = v2Roster.roleOf(authenticatedSender.toString().lowercase())
        require(packetSenderRole == GroupsV2Role.OWNER || packetSenderRole == GroupsV2Role.ADMIN) {
            "Bootstrap roster rejected: sender is not an owner or admin in bootstrap packet"
        }
        val roster =
            GroupApprovedRoster(
                group = group,
                revision = packet.revision,
                members =
                    packet.members.map { m ->
                        GroupApprovedPerson(
                            id = UUID.fromString(m.canonicalUserId),
                            role =
                                when (m.role) {
                                    GroupsV2Role.OWNER -> GroupRole.OWNER
                                    GroupsV2Role.ADMIN -> GroupRole.ADMIN
                                    GroupsV2Role.MEMBER -> GroupRole.MEMBER
                                },
                        )
                    },
            )
        require(roster.contains(vault.account)) {
            "Bootstrap roster does not include local account"
        }
        return roster
    }

    fun bootstrapFromPacketInTransaction(
        packet: BootstrapRosterPacket,
        authenticatedSender: UUID,
        serverGroup: GroupSnapshot,
    ): GroupApprovedRoster {
        val group = UUID.fromString(packet.groupId)
        val existing = currentInTransaction(group)
        val roster = validateBootstrapPacketInTransaction(packet, authenticatedSender, serverGroup)
        if (existing != null) {
            clearActiveAuthorizationInTransaction(group)
        }
        putInTransaction(roster)
        vault.put(
            KIND_APPROVED_EPOCH,
            group.toString(),
            serverGroup.epoch.toString().toByteArray(Charsets.UTF_8),
        )
        packet.titleKeyB64?.let { b64 ->
            val existingTitle = GroupTitleCrypto.loadRecordInTransaction(group, vault)
            if (existingTitle == null || existingTitle.epoch < serverGroup.epoch) {
                val key = java.util.Base64.getDecoder().decode(b64)
                GroupTitleCrypto.saveKeyInTransaction(
                    key,
                    serverGroup.epoch,
                    group,
                    vault,
                )
            }
        }
        return roster
    }

    companion object {
        const val KIND_APPROVED_EPOCH = "group-approved-epoch"
    }
}

internal fun GroupsV2Roster.matches(snapshot: GroupSnapshot): Boolean {
    if (snapshot.isCompactSummary || snapshot.members.isEmpty()) return false
    if (canonicalGroupId != snapshot.id.toString().lowercase()) return false
    val serverSet =
        snapshot.members.mapTo(HashSet(snapshot.members.size)) {
            it.id.toString().lowercase() to it.role.wire
        }
    val rosterSet = members.mapTo(HashSet(members.size)) { it.canonicalUserId to it.role.wire }
    return serverSet == rosterSet
}

internal fun JSONObject.strictInt(name: String): Int {
    val value = get(name)
    require(value is Int || value is Long)
    val number = (value as Number).toLong()
    require(number in Int.MIN_VALUE..Int.MAX_VALUE)
    return number.toInt()
}

internal fun JSONObject.strictLong(name: String): Long {
    val value = get(name)
    require(value is Int || value is Long)
    return (value as Number).toLong()
}
