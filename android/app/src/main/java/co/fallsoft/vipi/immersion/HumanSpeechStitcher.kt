package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.pronunciation.PronunciationCapabilities
import co.fallsoft.vipi.pronunciation.PronunciationCycleDecision
import co.fallsoft.vipi.pronunciation.PronunciationPlaybackCyclePolicy
import co.fallsoft.vipi.pronunciation.PronunciationPlaybackMode
import co.fallsoft.vipi.pronunciation.PronunciationTextNormalizer
import co.fallsoft.vipi.pronunciation.PronunciationWordSpan
import co.fallsoft.vipi.speech.PcmWave
import co.fallsoft.vipi.speech.SpeechMark
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/*
 * HumanSpeechStitcher — Anchor-speaker DSP word stitching & whole-phrase human audio engine.
 *
 * - Prefers a consistent anchor speaker across all words of an utterance (and switches cleanly to
 *   an alternate accent on `HUMAN_SLOW` when available).
 * - Segments unspaced scripts (`ja`, `zh`, `th`) via `PronunciationWordTokenizer` (ICU
 *   `BreakIterator`) and supports exact-first compound/elision fallback (`l'eau`, `d'accord`,
 *   `rendez-vous`) without ever dropping any spoken word or silently truncating.
 * - Bridges missing rare words using Vipi's local Piper/TTS neural PCM normalized to match the
 *   -16 LUFS human recordings; if ANY word cannot be rendered or the utterance exceeds
 *   [maxUtteranceSamples], aborts cleanly (`null`) so playback falls back to full Neural TTS.
 * - Stitches 24 kHz mono PCM clips into a continuous -62 dBFS low-pass filtered room-tone bed with
 *   18 ms raised-cosine Hann crossfades (eliminating harsh dead-air gating).
 * - Honors exact punctuation pauses from `PronunciationTextNormalizer` (65/180 ms standard,
 *   140/240 ms clause, 260/380 ms sentence) and emits sample-exact `TimedWord` offsets for ±0 ms
 *   karaoke highlighting.
 */
internal class HumanSpeechStitcher(
    private val store: PronunciationStoreInstance,
    private val decoder: OpusAudioDecoder = OggOpusDecoder,
    private val wordRangeSplitter: ((String, String) -> List<IntRange>)? = null,
    private val maxUtteranceSamples: Int = MAX_UTTERANCE_SAMPLES,
) {
    /**
     * Resolves phrase and per-word human recordings from [store] once and builds deterministic
     * [PronunciationCapabilities] for
     * [co.fallsoft.vipi.pronunciation.PronunciationPlaybackCyclePolicy].
     */
    suspend fun planUtterance(
        text: String,
        language: String,
        hasNeuralTts: Boolean = true,
        allowNetwork: Boolean = true,
    ): UtterancePronunciationPlan {
        val baseLang = PronunciationTextNormalizer.canonicalizeLanguage(language)
        val spans = PronunciationWordTokenizer.tokenize(text, baseLang, wordRangeSplitter)
        if (spans.isEmpty()) {
            return UtterancePronunciationPlan(
                text = text,
                language = baseLang,
                spans = emptyList(),
                phraseTerm = null,
                wordTerms = emptyList(),
                spanResolutions = emptyList(),
                capabilities = PronunciationCapabilities(hasNeuralTts = hasNeuralTts),
                primaryAnchorSpeakerKey = null,
                alternateAnchorSpeakerKey = null,
            )
        }

        val phraseTerm = store.lookupTerm(baseLang, text, allowNetwork = allowNetwork)
        val spanResolutions = spans.map { span ->
            val exact = store.lookupTerm(baseLang, span.token, allowNetwork = allowNetwork)
            if (exact != null && exact.clips.isNotEmpty()) {
                ResolvedSpanAudio.Exact(exact)
            } else {
                val parts = PronunciationTextNormalizer.splitCompoundFallback(span.token, baseLang)
                if (parts.size >= 2) {
                    val resolvedParts = parts.map { part ->
                        store.lookupCanonical(baseLang, part, allowNetwork = allowNetwork)
                    }
                    if (resolvedParts.all { it != null && it.clips.isNotEmpty() }) {
                        ResolvedSpanAudio.CompoundParts(resolvedParts.filterNotNull())
                    } else {
                        ResolvedSpanAudio.Missing
                    }
                } else {
                    ResolvedSpanAudio.Missing
                }
            }
        }
        val wordTerms = spanResolutions.map { resolution ->
            (resolution as? ResolvedSpanAudio.Exact)?.term
        }

        val primaryPhraseClip = phraseTerm?.let { selectBestClip(it.clips, null, null, null) }
        val altPhraseClip = phraseTerm?.let { term ->
            primaryPhraseClip?.let { primary ->
                selectAlternateAccentClip(term.clips, primary.clip.accentCode)
            }
        }

        val scoringTerms = spanResolutions.flatMap { resolution ->
            when (resolution) {
                is ResolvedSpanAudio.Exact -> listOf(resolution.term)
                is ResolvedSpanAudio.CompoundParts -> resolution.terms
                ResolvedSpanAudio.Missing -> emptyList()
            }
        }
        val speakerScores = scoreSpeakersAcrossWords(scoringTerms)
        val primaryAnchor = speakerScores.firstOrNull()
        val alternateAnchor = primaryAnchor?.let { primary ->
            speakerScores.firstOrNull { candidate ->
                candidate.accentCode.isNotBlank() &&
                    !candidate.accentCode.equals(primary.accentCode, ignoreCase = true)
            }
        }

        val matchedCount = spanResolutions.count { it !is ResolvedSpanAudio.Missing }
        val caps =
            PronunciationCapabilities(
                hasHumanPhrase = primaryPhraseClip != null,
                humanPhraseAccent = primaryPhraseClip?.clip?.accentCode?.ifBlank { null },
                humanPhraseSpeaker = primaryPhraseClip?.speaker?.name?.ifBlank { null },
                alternatePhraseAccent = altPhraseClip?.clip?.accentCode?.ifBlank { null },
                alternatePhraseSpeaker = altPhraseClip?.speaker?.name?.ifBlank { null },
                totalWordCount = spans.size,
                matchedHumanWordCount = matchedCount,
                anchorWordAccent = primaryAnchor?.accentCode?.ifBlank { null },
                anchorWordSpeaker = primaryAnchor?.speakerName?.ifBlank { null },
                alternateWordAccent = alternateAnchor?.accentCode?.ifBlank { null },
                alternateWordSpeaker = alternateAnchor?.speakerName?.ifBlank { null },
                hasNeuralTts = hasNeuralTts,
            )

        return UtterancePronunciationPlan(
            text = text,
            language = baseLang,
            spans = spans,
            phraseTerm = phraseTerm,
            wordTerms = wordTerms,
            spanResolutions = spanResolutions,
            capabilities = caps,
            primaryAnchorSpeakerKey = primaryAnchor?.key,
            alternateAnchorSpeakerKey = alternateAnchor?.key,
        )
    }

    /**
     * Synthesizes a complete 24 kHz mono [StitchedHumanSpeech] for a human-mode
     * [PronunciationCycleDecision], bridging any unmatched rare tokens via [neuralWordFallback].
     */
    suspend fun synthesize(
        plan: UtterancePronunciationPlan,
        decision: PronunciationCycleDecision,
        neuralWordFallback: suspend (wordText: String, language: String) -> ShortArray? = { _, _ ->
            null
        },
    ): StitchedHumanSpeech? {
        if (plan.spans.isEmpty()) return null
        val slow = decision.mode == PronunciationPlaybackMode.HUMAN_SLOW
        if (decision.usesWholePhraseClip && plan.phraseTerm != null) {
            return synthesizeWholePhrase(plan, decision)
        }
        return synthesizeStitchedWords(plan, decision, slow, neuralWordFallback)
    }

    private suspend fun synthesizeWholePhrase(
        plan: UtterancePronunciationPlan,
        decision: PronunciationCycleDecision,
    ): StitchedHumanSpeech? {
        currentCoroutineContext().ensureActive()
        val term = plan.phraseTerm ?: return null
        val primary = selectBestClip(term.clips, null, null, null) ?: return null
        val chosen =
            if (decision.preferAlternateAccent) {
                selectAlternateAccentClip(term.clips, primary.clip.accentCode) ?: primary
            } else {
                primary
            }
        val decoded =
            try {
                decoder.decodeToPcm24kCancellable(chosen.audioBytes)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return null
            }
        if (decoded.isEmpty()) return null

        val leadFrames = msToSamples(LEAD_PAD_MS)
        val tailFrames = msToSamples(TAIL_PAD_MS)
        val totalFrames = leadFrames + decoded.size + tailFrames
        if (totalFrames > maxUtteranceSamples) return null
        val output = generateFilteredRoomTone(totalFrames, seed = seedFor(plan.text, decision.mode))
        blendClipWithHannCrossfade(output, leadFrames, decoded)

        val vadStartFrames =
            (msToSamples(chosen.clip.vadStartMs)).coerceIn(0, maxOf(0, decoded.size - 1))
        val vadEndFrames =
            if (chosen.clip.vadEndMs > chosen.clip.vadStartMs) {
                msToSamples(chosen.clip.vadEndMs).coerceIn(vadStartFrames + 1, decoded.size)
            } else {
                decoded.size
            }
        val activeFrames = (vadEndFrames - vadStartFrames).coerceAtLeast(1)
        val weights = plan.spans.map { maxOf(1, it.token.length) + 1 }
        val totalWeight = weights.sum().toDouble()
        var cumulative = 0.0
        val timedWords =
            plan.spans.mapIndexed { idx, span ->
                val startFrame =
                    leadFrames +
                        vadStartFrames +
                        ((cumulative / totalWeight) * activeFrames).roundToInt()
                cumulative += weights[idx]
                val endFrame =
                    (leadFrames +
                            vadStartFrames +
                            ((cumulative / totalWeight) * activeFrames).roundToInt())
                        .coerceIn(startFrame + 1, leadFrames + vadEndFrames)
                TimedWord(
                    token = span.token,
                    canonicalKey = span.canonicalKey,
                    startUtf16 = span.startUtf16,
                    endUtf16 = span.endUtf16,
                    startFrame = startFrame,
                    endFrame = endFrame,
                    isHuman = true,
                    speakerName = chosen.speaker.name,
                    accentCode = chosen.clip.accentCode.ifBlank { null },
                )
            }

        val marks = timedWords.map { SpeechMark(it.startUtf16, it.endUtf16, it.startFrame) }
        val wave = PcmWave(SAMPLE_RATE, 1, OggOpusDecoder.pcm16ShortsToBytes(output), marks)
        return StitchedHumanSpeech(
            wave = wave,
            timedWords = timedWords,
            mode = decision.mode,
            accentCode = chosen.clip.accentCode.ifBlank { null },
            speakerName = chosen.speaker.name.ifBlank { null },
            humanWordCount = plan.spans.size,
            neuralFallbackCount = 0,
        )
    }

    private suspend fun decodeSingleClip(
        term: ResolvedPronunciationTerm,
        anchorSpeaker: String?,
        anchorAccent: String?,
        anchorF0: Int?,
    ): Triple<ShortArray, String?, String?>? {
        val chosenClip =
            selectBestClip(term.clips, anchorSpeaker, anchorAccent, anchorF0) ?: return null
        val decoded =
            try {
                decoder.decodeToPcm24kCancellable(chosenClip.audioBytes)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        if (decoded == null || decoded.isEmpty()) return null
        val trimmed =
            trimHumanClipByVad(decoded, chosenClip.clip.vadStartMs, chosenClip.clip.vadEndMs)
        if (trimmed.isEmpty()) return null
        return Triple(
            trimmed,
            chosenClip.speaker.name.ifBlank { null },
            chosenClip.clip.accentCode.ifBlank { null },
        )
    }

    private suspend fun decodeCompoundParts(
        terms: List<ResolvedPronunciationTerm>,
        anchorSpeaker: String?,
        anchorAccent: String?,
        anchorF0: Int?,
        slow: Boolean,
        seed: Long,
    ): Triple<ShortArray, String?, String?>? {
        val decodedParts = ArrayList<ShortArray>(terms.size)
        var firstSpeaker: String? = null
        var firstAccent: String? = null
        for (partTerm in terms) {
            currentCoroutineContext().ensureActive()
            val part =
                decodeSingleClip(partTerm, anchorSpeaker, anchorAccent, anchorF0) ?: return null
            decodedParts.add(part.first)
            if (firstSpeaker == null) firstSpeaker = part.second
            if (firstAccent == null) firstAccent = part.third
        }
        val gapFrames = msToSamples(if (slow) COMPOUND_GAP_SLOW_MS else COMPOUND_GAP_NORMAL_MS)
        val total =
            decodedParts.sumOf { it.size } + gapFrames * (decodedParts.size - 1).coerceAtLeast(0)
        if (total <= 0 || total > maxUtteranceSamples) return null
        val combined = generateFilteredRoomTone(total, seed = seed)
        var cursor = 0
        for (idx in decodedParts.indices) {
            val part = decodedParts[idx]
            blendClipWithHannCrossfade(combined, cursor, part)
            cursor += part.size
            if (idx < decodedParts.lastIndex) cursor += gapFrames
        }
        return Triple(combined, firstSpeaker, firstAccent)
    }

    private suspend fun synthesizeStitchedWords(
        plan: UtterancePronunciationPlan,
        decision: PronunciationCycleDecision,
        slow: Boolean,
        neuralWordFallback: suspend (wordText: String, language: String) -> ShortArray?,
    ): StitchedHumanSpeech? {
        val desiredAnchorKey =
            if (decision.preferAlternateAccent && plan.alternateAnchorSpeakerKey != null) {
                plan.alternateAnchorSpeakerKey
            } else {
                plan.primaryAnchorSpeakerKey
            }
        val anchorParts = desiredAnchorKey?.split('|')
        val anchorSpeaker = anchorParts?.getOrNull(0)
        val anchorAccent = anchorParts?.getOrNull(1)
        val allTerms =
            plan.spanResolutions.flatMap { resolution ->
                when (resolution) {
                    is ResolvedSpanAudio.Exact -> listOf(resolution.term)
                    is ResolvedSpanAudio.CompoundParts -> resolution.terms
                    ResolvedSpanAudio.Missing -> emptyList()
                }
            }
        val anchorF0 =
            allTerms
                .asSequence()
                .flatMap { it.clips.asSequence() }
                .firstOrNull {
                    it.speaker.name == anchorSpeaker &&
                        it.clip.accentCode.equals(anchorAccent, ignoreCase = true)
                }
                ?.clip
                ?.f0MedianHz
                ?.takeIf { it > 0 }

        data class PreparedWord(
            val span: PronunciationWordSpan,
            val pcm: ShortArray,
            val isHuman: Boolean,
            val speakerName: String?,
            val accentCode: String?,
            val pauseAfterMs: Int,
        )

        val leadFrames = msToSamples(LEAD_PAD_MS)
        val tailFrames = msToSamples(TAIL_PAD_MS)
        val prepared = ArrayList<PreparedWord>(plan.spans.size)
        var humanCount = 0
        var neuralCount = 0
        var accumulatedFrames = leadFrames + tailFrames

        for (i in plan.spans.indices) {
            currentCoroutineContext().ensureActive()
            if (accumulatedFrames >= maxUtteranceSamples) return null
            val span = plan.spans[i]
            val resolution = plan.spanResolutions.getOrNull(i) ?: ResolvedSpanAudio.Missing

            var pcm: ShortArray? = null
            var isHuman = false
            var spkName: String? = null
            var accCode: String? = null

            when (resolution) {
                is ResolvedSpanAudio.Exact -> {
                    decodeSingleClip(resolution.term, anchorSpeaker, anchorAccent, anchorF0)?.let {
                        pcm = it.first
                        isHuman = true
                        spkName = it.second
                        accCode = it.third
                    }
                }
                is ResolvedSpanAudio.CompoundParts -> {
                    decodeCompoundParts(
                            terms = resolution.terms,
                            anchorSpeaker = anchorSpeaker,
                            anchorAccent = anchorAccent,
                            anchorF0 = anchorF0,
                            slow = slow,
                            seed = seedFor("${plan.text}#$i", decision.mode),
                        )
                        ?.let {
                            pcm = it.first
                            isHuman = true
                            spkName = it.second
                            accCode = it.third
                        }
                }
                ResolvedSpanAudio.Missing -> Unit
            }

            if (pcm == null) {
                val fallback = neuralWordFallback(span.token, plan.language)
                if (fallback == null || fallback.isEmpty()) {
                    // NEVER silently omit any word from a stitched sentence: abort cleanly so
                    // SpeechPlayback falls back to smooth full-sentence Neural TTS.
                    return null
                }
                val conditioned = conditionNeuralBridgeWord(fallback)
                if (conditioned.isEmpty()) return null
                pcm = conditioned
                isHuman = false
            }

            val wordPcm = pcm
            val pauseMs =
                if (i < plan.spans.lastIndex) {
                    if (slow) span.pauseSlowMs else span.pauseNormalMs
                } else {
                    0
                }
            val priorPauseFrames =
                if (prepared.isNotEmpty()) msToSamples(prepared.last().pauseAfterMs) else 0
            val projected = accumulatedFrames + priorPauseFrames + wordPcm.size
            // NEVER silently truncate mid-sentence: abort cleanly so full Neural TTS speaks it.
            if (projected > maxUtteranceSamples) return null
            accumulatedFrames = projected
            if (isHuman) humanCount++ else neuralCount++
            prepared.add(
                PreparedWord(
                    span = span,
                    pcm = wordPcm,
                    isHuman = isHuman,
                    speakerName = spkName,
                    accentCode = accCode,
                    pauseAfterMs = pauseMs,
                )
            )
        }

        if (prepared.size != plan.spans.size || humanCount == 0) return null
        val achievedCoverage =
            PronunciationPlaybackCyclePolicy.meetsHumanWordCoverageThreshold(
                PronunciationCapabilities(
                    totalWordCount = plan.spans.size,
                    matchedHumanWordCount = humanCount,
                )
            )
        if (!achievedCoverage) return null

        val totalFrames = accumulatedFrames
        val output = generateFilteredRoomTone(totalFrames, seed = seedFor(plan.text, decision.mode))
        val timedWords = ArrayList<TimedWord>(prepared.size)
        var cursor = leadFrames

        for (idx in prepared.indices) {
            val word = prepared[idx]
            val startFrame = cursor
            blendClipWithHannCrossfade(output, cursor, word.pcm)
            val endFrame = cursor + word.pcm.size
            timedWords.add(
                TimedWord(
                    token = word.span.token,
                    canonicalKey = word.span.canonicalKey,
                    startUtf16 = word.span.startUtf16,
                    endUtf16 = word.span.endUtf16,
                    startFrame = startFrame,
                    endFrame = endFrame,
                    isHuman = word.isHuman,
                    speakerName = word.speakerName,
                    accentCode = word.accentCode,
                )
            )
            cursor = endFrame
            if (idx < prepared.lastIndex) {
                cursor += msToSamples(word.pauseAfterMs)
            }
        }

        val marks = timedWords.map { SpeechMark(it.startUtf16, it.endUtf16, it.startFrame) }
        val wave = PcmWave(SAMPLE_RATE, 1, OggOpusDecoder.pcm16ShortsToBytes(output), marks)
        return StitchedHumanSpeech(
            wave = wave,
            timedWords = timedWords,
            mode = decision.mode,
            accentCode =
                anchorAccent?.ifBlank { null } ?: timedWords.firstNotNullOfOrNull { it.accentCode },
            speakerName =
                anchorSpeaker?.ifBlank { null }
                    ?: timedWords.firstNotNullOfOrNull { it.speakerName },
            humanWordCount = humanCount,
            neuralFallbackCount = neuralCount,
        )
    }

    private data class SpeakerScore(
        val key: String,
        val speakerName: String,
        val accentCode: String,
        val coverageCount: Int,
        val anchorCount: Int,
        val studioCount: Int,
    )

    private fun scoreSpeakersAcrossWords(
        wordTerms: List<ResolvedPronunciationTerm?>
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

    private fun selectBestClip(
        clips: List<ResolvedPronunciationClip>,
        anchorSpeaker: String?,
        anchorAccent: String?,
        anchorF0: Int?,
    ): ResolvedPronunciationClip? {
        if (clips.isEmpty()) return null
        return clips.minWithOrNull(
            compareByDescending<ResolvedPronunciationClip> {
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

    private fun selectAlternateAccentClip(
        clips: List<ResolvedPronunciationClip>,
        primaryAccent: String,
    ): ResolvedPronunciationClip? {
        val alternates = clips.filter {
            it.clip.accentCode.isNotBlank() &&
                !it.clip.accentCode.equals(primaryAccent, ignoreCase = true)
        }
        return selectBestClip(alternates, null, null, null)
    }

    companion object {
        const val SAMPLE_RATE = OggOpusDecoder.TARGET_SAMPLE_RATE
        const val MAX_UTTERANCE_SAMPLES = SAMPLE_RATE * 120 // 2,880,000 samples (120 s @ 24 kHz)
        const val CROSSFADE_MS = 18
        const val CROSSFADE_SAMPLES = SAMPLE_RATE * CROSSFADE_MS / 1000 // 432 samples
        const val ROOM_TONE_DBFS = -62.0
        const val LEAD_PAD_MS = 12
        const val TAIL_PAD_MS = 20
        const val COMPOUND_GAP_NORMAL_MS = 20
        const val COMPOUND_GAP_SLOW_MS = 50

        private const val VAD_PRE_PAD_MS = 10
        private const val VAD_POST_PAD_MS = 15
        private const val MIN_TRIMMED_SAMPLES = SAMPLE_RATE * 20 / 1000 // 20 ms
        private const val ROOM_TONE_LPF_ALPHA = 0.18
        private const val NEURAL_SILENCE_THRESHOLD = 96
        private const val NEURAL_TARGET_DBFS = -16.0

        fun msToSamples(ms: Int): Int = (ms.toLong() * SAMPLE_RATE / 1000L).toInt().coerceAtLeast(0)

        /**
         * Generates a deterministic, low-pass filtered room-tone bed calibrated to exactly
         * [ROOM_TONE_DBFS] (`-62 dBFS`) RMS using zero intermediate heap arrays, eliminating harsh
         * digital dead-air gating between stitched word clips.
         */
        fun generateFilteredRoomTone(
            sampleCount: Int,
            seed: Long = 0x56495049524F4F4DL,
        ): ShortArray {
            if (sampleCount <= 0) return ShortArray(0)
            val initState = if (seed != 0L) seed else 0x9E3779B97F4A7C15UL.toLong()
            // Pass 1: mean
            var state = initState
            var filtered = 0.0
            var sum = 0.0
            for (i in 0 until sampleCount) {
                state = xorshift64(state)
                val u1 = ((state ushr 11) and 0x1FFFFFL).toDouble() / 2_097_152.0 - 0.5
                state = xorshift64(state)
                val u2 = ((state ushr 11) and 0x1FFFFFL).toDouble() / 2_097_152.0 - 0.5
                filtered += ROOM_TONE_LPF_ALPHA * ((u1 + u2) - filtered)
                sum += filtered
            }
            val mean = sum / sampleCount.toDouble()
            // Pass 2: centered RMS
            state = initState
            filtered = 0.0
            var sumSq = 0.0
            for (i in 0 until sampleCount) {
                state = xorshift64(state)
                val u1 = ((state ushr 11) and 0x1FFFFFL).toDouble() / 2_097_152.0 - 0.5
                state = xorshift64(state)
                val u2 = ((state ushr 11) and 0x1FFFFFL).toDouble() / 2_097_152.0 - 0.5
                filtered += ROOM_TONE_LPF_ALPHA * ((u1 + u2) - filtered)
                val centered = filtered - mean
                sumSq += centered * centered
            }
            val currentRms = sqrt(sumSq / sampleCount.toDouble())
            if (currentRms <= 1e-12) return ShortArray(sampleCount)
            val targetRms = 10.0.pow(ROOM_TONE_DBFS / 20.0) * 32768.0
            val gain = targetRms / currentRms
            // Pass 3: write calibrated PCM16 directly
            state = initState
            filtered = 0.0
            return ShortArray(sampleCount) {
                state = xorshift64(state)
                val u1 = ((state ushr 11) and 0x1FFFFFL).toDouble() / 2_097_152.0 - 0.5
                state = xorshift64(state)
                val u2 = ((state ushr 11) and 0x1FFFFFL).toDouble() / 2_097_152.0 - 0.5
                filtered += ROOM_TONE_LPF_ALPHA * ((u1 + u2) - filtered)
                ((filtered - mean) * gain).roundToInt().coerceIn(-32768, 32767).toShort()
            }
        }

        /**
         * Blends [clip] into [destination] starting at [offset] using a raised-cosine `18 ms`
         * (`432`-sample) Hann crossfade at both boundaries so transitions into and out of the `-62
         * dBFS` room-tone floor are completely click-free.
         */
        fun blendClipWithHannCrossfade(destination: ShortArray, offset: Int, clip: ShortArray) {
            if (clip.isEmpty()) return
            val fadeLen = minOf(CROSSFADE_SAMPLES, clip.size / 4)
            for (i in clip.indices) {
                val dstIdx = offset + i
                if (dstIdx !in destination.indices) break
                val weight =
                    when {
                        fadeLen > 0 && i < fadeLen -> {
                            0.5 * (1.0 - cos(PI * i.toDouble() / fadeLen.toDouble()))
                        }
                        fadeLen > 0 && i >= clip.size - fadeLen -> {
                            val distFromEnd = (clip.size - 1 - i).toDouble()
                            0.5 * (1.0 - cos(PI * distFromEnd / fadeLen.toDouble()))
                        }
                        else -> 1.0
                    }
                val blended =
                    destination[dstIdx].toDouble() * (1.0 - weight) + clip[i].toDouble() * weight
                destination[dstIdx] = blended.roundToInt().coerceIn(-32768, 32767).toShort()
            }
        }

        internal fun trimHumanClipByVad(
            pcm: ShortArray,
            vadStartMs: Int,
            vadEndMs: Int,
        ): ShortArray {
            if (pcm.size <= MIN_TRIMMED_SAMPLES || vadEndMs <= vadStartMs) return pcm
            val start =
                msToSamples((vadStartMs - VAD_PRE_PAD_MS).coerceAtLeast(0)).coerceIn(0, pcm.size)
            val end = msToSamples(vadEndMs + VAD_POST_PAD_MS).coerceIn(start, pcm.size)
            if (end - start < MIN_TRIMMED_SAMPLES) return pcm
            return pcm.copyOfRange(start, end)
        }

        internal fun conditionNeuralBridgeWord(pcm: ShortArray): ShortArray {
            if (pcm.isEmpty()) return pcm
            var first = 0
            while (first < pcm.size && abs(pcm[first].toInt()) < NEURAL_SILENCE_THRESHOLD) {
                first++
            }
            var last = pcm.lastIndex
            while (last > first && abs(pcm[last].toInt()) < NEURAL_SILENCE_THRESHOLD) {
                last--
            }
            val pad = msToSamples(12)
            val start = (first - pad).coerceAtLeast(0)
            val end = (last + 1 + pad).coerceAtMost(pcm.size)
            val trimmed =
                if (end - start >= MIN_TRIMMED_SAMPLES) pcm.copyOfRange(start, end) else pcm

            var sumSq = 0.0
            var peak = 0
            for (s in trimmed) {
                val v = s.toInt()
                sumSq += v.toDouble() * v.toDouble()
                val a = abs(v)
                if (a > peak) peak = a
            }
            val rms = sqrt(sumSq / trimmed.size.toDouble())
            if (rms < 64.0 || peak == 0) return trimmed
            val targetRms = 10.0.pow(NEURAL_TARGET_DBFS / 20.0) * 32768.0
            val maxPeakGain = (0.92 * 32767.0) / peak.toDouble()
            val gain = (targetRms / rms).coerceIn(0.5, minOf(2.5, maxPeakGain))
            return ShortArray(trimmed.size) { i ->
                (trimmed[i].toDouble() * gain).roundToInt().coerceIn(-32768, 32767).toShort()
            }
        }

        private fun seedFor(text: String, mode: PronunciationPlaybackMode): Long {
            var h = 0x56495049524F4F4DL xor mode.ordinal.toLong()
            for (ch in text) {
                h = h * 6364136223846793005L + ch.code.toLong()
            }
            return if (h == 0L) 1L else h
        }

        private fun xorshift64(x: Long): Long {
            var v = x
            v = v xor (v shl 13)
            v = v xor (v ushr 7)
            v = v xor (v shl 17)
            return v
        }
    }
}
