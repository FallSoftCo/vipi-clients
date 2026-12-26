package co.fallsoft.vipi.immersion

import android.content.Context
import co.fallsoft.vipi.R
import co.fallsoft.vipi.pronunciation.PronunciationCapabilities
import co.fallsoft.vipi.pronunciation.PronunciationCycleDecision
import co.fallsoft.vipi.pronunciation.PronunciationPlaybackCyclePolicy
import co.fallsoft.vipi.pronunciation.PronunciationPlaybackMode
import co.fallsoft.vipi.speech.PcmNormalization
import co.fallsoft.vipi.speech.PcmWave

/*
 * HumanPronunciationBridge — Cohesion façade connecting `:core`'s `PronunciationPlaybackCyclePolicy`
 * and `immersion`'s `NativePronunciationStore` + `HumanSpeechStitcher` to `speech.SpeechPlayback`
 * without expanding `speech`'s subsystem dependency boundaries.
 */
internal data class HumanPlaybackDecision(
    val cycleDecision: PronunciationCycleDecision,
    val label: String,
    val playbackRate: Float,
    val isHumanMode: Boolean,
    val isRecordedMode: Boolean = isHumanMode,
)

internal data class HumanPieceRenderResult(
    val wave: PcmWave,
    val timedWords: List<TimedWord>,
    val accentCode: String?,
    val speakerName: String?,
    val humanWordCount: Int,
    val neuralFallbackCount: Int,
    val studioWordCount: Int = 0,
)

internal class HumanPronunciationBridge(
    private val store: PronunciationStoreInstance,
    private val decoder: OpusAudioDecoder = OggOpusDecoder,
    private val policy: PronunciationPlaybackCyclePolicy = PronunciationPlaybackCyclePolicy(),
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L },
    private val stage2PrefetchTimeoutMs: Long =
        PronunciationStoreInstance.STAGE2_PREFETCH_TIMEOUT_MS,
    wordRangeSplitter: ((String, String) -> List<IntRange>)? = null,
    maxUtteranceSamples: Int = HumanSpeechStitcher.MAX_UTTERANCE_SAMPLES,
) {
    private val stitcher =
        HumanSpeechStitcher(
            store = store,
            decoder = decoder,
            wordRangeSplitter = wordRangeSplitter,
            maxUtteranceSamples = maxUtteranceSamples,
        )
    private val policyLock = Any()

    constructor(
        context: Context,
        decoder: OpusAudioDecoder = OggOpusDecoder,
        policy: PronunciationPlaybackCyclePolicy = PronunciationPlaybackCyclePolicy(),
        clockMs: () -> Long = { System.nanoTime() / 1_000_000L },
        stage2PrefetchTimeoutMs: Long = PronunciationStoreInstance.STAGE2_PREFETCH_TIMEOUT_MS,
    ) : this(
        store = NativePronunciationStore.instance(context),
        decoder = decoder,
        policy = policy,
        clockMs = clockMs,
        stage2PrefetchTimeoutMs = stage2PrefetchTimeoutMs,
    )

    internal data class PlannedUtterance(
        val piecePlans: List<UtterancePronunciationPlan>,
        val capabilities: PronunciationCapabilities,
        val decision: HumanPlaybackDecision,
    )

    suspend fun planNextTap(
        context: Context,
        targetId: String,
        pieceTexts: List<String>,
        language: String,
        hasNeuralTts: Boolean = true,
        allowNetwork: Boolean = true,
        supportsHumanSlow: Boolean = true,
    ): PlannedUtterance? =
        planNextTapWithFormatter(
            targetId = targetId,
            pieceTexts = pieceTexts,
            language = language,
            hasNeuralTts = hasNeuralTts,
            allowNetwork = allowNetwork,
            supportsHumanSlow = supportsHumanSlow,
            labelFormatter = { decision -> formatModeLabel(context, decision) },
        )

    /** Pure decision helper for unit tests without Android [Context]. */
    suspend fun planNextTapWithFormatter(
        targetId: String,
        pieceTexts: List<String>,
        language: String,
        hasNeuralTts: Boolean = true,
        allowNetwork: Boolean = true,
        supportsHumanSlow: Boolean = true,
        labelFormatter: (PronunciationCycleDecision) -> String = ::formatDefaultModeLabel,
    ): PlannedUtterance? {
        val nonBlank = pieceTexts.filter { it.isNotBlank() }
        if (nonBlank.isEmpty()) return null
        if (allowNetwork) {
            store.prefetchMissingBuckets(
                language = language,
                texts = nonBlank,
                timeoutMs = stage2PrefetchTimeoutMs,
            )
        }
        val plans = nonBlank.map { text ->
            stitcher.planUtterance(
                text = text,
                language = language,
                hasNeuralTts = hasNeuralTts,
                allowNetwork = false,
            )
        }
        val caps = aggregateCapabilities(plans, hasNeuralTts)
        val rawDecision =
            synchronized(policyLock) {
                policy.nextDecision(targetId = targetId, capabilities = caps, nowMs = clockMs())
            } ?: return null
        val decision =
            resolvePlaybackSpeedSupport(
                decision = rawDecision,
                supportsHumanSlow = supportsHumanSlow,
                hasNeuralTts = hasNeuralTts,
            )
        return PlannedUtterance(
            piecePlans = plans,
            capabilities = caps,
            decision =
                HumanPlaybackDecision(
                    cycleDecision = decision,
                    label = labelFormatter(decision),
                    playbackRate = decision.playbackRate.toFloat(),
                    isHumanMode = isHumanMode(decision.mode),
                    isRecordedMode = isRecordedMode(decision.mode),
                ),
        )
    }

    suspend fun synthesizePiece(
        plan: UtterancePronunciationPlan,
        decision: HumanPlaybackDecision,
        renderNeuralFallbackWave: suspend (wordText: String, language: String) -> PcmWave? =
            { _, _ ->
                null
            },
    ): HumanPieceRenderResult? {
        if (!decision.isRecordedMode) return null
        val stitched =
            stitcher.synthesize(
                plan = plan,
                decision = decision.cycleDecision,
                neuralWordFallback = { wordText, lang ->
                    val wave = renderNeuralFallbackWave(wordText, lang) ?: return@synthesize null
                    val normalized =
                        if (
                            wave.sampleRate == HumanSpeechStitcher.SAMPLE_RATE && wave.channels == 1
                        ) {
                            wave
                        } else {
                            PcmNormalization.normalize(wave)
                        }
                    OggOpusDecoder.pcm16BytesToShorts(normalized.samples)
                },
            ) ?: return null
        return HumanPieceRenderResult(
            wave = stitched.wave,
            timedWords = stitched.timedWords,
            accentCode = stitched.accentCode,
            speakerName = stitched.speakerName,
            humanWordCount = stitched.humanWordCount,
            neuralFallbackCount = stitched.neuralFallbackCount,
            studioWordCount = stitched.studioWordCount,
        )
    }

    fun onPlaybackEnded(targetId: String) {
        synchronized(policyLock) { policy.onPlaybackEnded(targetId, clockMs()) }
    }

    fun reset() {
        synchronized(policyLock) { policy.reset() }
    }

    companion object {
        fun isHumanMode(mode: PronunciationPlaybackMode): Boolean =
            when (mode) {
                PronunciationPlaybackMode.HUMAN_PHRASE_NORMAL,
                PronunciationPlaybackMode.HUMAN_WORDS_NORMAL,
                PronunciationPlaybackMode.HUMAN_SLOW -> true
                PronunciationPlaybackMode.STUDIO_VOICE_NORMAL,
                PronunciationPlaybackMode.STUDIO_VOICE_SLOW,
                PronunciationPlaybackMode.NEURAL_TTS_NORMAL,
                PronunciationPlaybackMode.NEURAL_TTS_SLOW -> false
            }

        fun isStudioMode(mode: PronunciationPlaybackMode): Boolean =
            mode == PronunciationPlaybackMode.STUDIO_VOICE_NORMAL ||
                mode == PronunciationPlaybackMode.STUDIO_VOICE_SLOW

        fun isRecordedMode(mode: PronunciationPlaybackMode): Boolean =
            isHumanMode(mode) || isStudioMode(mode)

        /**
         * When a device's `AudioTrack.setPlaybackParams(0.78f)` is unsupported, never silently play
         * `1.0x` audio labeled `"Human · Slow"` or `"Studio Voice · Slow"`. Fall back cleanly to
         * `NEURAL_TTS_SLOW` when offline Neural TTS is available, or downgrade honestly to
         * normal-speed recorded mode when running without TTS.
         */
        fun resolvePlaybackSpeedSupport(
            decision: PronunciationCycleDecision,
            supportsHumanSlow: Boolean,
            hasNeuralTts: Boolean,
        ): PronunciationCycleDecision {
            val isSlowRecorded =
                decision.mode == PronunciationPlaybackMode.HUMAN_SLOW ||
                    decision.mode == PronunciationPlaybackMode.STUDIO_VOICE_SLOW
            if (supportsHumanSlow || !isSlowRecorded) {
                return decision
            }
            return if (hasNeuralTts) {
                decision.copy(
                    mode = PronunciationPlaybackMode.NEURAL_TTS_SLOW,
                    playbackRate = PronunciationPlaybackMode.NEURAL_TTS_SLOW.playbackRate,
                    usesWholePhraseClip = false,
                    preferAlternateAccent = false,
                    badgeKey = PronunciationPlaybackMode.NEURAL_TTS_SLOW.badgeKey,
                    accentLabel = null,
                    speakerLabel = null,
                )
            } else {
                val normalMode =
                    when {
                        decision.mode == PronunciationPlaybackMode.STUDIO_VOICE_SLOW ->
                            PronunciationPlaybackMode.STUDIO_VOICE_NORMAL
                        decision.usesWholePhraseClip ->
                            PronunciationPlaybackMode.HUMAN_PHRASE_NORMAL
                        else -> PronunciationPlaybackMode.HUMAN_WORDS_NORMAL
                    }
                decision.copy(
                    mode = normalMode,
                    playbackRate = normalMode.playbackRate,
                    badgeKey = normalMode.badgeKey,
                )
            }
        }

        /**
         * Returns `true` only when [accent] includes an explicit regional subtag (e.g. `es-MX`,
         * `pt-BR`), hiding redundant generic language tags like `"es"` so the badge displays
         * cleanly as `"Human"`.
         */
        internal fun isRegionalAccentTag(accent: String?): Boolean {
            val trimmed = accent?.trim().orEmpty()
            if (trimmed.isEmpty()) return false
            val parts = trimmed.split('-', '_')
            return parts.size >= 2 && parts[0].isNotBlank() && parts[1].isNotBlank()
        }

        fun formatModeLabel(context: Context, decision: PronunciationCycleDecision): String {
            val accent = decision.accentLabel?.trim()?.takeIf(::isRegionalAccentTag)
            return when (decision.mode) {
                PronunciationPlaybackMode.HUMAN_PHRASE_NORMAL,
                PronunciationPlaybackMode.HUMAN_WORDS_NORMAL ->
                    if (accent != null) {
                        context.getString(R.string.pronunciation_mode_human_accent, accent)
                    } else {
                        context.getString(R.string.pronunciation_mode_human)
                    }
                PronunciationPlaybackMode.HUMAN_SLOW ->
                    if (decision.preferAlternateAccent && accent != null) {
                        context.getString(R.string.pronunciation_mode_human_slow_accent, accent)
                    } else {
                        context.getString(R.string.pronunciation_mode_human_slow)
                    }
                PronunciationPlaybackMode.STUDIO_VOICE_NORMAL ->
                    if (accent != null) {
                        context.getString(R.string.pronunciation_mode_studio_accent, accent)
                    } else {
                        context.getString(R.string.pronunciation_mode_studio)
                    }
                PronunciationPlaybackMode.STUDIO_VOICE_SLOW ->
                    if (decision.preferAlternateAccent && accent != null) {
                        context.getString(R.string.pronunciation_mode_studio_slow_accent, accent)
                    } else {
                        context.getString(R.string.pronunciation_mode_studio_slow)
                    }
                PronunciationPlaybackMode.NEURAL_TTS_NORMAL ->
                    context.getString(R.string.pronunciation_mode_neural)
                PronunciationPlaybackMode.NEURAL_TTS_SLOW ->
                    context.getString(R.string.pronunciation_mode_neural_slow)
            }
        }

        /**
         * Returns the honest badge label reflecting the exact audio sources actually rendered
         * (`Human`, `Studio Voice`, or `Human + Studio`) — never labeling Studio Voice as Human.
         */
        fun formatRenderedLabel(
            context: Context,
            decision: PronunciationCycleDecision,
            humanWordCount: Int,
            studioWordCount: Int,
        ): String {
            val slow =
                decision.mode == PronunciationPlaybackMode.HUMAN_SLOW ||
                    decision.mode == PronunciationPlaybackMode.STUDIO_VOICE_SLOW
            val accent = decision.accentLabel?.trim()?.takeIf(::isRegionalAccentTag)
            return when {
                humanWordCount > 0 && studioWordCount > 0 ->
                    context.getString(
                        if (slow) R.string.pronunciation_mode_mixed_slow
                        else R.string.pronunciation_mode_mixed
                    )
                studioWordCount > 0 ->
                    when {
                        slow && decision.preferAlternateAccent && accent != null ->
                            context.getString(
                                R.string.pronunciation_mode_studio_slow_accent,
                                accent,
                            )
                        slow -> context.getString(R.string.pronunciation_mode_studio_slow)
                        accent != null ->
                            context.getString(R.string.pronunciation_mode_studio_accent, accent)
                        else -> context.getString(R.string.pronunciation_mode_studio)
                    }
                else -> formatModeLabel(context, decision)
            }
        }

        fun formatDefaultModeLabel(decision: PronunciationCycleDecision): String {
            val accent = decision.accentLabel?.trim()?.takeIf(::isRegionalAccentTag)
            return when (decision.mode) {
                PronunciationPlaybackMode.HUMAN_PHRASE_NORMAL,
                PronunciationPlaybackMode.HUMAN_WORDS_NORMAL ->
                    if (accent != null) "Human · $accent" else "Human"
                PronunciationPlaybackMode.HUMAN_SLOW ->
                    if (decision.preferAlternateAccent && accent != null) {
                        "Human · Slow · $accent"
                    } else {
                        "Human · Slow"
                    }
                PronunciationPlaybackMode.STUDIO_VOICE_NORMAL ->
                    if (accent != null) "Studio Voice · $accent" else "Studio Voice"
                PronunciationPlaybackMode.STUDIO_VOICE_SLOW ->
                    if (decision.preferAlternateAccent && accent != null) {
                        "Studio Voice · Slow · $accent"
                    } else {
                        "Studio Voice · Slow"
                    }
                PronunciationPlaybackMode.NEURAL_TTS_NORMAL -> "Neural"
                PronunciationPlaybackMode.NEURAL_TTS_SLOW -> "Neural · Slow"
            }
        }

        internal fun aggregateCapabilities(
            plans: List<UtterancePronunciationPlan>,
            hasNeuralTts: Boolean,
        ): PronunciationCapabilities {
            if (plans.isEmpty()) return PronunciationCapabilities(hasNeuralTts = hasNeuralTts)
            if (plans.size == 1) return plans[0].capabilities
            val totalWords = plans.sumOf { it.capabilities.totalWordCount }
            val matchedWords = plans.sumOf { it.capabilities.matchedHumanWordCount }
            val matchedStudio = plans.sumOf { it.capabilities.matchedStudioWordCount }
            val matchedMixed = plans.sumOf { it.capabilities.matchedMixedWordCount }
            val firstWordAccent = plans.firstNotNullOfOrNull { it.capabilities.anchorWordAccent }
            val firstWordSpeaker = plans.firstNotNullOfOrNull { it.capabilities.anchorWordSpeaker }
            val altWordAccent = plans.firstNotNullOfOrNull { it.capabilities.alternateWordAccent }
            val altWordSpeaker = plans.firstNotNullOfOrNull { it.capabilities.alternateWordSpeaker }
            val studioAccent = plans.firstNotNullOfOrNull {
                it.capabilities.studioWordAccent ?: it.capabilities.studioPhraseAccent
            }
            val studioSpeaker = plans.firstNotNullOfOrNull {
                it.capabilities.studioWordSpeaker ?: it.capabilities.studioPhraseSpeaker
            }
            val altStudioAccent = plans.firstNotNullOfOrNull {
                it.capabilities.alternateStudioWordAccent
                    ?: it.capabilities.alternateStudioPhraseAccent
            }
            val altStudioSpeaker = plans.firstNotNullOfOrNull {
                it.capabilities.alternateStudioWordSpeaker
                    ?: it.capabilities.alternateStudioPhraseSpeaker
            }
            return PronunciationCapabilities(
                hasHumanPhrase = false,
                totalWordCount = totalWords,
                matchedHumanWordCount = matchedWords,
                anchorWordAccent = firstWordAccent,
                anchorWordSpeaker = firstWordSpeaker,
                alternateWordAccent = altWordAccent,
                alternateWordSpeaker = altWordSpeaker,
                hasNeuralTts = hasNeuralTts,
                hasStudioPhrase = false,
                matchedStudioWordCount = matchedStudio,
                matchedMixedWordCount = matchedMixed,
                studioWordAccent = studioAccent,
                studioWordSpeaker = studioSpeaker,
                alternateStudioWordAccent = altStudioAccent,
                alternateStudioWordSpeaker = altStudioSpeaker,
            )
        }
    }
}
