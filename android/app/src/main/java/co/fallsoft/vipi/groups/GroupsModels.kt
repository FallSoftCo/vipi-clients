package co.fallsoft.vipi.groups

import co.fallsoft.vipi.chat.ChatFeatures
import co.fallsoft.vipi.chat.ChatProfile
import co.fallsoft.vipi.chat.isFileOnlyPlaceholder
import co.fallsoft.vipi.chat.isMediaOnlyPlaceholder
import co.fallsoft.vipi.chat.isPhotoOnlyPlaceholder
import co.fallsoft.vipi.chat.isVideoOnlyPlaceholder
import co.fallsoft.vipi.chat.isVoiceOnlyPlaceholder
import co.fallsoft.vipi.etiquette.GroupEtiquettePreference
import co.fallsoft.vipi.etiquette.GroupEtiquettePreferenceMode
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
                o.optNonNullString("encrypted_title")?.takeIf { it.isNotEmpty() }?.let(dec::decode)
            val grpEnc =
                o.optNonNullString("group_encrypted_title")
                    ?.takeIf { it.isNotEmpty() }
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
    val displayName: String? = null,
    val username: String? = null,
) {
    fun json(): JSONObject =
        JSONObject()
            .put("id", id.toString())
            .put("user_id", userId.toString())
            .put("created_at_ms", createdAtMs)
            .put("expires_at", expiresAt)
            .put("state", state)
            .also { obj ->
                displayName?.let { obj.put("display_name", it) }
                username?.let { obj.put("username", it) }
            }

    companion object {
        fun parse(o: JSONObject) =
            GroupJoinRequest(
                id = o.uuid("id"),
                userId = o.uuid("user_id"),
                createdAtMs = o.optLong("created_at_ms", 0L),
                expiresAt = o.getString("expires_at"),
                state = o.optNonNullString("state") ?: "join_requested",
                displayName = sanitizeJoinRequestText(o.optNonNullString("display_name")),
                username = sanitizeJoinRequestUsername(o.optNonNullString("username")),
            )
    }
}

private const val LTR_ISOLATE = '\u2066'
private const val POP_DIRECTIONAL_ISOLATE = '\u2069'

/**
 * Strips BiDi overrides/isolates/marks and control/format characters while preserving `U+200C`
 * (ZWNJ) and `U+200D` (ZWJ) for Persian/Indic scripts and ZWJ emoji sequences.
 */
internal fun sanitizeJoinRequestText(raw: String?): String? {
    if (raw.isNullOrEmpty()) return null
    val sb = StringBuilder(raw.length)
    var i = 0
    while (i < raw.length) {
        val cp = raw.codePointAt(i)
        i += Character.charCount(cp)
        val keepJoiner = cp == 0x200C || cp == 0x200D
        val type = Character.getType(cp)
        val strip =
            !keepJoiner &&
                (type == Character.CONTROL.toInt() ||
                    type == Character.FORMAT.toInt() ||
                    type == Character.SURROGATE.toInt() ||
                    type == Character.PRIVATE_USE.toInt() ||
                    type == Character.UNASSIGNED.toInt() ||
                    type == Character.LINE_SEPARATOR.toInt() ||
                    type == Character.PARAGRAPH_SEPARATOR.toInt())
        if (!strip) sb.appendCodePoint(cp)
    }
    return sb.toString().trim().takeIf { it.isNotEmpty() }
}

private fun Char.isAnyUnicodeWhitespace(): Boolean = isWhitespace() || Character.isSpaceChar(this)

internal fun sanitizeJoinRequestUsername(raw: String?): String? {
    val cleaned = sanitizeJoinRequestText(raw) ?: return null
    val noAt = cleaned.trimStart('@').filterNot { it.isAnyUnicodeWhitespace() }
    return noAt.takeIf { it.isNotEmpty() }
}

internal fun formatJoinRequestLabel(request: GroupJoinRequest, fallbackName: String): String {
    val cleanDisplay = sanitizeJoinRequestText(request.displayName)
    val cleanUser = sanitizeJoinRequestUsername(request.username)
    val isolatedHandle = cleanUser?.let { "${LTR_ISOLATE}@$it${POP_DIRECTIONAL_ISOLATE}" }
    return when {
        cleanDisplay != null && isolatedHandle != null -> "$cleanDisplay · $isolatedHandle"
        cleanDisplay != null -> cleanDisplay
        isolatedHandle != null -> isolatedHandle
        else -> sanitizeJoinRequestText(fallbackName).orEmpty()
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
            .put("id", id.toString())
            .put("group_id", groupId.toString())
            .put("created_by", createdBy.toString())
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
                o.optNonNullString("encrypted_preview")
                    ?.takeIf { it.isNotEmpty() }
                    ?.let(dec::decode)
            val grpEnc =
                o.optNonNullString("group_encrypted_title")
                    ?.takeIf { it.isNotEmpty() }
                    ?.let(dec::decode)
            val proto = o.optInt("protocol_version", 1)
            return GroupInviteLinkPreview(
                groupId = o.uuid("group_id"),
                title = o.optNonNullString("title") ?: "",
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
    val etiquetteMode: GroupEtiquettePreferenceMode = GroupEtiquettePreferenceMode.DEFAULT,
    val burstHoldSeconds: Int? = null,
) {
    val etiquettePreference: GroupEtiquettePreference
        get() =
            GroupEtiquettePreference(mode = etiquetteMode, burstHoldSeconds = burstHoldSeconds)
                .normalized()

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
            isCompactSummary == other.isCompactSummary &&
            etiquetteMode == other.etiquetteMode &&
            burstHoldSeconds == other.burstHoldSeconds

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
        result = 31 * result + etiquetteMode.hashCode()
        result = 31 * result + (burstHoldSeconds ?: 0)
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
                if (etiquetteMode != GroupEtiquettePreferenceMode.DEFAULT) {
                    obj.put("etiquette_mode", etiquetteMode.wireName)
                    if (etiquetteMode == GroupEtiquettePreferenceMode.HOLD_BURST) {
                        etiquettePreference.effectiveBurstHoldSeconds?.let {
                            obj.put("burst_hold_seconds", it)
                        }
                    }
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
                o.optNonNullString("push_level")
                    ?.takeIf { it.isNotEmpty() }
                    ?.let(GroupPushLevel::fromWire)
                    ?: GroupsV2Policy.behaviorFor(count).defaultPushLevel
            val myRole =
                o.optNonNullString("my_role")?.takeIf { it.isNotEmpty() }?.let(GroupRole::parse)
            val compact = !hasMembers || o.optBoolean("compact_summary", false)
            val rawBurstHold =
                if (o.has("burst_hold_seconds") && !o.isNull("burst_hold_seconds")) {
                    o.optInt("burst_hold_seconds", 0).takeIf { it > 0 }
                } else null
            val etiquettePref =
                GroupEtiquettePreference.fromWire(
                    o.optNonNullString("etiquette_mode"),
                    rawBurstHold,
                )
            val value =
                GroupSnapshot(
                    id = o.uuid("id"),
                    title = o.optNonNullString("title") ?: "",
                    epoch = o.getInt("epoch"),
                    state = o.optNonNullString("state") ?: "active",
                    members = members,
                    invitations = invitations,
                    encryptedTitle =
                        o.optNonNullString("encrypted_title")
                            ?.takeIf { it.isNotEmpty() }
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
                    etiquetteMode = etiquettePref.mode,
                    burstHoldSeconds = etiquettePref.effectiveBurstHoldSeconds,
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

    val isInFlightPendingSend: Boolean
        get() = broadcastSeq == null && delivery == GroupDelivery.QUEUED

    val isUnsequencedTerminalFailure: Boolean
        get() =
            broadcastSeq == null &&
                delivery in
                    setOf(
                        GroupDelivery.FAILED,
                        GroupDelivery.EXPIRED,
                        GroupDelivery.MEMBERSHIP_CHANGED,
                        GroupDelivery.IDENTITY_CHANGED,
                    )

    val hasVoiceOnlyPlaceholder: Boolean
        get() = isVoiceOnlyPlaceholder(text, attachments)

    val hasPhotoOnlyPlaceholder: Boolean
        get() = isPhotoOnlyPlaceholder(text, attachments)

    val hasVideoOnlyPlaceholder: Boolean
        get() = isVideoOnlyPlaceholder(text, attachments)

    val hasFileOnlyPlaceholder: Boolean
        get() = isFileOnlyPlaceholder(text, attachments)

    val hasMediaOnlyPlaceholder: Boolean
        get() = isMediaOnlyPlaceholder(text, attachments)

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

        private data class SortKey(
            val bucket: Int,
            val seq: Long,
            val subRank: Int,
            val createdAt: Long,
            val id: String,
        ) : Comparable<SortKey> {
            override fun compareTo(other: SortKey): Int {
                bucket.compareTo(other.bucket).let { if (it != 0) return it }
                seq.compareTo(other.seq).let { if (it != 0) return it }
                subRank.compareTo(other.subRank).let { if (it != 0) return it }
                createdAt.compareTo(other.createdAt).let { if (it != 0) return it }
                return id.compareTo(other.id)
            }
        }

        fun compareEligibleForInbox(lhs: GroupMessage, rhs: GroupMessage): Int {
            val lSeq = lhs.broadcastSeq
            val rSeq = rhs.broadcastSeq
            if ((lSeq != null) != (rSeq != null)) return if (lSeq != null) 1 else -1
            if (lSeq != null && rSeq != null && lSeq != rSeq) return lSeq.compareTo(rSeq)
            val timeCmp = lhs.createdAt.compareTo(rhs.createdAt)
            if (timeCmp != 0) return timeCmp
            return lhs.id.toString().lowercase().compareTo(rhs.id.toString().lowercase())
        }

        private fun computeSortKeys(messages: List<GroupMessage>): List<SortKey> {
            val sequenced = messages.mapNotNull { msg ->
                val seq = msg.broadcastSeq ?: return@mapNotNull null
                msg.createdAt to seq
            }
            if (sequenced.isEmpty()) {
                return messages.map { msg ->
                    SortKey(0, 0L, 0, msg.createdAt, msg.id.toString().lowercase())
                }
            }
            val sortedByTime =
                sequenced.sortedWith(compareBy<Pair<Long, Long>>({ it.first }, { it.second }))
            val prefixMaxSeq = LongArray(sortedByTime.size)
            var runningMax = Long.MIN_VALUE
            for (i in sortedByTime.indices) {
                runningMax = maxOf(runningMax, sortedByTime[i].second)
                prefixMaxSeq[i] = runningMax
            }
            fun anchorSeq(createdAt: Long): Long {
                var lo = 0
                var hi = sortedByTime.size
                while (lo < hi) {
                    val mid = (lo + hi) ushr 1
                    if (sortedByTime[mid].first <= createdAt) lo = mid + 1 else hi = mid
                }
                return if (lo > 0) prefixMaxSeq[lo - 1] else 0L
            }
            return messages.map { msg ->
                val id = msg.id.toString().lowercase()
                when {
                    msg.isInFlightPendingSend -> SortKey(2, 0L, 0, msg.createdAt, id)
                    msg.broadcastSeq != null -> SortKey(1, msg.broadcastSeq, 0, msg.createdAt, id)
                    msg.isUnsequencedTerminalFailure ->
                        SortKey(1, anchorSeq(msg.createdAt), 1, msg.createdAt, id)
                    else -> SortKey(0, 0L, 0, msg.createdAt, id)
                }
            }
        }

        /**
         * Strict 5-tuple total order:
         * - Pure v1 groups (no `broadcastSeq`): chronological `(createdAt, id)`.
         * - GV2 / upgraded `v1 -> v2` groups: legacy v1 (bucket 0) < sequenced GV2 (`subRank = 0`)
         *   & terminal `.FAILED`/`.EXPIRED` GV2 sends anchored via prefix-max `seq` where
         *   `createdAt <= msg.createdAt` (`subRank = 1`) < in-flight `.QUEUED` tail (bucket 2).
         */
        fun sorted(messages: List<GroupMessage>): List<GroupMessage> {
            if (messages.size <= 1) return messages
            val keys = computeSortKeys(messages)
            return messages.indices.sortedBy { keys[it] }.map { messages[it] }
        }

        fun sortedNewestFirst(messages: List<GroupMessage>): List<GroupMessage> =
            sorted(messages).asReversed()

        fun sortedEntries(
            entries: List<Pair<String, GroupMessage>>
        ): List<Pair<String, GroupMessage>> {
            if (entries.size <= 1) return entries
            val keys = computeSortKeys(entries.map { it.second })
            return entries.indices.sortedBy { keys[it] }.map { entries[it] }
        }

        fun sortedNewestFirstEntries(
            entries: List<Pair<String, GroupMessage>>
        ): List<Pair<String, GroupMessage>> = sortedEntries(entries).asReversed()
    }
}

internal data class GroupPreferences(
    val muted: Boolean = false,
    val read: Set<UUID> = emptySet(),
    val draft: String = "",
    val readWatermarkMs: Long = Long.MIN_VALUE,
    val explicitUnread: Set<UUID> = emptySet(),
    val pinnedAtMs: Long? = null,
    val archived: Boolean = false,
    val manualUnread: Boolean = false,
) {
    val isPinned: Boolean
        get() = pinnedAtMs != null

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

internal fun JSONObject.canonicalLowerUuid(name: String): UUID {
    val raw = get(name)
    require(raw is String && raw.length == 36) { "Expected canonical lowercase UUID for $name" }
    val parsed = UUID.fromString(raw)
    require(parsed.toString() == raw) { "Expected canonical lowercase UUID for $name" }
    return parsed
}

internal fun JSONObject.optNonNullString(name: String): String? =
    if (!has(name) || isNull(name)) null else opt(name) as? String

internal fun JSONArray.objects(): List<JSONObject> = (0 until length()).map(::getJSONObject)
