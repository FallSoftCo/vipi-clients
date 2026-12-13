package co.fallsoft.vipi.media

/**
 * Deterministic voice-note playback speed cycle (`1× -> 0.75× -> 1.5× -> 1×`) and visibility rules
 * for the inline voice player.
 */
object VoiceNoteSpeedPolicy {
    const val SPEED_NORMAL = 1.0f
    const val SPEED_SLOW = 0.75f
    const val SPEED_FAST = 1.5f

    val ORDERED_SPEEDS = listOf(SPEED_NORMAL, SPEED_SLOW, SPEED_FAST)

    fun nextSpeed(current: Float): Float =
        when (current) {
            SPEED_NORMAL -> SPEED_SLOW
            SPEED_SLOW -> SPEED_FAST
            else -> SPEED_NORMAL
        }

    fun label(speed: Float): String =
        when (speed) {
            SPEED_SLOW -> "0.75×"
            SPEED_FAST -> "1.5×"
            else -> "1×"
        }

    fun shouldShowControl(isPlaying: Boolean, isPaused: Boolean): Boolean = isPlaying || isPaused
}
