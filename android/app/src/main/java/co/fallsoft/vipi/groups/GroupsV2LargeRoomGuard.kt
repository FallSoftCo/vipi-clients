package co.fallsoft.vipi.groups

/**
 * Groups v2 large-room UX & transport guardrails wired directly to `:core`'s [GroupsV2Policy].
 *
 * Keeps all `> 25` (and `> 16` autoplay/payment) decisions deterministic and identical across
 * Android and iOS.
 */
internal object GroupsV2LargeRoomGuard {
    fun behavior(group: GroupSnapshot?): GroupLargeRoomBehavior =
        GroupsV2Policy.behaviorFor(group?.effectiveMemberCount ?: 0)

    fun allowsPerMemberReadReceipts(group: GroupSnapshot?): Boolean =
        behavior(group).perMemberReadReceiptsEnabled

    fun allowsPerMemberDeliveryReceipts(group: GroupSnapshot?): Boolean =
        behavior(group).perMemberDeliveryReceiptsEnabled

    fun allowsTypingIndicators(group: GroupSnapshot?): Boolean =
        behavior(group).typingIndicatorsEnabled

    fun requiresThumbnailFirstMedia(group: GroupSnapshot?): Boolean =
        behavior(group).requireThumbnailFirstMedia

    fun allowsContinuousTtsAutoplay(group: GroupSnapshot?): Boolean =
        behavior(group).continuousTtsAutoplayAllowed

    fun allowsPaymentProfileBroadcast(group: GroupSnapshot?): Boolean =
        behavior(group).broadcastPaymentProfile

    fun maxTabSplitParticipants(group: GroupSnapshot?): Int =
        if (group == null) GroupsV2Policy.MAX_TAB_SPLIT_PARTICIPANTS
        else behavior(group).maxTabSplitParticipants.coerceAtLeast(1)

    fun maxPollOrRsvpActors(): Int = GroupsV2Policy.MAX_POLL_OR_RSVP_ACTORS
}
