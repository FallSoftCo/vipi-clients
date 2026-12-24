package co.fallsoft.vipi.immersion

import co.fallsoft.vipi.pronunciation.PronunciationCapabilities
import co.fallsoft.vipi.pronunciation.PronunciationCycleDecision
import co.fallsoft.vipi.pronunciation.PronunciationPlaybackCyclePolicy
import co.fallsoft.vipi.pronunciation.PronunciationPlaybackMode
import co.fallsoft.vipi.pronunciation.PronunciationTextNormalizer
import co.fallsoft.vipi.pronunciation.PronunciationWordSpan
import co.fallsoft.vipi.speech.PcmWave
import co.fallsoft.vipi.speech.SpeechMark
import kotlin.math.abs
import kotlin.math.roundToInt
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
            if (exact != null && hasPlausibleClip(exact.clips, span.token)) {
                ResolvedSpanAudio.Exact(exact)
            } else {
                val parts = PronunciationTextNormalizer.splitCompoundFallback(span.token, baseLang)
                if (parts.size >= 2) {
                    val resolvedParts = parts.map { part ->
                        part to store.lookupCanonical(baseLang, part, allowNetwork = allowNetwork)
                    }
                    if (
                        resolvedParts.all { (part, term) ->
                            term != null && hasPlausibleClip(term.clips, part)
                        }
                    ) {
                        ResolvedSpanAudio.CompoundParts(resolvedParts.mapNotNull { it.second })
                    } else ResolvedSpanAudio.Missing
                } else ResolvedSpanAudio.Missing
            }
        }
        val wordTerms = spanResolutions.map { resolution ->
            (resolution as? ResolvedSpanAudio.Exact)?.term
        }

        val (caps, primaryAnchorKey, alternateAnchorKey) =
            buildCapabilities(text, phraseTerm, spans, spanResolutions, hasNeuralTts)

        return UtterancePronunciationPlan(
            text = text,
            language = baseLang,
            spans = spans,
            phraseTerm = phraseTerm,
            wordTerms = wordTerms,
            spanResolutions = spanResolutions,
            capabilities = caps,
            primaryAnchorSpeakerKey = primaryAnchorKey,
            alternateAnchorSpeakerKey = alternateAnchorKey,
        )
    }

    private fun buildCapabilities(
        text: String,
        phraseTerm: ResolvedPronunciationTerm?,
        spans: List<PronunciationWordSpan>,
        spanResolutions: List<ResolvedSpanAudio>,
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

        val scoringTerms = spanResolutions.flatMap { resolution ->
            when (resolution) {
                is ResolvedSpanAudio.Exact -> listOf(resolution.term)
                is ResolvedSpanAudio.CompoundParts -> resolution.terms
                ResolvedSpanAudio.Missing -> emptyList()
            }
        }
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

        val matchedHumanCount = countMatchingSpans(spans, spanResolutions, studioOnly = false)
        val matchedStudioCount = countMatchingSpans(spans, spanResolutions, studioOnly = true)
        val matchedMixedCount = spanResolutions.count { it !is ResolvedSpanAudio.Missing }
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
                studioWordAccent = primaryStudioAnchor?.accentCode?.ifBlank { null },
                studioWordSpeaker = primaryStudioAnchor?.speakerName?.ifBlank { null },
                alternateStudioWordAccent = alternateStudioAnchor?.accentCode?.ifBlank { null },
                alternateStudioWordSpeaker = alternateStudioAnchor?.speakerName?.ifBlank { null },
            )
        return Triple(caps, primaryAnchor?.key, alternateAnchor?.key)
    }

    private fun countMatchingSpans(
        spans: List<PronunciationWordSpan>,
        spanResolutions: List<ResolvedSpanAudio>,
        studioOnly: Boolean,
    ): Int =
        spanResolutions.indices.count { idx ->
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
        val slow =
            decision.mode == PronunciationPlaybackMode.HUMAN_SLOW ||
                decision.mode == PronunciationPlaybackMode.STUDIO_VOICE_SLOW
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
        val preferStudio =
            decision.mode == PronunciationPlaybackMode.STUDIO_VOICE_NORMAL ||
                decision.mode == PronunciationPlaybackMode.STUDIO_VOICE_SLOW
        val pool =
            if (preferStudio) {
                term.clips.filter { it.isStudioVoice }.ifEmpty { term.clips }
            } else {
                term.clips.filter { !it.isStudioVoice }.ifEmpty { term.clips }
            }
        val primary = selectBestClip(pool, null, null, null, plan.text) ?: return null
        val chosen =
            if (decision.preferAlternateAccent) {
                (if (preferStudio) selectAlternateStudioClip(pool, primary, plan.text)
                else selectAlternateAccentClip(pool, primary.clip.accentCode, plan.text)) ?: primary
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

        val trimmed =
            trimClipByVadWithPadding(
                decoded,
                chosen.clip.vadStartMs,
                chosen.clip.vadEndMs,
                WHOLE_PHRASE_PRE_PAD_MS,
                WHOLE_PHRASE_POST_PAD_MS,
            )
        if (trimmed.pcm.isEmpty()) return null

        val leadFrames = msToSamples(LEAD_PAD_MS)
        val tailFrames = msToSamples(TAIL_PAD_MS)
        val totalFrames = leadFrames + trimmed.pcm.size + tailFrames
        if (totalFrames > maxUtteranceSamples) return null
        val output = generateFilteredRoomTone(totalFrames, seed = seedFor(plan.text, decision.mode))
        blendClipWithHannCrossfade(
            destination = output,
            offset = leadFrames,
            clip = trimmed.pcm,
            fadeInSamples = trimmed.fadeInSamples,
            fadeOutSamples = trimmed.fadeOutSamples,
        )

        val vadStartFrames =
            (msToSamples(chosen.clip.vadStartMs) - trimmed.startSample).coerceIn(
                0,
                maxOf(0, trimmed.pcm.size - 1),
            )
        val vadEndFrames =
            if (chosen.clip.vadEndMs > chosen.clip.vadStartMs) {
                (msToSamples(chosen.clip.vadEndMs) - trimmed.startSample).coerceIn(
                    vadStartFrames + 1,
                    trimmed.pcm.size,
                )
            } else {
                trimmed.pcm.size
            }
        val activeFrames = (vadEndFrames - vadStartFrames).coerceAtLeast(1)
        val weights = plan.spans.map { maxOf(1, it.token.length) + 1 }
        val totalWeight = weights.sum().toDouble()
        var cumulative = 0.0
        val chosenIsStudio = chosen.isStudioVoice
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
                    isHuman = !chosenIsStudio,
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
            humanWordCount = if (chosenIsStudio) 0 else plan.spans.size,
            neuralFallbackCount = 0,
            studioWordCount = if (chosenIsStudio) plan.spans.size else 0,
        )
    }

    private data class DecodedWordAudio(
        val pcm: ShortArray,
        val fadeInSamples: Int,
        val fadeOutSamples: Int,
        val speakerName: String?,
        val accentCode: String?,
        val isStudioVoice: Boolean,
    )

    private suspend fun decodeSpan(
        res: ResolvedSpanAudio,
        token: String,
        text: String,
        idx: Int,
        speaker: String?,
        accent: String?,
        f0: Int?,
        slow: Boolean,
        mode: PronunciationPlaybackMode,
        preferStudio: Boolean,
    ): DecodedWordAudio? =
        when (res) {
            is ResolvedSpanAudio.Exact ->
                decodeSingleClip(res.term, speaker, accent, f0, token, preferStudio)
            is ResolvedSpanAudio.CompoundParts ->
                decodeCompoundParts(
                    res.terms,
                    speaker,
                    accent,
                    f0,
                    slow,
                    seedFor("$text#$idx", mode),
                    preferStudio,
                )
            ResolvedSpanAudio.Missing -> null
        }

    private suspend fun decodeSingleClip(
        term: ResolvedPronunciationTerm,
        anchorSpeaker: String?,
        anchorAccent: String?,
        anchorF0: Int?,
        token: String = term.term.canonicalKey,
        preferStudio: Boolean = false,
    ): DecodedWordAudio? {
        val chosenClip =
            selectBestClip(term.clips, anchorSpeaker, anchorAccent, anchorF0, token, preferStudio)
                ?: return null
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
            trimClipByVadWithPadding(
                decoded,
                chosenClip.clip.vadStartMs,
                chosenClip.clip.vadEndMs,
                VAD_PRE_PAD_MS,
                VAD_POST_PAD_MS,
            )
        if (trimmed.pcm.isEmpty()) return null
        return DecodedWordAudio(
            pcm = trimmed.pcm,
            fadeInSamples = trimmed.fadeInSamples,
            fadeOutSamples = trimmed.fadeOutSamples,
            speakerName = chosenClip.speaker.name.ifBlank { null },
            accentCode = chosenClip.clip.accentCode.ifBlank { null },
            isStudioVoice = chosenClip.isStudioVoice,
        )
    }

    private suspend fun decodeCompoundParts(
        terms: List<ResolvedPronunciationTerm>,
        anchorSpeaker: String?,
        anchorAccent: String?,
        anchorF0: Int?,
        slow: Boolean,
        seed: Long,
        preferStudio: Boolean,
    ): DecodedWordAudio? {
        val decodedParts = ArrayList<DecodedWordAudio>(terms.size)
        for (partTerm in terms) {
            currentCoroutineContext().ensureActive()
            val part =
                decodeSingleClip(
                    partTerm,
                    anchorSpeaker,
                    anchorAccent,
                    anchorF0,
                    preferStudio = preferStudio,
                ) ?: return null
            decodedParts.add(part)
        }
        val gapFrames = msToSamples(if (slow) COMPOUND_GAP_SLOW_MS else COMPOUND_GAP_NORMAL_MS)
        val total =
            decodedParts.sumOf { it.pcm.size } +
                gapFrames * (decodedParts.size - 1).coerceAtLeast(0)
        if (total <= 0 || total > maxUtteranceSamples) return null
        val combined = generateFilteredRoomTone(total, seed = seed)
        var cursor = 0
        for (idx in decodedParts.indices) {
            val part = decodedParts[idx]
            blendClipWithHannCrossfade(
                combined,
                cursor,
                part.pcm,
                part.fadeInSamples,
                part.fadeOutSamples,
            )
            cursor += part.pcm.size
            if (idx < decodedParts.lastIndex) cursor += gapFrames
        }
        return DecodedWordAudio(
            pcm = combined,
            fadeInSamples = decodedParts.first().fadeInSamples,
            fadeOutSamples = decodedParts.last().fadeOutSamples,
            speakerName = decodedParts.firstNotNullOfOrNull { it.speakerName },
            accentCode = decodedParts.firstNotNullOfOrNull { it.accentCode },
            isStudioVoice = decodedParts.any { it.isStudioVoice },
        )
    }

    private data class StitchedAnchor(
        val preferStudio: Boolean,
        val speaker: String?,
        val accent: String?,
        val f0: Int?,
    )

    private fun resolveStitchedAnchor(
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

    private suspend fun synthesizeStitchedWords(
        plan: UtterancePronunciationPlan,
        decision: PronunciationCycleDecision,
        slow: Boolean,
        neuralWordFallback: suspend (wordText: String, language: String) -> ShortArray?,
    ): StitchedHumanSpeech? {
        val (preferStudio, anchorSpeaker, anchorAccent, anchorF0) =
            resolveStitchedAnchor(plan, decision)

        data class PreparedWord(
            val span: PronunciationWordSpan,
            val pcm: ShortArray,
            val fadeInSamples: Int,
            val fadeOutSamples: Int,
            val isHuman: Boolean,
            val speakerName: String?,
            val accentCode: String?,
            val pauseAfterMs: Int,
        )

        val leadFrames = msToSamples(LEAD_PAD_MS)
        val tailFrames = msToSamples(TAIL_PAD_MS)
        val prepared = ArrayList<PreparedWord>(plan.spans.size)
        var humanCount = 0
        var studioCount = 0
        var neuralCount = 0
        var accumulatedFrames = leadFrames + tailFrames

        for (i in plan.spans.indices) {
            currentCoroutineContext().ensureActive()
            if (accumulatedFrames >= maxUtteranceSamples) return null
            val span = plan.spans[i]
            val resolution = plan.spanResolutions.getOrNull(i) ?: ResolvedSpanAudio.Missing

            val decodedHuman =
                decodeSpan(
                    resolution,
                    span.token,
                    plan.text,
                    i,
                    anchorSpeaker,
                    anchorAccent,
                    anchorF0,
                    slow,
                    decision.mode,
                    preferStudio,
                )

            val wordPcm: ShortArray
            val fadeInSamples: Int
            val fadeOutSamples: Int
            val isHuman: Boolean
            val isStudio: Boolean
            val spkName: String?
            val accCode: String?
            if (decodedHuman != null) {
                wordPcm = decodedHuman.pcm
                fadeInSamples = decodedHuman.fadeInSamples
                fadeOutSamples = decodedHuman.fadeOutSamples
                isHuman = !decodedHuman.isStudioVoice
                isStudio = decodedHuman.isStudioVoice
                spkName = decodedHuman.speakerName
                accCode = decodedHuman.accentCode
            } else {
                val fallback = neuralWordFallback(span.token, plan.language)
                // NEVER silently omit any word or stitch a runaway bridged word: abort cleanly so
                // SpeechPlayback falls back smoothly to full-sentence Neural TTS.
                val conditioned =
                    conditionBoundedNeuralBridgeWord(span.token, fallback) ?: return null
                wordPcm = conditioned
                val neuralFade = boundedFadeSamples(msToSamples(NEURAL_BRIDGE_PAD_MS))
                fadeInSamples = neuralFade
                fadeOutSamples = neuralFade
                isHuman = false
                isStudio = false
                spkName = null
                accCode = null
            }

            val pauseMs =
                if (i == plan.spans.lastIndex) 0
                else if (slow) span.pauseSlowMs else span.pauseNormalMs
            val priorPauseFrames =
                if (prepared.isNotEmpty()) msToSamples(prepared.last().pauseAfterMs) else 0
            val projected = accumulatedFrames + priorPauseFrames + wordPcm.size
            // NEVER silently truncate mid-sentence: abort cleanly so full Neural TTS speaks it.
            if (projected > maxUtteranceSamples) return null
            accumulatedFrames = projected
            when {
                isStudio -> studioCount++
                isHuman -> humanCount++
                else -> neuralCount++
            }
            prepared.add(
                PreparedWord(
                    span = span,
                    pcm = wordPcm,
                    fadeInSamples = fadeInSamples,
                    fadeOutSamples = fadeOutSamples,
                    isHuman = isHuman,
                    speakerName = spkName,
                    accentCode = accCode,
                    pauseAfterMs = pauseMs,
                )
            )
        }

        val recordedCount = humanCount + studioCount
        if (prepared.size != plan.spans.size || recordedCount == 0) return null
        val achievedCoverage =
            PronunciationPlaybackCyclePolicy.meetsMixedWordCoverageThreshold(
                PronunciationCapabilities(
                    totalWordCount = plan.spans.size,
                    matchedHumanWordCount = humanCount,
                    matchedMixedWordCount = recordedCount,
                    hasNeuralTts = plan.capabilities.hasNeuralTts,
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
            blendClipWithHannCrossfade(
                output,
                cursor,
                word.pcm,
                word.fadeInSamples,
                word.fadeOutSamples,
            )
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
        applySmoothTailFadeOut(output, msToSamples(TAIL_FADE_OUT_MS))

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
            studioWordCount = studioCount,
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

    private fun hasPlausibleClip(clips: List<ResolvedPronunciationClip>, token: String): Boolean =
        clips.any {
            isClipSpeechDurationPlausible(token, it.clip.vadStartMs, it.clip.vadEndMs)
        }

    private fun selectBestClip(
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

    private fun selectAlternateAccentClip(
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

    private fun selectAlternateStudioClip(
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

    companion object {
        const val SAMPLE_RATE = HumanSpeechDsp.SAMPLE_RATE
        const val MAX_UTTERANCE_SAMPLES = SAMPLE_RATE * 120 // 2,880,000 samples (120 s @ 24 kHz)
        const val CROSSFADE_MS = HumanSpeechDsp.CROSSFADE_MS
        const val CROSSFADE_SAMPLES = HumanSpeechDsp.CROSSFADE_SAMPLES
        const val ROOM_TONE_DBFS = HumanSpeechDsp.ROOM_TONE_DBFS
        const val LEAD_PAD_MS = 12
        const val TAIL_PAD_MS = 160
        const val TAIL_FADE_OUT_MS = 20
        const val MIN_NEURAL_BRIDGE_WORD_MS = 45
        private const val MIN_NEURAL_BRIDGE_PEAK_ABS = 200
        const val COMPOUND_GAP_NORMAL_MS = 20
        const val COMPOUND_GAP_SLOW_MS = 50

        internal const val VAD_PRE_PAD_MS = HumanSpeechDsp.VAD_PRE_PAD_MS
        internal const val VAD_POST_PAD_MS = HumanSpeechDsp.VAD_POST_PAD_MS
        internal const val WHOLE_PHRASE_PRE_PAD_MS = HumanSpeechDsp.WHOLE_PHRASE_PRE_PAD_MS
        internal const val WHOLE_PHRASE_POST_PAD_MS = HumanSpeechDsp.WHOLE_PHRASE_POST_PAD_MS
        private const val NEURAL_BRIDGE_PAD_MS = HumanSpeechDsp.NEURAL_BRIDGE_PAD_MS

        fun msToSamples(ms: Int): Int = HumanSpeechDsp.msToSamples(ms)

        internal fun boundedFadeSamples(availablePadSamples: Int): Int =
            HumanSpeechDsp.boundedFadeSamples(availablePadSamples)

        fun generateFilteredRoomTone(
            sampleCount: Int,
            seed: Long = 0x56495049524F4F4DL,
        ): ShortArray = HumanSpeechDsp.generateFilteredRoomTone(sampleCount, seed)

        fun blendClipWithHannCrossfade(
            destination: ShortArray,
            offset: Int,
            clip: ShortArray,
            fadeInSamples: Int = CROSSFADE_SAMPLES,
            fadeOutSamples: Int = CROSSFADE_SAMPLES,
        ) =
            HumanSpeechDsp.blendClipWithHannCrossfade(
                destination,
                offset,
                clip,
                fadeInSamples,
                fadeOutSamples,
            )

        internal fun trimClipByVadWithPadding(
            pcm: ShortArray,
            vadStartMs: Int,
            vadEndMs: Int,
            prePadMs: Int,
            postPadMs: Int,
        ): HumanSpeechDsp.VadTrimResult =
            HumanSpeechDsp.trimClipByVadWithPadding(pcm, vadStartMs, vadEndMs, prePadMs, postPadMs)

        internal fun trimHumanClipByVad(
            pcm: ShortArray,
            vadStartMs: Int,
            vadEndMs: Int,
        ): ShortArray =
            trimClipByVadWithPadding(pcm, vadStartMs, vadEndMs, VAD_PRE_PAD_MS, VAD_POST_PAD_MS).pcm

        internal fun conditionNeuralBridgeWord(pcm: ShortArray): ShortArray =
            HumanSpeechDsp.conditionNeuralBridgeWord(pcm)

        internal fun maxNeuralBridgeWordSamples(token: String): Int {
            val codePoints = token.codePointCount(0, token.length)
            return msToSamples(maxOf(2_200, codePoints * 350))
        }

        internal fun conditionBoundedNeuralBridgeWord(
            token: String,
            fallback: ShortArray?,
        ): ShortArray? {
            if (fallback == null || fallback.isEmpty()) return null
            val conditioned = conditionNeuralBridgeWord(fallback)
            val minSamples = msToSamples(MIN_NEURAL_BRIDGE_WORD_MS)
            if (
                conditioned.size < minSamples ||
                    conditioned.size > maxNeuralBridgeWordSamples(token)
            ) {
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

        internal fun isClipSpeechDurationPlausible(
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

        internal fun applySmoothTailFadeOut(pcm: ShortArray, fadeSamples: Int) {
            val count = minOf(fadeSamples, pcm.size)
            if (count <= 1) return
            val start = pcm.size - count
            for (i in 0 until count) {
                val gain =
                    0.5 * (1.0 + kotlin.math.cos(Math.PI * i.toDouble() / (count - 1).toDouble()))
                pcm[start + i] = (pcm[start + i] * gain).roundToInt().toShort()
            }
        }

        private fun seedFor(text: String, mode: PronunciationPlaybackMode): Long {
            var h = 0x56495049524F4F4DL xor mode.ordinal.toLong()
            for (ch in text) {
                h = h * 6364136223846793005L + ch.code.toLong()
            }
            return if (h == 0L) 1L else h
        }
    }
}
