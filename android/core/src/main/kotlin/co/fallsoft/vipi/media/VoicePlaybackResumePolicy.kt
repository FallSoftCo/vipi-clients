package co.fallsoft.vipi.media

/** Minimal timeline projection used to detect consecutive voice notes for auto-advance. */
data class VoiceTimelineSlot(
    val messageId: String,
    val attachmentId: String?,
    val isVoiceNote: Boolean,
)

/**
 * Pure JVM policy for 1:1 voice note resume memory (`>= 15s`) and consecutive timeline
 * auto-advance.
 */
object VoicePlaybackResumePolicy {
    const val MIN_RESUME_DURATION_MS = 15_000L
    const val MIN_SAVE_POSITION_MS = 1_000L
    const val FINISH_MARGIN_MS = 1_500L

    /** Returns `true` when [durationMs] qualifies for persisting playback resume position. */
    fun isEligibleDuration(durationMs: Long): Boolean = durationMs >= MIN_RESUME_DURATION_MS

    /**
     * Returns `true` when [positionMs] represents meaningful mid-note progress worth persisting.
     * Near-start (`< 1s`) and near-end (within `1.5s` of completion) clear any stored position.
     */
    fun shouldPersistPosition(positionMs: Long, durationMs: Long): Boolean {
        if (!isEligibleDuration(durationMs)) return false
        if (positionMs < MIN_SAVE_POSITION_MS) return false
        return positionMs < (durationMs - FINISH_MARGIN_MS)
    }

    /** Clamps a stored resume position safely within playable bounds, or returns `0L`. */
    fun sanitizeRestoredPosition(savedPositionMs: Long, durationMs: Long): Long {
        if (!shouldPersistPosition(savedPositionMs, durationMs)) return 0L
        return savedPositionMs.coerceIn(0L, durationMs - FINISH_MARGIN_MS)
    }

    /**
     * Returns the immediately following message's ID when [finishedMessageId] is followed directly
     * by another voice note in chronological timeline order (no intervening text/photo messages).
     */
    fun resolveNextConsecutiveVoiceMessageId(
        timeline: List<VoiceTimelineSlot>,
        finishedMessageId: String,
    ): String? {
        val index = timeline.indexOfFirst { it.messageId == finishedMessageId }
        if (index < 0) return null
        val next = timeline.getOrNull(index + 1) ?: return null
        return if (next.isVoiceNote && !next.attachmentId.isNullOrBlank()) next.messageId else null
    }
}
