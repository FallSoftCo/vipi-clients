package co.fallsoft.vipi.immersion

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class NativeCandidateResult(
    val token: IncrementalWords.Token,
    val translated: String,
)

internal const val MAX_GATE3_CANDIDATE_REJECTIONS = 6

/**
 * Evaluates unfamiliar native-script [candidates] with lazy Gate 3 dual-translation context
 * attestation. Verifies readiness once before probing, computes the full-sentence translation at
 * most once (only when [mayIntroduce] is true, at least one candidate survives pre-checks, and
 * [distinctTokenCount] >= 2), and caps rejected Gate 3 probes at [maxGate3Rejections] so idiomatic
 * long messages abstain quickly.
 */
internal data class NativeCandidateConfig(
    val id: String,
    val text: String,
    val target: String,
    val distinctTokenCount: Int,
    val candidates: List<IncrementalWords.Token>,
    val mayIntroduce: Boolean,
    val maxGate3Rejections: Int = MAX_GATE3_CANDIDATE_REJECTIONS,
    val nowMs: Long = System.currentTimeMillis(),
)

internal data class NativeCandidateHooks(
    val shouldSkipCandidate: suspend (IncrementalWords.Token) -> Boolean = { false },
    val ensureReady: suspend () -> Unit = {},
    val onTranslating: () -> Unit = {},
    val translateFullSentence: suspend () -> String,
    val translateWordInContext: suspend (String) -> String,
    val normalizeForInput: (String) -> String,
    val encounterFor: (IncrementalWords.Token) -> VocabEncounter? = { null },
    val isAcceptedReading: suspend (IncrementalWords.Token, String) -> Boolean = { _, _ -> true },
)

internal suspend fun selectAttestedNativeCandidate(
    id: String,
    text: String,
    target: String,
    distinctTokenCount: Int,
    candidates: List<IncrementalWords.Token>,
    mayIntroduce: Boolean,
    shouldSkipCandidate: suspend (IncrementalWords.Token) -> Boolean = { false },
    ensureReady: suspend () -> Unit = {},
    onTranslating: () -> Unit = {},
    translateFullSentence: suspend () -> String,
    translateWordInContext: suspend (String) -> String,
    normalizeForInput: (String) -> String,
    maxGate3Rejections: Int = MAX_GATE3_CANDIDATE_REJECTIONS,
    encounterFor: (IncrementalWords.Token) -> VocabEncounter? = { null },
    nowMs: Long = System.currentTimeMillis(),
): NativeCandidateResult? =
    selectAttestedNativeCandidate(
        NativeCandidateConfig(
            id,
            text,
            target,
            distinctTokenCount,
            candidates,
            mayIntroduce,
            maxGate3Rejections,
            nowMs,
        ),
        NativeCandidateHooks(
            shouldSkipCandidate,
            ensureReady,
            onTranslating,
            translateFullSentence,
            translateWordInContext,
            normalizeForInput,
            encounterFor,
        ),
    )

internal suspend fun selectAttestedNativeCandidate(
    config: NativeCandidateConfig,
    hooks: NativeCandidateHooks,
): NativeCandidateResult? {
    val id = config.id
    val text = config.text
    val target = config.target
    val distinctTokenCount = config.distinctTokenCount
    val candidates = config.candidates
    val mayIntroduce = config.mayIntroduce
    val maxGate3Rejections = config.maxGate3Rejections
    val nowMs = config.nowMs
    val shouldSkipCandidate = hooks.shouldSkipCandidate
    val ensureReady = hooks.ensureReady
    val onTranslating = hooks.onTranslating
    val translateFullSentence = hooks.translateFullSentence
    val translateWordInContext = hooks.translateWordInContext
    val normalizeForInput = hooks.normalizeForInput
    val encounterFor = hooks.encounterFor
    val isAcceptedReading = hooks.isAcceptedReading
    if (!mayIntroduce || candidates.isEmpty()) return null
    val start = IncrementalWords.candidateStart(id, candidates.size)
    val orderedCandidates =
        SpacedExposureScorer.prioritizeCandidates(
            candidates = candidates,
            nowMs = nowMs,
            baseStartIndex = start,
            encounterFor = encounterFor,
        )
    var readinessChecked = false
    var fullSentenceComputed = false
    var fullSentenceTarget: String? = null
    var gate3Rejections = 0
    for (token in orderedCandidates) {
        if (shouldSkipCandidate(token)) continue
        if (!readinessChecked) {
            ensureReady()
            readinessChecked = true
        }
        onTranslating()
        if (!fullSentenceComputed && distinctTokenCount >= 2) {
            fullSentenceComputed = true
            fullSentenceTarget =
                try {
                    translateFullSentence().trim().takeIf {
                        TranslationIntegrityGuard.shouldEnforceContextAttestation(text, it)
                    }
                } catch (_: TimeoutCancellationException) {
                    currentCoroutineContext().ensureActive()
                    null
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
            currentCoroutineContext().ensureActive()
        }
        val rawTranslated = translateWordInContext(token.text).trim()
        currentCoroutineContext().ensureActive()
        val translated =
            TranslationIntegrityGuard.stripRedundantLeadingArticle(
                text.substring(0, token.start),
                rawTranslated,
                target,
            )
        require(translated.toByteArray(Charsets.UTF_8).size <= 2_097_152) {
            "Word equivalent exceeds record capacity"
        }
        if (translated.isBlank() || normalizeForInput(translated) == token.key) continue
        // Gate 3: Dual-Translation Context Attestation — reject wrong polysemous standalone senses
        // (e.g., "prompt" -> "rapide" when the sentence translates it as "invite").
        if (
            fullSentenceTarget != null &&
                !TranslationIntegrityGuard.isContextuallyAttested(
                    translated,
                    fullSentenceTarget,
                    target,
                )
        ) {
            gate3Rejections++
            if (gate3Rejections >= maxGate3Rejections) return null
            continue
        }
        if (!isAcceptedReading(token, translated)) continue
        return NativeCandidateResult(token, translated)
    }
    return null
}
