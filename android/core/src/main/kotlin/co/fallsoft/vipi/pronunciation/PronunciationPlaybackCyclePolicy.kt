package co.fallsoft.vipi.pronunciation

/**
 * Founder's 1-tap degrading human-first playback modes.
 *
 * Every tap cycles cleanly through available modes in degrading order (skipping unavailable or
 * duplicate modes so every tap advances meaningfully) and wraps back to the first available mode.
 */
enum class PronunciationPlaybackMode(
    val wire: String,
    val badgeKey: String,
    val playbackRate: Double,
) {
    HUMAN_PHRASE_NORMAL("human_phrase_normal", "human_phrase", 1.0),
    HUMAN_WORDS_NORMAL("human_words_normal", "human_words", 1.0),
    HUMAN_SLOW("human_slow", "human_slow", 0.78),
    STUDIO_VOICE_NORMAL("studio_voice_normal", "studio_normal", 1.0),
    STUDIO_VOICE_SLOW("studio_voice_slow", "studio_slow", 0.78),
    NEURAL_TTS_NORMAL("neural_tts_normal", "neural_normal", 1.0),
    NEURAL_TTS_SLOW("neural_tts_slow", "neural_slow", 0.78);

    companion object {
        fun fromWire(value: String): PronunciationPlaybackMode? = entries.firstOrNull {
            it.wire == value
        }
    }
}

/**
 * Availability summary of human recordings, disjoint Studio Voice clips, and local neural TTS for
 * one utterance/message.
 */
data class PronunciationCapabilities(
    val hasHumanPhrase: Boolean = false,
    val humanPhraseAccent: String? = null,
    val humanPhraseSpeaker: String? = null,
    val alternatePhraseAccent: String? = null,
    val alternatePhraseSpeaker: String? = null,
    val totalWordCount: Int = 0,
    val matchedHumanWordCount: Int = 0,
    val anchorWordAccent: String? = null,
    val anchorWordSpeaker: String? = null,
    val alternateWordAccent: String? = null,
    val alternateWordSpeaker: String? = null,
    val hasNeuralTts: Boolean = true,
    val hasStudioPhrase: Boolean = false,
    val studioPhraseAccent: String? = null,
    val studioPhraseSpeaker: String? = null,
    val alternateStudioPhraseAccent: String? = null,
    val alternateStudioPhraseSpeaker: String? = null,
    val matchedStudioWordCount: Int = 0,
    val matchedMixedWordCount: Int = 0,
    val studioWordAccent: String? = null,
    val studioWordSpeaker: String? = null,
    val alternateStudioWordAccent: String? = null,
    val alternateStudioWordSpeaker: String? = null,
)

/** Resolved playback decision returned on every 1-tap audio button press. */
data class PronunciationCycleDecision(
    val mode: PronunciationPlaybackMode,
    val stepIndex: Int,
    val totalSteps: Int,
    val playbackRate: Double,
    val usesWholePhraseClip: Boolean,
    val preferAlternateAccent: Boolean,
    val badgeKey: String,
    val accentLabel: String?,
    val speakerLabel: String?,
)

/**
 * Pure deterministic 1-tap playback cycle state machine shared across received message bubbles and
 * `LiveComposerLens` `🔊`.
 *
 * - Tapping the same [targetId] while playing or within [idleResetWindowMs] (`12_000 ms`) after
 *   playback ends advances to the next available mode, wrapping cleanly after the final mode.
 * - Tapping a different [targetId] or tapping after [idleResetWindowMs] has elapsed resets cleanly
 *   to step 0 (highest-humanity available mode).
 */
class PronunciationPlaybackCyclePolicy(
    private val idleResetWindowMs: Long = DEFAULT_IDLE_RESET_WINDOW_MS
) {
    private var activeTargetId: String? = null
    private var currentIndex: Int = -1
    private var isPlaying: Boolean = false
    private var lastEndedAtMs: Long? = null

    fun nextDecision(
        targetId: String,
        capabilities: PronunciationCapabilities,
        nowMs: Long,
    ): PronunciationCycleDecision? {
        val steps = availableDecisions(capabilities)
        if (steps.isEmpty()) {
            reset()
            return null
        }

        val sameTarget = activeTargetId == targetId && currentIndex >= 0
        val withinIdleWindow =
            lastEndedAtMs?.let { endedAt ->
                nowMs >= endedAt && (nowMs - endedAt) <= idleResetWindowMs
            } == true
        val nextIndex =
            if (sameTarget && (isPlaying || withinIdleWindow)) {
                (currentIndex + 1) % steps.size
            } else {
                0
            }

        activeTargetId = targetId
        currentIndex = nextIndex
        isPlaying = true
        lastEndedAtMs = null
        return steps[nextIndex]
    }

    fun onPlaybackEnded(targetId: String, nowMs: Long) {
        if (activeTargetId == targetId) {
            isPlaying = false
            lastEndedAtMs = nowMs
        }
    }

    fun reset() {
        activeTargetId = null
        currentIndex = -1
        isPlaying = false
        lastEndedAtMs = null
    }

    companion object {
        const val DEFAULT_IDLE_RESET_WINDOW_MS = 12_000L
        const val NORMAL_RATE = 1.0
        const val SLOW_RATE = 0.78
        const val MIN_STITCHED_HUMAN_COVERAGE_PERCENT = 65

        /**
         * Returns true when [capabilities] has enough real human word recordings to justify
         * word-stitched human playback (`HUMAN_WORDS_NORMAL` / `HUMAN_SLOW`) instead of smooth
         * full-sentence Neural TTS:
         * - 1–2 word utterances (`totalWordCount <= 2`) require 100% real human word match.
         * - 3+ word sentences (`totalWordCount >= 3`) require at least 65% real human word match
         *   (`matchedHumanWordCount * 100 >= totalWordCount * 65`).
         */
        fun meetsHumanWordCoverageThreshold(capabilities: PronunciationCapabilities): Boolean =
            meetsWordCoverageThreshold(
                total = capabilities.totalWordCount,
                matched = capabilities.matchedHumanWordCount,
                hasNeuralTts = capabilities.hasNeuralTts,
            )

        fun meetsMixedWordCoverageThreshold(capabilities: PronunciationCapabilities): Boolean {
            val mixed =
                maxOf(
                    capabilities.matchedMixedWordCount,
                    capabilities.matchedHumanWordCount,
                    capabilities.matchedStudioWordCount,
                )
            return meetsWordCoverageThreshold(
                total = capabilities.totalWordCount,
                matched = mixed,
                hasNeuralTts = capabilities.hasNeuralTts,
            )
        }

        private fun meetsWordCoverageThreshold(
            total: Int,
            matched: Int,
            hasNeuralTts: Boolean,
        ): Boolean {
            if (total <= 0 || matched <= 0) return false
            val clampedMatched = minOf(matched, total)
            if (!hasNeuralTts) return clampedMatched == total
            return if (total <= 2) {
                clampedMatched == total
            } else {
                clampedMatched.toLong() * 100L >=
                    total.toLong() * MIN_STITCHED_HUMAN_COVERAGE_PERCENT.toLong()
            }
        }

        /**
         * Computes the ordered, deduplicated list of available playback steps for [capabilities].
         */
        fun availableDecisions(
            capabilities: PronunciationCapabilities
        ): List<PronunciationCycleDecision> {
            val rawSteps = ArrayList<RawStep>(5)
            val hasStitchedHumanWords = meetsHumanWordCoverageThreshold(capabilities)

            if (capabilities.hasHumanPhrase) {
                rawSteps.add(
                    RawStep(
                        mode = PronunciationPlaybackMode.HUMAN_PHRASE_NORMAL,
                        usesWholePhraseClip = true,
                        preferAlternateAccent = false,
                        accentLabel = capabilities.humanPhraseAccent?.takeIf { it.isNotBlank() },
                        speakerLabel = capabilities.humanPhraseSpeaker?.takeIf { it.isNotBlank() },
                    )
                )
            }

            // Enable stitched human words ONLY when the utterance satisfies the minimum human word
            // coverage ratio (100% for 1-2 words, >= 65% for 3+ words), skipping when a single-word
            // whole phrase clip already played the exact same recording.
            val skipDuplicateSingleWord =
                capabilities.hasHumanPhrase && capabilities.totalWordCount <= 1
            if (hasStitchedHumanWords && !skipDuplicateSingleWord) {
                rawSteps.add(
                    RawStep(
                        mode = PronunciationPlaybackMode.HUMAN_WORDS_NORMAL,
                        usesWholePhraseClip = false,
                        preferAlternateAccent = false,
                        accentLabel = capabilities.anchorWordAccent?.takeIf { it.isNotBlank() },
                        speakerLabel = capabilities.anchorWordSpeaker?.takeIf { it.isNotBlank() },
                    )
                )
            }

            if (capabilities.hasHumanPhrase) {
                val primaryAccent = capabilities.humanPhraseAccent?.takeIf { it.isNotBlank() }
                val altAccent =
                    capabilities.alternatePhraseAccent?.takeIf {
                        it.isNotBlank() && !it.equals(primaryAccent, ignoreCase = true)
                    }
                val useAlt = altAccent != null
                rawSteps.add(
                    RawStep(
                        mode = PronunciationPlaybackMode.HUMAN_SLOW,
                        usesWholePhraseClip = true,
                        preferAlternateAccent = useAlt,
                        accentLabel = if (useAlt) altAccent else primaryAccent,
                        speakerLabel =
                            if (useAlt) {
                                capabilities.alternatePhraseSpeaker?.takeIf { it.isNotBlank() }
                                    ?: capabilities.humanPhraseSpeaker?.takeIf { it.isNotBlank() }
                            } else {
                                capabilities.humanPhraseSpeaker?.takeIf { it.isNotBlank() }
                            },
                    )
                )
            } else if (hasStitchedHumanWords) {
                val primaryAccent = capabilities.anchorWordAccent?.takeIf { it.isNotBlank() }
                val altAccent =
                    capabilities.alternateWordAccent?.takeIf {
                        it.isNotBlank() && !it.equals(primaryAccent, ignoreCase = true)
                    }
                val useAlt = altAccent != null
                rawSteps.add(
                    RawStep(
                        mode = PronunciationPlaybackMode.HUMAN_SLOW,
                        usesWholePhraseClip = false,
                        preferAlternateAccent = useAlt,
                        accentLabel = if (useAlt) altAccent else primaryAccent,
                        speakerLabel =
                            if (useAlt) {
                                capabilities.alternateWordSpeaker?.takeIf { it.isNotBlank() }
                                    ?: capabilities.anchorWordSpeaker?.takeIf { it.isNotBlank() }
                            } else {
                                capabilities.anchorWordSpeaker?.takeIf { it.isNotBlank() }
                            },
                    )
                )
            }

            appendStudioDecisions(rawSteps, capabilities, hasStitchedHumanWords)

            if (capabilities.hasNeuralTts) {
                rawSteps.add(
                    RawStep(
                        mode = PronunciationPlaybackMode.NEURAL_TTS_NORMAL,
                        usesWholePhraseClip = false,
                        preferAlternateAccent = false,
                        accentLabel = null,
                        speakerLabel = null,
                    )
                )
                rawSteps.add(
                    RawStep(
                        mode = PronunciationPlaybackMode.NEURAL_TTS_SLOW,
                        usesWholePhraseClip = false,
                        preferAlternateAccent = false,
                        accentLabel = null,
                        speakerLabel = null,
                    )
                )
            }

            val total = rawSteps.size
            return rawSteps.mapIndexed { idx, step ->
                PronunciationCycleDecision(
                    mode = step.mode,
                    stepIndex = idx,
                    totalSteps = total,
                    playbackRate = step.mode.playbackRate,
                    usesWholePhraseClip = step.usesWholePhraseClip,
                    preferAlternateAccent = step.preferAlternateAccent,
                    badgeKey = step.mode.badgeKey,
                    accentLabel = step.accentLabel,
                    speakerLabel = step.speakerLabel,
                )
            }
        }

        private fun appendStudioDecisions(
            rawSteps: MutableList<RawStep>,
            capabilities: PronunciationCapabilities,
            hasStitchedHumanWords: Boolean,
        ) {
            if (!capabilities.hasStudioPhrase && !meetsMixedWordCoverageThreshold(capabilities)) {
                return
            }
            val hasPureStudioWords =
                meetsWordCoverageThreshold(
                    total = capabilities.totalWordCount,
                    matched = capabilities.matchedStudioWordCount,
                    hasNeuralTts = capabilities.hasNeuralTts,
                )
            val shouldEmitStudio =
                capabilities.hasStudioPhrase ||
                    hasPureStudioWords ||
                    (!capabilities.hasHumanPhrase && !hasStitchedHumanWords)
            if (!shouldEmitStudio) return
            val usePhrase = capabilities.hasStudioPhrase
            val primaryAccent =
                (if (usePhrase) capabilities.studioPhraseAccent
                    else capabilities.studioWordAccent ?: capabilities.anchorWordAccent)
                    ?.takeIf { it.isNotBlank() }
            val primarySpeaker =
                (if (usePhrase) capabilities.studioPhraseSpeaker
                    else capabilities.studioWordSpeaker ?: capabilities.anchorWordSpeaker)
                    ?.takeIf { it.isNotBlank() }
            val altAccent =
                (if (usePhrase) capabilities.alternateStudioPhraseAccent
                    else capabilities.alternateStudioWordAccent ?: capabilities.alternateWordAccent)
                    ?.takeIf { it.isNotBlank() }
            val altSpeaker =
                (if (usePhrase) capabilities.alternateStudioPhraseSpeaker
                    else
                        capabilities.alternateStudioWordSpeaker
                            ?: capabilities.alternateWordSpeaker)
                    ?.takeIf { it.isNotBlank() }
            val hasDistinctAlt =
                (altAccent != null && !altAccent.equals(primaryAccent, ignoreCase = true)) ||
                    (altSpeaker != null && altSpeaker != primarySpeaker)
            rawSteps.add(
                RawStep(
                    mode = PronunciationPlaybackMode.STUDIO_VOICE_NORMAL,
                    usesWholePhraseClip = usePhrase,
                    preferAlternateAccent = false,
                    accentLabel = primaryAccent,
                    speakerLabel = primarySpeaker,
                )
            )
            rawSteps.add(
                RawStep(
                    mode = PronunciationPlaybackMode.STUDIO_VOICE_SLOW,
                    usesWholePhraseClip = usePhrase,
                    preferAlternateAccent = hasDistinctAlt,
                    accentLabel =
                        if (hasDistinctAlt) (altAccent ?: primaryAccent) else primaryAccent,
                    speakerLabel =
                        if (hasDistinctAlt) (altSpeaker ?: primarySpeaker) else primarySpeaker,
                )
            )
        }

        private data class RawStep(
            val mode: PronunciationPlaybackMode,
            val usesWholePhraseClip: Boolean,
            val preferAlternateAccent: Boolean,
            val accentLabel: String?,
            val speakerLabel: String?,
        )
    }
}
