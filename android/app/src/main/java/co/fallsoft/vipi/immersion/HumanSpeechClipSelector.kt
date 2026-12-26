package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.pronunciation.PhraseStitchSegment
import co.fallsoft.vipi.pronunciation.PronunciationCapabilities
import co.fallsoft.vipi.pronunciation.PronunciationCycleDecision
import co.fallsoft.vipi.pronunciation.PronunciationPlaybackMode
import co.fallsoft.vipi.pronunciation.PronunciationTextNormalizer
import co.fallsoft.vipi.pronunciation.PronunciationWordSpan
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Pure speaker-scoring, capability-building, clip-ranking, timing-interpolation, duration
 * plausibility, and neural-bridge conditioning helpers for [HumanSpeechStitcher].
 */
internal object HumanSpeechClipSelector {

    internal data class SpeakerScore(
        val key: String,
        val speakerName: String,
        val accentCode: String,
        val coverageCount: Int,
        val anchorCount: Int,
        val studioCount: Int,
    )

    internal data class StitchedAnchor(
        val preferStudio: Boolean,
        val speaker: String?,
        val accent: String?,
        val f0: Int?,
    )

    fun buildCapabilities(
        text: String,
        phraseTerm: ResolvedPronunciationTerm?,
        spans: List<PronunciationWordSpan>,
        spanResolutions: List<ResolvedSpanAudio>,
        studioSubPhraseSegments: List<PhraseStitchSegment>,
        studioSubPhraseTerms: Map<String, ResolvedPronunciationTerm>,
        hasNeuralTts: Boolean,
    ): Triple<PronunciationCapabilities, String?, String?> {
        val totalWords = spans.size
        val humanPhraseClips = phraseTerm?.clips?.filter { !it.isStudioVoice }.orEmpty()
        val studioPhraseClips = phraseTerm?.clips?.filter { it.isStudioVoice }.orEmpty()
        val primaryPhraseClip = selectBestClip(humanPhraseClips, null, null, null, text)
        val altPhraseClip = primaryPhraseClip?.let { primary ->
            selectAlternateAccentClip(humanPhraseClips, primary.clip.accentCode, text)
        }
        val primaryStudioPhraseClip = selectBestClip(studioPhraseClips, null, null, null, text)
        val altStudioPhraseClip = primaryStudioPhraseClip?.let { primary ->
            selectAlternateStudioClip(studioPhraseClips, primary, text)
        }

        val scoringTerms =
            spanResolutions.flatMap { resolution ->
                when (resolution) {
                    is ResolvedSpanAudio.Exact -> listOf(resolution.term)
                    is ResolvedSpanAudio.CompoundParts -> resolution.terms
                    ResolvedSpanAudio.Missing -> emptyList()
                }
            } + studioSubPhraseTerms.values

        val speakerScores = scoreSpeakersAcrossWords(scoringTerms, studioOnly = false)
        val primaryAnchor = speakerScores.firstOrNull()
        val alternateAnchor = primaryAnchor?.let { primary ->
            speakerScores.firstOrNull { candidate ->
                candidate.accentCode.isNotBlank() &&
                    !candidate.accentCode.equals(primary.accentCode, ignoreCase = true)
            }
        }
        val studioScores = scoreSpeakersAcrossWords(scoringTerms, studioOnly = true)
        val primaryStudioAnchor = studioScores.firstOrNull()
        val alternateStudioAnchor = primaryStudioAnchor?.let { primary ->
            studioScores.firstOrNull { candidate ->
                candidate.accentCode.isNotBlank() &&
                    !candidate.accentCode.equals(primary.accentCode, ignoreCase = true)
            }
                ?: studioScores.firstOrNull { candidate ->
                    candidate.speakerName != primary.speakerName
                }
        }

        val subPhraseCovered = HashSet<Int>()
        if (
            primaryStudioPhraseClip != null &&
                spans.size >= PronunciationTextNormalizer.MIN_STUDIO_PHRASE_WORDS
        ) {
            subPhraseCovered.addAll(spans.indices)
        } else {
            for (seg in studioSubPhraseSegments) {
                if (seg is PhraseStitchSegment.Phrase) {
                    for (idx in seg.startSpanIndex until seg.endSpanIndexExclusive) {
                        subPhraseCovered.add(idx)
                    }
                }
            }
        }

        val matchedHumanCount = matchingSpanIndices(spans, spanResolutions, studioOnly = false).size
        val matchedStudioIndices = matchingSpanIndices(spans, spanResolutions, studioOnly = true)
        val matchedMixedIndices =
            spanResolutions.indices.filterTo(HashSet()) {
                spanResolutions[it] !is ResolvedSpanAudio.Missing
            }
        val matchedStudioCount = (matchedStudioIndices + subPhraseCovered).size
        val matchedMixedCount = (matchedMixedIndices + subPhraseCovered).size

        val caps =
            PronunciationCapabilities(
                hasHumanPhrase = primaryPhraseClip != null,
                humanPhraseAccent = primaryPhraseClip?.clip?.accentCode?.ifBlank { null },
                humanPhraseSpeaker = primaryPhraseClip?.speaker?.name?.ifBlank { null },
                alternatePhraseAccent = altPhraseClip?.clip?.accentCode?.ifBlank { null },
                alternatePhraseSpeaker = altPhraseClip?.speaker?.name?.ifBlank { null },
                totalWordCount = totalWords,
                matchedHumanWordCount = matchedHumanCount,
                anchorWordAccent = primaryAnchor?.accentCode?.ifBlank { null },
                anchorWordSpeaker = primaryAnchor?.speakerName?.ifBlank { null },
                alternateWordAccent = alternateAnchor?.accentCode?.ifBlank { null },
                alternateWordSpeaker = alternateAnchor?.speakerName?.ifBlank { null },
                hasNeuralTts = hasNeuralTts,
                hasStudioPhrase = primaryStudioPhraseClip != null,
                studioPhraseAccent = primaryStudioPhraseClip?.clip?.accentCode?.ifBlank { null },
                studioPhraseSpeaker = primaryStudioPhraseClip?.speaker?.name?.ifBlank { null },
                alternateStudioPhraseAccent =
                    altStudioPhraseClip?.clip?.accentCode?.ifBlank { null },
                alternateStudioPhraseSpeaker = altStudioPhraseClip?.speaker?.name?.ifBlank { null },
                matchedStudioWordCount = matchedStudioCount,
                matchedMixedWordCount = matchedMixedCount,
                studioWordAccent =
                    primaryStudioAnchor?.accentCode?.ifBlank { null }
                        ?: primaryStudioPhraseClip?.clip?.accentCode?.ifBlank { null },
                studioWordSpeaker =
                    primaryStudioAnchor?.speakerName?.ifBlank { null }
                        ?: primaryStudioPhraseClip?.speaker?.name?.ifBlank { null },
                alternateStudioWordAccent =
                    alternateStudioAnchor?.accentCode?.ifBlank { null }
                        ?: altStudioPhraseClip?.clip?.accentCode?.ifBlank { null },
                alternateStudioWordSpeaker =
                    alternateStudioAnchor?.speakerName?.ifBlank { null }
                        ?: altStudioPhraseClip?.speaker?.name?.ifBlank { null },
            )
        return Triple(caps, primaryAnchor?.key, alternateAnchor?.key)
    }

    private fun matchingSpanIndices(
        spans: List<PronunciationWordSpan>,
        spanResolutions: List<ResolvedSpanAudio>,
        studioOnly: Boolean,
    ): Set<Int> {
        val out = HashSet<Int>()
        for (idx in spanResolutions.indices) {
            val matched =
                when (val res = spanResolutions[idx]) {
                    is ResolvedSpanAudio.Exact -> {
                        val token = spans.getOrNull(idx)?.token ?: res.term.term.canonicalKey
                        res.term.clips.any {
                            it.isStudioVoice == studioOnly &&
                                isClipSpeechDurationPlausible(
                                    token,
                                    it.clip.vadStartMs,
                                    it.clip.vadEndMs,
                                )
                        }
                    }
                    is ResolvedSpanAudio.CompoundParts ->
                        res.terms.all { t ->
                            t.clips.any {
                                it.isStudioVoice == studioOnly &&
                                    isClipSpeechDurationPlausible(
                                        t.term.canonicalKey,
                                        it.clip.vadStartMs,
                                        it.clip.vadEndMs,
                                    )
                            }
                        }
                    ResolvedSpanAudio.Missing -> false
                }
            if (matched) out.add(idx)
        }
        return out
    }

    fun resolveStitchedAnchor(
        plan: UtterancePronunciationPlan,
        decision: PronunciationCycleDecision,
    ): StitchedAnchor {
        val preferStudio =
            decision.mode == PronunciationPlaybackMode.STUDIO_VOICE_NORMAL ||
                decision.mode == PronunciationPlaybackMode.STUDIO_VOICE_SLOW
        val desiredHumanKey =
            if (decision.preferAlternateAccent && plan.alternateAnchorSpeakerKey != null) {
                plan.alternateAnchorSpeakerKey
            } else {
                plan.primaryAnchorSpeakerKey
            }
        val humanParts = desiredHumanKey?.split('|')
        val speaker =
            if (preferStudio) {
                decision.speakerLabel
                    ?: plan.capabilities.studioWordSpeaker
                    ?: humanParts?.getOrNull(0)
            } else {
                humanParts?.getOrNull(0)
            }
        val accent =
            if (preferStudio) {
                decision.accentLabel
                    ?: plan.capabilities.studioWordAccent
                    ?: humanParts?.getOrNull(1)
            } else {
                humanParts?.getOrNull(1)
            }
        val anchorF0 =
            plan.spanResolutions
                .asSequence()
                .flatMap { res ->
                    when (res) {
                        is ResolvedSpanAudio.Exact -> sequenceOf(res.term)
                        is ResolvedSpanAudio.CompoundParts -> res.terms.asSequence()
                        ResolvedSpanAudio.Missing -> emptySequence()
                    }
                }
                .flatMap { it.clips.asSequence() }
                .firstOrNull {
                    it.speaker.name == speaker &&
                        it.clip.accentCode.equals(accent, ignoreCase = true)
                }
                ?.clip
                ?.f0MedianHz
                ?.takeIf { it > 0 }
        return StitchedAnchor(preferStudio, speaker, accent, anchorF0)
    }

    fun buildProportionalTimedWords(
        spans: List<PronunciationWordSpan>,
        baseFrameOffset: Int,
        trimmed: HumanSpeechDsp.VadTrimResult,
        chosen: ResolvedPronunciationClip,
    ): List<TimedWord> {
        val vadStartFrames =
            (HumanSpeechDsp.msToSamples(chosen.clip.vadStartMs) - trimmed.startSample).coerceIn(
                0,
                maxOf(0, trimmed.pcm.size - 1),
            )
        val vadEndFrames =
            if (chosen.clip.vadEndMs > chosen.clip.vadStartMs) {
                (HumanSpeechDsp.msToSamples(chosen.clip.vadEndMs) - trimmed.startSample).coerceIn(
                    vadStartFrames + 1,
                    trimmed.pcm.size,
                )
            } else {
                trimmed.pcm.size
            }
        val activeFrames = (vadEndFrames - vadStartFrames).coerceAtLeast(1)
        val weights = spans.map { maxOf(1, it.token.length) + 1 }
        val totalWeight = weights.sum().toDouble()
        var cumulative = 0.0
        val chosenIsStudio = chosen.isStudioVoice
        return spans.mapIndexed { idx, span ->
            val startFrame =
                baseFrameOffset +
                    vadStartFrames +
                    ((cumulative / totalWeight) * activeFrames).roundToInt()
            cumulative += weights[idx]
            val endFrame =
                (baseFrameOffset +
                        vadStartFrames +
                        ((cumulative / totalWeight) * activeFrames).roundToInt())
                    .coerceIn(startFrame + 1, baseFrameOffset + vadEndFrames)
            TimedWord(
                token = span.token,
                canonicalKey = span.canonicalKey,
                startUtf16 = span.startUtf16,
                endUtf16 = span.endUtf16,
                startFrame = startFrame,
                endFrame = endFrame,
                isHuman = !chosenIsStudio,
                speakerName = chosen.speaker.name,
                accentCode = chosen.clip.accentCode.ifBlank { null },
            )
        }
    }

    fun scoreSpeakersAcrossWords(
        wordTerms: List<ResolvedPronunciationTerm?>,
        studioOnly: Boolean = false,
    ): List<SpeakerScore> {
        val counts = HashMap<String, Int>()
        val anchors = HashMap<String, Int>()
        val studios = HashMap<String, Int>()
        val names = HashMap<String, String>()
        val accents = HashMap<String, String>()

        for (term in wordTerms) {
            if (term == null) continue
            val seenInWord = HashSet<String>()
            for (clip in term.clips) {
                if (studioOnly && !clip.isStudioVoice) continue
                if (!studioOnly && clip.isStudioVoice) continue
                val key = "${clip.speaker.name}|${clip.clip.accentCode}"
                names[key] = clip.speaker.name
                accents[key] = clip.clip.accentCode
                if (seenInWord.add(key)) {
                    counts[key] = (counts[key] ?: 0) + 1
                }
                if (clip.clip.isAnchor) {
                    anchors[key] = (anchors[key] ?: 0) + 1
                }
                if (clip.clip.isStudio) {
                    studios[key] = (studios[key] ?: 0) + 1
                }
            }
        }
        return counts.keys
            .map { key ->
                SpeakerScore(
                    key = key,
                    speakerName = names[key].orEmpty(),
                    accentCode = accents[key].orEmpty(),
                    coverageCount = counts[key] ?: 0,
                    anchorCount = anchors[key] ?: 0,
                    studioCount = studios[key] ?: 0,
                )
            }
            .sortedWith(
                compareByDescending<SpeakerScore> { it.coverageCount }
                    .thenByDescending { it.anchorCount }
                    .thenByDescending { it.studioCount }
                    .thenBy { it.key }
            )
    }

    fun hasPlausibleClip(clips: List<ResolvedPronunciationClip>, token: String): Boolean =
        clips.any {
            isClipSpeechDurationPlausible(token, it.clip.vadStartMs, it.clip.vadEndMs)
        }

    fun selectBestClip(
        clips: List<ResolvedPronunciationClip>,
        anchorSpeaker: String?,
        anchorAccent: String?,
        anchorF0: Int?,
        expectedText: String? = null,
        preferStudio: Boolean = false,
    ): ResolvedPronunciationClip? {
        val eligible =
            if (expectedText == null) clips
            else
                clips.filter {
                    isClipSpeechDurationPlausible(
                        expectedText,
                        it.clip.vadStartMs,
                        it.clip.vadEndMs,
                    )
                }
        if (eligible.isEmpty()) return null
        return eligible.minWithOrNull(
            compareByDescending<ResolvedPronunciationClip> {
                    if (preferStudio) it.isStudioVoice else !it.isStudioVoice
                }
                .thenByDescending {
                    anchorSpeaker != null &&
                        it.speaker.name == anchorSpeaker &&
                        (anchorAccent == null ||
                            it.clip.accentCode.equals(anchorAccent, ignoreCase = true))
                }
                .thenByDescending {
                    anchorAccent != null &&
                        it.clip.accentCode.equals(anchorAccent, ignoreCase = true)
                }
                .thenByDescending { it.clip.isAnchor }
                .thenByDescending { it.clip.isStudio }
                .thenBy { clip ->
                    if (anchorF0 != null && clip.clip.f0MedianHz > 0) {
                        abs(clip.clip.f0MedianHz - anchorF0)
                    } else {
                        0
                    }
                }
                .thenBy { it.clip.index }
        )
    }

    fun selectAlternateAccentClip(
        clips: List<ResolvedPronunciationClip>,
        primaryAccent: String,
        expectedText: String? = null,
    ): ResolvedPronunciationClip? {
        val alternates = clips.filter {
            it.clip.accentCode.isNotBlank() &&
                !it.clip.accentCode.equals(primaryAccent, ignoreCase = true)
        }
        return selectBestClip(alternates, null, null, null, expectedText)
    }

    fun selectAlternateStudioClip(
        clips: List<ResolvedPronunciationClip>,
        primary: ResolvedPronunciationClip,
        expectedText: String? = null,
    ): ResolvedPronunciationClip? {
        val diffAccent = clips.filter {
            it.isStudioVoice &&
                it.clip.accentCode.isNotBlank() &&
                !it.clip.accentCode.equals(primary.clip.accentCode, ignoreCase = true)
        }
        selectBestClip(diffAccent, null, null, null, expectedText, preferStudio = true)?.let {
            return it
        }
        val diffSpeaker = clips.filter {
            it.isStudioVoice && it.speaker.name != primary.speaker.name
        }
        return selectBestClip(diffSpeaker, null, null, null, expectedText, preferStudio = true)
    }

    fun maxNeuralBridgeWordSamples(token: String): Int {
        val codePoints = token.codePointCount(0, token.length)
        return HumanSpeechDsp.msToSamples(maxOf(2_200, codePoints * 350))
    }

    fun conditionBoundedNeuralBridgeWord(
        token: String,
        fallback: ShortArray?,
    ): ShortArray? {
        if (fallback == null || fallback.isEmpty()) return null
        val conditioned = HumanSpeechDsp.conditionNeuralBridgeWord(fallback)
        val minSamples = HumanSpeechDsp.msToSamples(HumanSpeechStitcher.MIN_NEURAL_BRIDGE_WORD_MS)
        if (conditioned.size < minSamples || conditioned.size > maxNeuralBridgeWordSamples(token)) {
            return null
        }
        var peakAbs = 0
        for (sample in conditioned) {
            val magnitude = abs(sample.toInt())
            if (magnitude > peakAbs) peakAbs = magnitude
        }
        if (peakAbs < MIN_NEURAL_BRIDGE_PEAK_ABS) return null
        return conditioned
    }

    fun isClipSpeechDurationPlausible(
        token: String,
        vadStartMs: Int,
        vadEndMs: Int,
    ): Boolean {
        if (vadEndMs <= vadStartMs) return true
        var letters = 0
        var i = 0
        while (i < token.length) {
            val cp = token.codePointAt(i)
            i += Character.charCount(cp)
            if (cp != 0x0640 && Character.isLetter(cp)) letters++
        }
        val minMs = if (letters >= 4) minOf(220, letters * 35) else if (letters > 0) 60 else 0
        return (vadEndMs - vadStartMs) >= minMs
    }

    fun applySmoothTailFadeOut(pcm: ShortArray, fadeSamples: Int) {
        val count = minOf(fadeSamples, pcm.size)
        if (count <= 1) return
        val start = pcm.size - count
        for (i in 0 until count) {
            val gain =
                0.5 * (1.0 + kotlin.math.cos(Math.PI * i.toDouble() / (count - 1).toDouble()))
            pcm[start + i] = (pcm[start + i] * gain).roundToInt().toShort()
        }
    }

    fun seedFor(text: String, mode: PronunciationPlaybackMode): Long {
        var h = 0x56495049524F4F4DL xor mode.ordinal.toLong()
        for (ch in text) {
            h = h * 6364136223846793005L + ch.code.toLong()
        }
        return if (h == 0L) 1L else h
    }

    private const val MIN_NEURAL_BRIDGE_PEAK_ABS = 200
}
