package co.fallsoft.vipi.groups

/** Synced per-member notification push tier for Groups v2. */
enum class GroupPushLevel(val wire: String) {
    ALL("all"),
    MENTIONS("mentions"),
    MUTED("muted");

    companion object {
        fun fromWire(value: String): GroupPushLevel? = entries.firstOrNull { it.wire == value }
    }
}

/** Deterministic UX & transport behavior derived solely from active group member count. */
data class GroupLargeRoomBehavior(
    val memberCount: Int,
    val isLargeGroup: Boolean,
    val perMemberReadReceiptsEnabled: Boolean,
    val perMemberDeliveryReceiptsEnabled: Boolean,
    val typingIndicatorsEnabled: Boolean,
    val defaultPushLevel: GroupPushLevel,
    val requireThumbnailFirstMedia: Boolean,
    val maxMentionsPerMessage: Int,
    val maxTabSplitParticipants: Int,
    val maxPollOrRsvpActors: Int,
    val continuousTtsAutoplayAllowed: Boolean,
    val ringAllOnVoiceCall: Boolean,
    val broadcastPaymentProfile: Boolean,
)

/**
 * Canonical Groups v2 scale limits and large-room UX guardrails shared identically across Android
 * (`:core`) and iOS (`VipiCore`).
 */
object GroupsV2Policy {
    const val MAX_GROUP_MEMBERS_DEFAULT = 250
    const val MAX_GROUP_MEMBERS_HARD_CAP = 500
    const val LARGE_GROUP_UX_THRESHOLD = 25
    const val MAX_MENTIONS_PER_MESSAGE = 10
    const val MAX_TAB_SPLIT_PARTICIPANTS = 32
    const val MAX_POLL_OR_RSVP_ACTORS = 500
    const val MAX_ATTACHMENTS_PER_MESSAGE = 4
    const val CONTINUOUS_TTS_AUTOPLAY_MAX_MEMBERS = 16
    const val VOICE_CALL_RING_ALL_MAX_MEMBERS = 16
    const val PAYMENT_PROFILE_BROADCAST_MAX_MEMBERS = 16
    const val SERVER_CIPHERTEXT_TTL_DAYS = 7
    const val MAX_LIVE_MESSAGES_PER_GROUP = 10_000

    fun behaviorFor(memberCount: Int): GroupLargeRoomBehavior {
        val count = memberCount.coerceAtLeast(0)
        val isLarge = count > LARGE_GROUP_UX_THRESHOLD
        return GroupLargeRoomBehavior(
            memberCount = count,
            isLargeGroup = isLarge,
            perMemberReadReceiptsEnabled = !isLarge,
            perMemberDeliveryReceiptsEnabled = !isLarge,
            typingIndicatorsEnabled = !isLarge,
            defaultPushLevel = if (isLarge) GroupPushLevel.MENTIONS else GroupPushLevel.ALL,
            requireThumbnailFirstMedia = isLarge,
            maxMentionsPerMessage = MAX_MENTIONS_PER_MESSAGE,
            maxTabSplitParticipants = minOf(count, MAX_TAB_SPLIT_PARTICIPANTS),
            maxPollOrRsvpActors = MAX_POLL_OR_RSVP_ACTORS,
            continuousTtsAutoplayAllowed = count <= CONTINUOUS_TTS_AUTOPLAY_MAX_MEMBERS,
            ringAllOnVoiceCall = count <= VOICE_CALL_RING_ALL_MAX_MEMBERS,
            broadcastPaymentProfile = count <= PAYMENT_PROFILE_BROADCAST_MAX_MEMBERS,
        )
    }

    fun isValidMemberLimit(limit: Int): Boolean = limit in 2..MAX_GROUP_MEMBERS_HARD_CAP

    fun isValidMentionCount(count: Int): Boolean = count in 0..MAX_MENTIONS_PER_MESSAGE

    fun isValidTabSplitParticipants(count: Int): Boolean = count in 1..MAX_TAB_SPLIT_PARTICIPANTS

    fun isValidPollOrRsvpActors(count: Int): Boolean = count in 1..MAX_POLL_OR_RSVP_ACTORS
}

/** Ordered reasons triggering mandatory Signal Sender Key rotation. */
enum class SenderKeyRotationReason(val wire: String) {
    DEVICE_REPLACED("device_replaced"),
    MEMBER_REMOVED("member_removed"),
    KEY_GENERATION_ADVANCED("key_generation_advanced"),
    MESSAGE_LIMIT_REACHED("message_limit_reached"),
    KEY_AGE_EXPIRED("key_age_expired"),
}

data class SenderKeyRotationState(
    val keyGeneration: Int,
    val serverKeyGeneration: Int,
    val createdAtMs: Long,
    val messagesSent: Int,
    val memberRemovedSinceLastSend: Boolean,
    val deviceReplaced: Boolean,
)

data class SenderKeyRotationDecision(
    val mustRotate: Boolean,
    val reasons: List<SenderKeyRotationReason>,
)

/**
 * Mandatory Sender Key rotation policy:
 * - Every `REMOVE` / membership departure or `key_generation` bump
 * - Local device replacement
 * - `>= 2,000` messages sent under one Sender Key chain
 * - `>= 7 days` (`604_800_000 ms`) elapsed since key creation
 */
object SenderKeyRotationPolicy {
    const val MAX_KEY_AGE_MS: Long = 7L * 24L * 60L * 60L * 1000L
    const val MAX_MESSAGES_PER_KEY: Int = 2_000

    fun evaluate(state: SenderKeyRotationState, nowMs: Long): SenderKeyRotationDecision {
        val reasons = ArrayList<SenderKeyRotationReason>(5)
        if (state.deviceReplaced) {
            reasons.add(SenderKeyRotationReason.DEVICE_REPLACED)
        }
        if (state.memberRemovedSinceLastSend) {
            reasons.add(SenderKeyRotationReason.MEMBER_REMOVED)
        }
        if (state.serverKeyGeneration > state.keyGeneration) {
            reasons.add(SenderKeyRotationReason.KEY_GENERATION_ADVANCED)
        }
        if (state.messagesSent >= MAX_MESSAGES_PER_KEY) {
            reasons.add(SenderKeyRotationReason.MESSAGE_LIMIT_REACHED)
        }
        if (nowMs >= state.createdAtMs && (nowMs - state.createdAtMs) >= MAX_KEY_AGE_MS) {
            reasons.add(SenderKeyRotationReason.KEY_AGE_EXPIRED)
        }
        return SenderKeyRotationDecision(mustRotate = reasons.isNotEmpty(), reasons = reasons)
    }
}

data class GroupProtocolUpgradeDecision(
    val eligibleForUpgrade: Boolean,
    val targetVersion: Int,
    val blockingDeviceCount: Int,
)

/**
 * Zero-downtime one-way protocol negotiation (`1 -> 2`).
 *
 * A v1 group becomes eligible for auto-upgrade once ALL active roster devices advertise
 * `group_protocol_version >= 2`. Downgrading (`2 -> 1`) is strictly forbidden.
 */
object GroupProtocolNegotiation {
    const val PROTOCOL_V1 = 1
    const val PROTOCOL_V2 = 2
    const val HEADER_NAME = "X-Vipi-Group-Protocol"

    fun evaluateUpgrade(
        currentVersion: Int,
        activeMemberDeviceVersions: List<Int>,
    ): GroupProtocolUpgradeDecision {
        if (currentVersion >= PROTOCOL_V2) {
            return GroupProtocolUpgradeDecision(
                eligibleForUpgrade = false,
                targetVersion = currentVersion,
                blockingDeviceCount = 0,
            )
        }
        if (currentVersion < PROTOCOL_V1 || activeMemberDeviceVersions.isEmpty()) {
            return GroupProtocolUpgradeDecision(
                eligibleForUpgrade = false,
                targetVersion = currentVersion,
                blockingDeviceCount = 0,
            )
        }
        val blocking = activeMemberDeviceVersions.count { it < PROTOCOL_V2 }
        return if (blocking == 0) {
            GroupProtocolUpgradeDecision(
                eligibleForUpgrade = true,
                targetVersion = PROTOCOL_V2,
                blockingDeviceCount = 0,
            )
        } else {
            GroupProtocolUpgradeDecision(
                eligibleForUpgrade = false,
                targetVersion = PROTOCOL_V1,
                blockingDeviceCount = blocking,
            )
        }
    }

    fun isValidTransition(fromVersion: Int, toVersion: Int): Boolean =
        when {
            fromVersion == PROTOCOL_V1 && (toVersion == PROTOCOL_V1 || toVersion == PROTOCOL_V2) ->
                true
            fromVersion == PROTOCOL_V2 && toVersion == PROTOCOL_V2 -> true
            else -> false
        }
}

/** Upload/lifecycle state of an encrypted group media blob on the relay. */
enum class GroupMediaBlobState(val wire: String) {
    UPLOADING("uploading"),
    READY("ready"),
    CANCELLED("cancelled"),
    EXPIRED("expired");

    companion object {
        fun fromWire(value: String): GroupMediaBlobState? = entries.firstOrNull { it.wire == value }
    }
}

/**
 * Canonical `GroupMediaGrant` authorization state mirroring
 * `vipi-backend/backend/vipi/media/service.py`.
 */
data class GroupMediaGrantRecord(
    val blobId: String,
    val groupId: String,
    val epochFloor: Int,
    val expiresAtMs: Long,
)

/**
 * Input parameters for evaluating `GET /v1/media/{blob_id}/download` / `/ciphertext` authorization.
 */
data class GroupMediaDownloadRequest(
    val blobExists: Boolean,
    val blobState: GroupMediaBlobState,
    val blobExpiresAtMs: Long,
    val ownerId: String,
    val ownerDeviceId: String,
    val ownerDeletedOrSuspended: Boolean,
    val requesterId: String,
    val requesterDeviceId: String,
    val blockedBetweenOwnerAndRequester: Boolean,
    val groupGrant: GroupMediaGrantRecord?,
    val groupActive: Boolean,
    val requesterIsActiveMember: Boolean,
    val requesterJoinedEpoch: Int?,
    val nowMs: Long,
)

/** Deterministic authorization verdict matching the backend `GroupMediaGrant` HTTP contract. */
data class GroupMediaDownloadDecision(
    val allowed: Boolean,
    val httpStatus: Int,
    val errorCode: String?,
)

/** Result of validating `attachment_ids` on `POST /v1/groups/{id}/broadcast`. */
data class GroupMediaAttachmentValidation(
    val valid: Boolean,
    val httpStatus: Int,
    val errorCode: String?,
    val canonicalBlobIds: List<String>,
)

/**
 * Canonical `GroupMediaGrant` contract shared between backend (`media/service.py`,
 * `groups/broadcast.py`), Android (`:core`), and iOS (`VipiCore`).
 */
object GroupMediaGrantPolicy {
    const val BROADCAST_GRANT_TTL_MS: Long = 7L * 24L * 60L * 60L * 1000L

    /**
     * Validates `attachment_ids` submitted on `POST /v1/groups/{id}/broadcast` for creating
     * `GroupMediaGrant` rows: 0..4 unique canonical UUIDs, media enabled, not draining, all blobs
     * owned and `ready`.
     */
    fun validateBroadcastAttachments(
        attachmentIds: List<String>,
        mediaEnabled: Boolean,
        mediaDraining: Boolean,
        blobStatesById: Map<String, GroupMediaBlobState>,
    ): GroupMediaAttachmentValidation {
        if (attachmentIds.isEmpty()) {
            return GroupMediaAttachmentValidation(
                valid = true,
                httpStatus = 200,
                errorCode = null,
                canonicalBlobIds = emptyList(),
            )
        }
        if (!mediaEnabled) {
            return GroupMediaAttachmentValidation(
                valid = false,
                httpStatus = 404,
                errorCode = "media_unavailable",
                canonicalBlobIds = emptyList(),
            )
        }
        if (mediaDraining) {
            return GroupMediaAttachmentValidation(
                valid = false,
                httpStatus = 503,
                errorCode = "media_draining",
                canonicalBlobIds = emptyList(),
            )
        }
        if (attachmentIds.size > GroupsV2Policy.MAX_ATTACHMENTS_PER_MESSAGE) {
            return GroupMediaAttachmentValidation(
                valid = false,
                httpStatus = 400,
                errorCode = "invalid_media_references",
                canonicalBlobIds = emptyList(),
            )
        }
        val seen = LinkedHashSet<String>(attachmentIds.size)
        for (raw in attachmentIds) {
            val canonical =
                canonicalUuidOrNull(raw)
                    ?: return GroupMediaAttachmentValidation(
                        valid = false,
                        httpStatus = 400,
                        errorCode = "invalid_media_references",
                        canonicalBlobIds = emptyList(),
                    )
            if (!seen.add(canonical)) {
                return GroupMediaAttachmentValidation(
                    valid = false,
                    httpStatus = 400,
                    errorCode = "invalid_media_references",
                    canonicalBlobIds = emptyList(),
                )
            }
        }
        val sorted = seen.sorted()
        for (id in sorted) {
            val state = blobStatesById[id]
            when (state) {
                null,
                GroupMediaBlobState.CANCELLED,
                GroupMediaBlobState.EXPIRED ->
                    return GroupMediaAttachmentValidation(
                        valid = false,
                        httpStatus = 404,
                        errorCode = "media_unavailable",
                        canonicalBlobIds = emptyList(),
                    )
                GroupMediaBlobState.UPLOADING ->
                    return GroupMediaAttachmentValidation(
                        valid = false,
                        httpStatus = 409,
                        errorCode = "media_not_ready",
                        canonicalBlobIds = emptyList(),
                    )
                GroupMediaBlobState.READY -> Unit
            }
        }
        return GroupMediaAttachmentValidation(
            valid = true,
            httpStatus = 200,
            errorCode = null,
            canonicalBlobIds = sorted,
        )
    }

    /**
     * Evaluates `GET /v1/media/{blob_id}/download` and `/ciphertext` authorization against a
     * `GroupMediaGrant` row, enforcing history isolation (`joined_epoch <= epoch_floor`),
     * revocation on member removal/group closure, expiry, and bidirectional blocks (all failing
     * closed with `404 media_unavailable`).
     */
    fun evaluateDownload(request: GroupMediaDownloadRequest): GroupMediaDownloadDecision {
        if (
            !request.blobExists ||
                request.blobState != GroupMediaBlobState.READY ||
                request.blobExpiresAtMs <= request.nowMs ||
                request.ownerDeletedOrSuspended
        ) {
            return GroupMediaDownloadDecision(
                allowed = false,
                httpStatus = 404,
                errorCode = "media_unavailable",
            )
        }
        val isOwnerDevice =
            request.ownerId.trim().lowercase() == request.requesterId.trim().lowercase() &&
                request.ownerDeviceId.trim().lowercase() ==
                    request.requesterDeviceId.trim().lowercase()
        if (isOwnerDevice) {
            return GroupMediaDownloadDecision(allowed = true, httpStatus = 200, errorCode = null)
        }
        if (request.blockedBetweenOwnerAndRequester) {
            return GroupMediaDownloadDecision(
                allowed = false,
                httpStatus = 404,
                errorCode = "media_unavailable",
            )
        }
        val grant = request.groupGrant
        val joinedEpoch = request.requesterJoinedEpoch
        val granted =
            grant != null &&
                request.groupActive &&
                request.requesterIsActiveMember &&
                grant.expiresAtMs > request.nowMs &&
                joinedEpoch != null &&
                joinedEpoch <= grant.epochFloor
        return if (granted) {
            GroupMediaDownloadDecision(allowed = true, httpStatus = 200, errorCode = null)
        } else {
            GroupMediaDownloadDecision(
                allowed = false,
                httpStatus = 404,
                errorCode = "media_unavailable",
            )
        }
    }

    private fun canonicalUuidOrNull(raw: String): String? {
        if (raw.length != 36) return null
        val out = CharArray(36)
        for (i in 0 until 36) {
            val ch = raw[i]
            if (i == 8 || i == 13 || i == 18 || i == 23) {
                if (ch != '-') return null
                out[i] = '-'
            } else {
                out[i] =
                    when (ch) {
                        in '0'..'9',
                        in 'a'..'f' -> ch
                        in 'A'..'F' -> (ch.code + 32).toChar()
                        else -> return null
                    }
            }
        }
        return String(out)
    }
}
