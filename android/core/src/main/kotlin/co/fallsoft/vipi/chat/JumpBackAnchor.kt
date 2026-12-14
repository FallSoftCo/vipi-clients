package co.fallsoft.vipi.chat

/** Trigger source that created an ephemeral timeline jump-back anchor. */
enum class JumpBackSource {
    QUOTE_REPLY,
    MEDIA_DRAWER,
    SEARCH,
    DIGEST,
}

/**
 * Ephemeral reading-position return anchor captured right before jumping to an older message via a
 * quoted reply, Smart Media Drawer, in-chat Search, or Unread Digest.
 */
data class JumpBackAnchor(
    val returnMessageID: String,
    val label: String = DEFAULT_LABEL,
    val source: JumpBackSource = JumpBackSource.QUOTE_REPLY,
    val targetMessageID: String? = null,
    val createdAtMs: Long = 0L,
) {
    init {
        require(returnMessageID.isNotBlank()) { "returnMessageID must not be blank" }
        require(label.isNotBlank()) { "label must not be blank" }
    }

    companion object {
        const val DEFAULT_LABEL = "Back to reading"
    }
}

/** Pure state transition rules for timeline jump-back breadcrumbs. */
object JumpBackAnchorPolicy {
    /**
     * Records a return anchor when jumping from [returnMessageID] to [targetMessageID].
     *
     * If an anchor is already active from an earlier reading position and the user chains another
     * jump (e.g., jumping to a second quote or search result), the original [returnMessageID] is
     * preserved unless the new jump lands back on that original anchor (which clears it).
     */
    fun recordJump(
        current: JumpBackAnchor?,
        returnMessageID: String?,
        targetMessageID: String,
        label: String = JumpBackAnchor.DEFAULT_LABEL,
        source: JumpBackSource = JumpBackSource.QUOTE_REPLY,
        nowMs: Long = 0L,
    ): JumpBackAnchor? {
        if (targetMessageID.isBlank()) return current
        if (current != null) {
            if (current.returnMessageID == targetMessageID) return null
            return current.copy(targetMessageID = targetMessageID)
        }
        val cleanReturn = returnMessageID?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (cleanReturn == targetMessageID) return null
        val cleanLabel = label.trim().ifEmpty { JumpBackAnchor.DEFAULT_LABEL }
        return JumpBackAnchor(
            returnMessageID = cleanReturn,
            label = cleanLabel,
            source = source,
            targetMessageID = targetMessageID,
            createdAtMs = nowMs,
        )
    }

    /**
     * Returns `true` when manual scrolling has naturally returned the reader to the saved anchor
     * (or back to the latest message when the saved anchor was the latest message).
     */
    fun shouldClearOnScroll(
        anchor: JumpBackAnchor?,
        visibleMessageIds: Set<String>,
        isAtLatest: Boolean,
        latestMessageId: String?,
    ): Boolean {
        if (anchor == null) return false
        if (anchor.returnMessageID in visibleMessageIds) return true
        return isAtLatest && latestMessageId != null && anchor.returnMessageID == latestMessageId
    }

    /** Resolves the message ID to scroll back to, or `null` when no anchor is active. */
    fun resolveReturnMessageId(anchor: JumpBackAnchor?): String? = anchor?.returnMessageID
}
