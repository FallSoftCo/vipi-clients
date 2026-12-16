package co.fallsoft.vipi.groups

import co.fallsoft.vipi.chat.CollabJsonValue
import java.security.MessageDigest
import java.util.Base64
import java.util.Locale

/** Member role inside Groups v2 canonical rosters and compact controls. */
enum class GroupsV2Role(val wire: String) {
    OWNER("owner"),
    ADMIN("admin"),
    MEMBER("member");

    companion object {
        fun fromWire(value: String): GroupsV2Role? = entries.firstOrNull {
            it.wire == value.trim().lowercase(Locale.ROOT)
        }
    }
}

data class GroupsV2Member(val userId: String, val role: GroupsV2Role) {
    val canonicalUserId: String
        get() = userId.trim().lowercase(Locale.ROOT)
}

data class GroupsV2RoleChange(val userId: String, val newRole: GroupsV2Role) {
    val canonicalUserId: String
        get() = userId.trim().lowercase(Locale.ROOT)
}

data class GroupsV2Roster(
    val groupId: String,
    val epoch: Int,
    val revision: Int,
    val members: List<GroupsV2Member>,
    val maxMembers: Int = GroupsV2Policy.MAX_GROUP_MEMBERS_DEFAULT,
) {
    val canonicalGroupId: String
        get() = groupId.trim().lowercase(Locale.ROOT)

    fun roleOf(userId: String): GroupsV2Role? {
        val needle = userId.trim().lowercase(Locale.ROOT)
        return members.firstOrNull { it.canonicalUserId == needle }?.role
    }
}

/**
 * Canonical deterministic `rosterHash(groupId, revision, sortedMembers)` using SHA-256 over
 * canonical UTF-8 lines
 * (`vipi-group-roster-v2\n{lowercase_group_id}\n{revision}\n{uid}:{role}\n...`, sorted
 * lexicographically by lowercase UUID).
 *
 * Mutable server `epoch` is intentionally excluded so server-only epoch bumps (`invite`, `accept`,
 * `decline-join`, `upgrade-v2`) and v1→v2 upgrades never break the cryptographic hash chain.
 */
object GroupsV2RosterHash {
    private const val DOMAIN_TAG = "vipi-group-roster-v2"

    fun computeDigestBytes(
        groupId: String,
        revision: Int,
        members: List<GroupsV2Member>,
    ): ByteArray {
        val canonicalGid = groupId.trim().lowercase(Locale.ROOT)
        val sorted = members.map { it.canonicalUserId to it.role.wire }.sortedBy { it.first }
        val sb = StringBuilder(64 + sorted.size * 48)
        sb.append(DOMAIN_TAG).append('\n')
        sb.append(canonicalGid).append('\n')
        sb.append(revision).append('\n')
        for ((uid, role) in sorted) {
            sb.append(uid).append(':').append(role).append('\n')
        }
        return MessageDigest.getInstance("SHA-256")
            .digest(sb.toString().toByteArray(Charsets.UTF_8))
    }

    fun computeDigestBytes(
        groupId: String,
        @Suppress("UNUSED_PARAMETER") epoch: Int,
        revision: Int,
        members: List<GroupsV2Member>,
    ): ByteArray = computeDigestBytes(groupId, revision, members)

    fun compute(groupId: String, revision: Int, members: List<GroupsV2Member>): String =
        Base64.getEncoder().encodeToString(computeDigestBytes(groupId, revision, members))

    fun compute(
        groupId: String,
        @Suppress("UNUSED_PARAMETER") epoch: Int,
        revision: Int,
        members: List<GroupsV2Member>,
    ): String = compute(groupId, revision, members)

    fun compute(roster: GroupsV2Roster): String =
        compute(roster.groupId, roster.revision, roster.members)

    fun computeHex(groupId: String, revision: Int, members: List<GroupsV2Member>): String =
        computeDigestBytes(groupId, revision, members).joinToString("") { "%02x".format(it) }

    fun computeHex(
        groupId: String,
        @Suppress("UNUSED_PARAMETER") epoch: Int,
        revision: Int,
        members: List<GroupsV2Member>,
    ): String = computeHex(groupId, revision, members)
}

enum class CompactGroupControlAction(val wire: String) {
    ADD("add"),
    REMOVE("remove"),
    ROLE_CHANGED("role_changed"),
    TITLE_ROTATED("title_rotated"),
    RESYNC("resync");

    companion object {
        fun fromWire(value: String): CompactGroupControlAction? = entries.firstOrNull {
            it.wire == value
        }
    }
}

data class CompactGroupControlDelta(
    val added: List<GroupsV2Member> = emptyList(),
    val removed: List<String> = emptyList(),
    val roleChanges: List<GroupsV2RoleChange> = emptyList(),
    val titleRotated: Boolean = false,
    val resync: Boolean = false,
)

data class CompactGroupControl(
    val version: Int = VERSION,
    val groupId: String,
    val action: CompactGroupControlAction,
    val epoch: Int,
    val fromRevision: Int,
    val toRevision: Int,
    val prevRosterHash: String,
    val nextRosterHash: String,
    val delta: CompactGroupControlDelta,
    val actorId: String,
    val titleKeyB64: String? = null,
    val rotateSenderKey: Boolean = false,
) {
    fun toCanonicalJson(): String {
        val addedArr =
            CollabJsonValue.Arr(
                delta.added.map {
                    CollabJsonValue.Obj(
                        mapOf(
                            "role" to CollabJsonValue.Str(it.role.wire),
                            "user_id" to CollabJsonValue.Str(it.canonicalUserId),
                        )
                    )
                }
            )
        val removedArr =
            CollabJsonValue.Arr(
                delta.removed.map { CollabJsonValue.Str(it.trim().lowercase(Locale.ROOT)) }
            )
        val roleArr =
            CollabJsonValue.Arr(
                delta.roleChanges.map {
                    CollabJsonValue.Obj(
                        mapOf(
                            "role" to CollabJsonValue.Str(it.newRole.wire),
                            "user_id" to CollabJsonValue.Str(it.canonicalUserId),
                        )
                    )
                }
            )
        val deltaObj =
            CollabJsonValue.Obj(
                mapOf(
                    "added" to addedArr,
                    "removed" to removedArr,
                    "resync" to CollabJsonValue.Bool(delta.resync),
                    "role_changed" to roleArr,
                    "title_rotated" to CollabJsonValue.Bool(delta.titleRotated),
                )
            )
        val root =
            CollabJsonValue.Obj(
                mapOf(
                    "action" to CollabJsonValue.Str(action.wire),
                    "actor_id" to CollabJsonValue.Str(actorId.trim().lowercase(Locale.ROOT)),
                    "delta" to deltaObj,
                    "epoch" to CollabJsonValue.IntNum(epoch.toLong()),
                    "from_revision" to CollabJsonValue.IntNum(fromRevision.toLong()),
                    "group_id" to CollabJsonValue.Str(groupId.trim().lowercase(Locale.ROOT)),
                    "next_roster_hash" to CollabJsonValue.Str(nextRosterHash),
                    "prev_roster_hash" to CollabJsonValue.Str(prevRosterHash),
                    "rotate_sender_key" to CollabJsonValue.Bool(rotateSenderKey),
                    "title_key_b64" to
                        (titleKeyB64?.let { CollabJsonValue.Str(it) } ?: CollabJsonValue.Null),
                    "to_revision" to CollabJsonValue.IntNum(toRevision.toLong()),
                    "version" to CollabJsonValue.IntNum(version.toLong()),
                )
            )
        return root.toCanonicalJson()
    }

    companion object {
        const val VERSION = 2
        const val TITLE_KEY_BYTES = 32

        fun fromJsonObject(obj: CollabJsonValue.Obj): CompactGroupControl {
            val version = requireInt(obj, "version")
            val groupId = requireStr(obj, "group_id")
            val actionWire = requireStr(obj, "action")
            val action =
                CompactGroupControlAction.fromWire(actionWire)
                    ?: throw GroupsV2ValidationException(
                        GroupsV2ValidationError.INVALID_DELTA,
                        "Unknown action '$actionWire'",
                    )
            val deltaObj =
                obj.entries["delta"] as? CollabJsonValue.Obj
                    ?: throw GroupsV2ValidationException(
                        GroupsV2ValidationError.INVALID_DELTA,
                        "Missing delta object",
                    )
            val addedItems = optionalArray(deltaObj, "added")
            val added = addedItems.map { item ->
                val m =
                    item as? CollabJsonValue.Obj
                        ?: throw GroupsV2ValidationException(
                            GroupsV2ValidationError.INVALID_DELTA,
                            "Malformed added member",
                        )
                GroupsV2Member(
                    userId = requireStr(m, "user_id"),
                    role =
                        m.entries["role"]?.asStringOrNull()?.let(GroupsV2Role::fromWire)
                            ?: throw GroupsV2ValidationException(
                                GroupsV2ValidationError.INVALID_DELTA,
                                "Invalid role",
                            ),
                )
            }
            val removed =
                optionalArray(deltaObj, "removed").map { item ->
                    item.asStringOrNull()
                        ?: throw GroupsV2ValidationException(
                            GroupsV2ValidationError.INVALID_DELTA,
                            "Malformed removed id",
                        )
                }
            val roleChanges =
                optionalArray(deltaObj, "role_changed").map { item ->
                    val rc =
                        item as? CollabJsonValue.Obj
                            ?: throw GroupsV2ValidationException(
                                GroupsV2ValidationError.INVALID_DELTA,
                                "Malformed role_changed",
                            )
                    GroupsV2RoleChange(
                        userId = requireStr(rc, "user_id"),
                        newRole =
                            rc.entries["role"]?.asStringOrNull()?.let(GroupsV2Role::fromWire)
                                ?: throw GroupsV2ValidationException(
                                    GroupsV2ValidationError.INVALID_DELTA,
                                    "Invalid role",
                                ),
                    )
                }

            val titleKeyB64 =
                when (val rawTk = obj.entries["title_key_b64"]) {
                    null,
                    CollabJsonValue.Null -> null
                    is CollabJsonValue.Str -> rawTk.value
                    else ->
                        throw GroupsV2ValidationException(
                            GroupsV2ValidationError.INVALID_JSON,
                            "Field 'title_key_b64' must be a string or null",
                        )
                }

            return CompactGroupControl(
                version = version,
                groupId = groupId,
                action = action,
                epoch = requireInt(obj, "epoch"),
                fromRevision = requireInt(obj, "from_revision"),
                toRevision = requireInt(obj, "to_revision"),
                prevRosterHash = requireStr(obj, "prev_roster_hash"),
                nextRosterHash = requireStr(obj, "next_roster_hash"),
                delta =
                    CompactGroupControlDelta(
                        added = added,
                        removed = removed,
                        roleChanges = roleChanges,
                        titleRotated = optionalBool(deltaObj, "title_rotated"),
                        resync = optionalBool(deltaObj, "resync"),
                    ),
                actorId = requireStr(obj, "actor_id"),
                titleKeyB64 = titleKeyB64,
                rotateSenderKey = optionalBool(obj, "rotate_sender_key"),
            )
        }

        private fun requireInt(obj: CollabJsonValue.Obj, key: String): Int {
            val value = obj.entries[key]
            if (value !is CollabJsonValue.IntNum || value.value !in Int.MIN_VALUE..Int.MAX_VALUE) {
                throw GroupsV2ValidationException(
                    GroupsV2ValidationError.INVALID_JSON,
                    "Missing or non-integer $key",
                )
            }
            return value.value.toInt()
        }

        private fun optionalBool(obj: CollabJsonValue.Obj, key: String): Boolean =
            when (val value = obj.entries[key]) {
                null,
                CollabJsonValue.Null -> false
                is CollabJsonValue.Bool -> value.value
                else ->
                    throw GroupsV2ValidationException(
                        GroupsV2ValidationError.INVALID_JSON,
                        "Field '$key' must be a boolean",
                    )
            }

        private fun optionalArray(obj: CollabJsonValue.Obj, key: String): List<CollabJsonValue> =
            when (val value = obj.entries[key]) {
                null,
                CollabJsonValue.Null -> emptyList()
                is CollabJsonValue.Arr -> value.items
                else ->
                    throw GroupsV2ValidationException(
                        GroupsV2ValidationError.INVALID_DELTA,
                        "Field '$key' must be a JSON array",
                    )
            }

        private fun requireStr(obj: CollabJsonValue.Obj, key: String): String =
            obj.entries[key]?.asStringOrNull()
                ?: throw GroupsV2ValidationException(
                    GroupsV2ValidationError.INVALID_JSON,
                    "Missing $key",
                )
    }
}

enum class GroupsV2ValidationError(val wire: String) {
    UNSUPPORTED_VERSION("unsupported_version"),
    GROUP_ID_MISMATCH("group_id_mismatch"),
    ACTOR_SENDER_MISMATCH("actor_sender_mismatch"),
    ACTOR_NOT_MEMBER("actor_not_member"),
    REVISION_MISMATCH("revision_mismatch"),
    INVALID_REVISION_STEP("invalid_revision_step"),
    EPOCH_REGRESSION("epoch_regression"),
    PREV_ROSTER_HASH_MISMATCH("prev_roster_hash_mismatch"),
    NEXT_ROSTER_HASH_MISMATCH("next_roster_hash_mismatch"),
    UNAUTHORIZED_ACTION("unauthorized_action"),
    MISSING_MANDATORY_SENDER_KEY_ROTATION("missing_mandatory_sender_key_rotation"),
    INVALID_DELTA("invalid_delta"),
    INVALID_TITLE_KEY("invalid_title_key"),
    GROUP_CAPACITY_EXCEEDED("group_capacity_exceeded"),
    INVALID_ROSTER("invalid_roster"),
    ROSTER_HASH_MISMATCH("roster_hash_mismatch"),
    INVALID_COMPRESSION("invalid_compression"),
    INVALID_JSON("invalid_json"),
    INVALID_KIND("invalid_kind"),
    INVALID_UUID("invalid_uuid"),
    DISTRIBUTION_ID_MISMATCH("distribution_id_mismatch"),
    INVALID_KEY_GENERATION("invalid_key_generation"),
    INVALID_SKDM("invalid_skdm"),
    INVALID_BOOTSTRAP_ROSTER("invalid_bootstrap_roster"),
    INVALID_EPOCH("invalid_epoch"),
    INVALID_REVISION("invalid_revision"),
    INVALID_TIMESTAMP("invalid_timestamp"),
    EMPTY_CONTENT("empty_content"),
}

class GroupsV2ValidationException(val code: GroupsV2ValidationError, message: String) :
    IllegalArgumentException(message)

/** Strict hash-chained state transition validator for `CompactGroupControl`. */
object GroupsV2ControlValidator {
    fun applyCompactControl(
        currentRoster: GroupsV2Roster,
        control: CompactGroupControl,
        authenticatedSender: String,
        envelopeEpoch: Int? = null,
    ): GroupsV2Roster {
        if (control.version != CompactGroupControl.VERSION) {
            throw GroupsV2ValidationException(
                GroupsV2ValidationError.UNSUPPORTED_VERSION,
                "Unsupported control version ${control.version}",
            )
        }
        val groupId = currentRoster.canonicalGroupId
        if (control.groupId.trim().lowercase(Locale.ROOT) != groupId) {
            throw GroupsV2ValidationException(
                GroupsV2ValidationError.GROUP_ID_MISMATCH,
                "Group ID mismatch",
            )
        }
        val sender = authenticatedSender.trim().lowercase(Locale.ROOT)
        if (sender != control.actorId.trim().lowercase(Locale.ROOT)) {
            throw GroupsV2ValidationException(
                GroupsV2ValidationError.ACTOR_SENDER_MISMATCH,
                "Control actor_id does not match authenticated sender",
            )
        }
        val memberMap = LinkedHashMap<String, GroupsV2Role>(currentRoster.members.size)
        for (m in currentRoster.members) {
            if (memberMap.put(m.canonicalUserId, m.role) != null) {
                throw GroupsV2ValidationException(
                    GroupsV2ValidationError.INVALID_ROSTER,
                    "Duplicate member",
                )
            }
        }
        val actorRole =
            memberMap[sender]
                ?: throw GroupsV2ValidationException(
                    GroupsV2ValidationError.ACTOR_NOT_MEMBER,
                    "Sender is not in current roster",
                )

        if (control.fromRevision != currentRoster.revision) {
            throw GroupsV2ValidationException(
                GroupsV2ValidationError.REVISION_MISMATCH,
                "Expected from_revision=${currentRoster.revision}, got ${control.fromRevision}",
            )
        }
        if (control.action == CompactGroupControlAction.RESYNC) {
            if (control.toRevision != control.fromRevision) {
                throw GroupsV2ValidationException(
                    GroupsV2ValidationError.INVALID_REVISION_STEP,
                    "RESYNC requires to_revision == from_revision",
                )
            }
            if (control.epoch != currentRoster.epoch) {
                throw GroupsV2ValidationException(
                    GroupsV2ValidationError.EPOCH_REGRESSION,
                    "RESYNC requires unchanged epoch",
                )
            }
        } else {
            if (control.toRevision != control.fromRevision + 1) {
                throw GroupsV2ValidationException(
                    GroupsV2ValidationError.INVALID_REVISION_STEP,
                    "Expected to_revision=${control.fromRevision + 1}, got ${control.toRevision}",
                )
            }
            if (control.epoch < currentRoster.epoch) {
                throw GroupsV2ValidationException(
                    GroupsV2ValidationError.EPOCH_REGRESSION,
                    "Epoch regression",
                )
            }
        }

        if (envelopeEpoch != null && control.epoch != envelopeEpoch) {
            throw GroupsV2ValidationException(
                GroupsV2ValidationError.INVALID_EPOCH,
                "Control epoch ${control.epoch} does not match envelope epoch $envelopeEpoch",
            )
        }
        if (control.prevRosterHash != GroupsV2RosterHash.compute(currentRoster)) {
            throw GroupsV2ValidationException(
                GroupsV2ValidationError.PREV_ROSTER_HASH_MISMATCH,
                "prev_roster_hash mismatch",
            )
        }
        if (control.titleKeyB64 != null) {
            if (
                (actorRole != GroupsV2Role.OWNER && actorRole != GroupsV2Role.ADMIN) ||
                    (control.action != CompactGroupControlAction.ADD &&
                        control.action != CompactGroupControlAction.TITLE_ROTATED &&
                        control.action != CompactGroupControlAction.RESYNC)
            ) {
                throw GroupsV2ValidationException(
                    GroupsV2ValidationError.INVALID_TITLE_KEY,
                    "title_key_b64 is forbidden for role=${actorRole.wire}, action=${control.action.wire}",
                )
            }
            validateTitleKeyB64(control.titleKeyB64)
        }

        val maxAllowed = minOf(currentRoster.maxMembers, GroupsV2Policy.MAX_GROUP_MEMBERS_HARD_CAP)
        applyDelta(memberMap, control, sender, actorRole, maxAllowed)

        val sortedNextMembers =
            memberMap.entries.sortedBy { it.key }.map { GroupsV2Member(it.key, it.value) }
        val computedNextHash =
            GroupsV2RosterHash.compute(groupId, control.toRevision, sortedNextMembers)
        if (control.nextRosterHash != computedNextHash) {
            throw GroupsV2ValidationException(
                GroupsV2ValidationError.NEXT_ROSTER_HASH_MISMATCH,
                "next_roster_hash mismatch",
            )
        }

        return GroupsV2Roster(
            groupId = groupId,
            epoch = control.epoch,
            revision = control.toRevision,
            members = sortedNextMembers,
            maxMembers = currentRoster.maxMembers,
        )
    }

    private fun applyDelta(
        memberMap: MutableMap<String, GroupsV2Role>,
        control: CompactGroupControl,
        sender: String,
        actorRole: GroupsV2Role,
        maxAllowed: Int,
    ) {
        val delta = control.delta
        when (control.action) {
            CompactGroupControlAction.ADD -> {
                requireAdminOrOwner(actorRole)
                if (
                    delta.added.isEmpty() ||
                        delta.removed.isNotEmpty() ||
                        delta.roleChanges.isNotEmpty() ||
                        delta.titleRotated ||
                        delta.resync
                ) {
                    throw GroupsV2ValidationException(
                        GroupsV2ValidationError.INVALID_DELTA,
                        "Invalid ADD delta",
                    )
                }
                for (added in delta.added) {
                    val uid = added.canonicalUserId
                    if (uid.isEmpty() || memberMap.containsKey(uid)) {
                        throw GroupsV2ValidationException(
                            GroupsV2ValidationError.INVALID_DELTA,
                            "Duplicate add",
                        )
                    }
                    if (added.role == GroupsV2Role.OWNER) {
                        throw GroupsV2ValidationException(
                            GroupsV2ValidationError.UNAUTHORIZED_ACTION,
                            "Cannot add owner",
                        )
                    }
                    if (added.role == GroupsV2Role.ADMIN && actorRole != GroupsV2Role.OWNER) {
                        throw GroupsV2ValidationException(
                            GroupsV2ValidationError.UNAUTHORIZED_ACTION,
                            "Owner only",
                        )
                    }
                    memberMap[uid] = added.role
                }
                if (memberMap.size > maxAllowed) {
                    throw GroupsV2ValidationException(
                        GroupsV2ValidationError.GROUP_CAPACITY_EXCEEDED,
                        "Cap exceeded",
                    )
                }
            }
            CompactGroupControlAction.REMOVE -> {
                if (
                    delta.removed.isEmpty() ||
                        delta.added.isNotEmpty() ||
                        delta.roleChanges.isNotEmpty() ||
                        delta.titleRotated ||
                        delta.resync
                ) {
                    throw GroupsV2ValidationException(
                        GroupsV2ValidationError.INVALID_DELTA,
                        "Invalid REMOVE delta",
                    )
                }
                if (!control.rotateSenderKey) {
                    throw GroupsV2ValidationException(
                        GroupsV2ValidationError.MISSING_MANDATORY_SENDER_KEY_ROTATION,
                        "REMOVE requires rotate_sender_key = true",
                    )
                }
                val seen = HashSet<String>(delta.removed.size)
                for (rawUid in delta.removed) {
                    val uid = rawUid.trim().lowercase(Locale.ROOT)
                    if (!seen.add(uid)) {
                        throw GroupsV2ValidationException(
                            GroupsV2ValidationError.INVALID_DELTA,
                            "Duplicate remove",
                        )
                    }
                    val targetRole =
                        memberMap[uid]
                            ?: throw GroupsV2ValidationException(
                                GroupsV2ValidationError.INVALID_DELTA,
                                "Unknown target",
                            )
                    if (uid == sender) {
                        if (targetRole == GroupsV2Role.OWNER && memberMap.size > 1) {
                            throw GroupsV2ValidationException(
                                GroupsV2ValidationError.UNAUTHORIZED_ACTION,
                                "Transfer owner first",
                            )
                        }
                    } else {
                        val permitted =
                            when (actorRole) {
                                GroupsV2Role.OWNER -> targetRole != GroupsV2Role.OWNER
                                GroupsV2Role.ADMIN -> targetRole == GroupsV2Role.MEMBER
                                GroupsV2Role.MEMBER -> false
                            }
                        if (!permitted) {
                            throw GroupsV2ValidationException(
                                GroupsV2ValidationError.UNAUTHORIZED_ACTION,
                                "Forbidden remove",
                            )
                        }
                    }
                    memberMap.remove(uid)
                }
            }
            CompactGroupControlAction.ROLE_CHANGED -> {
                if (actorRole != GroupsV2Role.OWNER) {
                    throw GroupsV2ValidationException(
                        GroupsV2ValidationError.UNAUTHORIZED_ACTION,
                        "Owner only",
                    )
                }
                if (
                    delta.roleChanges.isEmpty() ||
                        delta.added.isNotEmpty() ||
                        delta.removed.isNotEmpty() ||
                        delta.titleRotated ||
                        delta.resync
                ) {
                    throw GroupsV2ValidationException(
                        GroupsV2ValidationError.INVALID_DELTA,
                        "Invalid role delta",
                    )
                }
                val seen = HashSet<String>(delta.roleChanges.size)
                for (change in delta.roleChanges) {
                    val uid = change.canonicalUserId
                    if (!seen.add(uid)) {
                        throw GroupsV2ValidationException(
                            GroupsV2ValidationError.INVALID_DELTA,
                            "Duplicate role change",
                        )
                    }
                    val currentRole =
                        memberMap[uid]
                            ?: throw GroupsV2ValidationException(
                                GroupsV2ValidationError.INVALID_DELTA,
                                "Unknown target",
                            )
                    if (currentRole == change.newRole) {
                        throw GroupsV2ValidationException(
                            GroupsV2ValidationError.INVALID_DELTA,
                            "No-op role change",
                        )
                    }
                    memberMap[uid] = change.newRole
                }
                if (memberMap.values.count { it == GroupsV2Role.OWNER } != 1) {
                    throw GroupsV2ValidationException(
                        GroupsV2ValidationError.INVALID_ROSTER,
                        "Must keep 1 owner",
                    )
                }
            }
            CompactGroupControlAction.TITLE_ROTATED -> {
                requireAdminOrOwner(actorRole)
                if (
                    !delta.titleRotated ||
                        delta.added.isNotEmpty() ||
                        delta.removed.isNotEmpty() ||
                        delta.roleChanges.isNotEmpty() ||
                        delta.resync
                ) {
                    throw GroupsV2ValidationException(
                        GroupsV2ValidationError.INVALID_DELTA,
                        "Invalid title delta",
                    )
                }
                if (control.titleKeyB64 == null) {
                    throw GroupsV2ValidationException(
                        GroupsV2ValidationError.INVALID_TITLE_KEY,
                        "Missing title key",
                    )
                }
            }
            CompactGroupControlAction.RESYNC -> {
                requireAdminOrOwner(actorRole)
                if (
                    !delta.resync ||
                        delta.added.isNotEmpty() ||
                        delta.removed.isNotEmpty() ||
                        delta.roleChanges.isNotEmpty() ||
                        delta.titleRotated
                ) {
                    throw GroupsV2ValidationException(
                        GroupsV2ValidationError.INVALID_DELTA,
                        "Invalid resync delta",
                    )
                }
            }
        }
    }

    private fun requireAdminOrOwner(role: GroupsV2Role) {
        if (role != GroupsV2Role.OWNER && role != GroupsV2Role.ADMIN) {
            throw GroupsV2ValidationException(
                GroupsV2ValidationError.UNAUTHORIZED_ACTION,
                "Requires owner or admin role",
            )
        }
    }
}
