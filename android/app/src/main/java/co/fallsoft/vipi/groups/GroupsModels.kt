package co.fallsoft.vipi.groups

import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.media.AttachmentManifest
import co.fallsoft.vipi.media.MessageAttachments
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

internal object GroupsUpgrade {
    const val maximumPeople = 16
    const val maximumPeopleV2 = GroupsV2Policy.MAX_GROUP_MEMBERS_DEFAULT
    const val maximumPeopleHardCap = GroupsV2Policy.MAX_GROUP_MEMBERS_HARD_CAP
    const val muteDeliveryQualified = true

    fun maximumPeopleFor(protocolVersion: Int): Int =
        if (protocolVersion >= GroupProtocolNegotiation.PROTOCOL_V2) maximumPeopleV2
        else maximumPeople
}

internal enum class GroupRole(val wire: String) {
    OWNER("owner"),
    ADMIN("admin"),
    MEMBER("member");

    companion object {
        fun parse(value: String) = entries.single { it.wire == value }
    }
}

internal data class GroupMember(
    val id: UUID,
    val name: String,
    val username: String,
    val role: GroupRole,
    val joinedEpoch: Int,
    val device: UUID?,
    val chatFeaturesVersion: Int = 0,
)

internal data class GroupPendingInvitation(
    val id: UUID,
    val user: UUID,
    val invitedBy: UUID,
    val expiresAt: String,
    val state: String,
)

internal data class GroupInvitation(
    val id: UUID,
    val group: UUID,
    val title: String,
    val invitedBy: UUID,
    val expiresAt: String,
    val epoch: Int,
    val encryptedTitle: ByteArray? = null,
    val groupEncryptedTitle: ByteArray? = null,
    val createdAtMs: Long? = null,
) {
    companion object {
        fun parse(o: JSONObject): GroupInvitation {
            val dec = java.util.Base64.getDecoder()
            val enc =
                o.optString("encrypted_title", "").takeIf { it.isNotEmpty() }?.let(dec::decode)
            val grpEnc =
                o.optString("group_encrypted_title", "")
                    .takeIf { it.isNotEmpty() }
                    ?.let(dec::decode)
            val createdAtMs =
                if (o.has("created_at_ms") && !o.isNull("created_at_ms")) {
                    runCatching { o.getLong("created_at_ms") }.getOrNull()
                } else null
            return GroupInvitation(
                o.uuid("id"),
                o.uuid("group_id"),
                o.getString("title"),
                o.uuid("invited_by"),
                o.getString("expires_at"),
                o.getInt("epoch"),
                enc,
                grpEnc,
                createdAtMs,
            )
        }
    }
}

internal data class GroupJoinRequest(
    val id: UUID,
    val userId: UUID,
    val createdAtMs: Long,
    val expiresAt: String,
    val state: String,
) {
    fun json(): JSONObject =
        JSONObject()
            .put("id", id)
            .put("user_id", userId)
            .put("created_at_ms", createdAtMs)
            .put("expires_at", expiresAt)
            .put("state", state)

    companion object {
        fun parse(o: JSONObject) =
            GroupJoinRequest(
                id = o.uuid("id"),
                userId = o.uuid("user_id"),
                createdAtMs = o.optLong("created_at_ms", 0L),
                expiresAt = o.getString("expires_at"),
                state = o.optString("state", "join_requested"),
            )
    }
}

internal data class GroupInviteLinkSummary(
    val id: UUID,
    val groupId: UUID,
    val createdBy: UUID,
    val createdAt: String,
    val expiresAt: String,
    val useCount: Int,
    val instantJoin: Boolean = false,
) {
    fun json(): JSONObject =
        JSONObject()
            .put("id", id)
            .put("group_id", groupId)
            .put("created_by", createdBy)
            .put("created_at", createdAt)
            .put("expires_at", expiresAt)
            .put("use_count", useCount)
            .put("instant_join", instantJoin)

    companion object {
        fun parse(o: JSONObject) =
            GroupInviteLinkSummary(
                o.uuid("id"),
                o.uuid("group_id"),
                o.uuid("created_by"),
                o.getString("created_at"),
                o.getString("expires_at"),
                o.optInt("use_count", 0),
                o.optBoolean("instant_join", false),
            )
    }
}

internal data class GroupInviteLinkPreview(
    val groupId: UUID,
    val title: String,
    val memberCount: Int,
    val maxMembers: Int,
    val alreadyMember: Boolean,
    val expiresAt: String,
    val inviter: ChatProfile,
    val encryptedPreview: ByteArray? = null,
    val groupEncryptedTitle: ByteArray? = null,
    val titleKey: ByteArray? = null,
    val previewEpoch: Int = 1,
    val protocolVersion: Int = 1,
    val instantJoin: Boolean = false,
) {
    companion object {
        fun parse(o: JSONObject): GroupInviteLinkPreview {
            val dec = java.util.Base64.getDecoder()
            val encPreview =
                o.optString("encrypted_preview", "").takeIf { it.isNotEmpty() }?.let(dec::decode)
            val grpEnc =
                o.optString("group_encrypted_title", "")
                    .takeIf { it.isNotEmpty() }
                    ?.let(dec::decode)
            val proto = o.optInt("protocol_version", 1)
            return GroupInviteLinkPreview(
                groupId = o.uuid("group_id"),
                title = o.optString("title", ""),
                memberCount = o.getInt("member_count"),
                maxMembers = o.optInt("max_members", GroupsUpgrade.maximumPeopleFor(proto)),
                alreadyMember = o.optBoolean("already_member", false),
                expiresAt = o.getString("expires_at"),
                inviter = ChatProfile.parse(o.getJSONObject("inviter")),
                encryptedPreview = encPreview,
                groupEncryptedTitle = grpEnc,
                protocolVersion = proto,
                instantJoin = o.optBoolean("instant_join", false),
            )
        }
    }
}

internal data class GroupSnapshot(
    val id: UUID,
    val title: String,
    val epoch: Int,
    val state: String,
    val members: List<GroupMember>,
    val invitations: List<GroupPendingInvitation>,
    val encryptedTitle: ByteArray? = null,
    val inviteLink: GroupInviteLinkSummary? = null,
    val protocolVersion: Int = 1,
    val broadcastSeq: Long = 0L,
    val lastAckedSeq: Long = 0L,
    val joinedSeq: Long = 0L,
    val pushLevel: GroupPushLevel = GroupsV2Policy.behaviorFor(members.size).defaultPushLevel,
    val memberCount: Int = members.size,
    val maxMembers: Int = GroupsUpgrade.maximumPeopleFor(protocolVersion),
    val myRole: GroupRole? = null,
    val joinRequests: List<GroupJoinRequest> = emptyList(),
    val isCompactSummary: Boolean = false,
) {
    val isV2: Boolean
        get() = protocolVersion >= GroupProtocolNegotiation.PROTOCOL_V2

    val effectiveMemberCount: Int
        get() = if (isCompactSummary) memberCount else members.size

    val largeRoomBehavior: GroupLargeRoomBehavior
        get() = GroupsV2Policy.behaviorFor(effectiveMemberCount)

    override fun equals(other: Any?): Boolean =
        other is GroupSnapshot &&
            id == other.id &&
            title == other.title &&
            epoch == other.epoch &&
            state == other.state &&
            members == other.members &&
            invitations == other.invitations &&
            encryptedTitle.contentEquals(other.encryptedTitle) &&
            inviteLink == other.inviteLink &&
            protocolVersion == other.protocolVersion &&
            broadcastSeq == other.broadcastSeq &&
            lastAckedSeq == other.lastAckedSeq &&
            joinedSeq == other.joinedSeq &&
            pushLevel == other.pushLevel &&
            memberCount == other.memberCount &&
            maxMembers == other.maxMembers &&
            myRole == other.myRole &&
            joinRequests == other.joinRequests &&
            isCompactSummary == other.isCompactSummary

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + title.hashCode()
        result = 31 * result + epoch
        result = 31 * result + state.hashCode()
        result = 31 * result + members.hashCode()
        result = 31 * result + invitations.hashCode()
        result = 31 * result + (encryptedTitle?.contentHashCode() ?: 0)
        result = 31 * result + (inviteLink?.hashCode() ?: 0)
        result = 31 * result + protocolVersion
        result = 31 * result + broadcastSeq.hashCode()
        result = 31 * result + lastAckedSeq.hashCode()
        result = 31 * result + joinedSeq.hashCode()
        result = 31 * result + pushLevel.hashCode()
        result = 31 * result + memberCount
        result = 31 * result + maxMembers
        result = 31 * result + (myRole?.hashCode() ?: 0)
        result = 31 * result + joinRequests.hashCode()
        result = 31 * result + isCompactSummary.hashCode()
        return result
    }

    fun role(user: UUID) =
        members.firstOrNull { it.id == user }?.role ?: if (isCompactSummary) myRole else null

    fun manages(user: UUID) = role(user) in setOf(GroupRole.OWNER, GroupRole.ADMIN)

    fun removes(actor: UUID, subject: UUID) =
        actor != subject &&
            role(subject) != null &&
            (role(actor) == GroupRole.OWNER ||
                (role(actor) == GroupRole.ADMIN && role(subject) == GroupRole.MEMBER))

    fun validate() {
        val validPlain = title.isNotBlank() && title.codePointCount(0, title.length) <= 80
        val cap =
            if (isV2) minOf(maxMembers, GroupsV2Policy.MAX_GROUP_MEMBERS_HARD_CAP)
            else GroupsUpgrade.maximumPeople
        require(epoch > 0 && (encryptedTitle != null || validPlain) && effectiveMemberCount <= cap)
        if (!isCompactSummary) {
            require(
                members.map { it.id }.distinct().size == members.size &&
                    members.count { it.role == GroupRole.OWNER } == 1
            )
        } else {
            require(memberCount in 1..cap)
        }
    }

    fun json() =
        JSONObject()
            .put("id", id)
            .put("title", title)
            .put("epoch", epoch)
            .put("state", state)
            .put("protocol_version", protocolVersion)
            .put("broadcast_seq", broadcastSeq)
            .put("last_acked_seq", lastAckedSeq)
            .put("joined_seq", joinedSeq)
            .put("push_level", pushLevel.wire)
            .put("member_count", effectiveMemberCount)
            .put("max_members", maxMembers)
            .also { obj ->
                encryptedTitle?.let {
                    obj.put("encrypted_title", java.util.Base64.getEncoder().encodeToString(it))
                }
                inviteLink?.let { obj.put("invite_link", it.json()) }
                myRole?.let { obj.put("my_role", it.wire) }
                if (joinRequests.isNotEmpty()) {
                    obj.put("join_requests", JSONArray(joinRequests.map { it.json() }))
                }
                if (isCompactSummary) {
                    obj.put("compact_summary", true)
                }
            }
            .also { obj ->
                if (!isCompactSummary) {
                    obj.put(
                        "members",
                        JSONArray().apply {
                            members.forEach {
                                put(
                                    JSONObject()
                                        .put("user_id", it.id)
                                        .put("display_name", it.name)
                                        .put("username", it.username)
                                        .put("role", it.role.wire)
                                        .put("chat_features_version", it.chatFeaturesVersion)
                                        .put("joined_epoch", it.joinedEpoch)
                                        .put("device_id", it.device ?: JSONObject.NULL)
                                )
                            }
                        },
                    )
                    obj.put(
                        "invitations",
                        JSONArray().apply {
                            invitations.forEach {
                                put(
                                    JSONObject()
                                        .put("id", it.id)
                                        .put("user_id", it.user)
                                        .put("invited_by", it.invitedBy)
                                        .put("expires_at", it.expiresAt)
                                        .put("state", it.state)
                                )
                            }
                        },
                    )
                }
            }

    companion object {
        fun parse(o: JSONObject): GroupSnapshot {
            val proto = o.optInt("protocol_version", 1)
            val hasMembers = o.has("members") && !o.isNull("members")
            val members =
                if (hasMembers) {
                    o.getJSONArray("members").objects().map {
                        GroupMember(
                            it.uuid("user_id"),
                            it.getString("display_name"),
                            it.getString("username"),
                            GroupRole.parse(it.getString("role")),
                            it.getInt("joined_epoch"),
                            if (it.isNull("device_id")) null else it.uuid("device_id"),
                            it.optInt("chat_features_version", 0),
                        )
                    }
                } else emptyList()
            val invitations =
                if (o.has("invitations") && !o.isNull("invitations")) {
                    o.getJSONArray("invitations").objects().map {
                        GroupPendingInvitation(
                            it.uuid("id"),
                            it.uuid("user_id"),
                            it.uuid("invited_by"),
                            it.getString("expires_at"),
                            it.getString("state"),
                        )
                    }
                } else emptyList()
            val joinRequests =
                if (o.has("join_requests") && !o.isNull("join_requests")) {
                    o.getJSONArray("join_requests").objects().map(GroupJoinRequest::parse)
                } else emptyList()
            val count = o.optInt("member_count", members.size).coerceAtLeast(members.size)
            val defaultMax = GroupsUpgrade.maximumPeopleFor(proto)
            val maxMembers =
                o.optInt("max_members", defaultMax).coerceIn(2, GroupsUpgrade.maximumPeopleHardCap)
            val pushLevel =
                o.optString("push_level", "")
                    .takeIf { it.isNotEmpty() }
                    ?.let(GroupPushLevel::fromWire)
                    ?: GroupsV2Policy.behaviorFor(count).defaultPushLevel
            val myRole =
                o.optString("my_role", "").takeIf { it.isNotEmpty() }?.let(GroupRole::parse)
            val compact = !hasMembers || o.optBoolean("compact_summary", false)
            val value =
                GroupSnapshot(
                    id = o.uuid("id"),
                    title = o.optString("title", ""),
                    epoch = o.getInt("epoch"),
                    state = o.optString("state", "active"),
                    members = members,
                    invitations = invitations,
                    encryptedTitle =
                        o.optString("encrypted_title", "")
                            .takeIf { it.isNotEmpty() }
                            ?.let(java.util.Base64.getDecoder()::decode),
                    inviteLink = o.optJSONObject("invite_link")?.let(GroupInviteLinkSummary::parse),
                    protocolVersion = proto,
                    broadcastSeq = o.optLong("broadcast_seq", 0L).coerceAtLeast(0L),
                    lastAckedSeq = o.optLong("last_acked_seq", 0L).coerceAtLeast(0L),
                    joinedSeq = o.optLong("joined_seq", 0L).coerceAtLeast(0L),
                    pushLevel = pushLevel,
                    memberCount = count,
                    maxMembers = maxMembers,
                    myRole = myRole,
                    joinRequests = joinRequests,
                    isCompactSummary = compact,
                )
            value.validate()
            return value
        }
    }
}

internal enum class GroupDelivery {
    QUEUED,
    ACCEPTED,
    FAILED,
    EXPIRED,
    MEMBERSHIP_CHANGED,
    IDENTITY_CHANGED,
    RECEIVED,
    WITHHELD,
}

internal data class GroupMessage(
    val id: UUID,
    val group: UUID,
    val epoch: Int,
    val membershipRevision: Int,
    val sender: UUID,
    val text: String,
    val createdAt: Long,
    val delivery: GroupDelivery,
    val withheldReason: String? = null,
    val features: ChatFeatures = ChatFeatures.EMPTY,
    val actionDevice: UUID? = null,
    val silent: Boolean = false,
    val attachments: List<AttachmentManifest> = emptyList(),
    val broadcastSeq: Long? = null,
) {
    val renderID
        get() = "group:$group:$id"

    fun json() =
        JSONObject()
            .put("id", id)
            .put("group", group)
            .put("epoch", epoch)
            .put("membershipRevision", membershipRevision)
            .put("sender", sender)
            .put("text", text)
            .put("createdAt", createdAt)
            .put("delivery", delivery.name)
            .put("withheldReason", withheldReason ?: JSONObject.NULL)
            .also {
                features.write(it)
                actionDevice?.let { device -> it.put("action_device", device) }
                if (silent) it.put("silent", true)
                if (attachments.isNotEmpty())
                    it.put("attachments", MessageAttachments.json(attachments))
                broadcastSeq?.let { seq -> it.put("broadcast_seq", seq) }
            }

    companion object {
        fun parse(o: JSONObject) =
            GroupMessage(
                o.uuid("id"),
                o.uuid("group"),
                o.getInt("epoch"),
                o.getInt("membershipRevision"),
                o.uuid("sender"),
                o.getString("text"),
                o.getLong("createdAt"),
                GroupDelivery.valueOf(o.getString("delivery")),
                if (o.isNull("withheldReason")) null else o.getString("withheldReason"),
                ChatFeatures.parse(o, o.getString("text")),
                if (o.isNull("action_device")) null else o.uuid("action_device"),
                o.optBoolean("silent", false),
                if (o.has("attachments") && !o.isNull("attachments")) {
                    MessageAttachments.parse(o)
                } else emptyList(),
                if (o.has("broadcast_seq") && !o.isNull("broadcast_seq")) {
                    o.getLong("broadcast_seq")
                } else null,
            )
    }
}

internal data class GroupPreferences(
    val muted: Boolean = false,
    val read: Set<UUID> = emptySet(),
    val draft: String = "",
    val readWatermarkMs: Long = Long.MIN_VALUE,
    val explicitUnread: Set<UUID> = emptySet(),
) {
    fun isRead(message: GroupMessage): Boolean = isRead(message.id, message.createdAt)

    fun isRead(id: UUID, createdAt: Long): Boolean {
        if (id in explicitUnread) return false
        return id in read || (readWatermarkMs != Long.MIN_VALUE && createdAt <= readWatermarkMs)
    }

    companion object {
        const val MAX_OUT_OF_ORDER_READ_IDS = 128
        const val MAX_EXPLICIT_UNREAD_IDS = 256
    }
}

internal object GroupSelection {
    fun name(text: String): String =
        text.trim().also {
            require(
                it.isNotEmpty() &&
                    it.codePointCount(0, it.length) <= 80 &&
                    it.none(Char::isISOControl)
            ) {
                "Give your group a name with 1–80 characters."
            }
        }

    fun toggle(
        person: UUID,
        selected: Set<UUID>,
        account: UUID,
        occupied: Set<UUID> = emptySet(),
        maxMembers: Int = GroupsUpgrade.maximumPeople,
    ): Set<UUID> {
        require(person != account && person !in occupied)
        if (person in selected) return selected - person
        val limit = maxMembers.coerceIn(2, GroupsV2Policy.MAX_GROUP_MEMBERS_HARD_CAP)
        require(selected.size + occupied.size + 1 < limit) {
            "Choose up to ${limit - 1} other people. The limit of $limit includes you."
        }
        return selected + person
    }
}

internal fun JSONObject.uuid(name: String): UUID = UUID.fromString(getString(name))

internal fun JSONObject.optNonNullString(name: String): String? =
    if (!has(name) || isNull(name)) null else opt(name) as? String

internal fun JSONArray.objects(): List<JSONObject> = (0 until length()).map(::getJSONObject)
