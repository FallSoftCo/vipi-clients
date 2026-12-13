package co.fallsoft.vipi.speech

/**
 * Pure JVM repeat-tap cadence policy for spoken message TTS playback.
 *
 * Tapping the same message ID again within [REPEAT_WINDOW_MS] of completion (or stopping and
 * immediately re-tapping) toggles cleanly `1.0f -> 0.78f -> 1.0f`. Tapping any other message ID
 * resets the rate to [NORMAL_RATE].
 */
class SpeechCadencePolicy(
    private val repeatWindowMs: Long = REPEAT_WINDOW_MS,
    private val nowMs: () -> Long = { System.nanoTime() / 1_000_000L },
) {
    private var lastMessageId: String? = null
    private var lastRate: Float = NORMAL_RATE
    private var lastEndedAtMs: Long = 0L
    private var hasEnded: Boolean = false

    fun nextRateForStart(messageId: String): Float {
        val now = nowMs()
        val withinWindow =
            lastMessageId == messageId && hasEnded && (now - lastEndedAtMs) in 0L..repeatWindowMs
        val nextRate = if (withinWindow && lastRate == NORMAL_RATE) SLOW_RATE else NORMAL_RATE
        lastMessageId = messageId
        lastRate = nextRate
        hasEnded = false
        return nextRate
    }

    fun onPlaybackEnded(messageId: String, rate: Float) {
        if (lastMessageId == messageId) {
            lastRate = rate
            lastEndedAtMs = nowMs()
            hasEnded = true
        }
    }

    fun reset() {
        lastMessageId = null
        lastRate = NORMAL_RATE
        lastEndedAtMs = 0L
        hasEnded = false
    }

    companion object {
        const val NORMAL_RATE = 1.0f
        const val SLOW_RATE = 0.78f
        const val REPEAT_WINDOW_MS = 5000L
    }
}
