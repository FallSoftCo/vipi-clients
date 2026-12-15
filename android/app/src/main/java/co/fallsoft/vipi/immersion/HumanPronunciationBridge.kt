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
)

internal data class HumanPieceRenderResult(
    val wave: PcmWave,
    val timedWords: List<TimedWord>,
    val accentCode: String?,
    val speakerName: String?,
    val humanWordCount: Int,
    val neuralFallbackCount: Int,
)

internal class HumanPronunciationBridge(
    private val store: PronunciationStoreInstance,
    private val decoder: OpusAudioDecoder = OggOpusDecoder,
    private val policy: PronunciationPlaybackCyclePolicy = PronunciationPlaybackCyclePolicy(),
    private val clockMs: () -> Long = { System.nanoTime() / 1_000_000L },
) {
    private val stitcher = HumanSpeechStitcher(store = store, decoder = decoder)

    constructor(
        context: Context,
        decoder: OpusAudioDecoder = OggOpusDecoder,
        policy: PronunciationPlaybackCyclePolicy = PronunciationPlaybackCyclePolicy(),
        clockMs: () -> Long = { System.nanoTime() / 1_000_000L },
    ) : this(
        store = NativePronunciationStore.instance(context),
        decoder = decoder,
        policy = policy,
        clockMs = clockMs,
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
    ): PlannedUtterance? {
        val nonBlank = pieceTexts.filter { it.isNotBlank() }
        if (nonBlank.isEmpty()) return null
        val plans = nonBlank.map { text ->
            stitcher.planUtterance(
                text = text,
                language = language,
                hasNeuralTts = hasNeuralTts,
                allowNetwork = allowNetwork,
            )
        }
        val caps = aggregateCapabilities(plans, hasNeuralTts)
        val decision =
            policy.nextDecision(targetId = targetId, capabilities = caps, nowMs = clockMs())
                ?: return null
        val humanMode = isHumanMode(decision.mode)
        val label = formatModeLabel(context, decision)
        return PlannedUtterance(
            piecePlans = plans,
            capabilities = caps,
            decision =
                HumanPlaybackDecision(
                    cycleDecision = decision,
                    label = label,
                    playbackRate = decision.playbackRate.toFloat(),
                    isHumanMode = humanMode,
                ),
        )
    }

    /** Pure decision helper for unit tests without Android [Context]. */
    suspend fun planNextTapWithFormatter(
        targetId: String,
        pieceTexts: List<String>,
        language: String,
        hasNeuralTts: Boolean = true,
        allowNetwork: Boolean = true,
        labelFormatter: (PronunciationCycleDecision) -> String = ::formatDefaultModeLabel,
    ): PlannedUtterance? {
        val nonBlank = pieceTexts.filter { it.isNotBlank() }
        if (nonBlank.isEmpty()) return null
        val plans = nonBlank.map { text ->
            stitcher.planUtterance(
                text = text,
                language = language,
                hasNeuralTts = hasNeuralTts,
                allowNetwork = allowNetwork,
            )
        }
        val caps = aggregateCapabilities(plans, hasNeuralTts)
        val decision =
            policy.nextDecision(targetId = targetId, capabilities = caps, nowMs = clockMs())
                ?: return null
        return PlannedUtterance(
            piecePlans = plans,
            capabilities = caps,
            decision =
                HumanPlaybackDecision(
                    cycleDecision = decision,
                    label = labelFormatter(decision),
                    playbackRate = decision.playbackRate.toFloat(),
                    isHumanMode = isHumanMode(decision.mode),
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
        if (!decision.isHumanMode) return null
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
        )
    }

    fun onPlaybackEnded(targetId: String) {
        policy.onPlaybackEnded(targetId, clockMs())
    }

    fun reset() {
        policy.reset()
    }

    companion object {
        fun isHumanMode(mode: PronunciationPlaybackMode): Boolean =
            when (mode) {
                PronunciationPlaybackMode.HUMAN_PHRASE_NORMAL,
                PronunciationPlaybackMode.HUMAN_WORDS_NORMAL,
                PronunciationPlaybackMode.HUMAN_SLOW -> true
                PronunciationPlaybackMode.NEURAL_TTS_NORMAL,
                PronunciationPlaybackMode.NEURAL_TTS_SLOW -> false
            }

        fun formatModeLabel(context: Context, decision: PronunciationCycleDecision): String {
            val accent = decision.accentLabel?.takeIf { it.isNotBlank() }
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
                PronunciationPlaybackMode.NEURAL_TTS_NORMAL ->
                    context.getString(R.string.pronunciation_mode_neural)
                PronunciationPlaybackMode.NEURAL_TTS_SLOW ->
                    context.getString(R.string.pronunciation_mode_neural_slow)
            }
        }

        fun formatDefaultModeLabel(decision: PronunciationCycleDecision): String {
            val accent = decision.accentLabel?.takeIf { it.isNotBlank() }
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
            val firstWordAccent = plans.firstNotNullOfOrNull { it.capabilities.anchorWordAccent }
            val firstWordSpeaker = plans.firstNotNullOfOrNull { it.capabilities.anchorWordSpeaker }
            val altWordAccent = plans.firstNotNullOfOrNull { it.capabilities.alternateWordAccent }
            val altWordSpeaker = plans.firstNotNullOfOrNull { it.capabilities.alternateWordSpeaker }
            return PronunciationCapabilities(
                hasHumanPhrase = false,
                totalWordCount = totalWords,
                matchedHumanWordCount = matchedWords,
                anchorWordAccent = firstWordAccent,
                anchorWordSpeaker = firstWordSpeaker,
                alternateWordAccent = altWordAccent,
                alternateWordSpeaker = altWordSpeaker,
                hasNeuralTts = hasNeuralTts,
            )
        }
    }
}
