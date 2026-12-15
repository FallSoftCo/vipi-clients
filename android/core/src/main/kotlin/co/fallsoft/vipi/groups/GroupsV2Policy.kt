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
